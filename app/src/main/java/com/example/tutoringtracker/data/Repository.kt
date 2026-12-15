package com.example.tutoringtracker.data

import android.content.Context
import androidx.room.withTransaction
import com.example.tutoringtracker.R
import com.example.tutoringtracker.notif.NotificationHelper
import com.example.tutoringtracker.widget.LessonWidgetProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class Repository(private val context: Context) {

    private val db = AppDatabase.get(context)
    private val dao = db.dao()

    val tariffs = dao.tariffs()
    val students = dao.students()
    val families = dao.families()
    val slots = dao.allSlots()
    val unpaid = dao.unpaid()
    val advancePayments = dao.allAdvancePayments()
    val holidays = dao.allHolidays()
    val teacherHolidays = dao.allTeacherHolidays()
    val skipPublicHolidays: Flow<Boolean> = dao.settingFlow(SKIP_PUBLIC_HOLIDAYS).map { it == "1" }
    val studentDebits = dao.allDebits()
    val payments = dao.allPayments()
    /** Every package (including unpaid ones dated in the future), the ones with credit left first. */
    val studentPackages: Flow<List<StudentPackage>> = dao.allPackages().map { list ->
        list.sortedWith(
            compareByDescending<StudentPackage> { it.active }.thenByDescending { it.epochDay }.thenByDescending { it.id }
        )
    }
    val allLessons = dao.allLessons()

    companion object {
        /**
         * One writer at a time, shared by every Repository instance (UI, alarms, boot receiver, backup import).
         * The mutex is NOT reentrant: only public functions take it, private *Internal helpers never do.
         */
        private val writeLock = Mutex()

        private const val SKIP_PUBLIC_HOLIDAYS = "skipPublicHolidays"

        suspend fun <T> withWriteLock(block: suspend () -> T): T = writeLock.withLock { block() }

        /** Counts the user's changes: an undo is only offered while nothing else has changed since. */
        @Volatile private var revision = 0L

        /** Never generate history further back than this (protects against a cycle start of 1970). */
        private const val MAX_PAST_DAYS = 730L

        /** Descriptions written by earlier versions, still needed to match an advance with its income entry. */
        private const val LEGACY_ADVANCE_DESC = "Advance Payment / Credit"
    }

    /** Mutex + ONE database transaction: a crash in the middle can no longer leave a half-saved state. */
    private suspend fun <T> exclusive(block: suspend () -> T): T {
        val result = writeLock.withLock { db.withTransaction { block() }.also { revision++ } }
        LessonWidgetProvider.requestUpdate(context)
        return result
    }

    private fun today(): Long = LocalDate.now().toEpochDay()

    class UndoPoint(internal val snapshot: Snapshot, internal val revision: Long)

    /** Call right before the one action that should be undoable. */
    suspend fun undoPoint(): UndoPoint = writeLock.withLock { UndoPoint(db.withTransaction { dao.snapshot() }, revision) }

    /** True when the action since [point] changed something and nothing else did. */
    fun canUndo(point: UndoPoint): Boolean = revision == point.revision + 1

    suspend fun undo(point: UndoPoint): Boolean {
        val done = writeLock.withLock {
            if (!canUndo(point)) return@withLock false
            db.withTransaction {
                dao.allScheduled().forEach { NotificationHelper.cancel(context, it.id) }
                dao.restore(point.snapshot)
                NotificationHelper.scheduleAll(context, dao.allScheduled())
            }
            revision++
            true
        }
        LessonWidgetProvider.requestUpdate(context)
        return done
    }

    /** Every income entry goes through here so the student's name is snapshotted (history survives deletion). */
    private suspend fun logPayment(p: PaymentLog) {
        dao.insertPayment(if (p.studentName.isBlank()) p.copy(studentName = dao.student(p.studentId)?.name ?: "") else p)
    }

    /** The money actually received for this lesson itself (advance credit was counted when it arrived). */
    private fun cashOf(lesson: Lesson): Double =
        if (lesson.status == LessonStatus.DONE && lesson.packageId == null)
            round2((lesson.amountPaid - lesson.creditApplied).coerceAtLeast(0.0))
        else 0.0

    /**
     * Makes the income log match the lesson. More money than logged: only the difference is added, dated
     * today, so earlier instalments keep their date. Less money (a correction or a revert): the lesson's
     * entries are rewritten.
     */
    private suspend fun syncLessonPayment(lessonId: Long, description: String) {
        val lesson = dao.lesson(lessonId) ?: return
        val existing = dao.paymentsOfLesson(lessonId)
        val cash = cashOf(lesson)
        val logged = round2(existing.sumOf { it.amount })
        if (logged == cash) return

        val familyId = dao.student(lesson.studentId)?.familyId
        fun entry(amount: Double, day: Long) = PaymentLog(
            studentId = lesson.studentId, familyId = familyId, amount = amount,
            epochDay = day, description = description, lessonId = lessonId
        )
        if (cash > logged) {
            logPayment(entry(round2(cash - logged), today()))
        } else {
            existing.forEach { dao.deletePayment(it) }
            if (cash > 0.0) logPayment(entry(cash, existing.maxOf { it.epochDay }))
        }
    }

    fun lessonsBetween(from: Long, to: Long) = dao.lessonsBetween(from, to)
    fun lessonFlow(id: Long) = dao.lessonFlow(id)
    fun scheduledUpTo(limit: Long) = dao.scheduledUpTo(limit)

    suspend fun student(id: Long) = dao.student(id)
    suspend fun family(id: Long) = dao.family(id)
    suspend fun slotsOf(id: Long) = dao.slotsOf(id)
    suspend fun advancePaymentsOf(studentId: Long) = dao.advancePaymentsOf(studentId)
    suspend fun holidaysOf(studentId: Long) = dao.holidaysOf(studentId)
    suspend fun debitsOf(studentId: Long) = dao.debitsOf(studentId)
    suspend fun paymentsOf(studentId: Long) = dao.paymentsOf(studentId)
    suspend fun lessonsOfStudent(studentId: Long) = dao.lessonsOfStudent(studentId)
    suspend fun lessonsOfPackage(packageId: Long) = dao.lessonsOfPackage(packageId)
    suspend fun packagesForStudent(studentId: Long): List<StudentPackage> {
        val s = dao.student(studentId)
        return dao.packagesForStudentOrFamily(studentId, s?.familyId)
    }

    suspend fun lessonWithName(id: Long): Pair<Lesson, String>? {
        val lesson = dao.lesson(id) ?: return null
        val student = dao.student(lesson.studentId) ?: return null
        return lesson to student.name
    }

    // ---------------- Tariffs ----------------

    suspend fun saveTariff(tariff: Tariff): Long =
        exclusive {
            val rowId = dao.upsertTariff(tariff.copy(amount = round2(tariff.amount)))
            val id = if (tariff.id != 0L) tariff.id else rowId
            reconcilePackages()
            id
        }

    suspend fun deleteTariff(tariff: Tariff) {
        exclusive {
            dao.deleteTariff(tariff)
            reconcilePackages()
        }
    }

    private suspend fun ensureDefaultTariffs() {
        if (dao.tariffsNow().isEmpty()) {
            DefaultTariffs.build(context).forEach { dao.upsertTariff(it) }
        }
    }

    // ---------------- Families ----------------

    suspend fun saveFamily(family: Family): Long = exclusive {
        val rowId = dao.upsertFamily(family)
        val id = if (family.id != 0L) family.id else rowId
        reconcilePackages()
        id
    }

    suspend fun deleteFamily(familyId: Long) {
        exclusive {
            val family = dao.family(familyId) ?: return@exclusive
            val members = dao.studentsNow().filter { it.familyId == familyId }
            val packages = dao.packagesNow().filter { it.familyId == familyId }

            // Lessons a sibling took from a shared package stay settled: a negative package id marks them,
            // so they keep counting against the package although its owner is now on their own.
            val owners = packages.associate { it.id to it.studentId }
            dao.allLessonsNow()
                .filter { l -> l.packageId != null && owners[l.packageId] != null && owners[l.packageId] != l.studentId }
                .forEach { dao.updateLesson(it.copy(packageId = -it.packageId!!)) }

            // Move credit between siblings so that nobody is left having spent money they did not bring.
            val advances = dao.allAdvancePayments().first()
            val lessons = dao.allLessonsNow()
            val balance = members.associate { m ->
                m.id to round2(
                    advances.filter { it.studentId == m.id }.sumOf { it.amount } -
                        lessons.filter { it.studentId == m.id }.sumOf { it.creditApplied } -
                        packages.filter { it.studentId == m.id }.sumOf { it.creditApplied } -
                        dao.debitsOf(m.id).sumOf { it.creditApplied }
                )
            }.toMutableMap()
            for (receiver in members) {
                for (donor in members) {
                    val missing = -(balance[receiver.id] ?: 0.0)
                    val spare = balance[donor.id] ?: 0.0
                    if (missing <= 0.0 || spare <= 0.0) continue
                    val moved = round2(minOf(missing, spare))
                    moveCredit(donor, receiver, moved)
                    balance[donor.id] = round2(spare - moved)
                    balance[receiver.id] = round2(moved - missing)
                }
            }

            // A shared package becomes an individual package of whoever bought it.
            packages.forEach { dao.updatePackage(it.copy(familyId = null)) }
            members.forEach {
                dao.upsertStudent(
                    it.copy(
                        familyId = null,
                        tariffCycle = family.tariffCycle.ifBlank { it.tariffCycle },
                        cycleStartEpochDay = family.cycleStartEpochDay,
                        activeCycle = family.activeCycle
                    )
                )
            }
            dao.deleteFamily(familyId)
            reconcilePackages()
        }
    }

    /**
     * Hands part of a sibling's advance money to another one by splitting the payment itself (advance and
     * income entry together), so deleting either part later removes exactly that money.
     */
    private suspend fun moveCredit(from: Student, to: Student, amount: Double) {
        var left = amount
        for (advance in dao.advancePaymentsOf(from.id).filter { it.amount > 0.0 }) {
            if (left <= 0.0) break
            val part = minOf(left, advance.amount)
            left = round2(left - part)
            val log = dao.paymentsOf(from.id).firstOrNull { isIncomeOf(it, advance) }
            if (part >= advance.amount) {
                dao.upsertAdvancePayment(advance.copy(studentId = to.id))
                if (log != null) dao.insertPayment(log.copy(studentId = to.id, studentName = to.name))
            } else {
                val rest = round2(advance.amount - part)
                dao.upsertAdvancePayment(advance.copy(amount = rest))
                dao.upsertAdvancePayment(advance.copy(id = 0, studentId = to.id, amount = part))
                if (log != null) {
                    dao.insertPayment(log.copy(amount = rest))
                    dao.insertPayment(log.copy(id = 0, studentId = to.id, studentName = to.name, amount = part))
                }
            }
        }
    }

    // ---------------- Advance Payments (Credit Balance) ----------------

    suspend fun saveAdvancePayment(payment: AdvancePayment) {
        exclusive {
            recordAdvance(payment)
            reconcilePackages() // also puts the new credit to work on unpaid lessons
        }
    }

    /**
     * Money handed over without saying what for: it becomes advance credit, which settles the oldest
     * lessons, packages and one-off charges of the payer. The income is logged once, here.
     */
    suspend fun receivePayment(studentId: Long, amount: Double, note: String = "") {
        exclusive {
            if (amount <= 0.0 || dao.student(studentId) == null) return@exclusive
            recordAdvance(
                AdvancePayment(
                    studentId = studentId, amount = round2(amount), epochDay = today(),
                    note = note.ifBlank { context.getString(R.string.receive_payment) }
                )
            )
            reconcilePackages()
        }
    }

    /** Stores an advance together with its income entry (same amount, day and text, so they can be matched). */
    private suspend fun recordAdvance(payment: AdvancePayment) {
        dao.upsertAdvancePayment(payment)
        val student = dao.student(payment.studentId)
        logPayment(
            PaymentLog(
                studentId = payment.studentId,
                familyId = student?.familyId,
                amount = payment.amount,
                epochDay = payment.epochDay,
                description = payment.note.ifBlank { context.getString(R.string.pay_advance) }
            )
        )
    }

    private fun isIncomeOf(log: PaymentLog, advance: AdvancePayment): Boolean =
        log.studentId == advance.studentId && log.amount == advance.amount && log.epochDay == advance.epochDay &&
            if (advance.note.isBlank())
                log.description == context.getString(R.string.pay_advance) || log.description == LEGACY_ADVANCE_DESC
            else log.description == advance.note

    suspend fun deleteAdvancePayment(payment: AdvancePayment) {
        exclusive {
            dao.deleteAdvancePayment(payment)
            // The matching income entry goes away with it.
            dao.paymentsOf(payment.studentId).firstOrNull { isIncomeOf(it, payment) }?.let { dao.deletePayment(it) }
            reconcilePackages()
        }
    }

    // ---------------- Student Debits ----------------

    suspend fun saveDebit(debit: StudentDebit) {
        exclusive {
            val before = if (debit.id != 0L) dao.debitsOf(debit.studentId).firstOrNull { it.id == debit.id } else null
            // What has already been received on it is never taken from the caller's (possibly stale) copy.
            val stored = debit.copy(
                amount = round2(debit.amount),
                creditApplied = before?.creditApplied ?: 0.0,
                cashPaid = before?.cashPaid ?: 0.0
            )
            dao.upsertDebit(stored)
            // Log only the moment it becomes paid (saving an already-paid debit again must not log twice).
            if (stored.paid && before?.paid != true) logDebit(stored)
            reconcilePackages()
        }
    }

    /** Income entry for the part of a debit settled in cash just now. */
    private suspend fun logDebit(debit: StudentDebit) {
        val amount = debit.copy(paid = false).remaining()
        if (amount <= 0.0) return
        logPayment(
            PaymentLog(
                studentId = debit.studentId,
                familyId = dao.student(debit.studentId)?.familyId,
                amount = amount,
                epochDay = today(),
                description = debit.note.ifBlank { context.getString(R.string.pay_debit_settlement) }
            )
        )
    }

    suspend fun deleteDebit(debit: StudentDebit) {
        exclusive {
            dao.deleteDebit(debit)
            reconcilePackages() // credit it was holding becomes available again
        }
    }

    suspend fun markAllDebitsPaid(studentId: Long) {
        exclusive {
            val debits = dao.debitsOf(studentId).filter { !it.paid }
            dao.markAllDebitsPaid(studentId)
            debits.forEach { logDebit(it) }
        }
    }

    // ---------------- Student Packages ----------------

    private suspend fun insertPackage(pkg: StudentPackage, paidOn: Long = minOf(pkg.epochDay, today())): Long {
        val rowId = dao.upsertPackage(pkg.copy(usedCredits = 0.0, active = true, totalPaid = round2(pkg.totalPaid)))
        if (pkg.paid && pkg.totalPaid > 0.0) {
            val student = dao.student(pkg.studentId)
            logPayment(
                PaymentLog(
                    studentId = pkg.studentId,
                    familyId = pkg.familyId ?: student?.familyId,
                    amount = pkg.totalPaid,
                    epochDay = paidOn,
                    description = context.getString(R.string.pay_package_purchase, pkg.totalLessons)
                )
            )
        }
        return rowId
    }

    /** Records a new purchase. Saving a package that already exists never books its price a second time. */
    suspend fun savePackage(pkg: StudentPackage) {
        exclusive {
            if (dao.student(pkg.studentId) == null) return@exclusive
            if (pkg.id == 0L) insertPackage(pkg) else dao.updatePackage(pkg)
            reconcilePackages()
        }
    }

    /**
     * A sale made now. The package may start in the past, to cover lessons already held, but money paid
     * for it belongs to today's income.
     */
    suspend fun sellPackage(pkg: StudentPackage) {
        exclusive {
            if (dao.student(pkg.studentId) == null) return@exclusive
            insertPackage(pkg.copy(id = 0), paidOn = today())
            reconcilePackages()
        }
    }

    private suspend fun markPackagePaidInternal(packageId: Long) {
        val current = dao.packagesNow().firstOrNull { it.id == packageId } ?: return
        if (current.paid) return
        val amount = current.remaining()
        dao.updatePackage(current.copy(paid = true))
        if (amount <= 0.0) return
        val student = dao.student(current.studentId)
        logPayment(
            PaymentLog(
                studentId = current.studentId,
                familyId = current.familyId ?: student?.familyId,
                amount = amount,
                epochDay = today(),
                description = context.getString(R.string.pay_package_settlement, current.totalLessons)
            )
        )
    }

    suspend fun markPackagePaid(pkg: StudentPackage) {
        exclusive {
            markPackagePaidInternal(pkg.id)
            reconcilePackages()
        }
    }

    suspend fun deletePackage(pkg: StudentPackage) {
        exclusive {
            // Unpaid: the lessons it covered go back to normal billing (they are owed again).
            // Paid: the lessons stay paid and keep a dangling packageId, so they are never covered twice.
            val current = dao.packagesNow().firstOrNull { it.id == pkg.id } ?: return@exclusive
            if (!current.paid) {
                dao.detachLessons(current.id)
            } else if (current.creditApplied > 0.0) {
                // Its lessons stay covered, so the credit that paid for it stays spent.
                dao.upsertAdvancePayment(
                    AdvancePayment(
                        studentId = current.studentId, amount = -current.creditApplied,
                        epochDay = today(), note = context.getString(R.string.credit_used_by_package)
                    )
                )
            }
            dao.deletePackage(current)
            reconcilePackages()
        }
    }

    /**
     * "Not valid anymore" / "Make valid again". Lessons already held keep their coverage: the package is
     * closed from today, or from the day after the last lesson that used it if that is later.
     */
    suspend fun setPackageInvalid(pkg: StudentPackage, invalid: Boolean) {
        exclusive {
            val current = dao.packagesNow().firstOrNull { it.id == pkg.id } ?: return@exclusive
            val from = if (!invalid) null else {
                val lastUsed = dao.lessonsOfPackage(current.id).maxOfOrNull { it.epochDay }
                maxOf(today(), (lastUsed ?: Long.MIN_VALUE) + 1)
            }
            dao.updatePackage(current.copy(invalidFromEpochDay = from))
            reconcilePackages()
        }
    }

    private fun StudentPackage.belongsTo(studentId: Long, familyId: Long?): Boolean =
        this.studentId == studentId || (familyId != null && this.familyId == familyId)

    /** Credits a package has given to lessons other than [exceptLessonId]. */
    private fun creditsTaken(lessons: List<Lesson>, packageId: Long, exceptLessonId: Long): Double =
        lessons.filter { it.id != exceptLessonId && it.packageId != null && kotlin.math.abs(it.packageId) == packageId }
            .sumOf { it.credits }

    /** The oldest package that can still pay a lesson of this student held on [day]. */
    private suspend fun availablePackage(studentId: Long, day: Long, lessonId: Long, credits: Double): StudentPackage? {
        val familyId = dao.student(studentId)?.familyId
        val lessons = dao.allLessonsNow()
        return dao.packagesNow()
            .filter { pkg ->
                pkg.belongsTo(studentId, familyId) && day >= pkg.epochDay &&
                    (pkg.invalidFromEpochDay == null || day < pkg.invalidFromEpochDay) &&
                    creditsTaken(lessons, pkg.id, lessonId) + credits <= pkg.totalLessons
            }
            .minWithOrNull(compareBy<StudentPackage>({ it.epochDay }, { it.id }))
    }

    /**
     * Creates the packages implied by the tariff cycle of the student that is being saved - only the missing
     * ones, and only here. Recalculations must never create packages: a deleted package would come back and
     * a payment that never happened would be booked. A package counts as paid only if the person said so.
     */
    private suspend fun ensureCyclePackages(student: Student, paidMap: Map<Long, Boolean>) {
        if (!student.activeCycle) return
        val tariffsById = dao.tariffsNow().associateBy { it.id }
        val wanted = student.tariffCycle.split(",").mapNotNull { it.trim().toLongOrNull() }
            .filter { tariffsById[it]?.type == RateType.PACKAGE }
        if (wanted.isEmpty()) return

        val familyId = student.familyId
        val have = dao.packagesNow()
            .filter { if (familyId != null) it.familyId == familyId else it.studentId == student.id && it.familyId == null }
            .groupingBy { it.tariffId }.eachCount()
        val seen = HashMap<Long, Int>()
        for (tariffId in wanted) {
            val occurrence = (seen[tariffId] ?: 0) + 1
            seen[tariffId] = occurrence
            if ((have[tariffId] ?: 0) >= occurrence) continue
            val tariff = tariffsById.getValue(tariffId)
            insertPackage(
                StudentPackage(
                    studentId = student.id,
                    familyId = familyId,
                    tariffId = tariff.id,
                    totalLessons = tariff.packageLessons,
                    totalPaid = tariff.amount,
                    // All of them are available from the cycle start; they are used up in cycle order.
                    epochDay = student.cycleStartEpochDay,
                    paid = paidMap[tariffId] ?: false
                )
            )
        }
    }

    // ---------------- Holidays ----------------

    suspend fun saveHoliday(holiday: Holiday) {
        exclusive {
            dao.upsertHoliday(holiday)
            removeScheduledInHolidays(holiday)
            generateLessonsInternal()
            reconcilePackages()
        }
    }

    suspend fun deleteHoliday(holiday: Holiday) {
        exclusive {
            dao.deleteHoliday(holiday)
            generateLessonsInternal()
            reconcilePackages()
        }
    }

    /** Lessons already generated inside a new holiday must disappear (and their alarms with them). */
    private suspend fun removeScheduledInHolidays(holiday: Holiday) {
        dao.allScheduled()
            .filter {
                it.studentId == holiday.studentId && it.slotId != null &&
                    it.epochDay in holiday.startEpochDay..holiday.endEpochDay
            }
            .forEach {
                NotificationHelper.cancel(context, it.id)
                dao.deleteLesson(it.id)
            }
    }

    // ---------------- Own time off and public holidays ----------------

    suspend fun addTeacherHoliday(holiday: TeacherHoliday) {
        exclusive {
            dao.upsertTeacherHoliday(holiday)
            removeScheduledOnClosedDays()
            generateLessonsInternal()
            reconcilePackages()
        }
    }

    suspend fun deleteTeacherHoliday(holiday: TeacherHoliday) {
        exclusive {
            dao.deleteTeacherHoliday(holiday)
            generateLessonsInternal()
            reconcilePackages()
        }
    }

    suspend fun setSkipPublicHolidays(skip: Boolean) {
        exclusive {
            dao.putSetting(AppSetting(SKIP_PUBLIC_HOLIDAYS, if (skip) "1" else "0"))
            removeScheduledOnClosedDays()
            generateLessonsInternal()
            reconcilePackages()
        }
    }

    /** Which days have no weekly lessons for anyone. */
    private suspend fun closedDays(): (Long) -> Boolean {
        val own = dao.teacherHolidaysNow()
        val skipPublic = dao.settingsNow().any { it.name == SKIP_PUBLIC_HOLIDAYS && it.value == "1" }
        return { day ->
            own.any { day in it.startEpochDay..it.endEpochDay } || (skipPublic && isItalianPublicHoliday(day))
        }
    }

    /**
     * Weekly lessons from today on that fall on a closed day disappear (they come back if the day opens
     * again). Past ones still waiting to be confirmed stay, as do lessons booked or moved by hand and
     * anything already paid.
     */
    private suspend fun removeScheduledOnClosedDays() {
        val closed = closedDays()
        val today = today()
        dao.allScheduled()
            .filter { it.slotId != null && it.epochDay >= today && !it.paid && it.amountPaid <= 0.0 && it.creditApplied <= 0.0 && closed(it.epochDay) }
            .forEach {
                NotificationHelper.cancel(context, it.id)
                dao.deleteLesson(it.id)
            }
    }

    private fun nextOccurrence(slots: List<SlotDraft>, from: Long): Long {
        if (slots.isEmpty()) return from
        val dayOfWeek = LocalDate.ofEpochDay(from).dayOfWeek.value
        return slots.minOf { from + Math.floorMod(it.day - dayOfWeek, 7) }
    }

    suspend fun saveStudent(student: Student, slots: List<SlotDraft>, restartCycle: Boolean, generatePastLessons: Boolean = false) {
        saveStudentWithPackages(student, slots, restartCycle, generatePastLessons, emptyMap(), null)
    }

    /**
     * Saves a student, their slots and holidays, creates the missing cycle packages, generates the
     * lessons (also the past ones when requested) and finally recomputes which package pays which lesson.
     * Everything happens in one transaction. [holidays] = null leaves the holidays untouched.
     */
    suspend fun saveStudentWithPackages(
        student: Student,
        slots: List<SlotDraft>,
        restartCycle: Boolean,
        generatePastLessons: Boolean,
        packagePaidMap: Map<Long, Boolean>,
        holidays: List<Holiday>? = null
    ) {
        exclusive {
            val today = today()
            val familyId = student.familyId?.takeIf { dao.family(it) != null }

            val otherMembers = if (familyId == null) 0
            else dao.studentsNow().count { it.familyId == familyId && it.id != student.id }

            val start = when {
                restartCycle -> nextOccurrence(slots, today)
                student.id == 0L && otherMembers == 0 -> nextOccurrence(slots, student.cycleStartEpochDay)
                else -> student.cycleStartEpochDay
            }

            val savedId = dao.upsertStudent(student.copy(familyId = familyId, cycleStartEpochDay = start))
            val id = if (student.id == 0L) savedId else student.id
            val resolved = student.copy(id = id, familyId = familyId, cycleStartEpochDay = start)

            if (familyId != null) {
                dao.family(familyId)?.let { fam ->
                    dao.upsertFamily(
                        fam.copy(tariffCycle = resolved.tariffCycle, cycleStartEpochDay = start, activeCycle = resolved.activeCycle)
                    )
                }
            }

            val now = LocalTime.now()
            // Alarms of the lessons that are about to be deleted must be cancelled too.
            dao.allScheduled().filter { it.studentId == id && it.slotId != null }
                .forEach { NotificationHelper.cancel(context, it.id) }
            dao.deleteFutureScheduled(id, today, now.hour * 60 + now.minute)
            // Hand-priced lessons survive, unless their weekly slot no longer exists.
            val slotTimes = slots.map { it.day to it.start }.toSet()
            val cutOff = LocalDateTime.now()
            dao.allScheduled()
                .filter {
                    it.studentId == id && it.slotId != null && it.priceLocked && it.startDateTime().isAfter(cutOff) &&
                        (LocalDate.ofEpochDay(it.epochDay).dayOfWeek.value to it.startMinutes) !in slotTimes
                }
                .forEach { dao.deleteLesson(it.id) }
            dao.deleteSlotsOf(id)
            slots.forEach {
                dao.insertSlot(WeeklySlot(studentId = id, dayOfWeek = it.day, startMinutes = it.start, durationMinutes = it.duration))
            }

            if (holidays != null) {
                dao.deleteHolidaysOf(id)
                holidays.forEach { dao.upsertHoliday(it.copy(id = 0, studentId = id)) }
            }

            if (resolved.archived) {
                // Weekly lessons still to come go away; slots are kept for when the student comes back.
                dao.allScheduled()
                    .filter { it.studentId == id && it.slotId != null && it.startDateTime().isAfter(cutOff) }
                    .forEach { dao.deleteLesson(it.id) }
                NotificationHelper.scheduleAll(context, dao.allScheduled())
            } else {
                ensureCyclePackages(resolved, packagePaidMap)
                generateLessonsInternal(
                    fromEpochDay = if (generatePastLessons && start < today) start else null,
                    markPastDone = generatePastLessons,
                    onlyStudentId = id
                )
            }
            reconcilePackages()
        }
    }

    /**
     * Creates an ad-hoc / special occasion lesson. If the amount or type differs from the chosen tariff the
     * lesson is stored as CUSTOM (tariffId = null): it is then never rewritten by tariff refreshes or packages.
     */
    suspend fun createAdHocLesson(
        studentId: Long,
        epochDay: Long,
        startMinutes: Int,
        durationMinutes: Int,
        rateAmount: Double,
        rateType: RateType,
        tariffId: Long?,
        status: LessonStatus,
        paid: Boolean,
        payEntirePackage: Boolean = false,
        receivedAmount: Double? = null,
        credits: Double = 1.0,
        notes: String = ""
    ) {
        exclusive {
            if (dao.student(studentId) == null) return@exclusive
            val tariff = tariffId?.let { id -> dao.tariffsNow().firstOrNull { it.id == id } }
            val matchesTariff = tariff != null && tariff.amount == rateAmount && tariff.type == rateType
            val effectiveTariffId = if (matchesTariff) tariff?.id else null
            // A hand-typed price is the price of this lesson, never a whole package to be divided up.
            val type = if (!matchesTariff && rateType == RateType.PACKAGE) RateType.PER_LESSON else rateType

            val lesson = Lesson(
                studentId = studentId,
                slotId = null,
                epochDay = epochDay,
                startMinutes = startMinutes,
                durationMinutes = durationMinutes,
                status = if (status == LessonStatus.SKIPPED) status else LessonStatus.SCHEDULED,
                tariffId = effectiveTariffId,
                rateAmount = rateAmount,
                rateType = type,
                amountDue = if (status == LessonStatus.SKIPPED) 0.0
                else computeAmount(rateAmount, type, durationMinutes, tariff?.packageLessons ?: 4),
                credits = credits,
                notes = notes
            )
            val newId = dao.insertLesson(lesson)
            if (newId <= 0L) return@exclusive

            if (status == LessonStatus.DONE) {
                val description = if (matchesTariff) context.getString(R.string.pay_adhoc_tariff, tariff?.name ?: "")
                else context.getString(R.string.pay_adhoc)
                closeLessonInternal(
                    newId, LessonStatus.DONE, rateAmount, type, effectiveTariffId, paid,
                    payEntirePackage, receivedAmount, description
                )
            } else {
                if (status == LessonStatus.SCHEDULED) NotificationHelper.schedule(context, lesson.copy(id = newId))
                reconcilePackages()
            }
        }
    }

    suspend fun deleteStudent(id: Long) {
        exclusive {
            val student = dao.student(id)
            val familyId = student?.familyId
            if (familyId != null) {
                val sibling = dao.studentsNow().firstOrNull { it.familyId == familyId && it.id != id }
                if (sibling != null) dao.reassignFamilyPackages(id, sibling.id, familyId)
            }
            dao.lessonsOfStudent(id).forEach { NotificationHelper.cancel(context, it.id) }
            dao.deleteStudent(id)
            dao.deleteDeletedSlotsOf(id)
            reconcilePackages()
        }
    }

    // ---------------- Lessons ----------------

    suspend fun generateLessons(weeksAhead: Int = 12, fromEpochDay: Long? = null, markPastDone: Boolean = false) {
        // Automatic upkeep, not a user change: it must not cancel a pending undo.
        writeLock.withLock {
            db.withTransaction {
                generateLessonsInternal(weeksAhead, fromEpochDay, markPastDone, null)
                reconcilePackages()
            }
        }
        LessonWidgetProvider.requestUpdate(context)
    }

    private suspend fun generateLessonsInternal(
        weeksAhead: Int = 12,
        fromEpochDay: Long? = null,
        markPastDone: Boolean = false,
        onlyStudentId: Long? = null
    ) {
        ensureDefaultTariffs()
        val today = today()
        val startDay = (fromEpochDay ?: today).coerceAtLeast(today - MAX_PAST_DAYS)
        val endDay = today + weeksAhead * 7L
        val now = LocalDateTime.now()
        val tariffs = dao.tariffsNow()
        val students = dao.studentsNow().associateBy { it.id }
        val familiesMap = dao.familiesNow().associateBy { it.id }
        val holidaysMap = students.keys.associateWith { dao.holidaysOf(it) }
        val closed = closedDays()
        // Times that are taken: existing lessons, weekly lessons deleted by hand, and the ones planned below.
        val taken = dao.allLessonsNow().mapTo(HashSet()) { Triple(it.studentId, it.epochDay, it.startMinutes) }
        dao.deletedSlotsNow().forEach { taken.add(Triple(it.studentId, it.epochDay, it.startMinutes)) }

        data class Candidate(
            val studentId: Long, val slotId: Long, val epochDay: Long,
            val startMinutes: Int, val durationMinutes: Int, val ended: Boolean
        )
        val candidates = mutableListOf<Candidate>()

        for (slot in dao.slotsNow()) {
            if (onlyStudentId != null && slot.studentId != onlyStudentId) continue
            val student = students[slot.studentId] ?: continue
            if (student.archived) continue
            val studentHolidays = holidaysMap[student.id].orEmpty()

            val firstDay = startDay + Math.floorMod(slot.dayOfWeek - LocalDate.ofEpochDay(startDay).dayOfWeek.value, 7)
            for (d in firstDay..endDay step 7L) {
                if (studentHolidays.any { h -> d in h.startEpochDay..h.endEpochDay } || closed(d)) continue

                val end = LocalDate.ofEpochDay(d).atStartOfDay()
                    .plusMinutes((slot.startMinutes + slot.durationMinutes).toLong())
                val ended = end.isBefore(now)
                if (ended && !markPastDone) continue
                if (!taken.add(Triple(student.id, d, slot.startMinutes))) continue

                candidates.add(Candidate(student.id, slot.id, d, slot.startMinutes, slot.durationMinutes, ended))
            }
        }

        candidates.sortBy { it.epochDay * 1440L + it.startMinutes }

        for (cand in candidates) {
            val student = students[cand.studentId] ?: continue
            val tariff = defaultTariffFor(student, cand.epochDay, tariffs, familiesMap)
            val rate = tariff?.amount ?: 0.0
            val type = tariff?.type ?: RateType.PER_HOUR
            val pkgLessons = tariff?.packageLessons ?: 4

            dao.insertLesson(
                Lesson(
                    studentId = student.id,
                    slotId = cand.slotId,
                    epochDay = cand.epochDay,
                    startMinutes = cand.startMinutes,
                    durationMinutes = cand.durationMinutes,
                    status = if (cand.ended) LessonStatus.DONE else LessonStatus.SCHEDULED,
                    tariffId = tariff?.id,
                    rateAmount = rate,
                    rateType = type,
                    amountDue = computeAmount(rate, type, cand.durationMinutes, pkgLessons),
                    paid = false
                )
            )
        }
        NotificationHelper.scheduleAll(context, dao.allScheduled())
    }

    private fun packageShare(pkg: StudentPackage, credits: Double): Double =
        if (pkg.totalLessons > 0) round2(pkg.totalPaid / pkg.totalLessons * credits) else 0.0

    /**
     * Single source of truth for package usage AND for the price of generated lessons. Idempotent.
     *  - held lessons covered by a package are flagged paid (the package carries the money);
     *  - scheduled lessons preview the tariff of the package that will cover them;
     *  - generated scheduled lessons (slotId != null) follow the current tariff cycle; ad-hoc and custom
     *    lessons are never repriced;
     *  - finally advance credit is put to work on the held, unpaid lessons.
     * It always runs (no early return), so a tariff edit reprices future lessons even without any package.
     * It never creates packages or income (see ensureCyclePackages).
     */
    private suspend fun reconcilePackages() {
        val now = LocalDateTime.now()
        val packages = dao.packagesNow()
        val lessons = dao.allLessonsNow()

        val packageIds = packages.map { it.id }.toSet()
        val studentsMap = dao.studentsNow().associateBy { it.id }
        val tariffList = dao.tariffsNow()
        val familiesMap = dao.familiesNow().associateBy { it.id }
        val packagesById = packages.associateBy { it.id }

        // Lessons whose package was deleted while paid are left alone (already settled).
        val eligible = lessons.filter { it.packageId == null || it.packageId in packageIds }
        val reserved = lessons.filter { (it.packageId ?: 0L) < 0L && it.status == LessonStatus.DONE }
            .groupBy { -it.packageId!! }
            .mapValues { entry -> entry.value.sumOf { it.credits } }
        val result = PackageAllocator.allocate(eligible, packages, studentsMap.mapValues { it.value.familyId }, reserved)

        for (pkg in packages) {
            val used = result.usedPerPackage[pkg.id] ?: 0.0
            val active = used < pkg.totalLessons
            if (pkg.usedCredits != used || pkg.active != active) {
                dao.updatePackage(pkg.copy(usedCredits = used, active = active))
            }
        }

        for (lesson in eligible) {
            val donePkg = result.packageOf[lesson.id]?.let { packagesById[it] }
            val tariffPkg = result.tariffPackageOf[lesson.id]?.let { packagesById[it] }
            val updated = when {
                donePkg != null -> lesson.copy(
                    packageId = donePkg.id,
                    tariffId = donePkg.tariffId,
                    rateAmount = donePkg.totalPaid,
                    rateType = RateType.PACKAGE,
                    amountDue = packageShare(donePkg, lesson.credits),
                    paid = true
                )
                tariffPkg != null && lesson.status == LessonStatus.SCHEDULED && !lesson.priceLocked -> lesson.copy(
                    packageId = null,
                    tariffId = tariffPkg.tariffId,
                    rateAmount = tariffPkg.totalPaid,
                    rateType = RateType.PACKAGE,
                    amountDue = packageShare(tariffPkg, lesson.credits),
                    paid = false
                )
                lesson.packageId != null -> {
                    // It lost its coverage (package removed, or an earlier lesson took the credit).
                    val tariff = studentsMap[lesson.studentId]
                        ?.let { defaultTariffFor(it, lesson.epochDay, tariffList, familiesMap) }
                    val rate = tariff?.amount ?: 0.0
                    val type = tariff?.type ?: RateType.PER_HOUR
                    lesson.copy(
                        packageId = null,
                        paid = false,
                        tariffId = tariff?.id,
                        rateAmount = rate,
                        rateType = type,
                        amountDue = if (lesson.status == LessonStatus.SKIPPED) 0.0
                        else computeAmount(rate, type, lesson.durationMinutes, tariff?.packageLessons ?: 4)
                    )
                }
                lesson.status == LessonStatus.SCHEDULED && lesson.slotId != null && !lesson.priceLocked &&
                    lesson.endDateTime().isAfter(now) -> {
                    // Only upcoming lessons generated from a weekly slot follow the cycle. Ad-hoc, hand-priced
                    // and already ended ones keep their price.
                    val tariff = studentsMap[lesson.studentId]
                        ?.let { defaultTariffFor(it, lesson.epochDay, tariffList, familiesMap) }
                    val rate = tariff?.amount ?: lesson.rateAmount
                    val type = tariff?.type ?: lesson.rateType
                    val amount = computeAmount(rate, type, lesson.durationMinutes, tariff?.packageLessons ?: 4)
                    if (lesson.tariffId != tariff?.id || lesson.rateAmount != rate || lesson.rateType != type || lesson.amountDue != amount) {
                        lesson.copy(tariffId = tariff?.id, rateAmount = rate, rateType = type, amountDue = amount)
                    } else lesson
                }
                else -> lesson
            }
            if (updated != lesson) dao.updateLesson(updated)
        }

        applyCreditInternal()
        // A lesson that a package now covers carries no cash of its own: drop any income entry it had.
        dao.deleteCashPaymentsOfPackageLessons()
    }

    /** Something advance credit can pay for. */
    private class Owed(
        val day: Long,
        val start: Int,
        val need: Double,
        val spent: Double,
        val settle: suspend (Double) -> Unit,
        val release: suspend () -> Unit
    )

    private suspend fun owedItems(): Map<String, List<Owed>> {
        val students = dao.studentsNow().associateBy { it.id }
        fun scopeOf(studentId: Long): String? =
            students[studentId]?.let { BalanceCalculator.scopeKey(it.familyId, it.id) }

        val items = HashMap<String, MutableList<Owed>>()
        fun add(scope: String?, item: Owed) {
            if (scope != null) items.getOrPut(scope) { mutableListOf() }.add(item)
        }

        dao.allLessonsNow().forEach { l ->
            val open = l.status == LessonStatus.DONE && !l.paid && l.packageId == null
            add(
                scopeOf(l.studentId),
                Owed(
                    l.epochDay, l.startMinutes, if (open) l.remaining() else 0.0, l.creditApplied,
                    settle = { amount ->
                        val paidNow = round2(l.amountPaid + amount)
                        val full = paidNow >= l.amountDue - 0.005
                        dao.updateLesson(
                            l.copy(
                                amountPaid = paidNow, creditApplied = round2(l.creditApplied + amount),
                                creditPaid = full, paid = full
                            )
                        )
                    },
                    release = {
                        dao.updateLesson(
                            l.copy(
                                amountPaid = (l.amountPaid - l.creditApplied).coerceAtLeast(0.0),
                                creditApplied = 0.0, creditPaid = false, paid = false
                            )
                        )
                    }
                )
            )
        }
        dao.packagesNow().forEach { p ->
            val family = p.familyId ?: students[p.studentId]?.familyId
            add(
                if (family != null) BalanceCalculator.scopeKey(family, p.studentId) else scopeOf(p.studentId),
                Owed(
                    p.epochDay, 0, p.remaining(), p.creditApplied,
                    settle = { amount ->
                        val next = p.copy(creditApplied = round2(p.creditApplied + amount))
                        dao.updatePackage(next.copy(paid = next.remaining() <= 0.005))
                    },
                    release = {
                        // A paid package was covered by cash for whatever credit did not cover.
                        val cash = if (p.paid) round2(p.totalPaid - p.creditApplied) else p.cashPaid
                        dao.updatePackage(p.copy(creditApplied = 0.0, cashPaid = cash, paid = false))
                    }
                )
            )
        }
        dao.allDebits().first().forEach { d ->
            add(
                scopeOf(d.studentId),
                Owed(
                    d.epochDay, 0, d.remaining(), d.creditApplied,
                    settle = { amount ->
                        val next = d.copy(creditApplied = round2(d.creditApplied + amount))
                        dao.upsertDebit(next.copy(paid = next.remaining() <= 0.005))
                    },
                    release = {
                        val cash = if (d.paid) round2(d.amount - d.creditApplied) else d.cashPaid
                        dao.upsertDebit(d.copy(creditApplied = 0.0, cashPaid = cash, paid = false))
                    }
                )
            )
        }
        return items
    }

    /**
     * Puts each payer's advance credit to work: the oldest thing owed first (lesson, package or one-off
     * charge), also partially. No income entry is written: the money was counted when it was received.
     * If advances were deleted so that more credit was spent than received, the newest uses are released.
     */
    private suspend fun applyCreditInternal() {
        val students = dao.studentsNow().associateBy { it.id }
        val received = dao.allAdvancePayments().first()
            .groupBy { a -> students[a.studentId]?.let { BalanceCalculator.scopeKey(it.familyId, it.id) } }
            .mapValues { entry -> entry.value.sumOf { it.amount } }

        for (scope in owedItems().keys) {
            var items = owedItems()[scope].orEmpty()
            var pool = round2((received[scope] ?: 0.0) - items.sumOf { it.spent })

            if (pool < 0.0) {
                val newestFirst = items.filter { it.spent > 0.0 }
                    .sortedWith(compareByDescending<Owed> { it.day }.thenByDescending { it.start })
                for (item in newestFirst) {
                    if (pool >= 0.0) break
                    item.release()
                    pool = round2(pool + item.spent)
                }
                items = owedItems()[scope].orEmpty()
            }
            for (item in items.filter { it.need > 0.0 }.sortedWith(compareBy<Owed> { it.day }.thenBy { it.start })) {
                if (pool <= 0.0) break
                val amount = minOf(pool, item.need)
                item.settle(amount)
                pool = round2(pool - amount)
            }
        }
    }

    /**
     * Closes a lesson as held (with the chosen tariff and paid flag), skipped, or puts it back to scheduled.
     * [receivedAmount] is the money handed over now (null = whatever is still missing); less than what is
     * due leaves the rest open, more becomes advance credit. Money already recorded is never dropped unless
     * "paid" is taken off a fully paid lesson or the lesson stops being held.
     * Package credits and advance credit are applied by reconcilePackages().
     */
    suspend fun closeLesson(
        lessonId: Long,
        status: LessonStatus,
        rate: Double,
        type: RateType,
        tariffId: Long?,
        paid: Boolean,
        payEntirePackage: Boolean = false,
        receivedAmount: Double? = null,
        credits: Double? = null,
        notes: String? = null
    ) {
        exclusive {
            dao.lesson(lessonId)?.let { l ->
                val edited = l.copy(credits = credits ?: l.credits, notes = notes ?: l.notes)
                if (edited != l) dao.updateLesson(edited)
            }
            closeLessonInternal(lessonId, status, rate, type, tariffId, paid, payEntirePackage, receivedAmount, null)
        }
    }

    private suspend fun closeLessonInternal(
        lessonId: Long,
        status: LessonStatus,
        rate: Double,
        type: RateType,
        tariffId: Long?,
        paid: Boolean,
        payEntirePackage: Boolean,
        receivedAmount: Double?,
        description: String?
    ) {
        val lesson = dao.lesson(lessonId) ?: return
        val tariff = tariffId?.let { id -> dao.tariffsNow().firstOrNull { it.id == id } }
        val held = status == LessonStatus.DONE
        val samePrice = tariffId == lesson.tariffId && rate == lesson.rateAmount && type == lesson.rateType
        // An unchanged price keeps the stored amount (a package share may differ from the tariff's formula).
        val amountDue = when {
            status == LessonStatus.SKIPPED -> 0.0
            samePrice && lesson.status != LessonStatus.SKIPPED -> lesson.amountDue
            else -> computeAmount(rate, type, lesson.durationMinutes, tariff?.packageLessons ?: 4)
        }

        // Already covered by a package and nothing about it changes: only the package itself may get paid.
        if (held && lesson.status == LessonStatus.DONE && lesson.packageId != null && samePrice) {
            if (paid && payEntirePackage) markPackagePaidInternal(lesson.packageId)
            reconcilePackages()
            return
        }

        val updated = if (!held) {
            val locked = when {
                status != LessonStatus.SCHEDULED -> lesson.priceLocked
                samePrice -> lesson.priceLocked
                else -> !isDefaultPrice(lesson, tariffId, rate, type)
            }
            lesson.copy(
                status = status,
                tariffId = if (status == LessonStatus.SKIPPED) lesson.tariffId else tariffId,
                rateAmount = if (status == LessonStatus.SKIPPED) lesson.rateAmount else rate,
                rateType = if (status == LessonStatus.SKIPPED) lesson.rateType else type,
                amountDue = amountDue,
                paid = false,
                packageId = null,
                amountPaid = 0.0,
                creditApplied = 0.0,
                creditPaid = false,
                priceLocked = locked
            )
        } else {
            settleHeldLesson(lesson, rate, type, tariffId, tariff, amountDue, samePrice, paid, payEntirePackage, receivedAmount)
        }
        dao.updateLesson(updated)

        NotificationHelper.cancel(context, lessonId)
        if (status == LessonStatus.SCHEDULED) NotificationHelper.schedule(context, updated)

        reconcilePackages()

        // Only touch the income log when the money changed, so a payment removed from the history stays removed.
        val saved = dao.lesson(lessonId) ?: return
        if (cashOf(saved) != cashOf(lesson)) {
            syncLessonPayment(
                lessonId,
                description
                    ?: if (saved.rateType == RateType.PACKAGE) context.getString(R.string.pay_package_paid, tariff?.name ?: "")
                    else context.getString(R.string.pay_lesson)
            )
        }
    }

    /** Works out who pays a held lesson: a package, the money just received, and/or money already there. */
    private suspend fun settleHeldLesson(
        lesson: Lesson,
        rate: Double,
        type: RateType,
        tariffId: Long?,
        tariff: Tariff?,
        amountDue: Double,
        samePrice: Boolean,
        paid: Boolean,
        payEntirePackage: Boolean,
        receivedAmount: Double?
    ): Lesson {
        val base = lesson.copy(
            status = LessonStatus.DONE, tariffId = tariffId, rateAmount = rate, rateType = type,
            amountDue = amountDue, packageId = null, paid = false, amountPaid = 0.0, creditApplied = 0.0, creditPaid = false
        )
        // Money already recorded on this lesson.
        val settledBefore = lesson.status == LessonStatus.DONE && lesson.packageId == null
        val oldCredit = if (settledBefore) lesson.creditApplied else 0.0
        val oldCash = if (settledBefore) (lesson.amountPaid - lesson.creditApplied).coerceAtLeast(0.0) else 0.0
        val wasPaid = settledBefore && lesson.paid

        val isPackage = type == RateType.PACKAGE || tariff?.type == RateType.PACKAGE
        if (paid && isPackage && oldCash <= 0.0 && oldCredit <= 0.0) {
            var pkg = availablePackage(lesson.studentId, lesson.epochDay, lesson.id, lesson.credits)
            if (pkg != null && payEntirePackage) markPackagePaidInternal(pkg.id)
            if (pkg == null && payEntirePackage && tariff != null) {
                val newId = insertPackage(
                    StudentPackage(
                        studentId = lesson.studentId,
                        familyId = dao.student(lesson.studentId)?.familyId,
                        tariffId = tariff.id,
                        totalLessons = tariff.packageLessons,
                        totalPaid = tariff.amount,
                        epochDay = lesson.epochDay,
                        paid = true
                    ),
                    paidOn = today()
                )
                pkg = dao.packagesNow().firstOrNull { it.id == newId }
            }
            // Covered: reconcilePackages() fills in the package price.
            if (pkg != null) return base.copy(packageId = pkg.id, paid = true)
            // No package and not buying one: the money is for this single lesson.
        }

        // Re-saving a paid lesson without changing anything must not move money around.
        if (paid && wasPaid && samePrice && receivedAmount == null) {
            return base.copy(
                paid = true, amountPaid = lesson.amountPaid,
                creditApplied = lesson.creditApplied, creditPaid = lesson.creditPaid
            )
        }

        var credit = minOf(oldCredit, amountDue)
        var cash = when {
            paid -> {
                val before = if (wasPaid) 0.0 else oldCash
                before + (receivedAmount ?: (amountDue - credit - before)).coerceAtLeast(0.0)
            }
            // "Paid" taken off a paid lesson: undo it. An instalment on an open lesson stays.
            wasPaid -> { credit = 0.0; 0.0 }
            else -> oldCash
        }
        cash = round2(cash)

        val surplus = round2(cash + credit - amountDue)
        if (surplus > 0.0) {
            cash = round2(cash - surplus)
            recordAdvance(
                AdvancePayment(
                    studentId = lesson.studentId, amount = surplus, epochDay = today(),
                    note = context.getString(R.string.pay_overpayment)
                )
            )
        }
        val settled = round2(cash + credit)
        val fullyPaid = settled >= amountDue - 0.005 && (paid || settled > 0.0)
        return base.copy(paid = fullyPaid, amountPaid = settled, creditApplied = credit, creditPaid = fullyPaid && credit > 0.0)
    }

    private suspend fun isDefaultPrice(lesson: Lesson, tariffId: Long?, rate: Double, type: RateType): Boolean {
        val student = dao.student(lesson.studentId) ?: return false
        val default = defaultTariffFor(
            student, lesson.epochDay, dao.tariffsNow(), dao.familiesNow().associateBy { it.id }
        ) ?: return false
        return default.id == tariffId && default.amount == rate && default.type == type
    }

    /** Used by the notification buttons: keeps the default tariff. Only acts on lessons still waiting for confirmation. */
    suspend fun quickClose(lessonId: Long, action: String?) {
        exclusive {
            val lesson = dao.lesson(lessonId) ?: return@exclusive
            if (lesson.status != LessonStatus.SCHEDULED) return@exclusive
            val (status, paid) = when (action) {
                NotificationHelper.ACTION_PAID -> LessonStatus.DONE to true
                NotificationHelper.ACTION_UNPAID -> LessonStatus.DONE to false
                NotificationHelper.ACTION_SKIPPED -> LessonStatus.SKIPPED to false
                else -> return@exclusive
            }
            closeLessonInternal(
                lessonId, status, lesson.rateAmount, lesson.rateType, lesson.tariffId, paid,
                payEntirePackage = false, receivedAmount = null, description = null
            )
        }
    }

    suspend fun markAllPaid(studentId: Long) {
        exclusive {
            val unpaidList = dao.unpaidNow().filter { it.studentId == studentId }
            dao.markAllPaid(studentId) // paid = 1, amountPaid = amountDue
            unpaidList.forEach { syncLessonPayment(it.id, context.getString(R.string.pay_lesson)) }
        }
    }

    suspend fun markAllFamilyPaid(familyId: Long) {
        exclusive {
            val studentIds = dao.studentsNow().filter { it.familyId == familyId }.map { it.id }
            val unpaidList = dao.unpaidNow().filter { it.studentId in studentIds }
            dao.markAllFamilyPaid(familyId)
            unpaidList.forEach { syncLessonPayment(it.id, context.getString(R.string.pay_family_lesson)) }
        }
    }

    /**
     * "Deduct from this package" (packageId) or "Remove from package" (null). Only a lesson that took place
     * can be deducted, from a package of the payer that still has credit and was valid on that day. A removed
     * lesson becomes a normal charge with a custom price, otherwise the package would take it straight back.
     */
    suspend fun assignLessonToPackage(lessonId: Long, packageId: Long?, credits: Double? = null) {
        exclusive {
            val stored = dao.lesson(lessonId) ?: return@exclusive
            val lesson = stored.copy(credits = credits ?: stored.credits)
            val familiesMap = dao.familiesNow().associateBy { it.id }
            val student = dao.student(lesson.studentId) ?: return@exclusive

            val updated = if (packageId != null) {
                val pkg = dao.packagesNow().firstOrNull { it.id == packageId } ?: return@exclusive
                val tookPlace = lesson.status == LessonStatus.DONE ||
                    (lesson.status == LessonStatus.SCHEDULED && lesson.endDateTime().isBefore(LocalDateTime.now()))
                val used = creditsTaken(dao.allLessonsNow(), pkg.id, lesson.id)
                val validThatDay = pkg.invalidFromEpochDay == null || lesson.epochDay < pkg.invalidFromEpochDay
                if (!tookPlace || !pkg.belongsTo(student.id, student.familyId) || used + lesson.credits > pkg.totalLessons || !validThatDay) {
                    return@exclusive
                }
                NotificationHelper.cancel(context, lesson.id)
                lesson.copy(
                    status = LessonStatus.DONE,
                    packageId = pkg.id,
                    tariffId = pkg.tariffId,
                    rateAmount = pkg.totalPaid,
                    rateType = RateType.PACKAGE,
                    amountDue = packageShare(pkg, lesson.credits),
                    paid = true,
                    amountPaid = 0.0,
                    creditApplied = 0.0,
                    creditPaid = false
                )
            } else {
                if (lesson.packageId == null) return@exclusive
                val tariff = defaultTariffFor(student, lesson.epochDay, dao.tariffsNow(), familiesMap)
                val amount = when {
                    lesson.status == LessonStatus.SKIPPED -> 0.0
                    tariff == null -> lesson.amountDue
                    else -> computeAmount(tariff.amount, tariff.type, lesson.durationMinutes, tariff.packageLessons)
                }
                lesson.copy(
                    packageId = null,
                    tariffId = null,
                    rateAmount = amount,
                    rateType = RateType.PER_LESSON,
                    amountDue = amount,
                    paid = false,
                    amountPaid = 0.0,
                    creditApplied = 0.0,
                    creditPaid = false
                )
            }
            dao.updateLesson(updated)
            reconcilePackages()
        }
    }

    /**
     * Moves a lesson that has not been held to another time. A weekly lesson becomes a one-off booking
     * that keeps its price, and its old time stays free. False if that time is already taken.
     */
    suspend fun rescheduleLesson(lessonId: Long, epochDay: Long, startMinutes: Int): Boolean = exclusive {
        val lesson = dao.lesson(lessonId) ?: return@exclusive false
        if (lesson.status == LessonStatus.DONE) return@exclusive false
        if (lesson.epochDay == epochDay && lesson.startMinutes == startMinutes) return@exclusive false
        if (dao.countAt(lesson.studentId, epochDay, startMinutes) > 0) return@exclusive false
        if (lesson.slotId != null) {
            dao.insertDeletedSlot(DeletedSlotLesson(lesson.studentId, lesson.epochDay, lesson.startMinutes))
        }
        val packageLessons = dao.tariffsNow().firstOrNull { it.id == lesson.tariffId }?.packageLessons ?: 4
        val moved = lesson.copy(
            slotId = null, epochDay = epochDay, startMinutes = startMinutes, status = LessonStatus.SCHEDULED,
            priceLocked = true, packageId = null, paid = false,
            amountDue = if (lesson.status == LessonStatus.SKIPPED)
                computeAmount(lesson.rateAmount, lesson.rateType, lesson.durationMinutes, packageLessons) else lesson.amountDue
        )
        dao.updateLesson(moved)
        NotificationHelper.cancel(context, lessonId)
        NotificationHelper.schedule(context, moved)
        reconcilePackages()
        true
    }

    /** Books a new lesson to replace a skipped one, at the same price. False if that time is taken. */
    suspend fun bookMakeup(lessonId: Long, epochDay: Long, startMinutes: Int): Boolean = exclusive {
        val lesson = dao.lesson(lessonId) ?: return@exclusive false
        if (dao.countAt(lesson.studentId, epochDay, startMinutes) > 0) return@exclusive false
        val tariff = lesson.tariffId?.let { id -> dao.tariffsNow().firstOrNull { it.id == id } }
        val rate = tariff?.amount ?: lesson.rateAmount
        val type = tariff?.type ?: lesson.rateType
        val makeup = Lesson(
            studentId = lesson.studentId, epochDay = epochDay, startMinutes = startMinutes,
            durationMinutes = lesson.durationMinutes, tariffId = lesson.tariffId, rateAmount = rate, rateType = type,
            amountDue = computeAmount(rate, type, lesson.durationMinutes, tariff?.packageLessons ?: 4),
            credits = lesson.credits,
            notes = context.getString(R.string.makeup_for, formatDateLabel(lesson.epochDay))
        )
        val newId = dao.insertLesson(makeup)
        if (newId <= 0L) return@exclusive false
        NotificationHelper.schedule(context, makeup.copy(id = newId))
        reconcilePackages()
        true
    }

    /** Removes the lesson and the income recorded for it. A weekly lesson is remembered, so it stays deleted. */
    suspend fun deleteLesson(lessonId: Long) {
        exclusive {
            val lesson = dao.lesson(lessonId) ?: return@exclusive
            if (lesson.slotId != null) {
                dao.insertDeletedSlot(DeletedSlotLesson(lesson.studentId, lesson.epochDay, lesson.startMinutes))
            }
            dao.paymentsOfLesson(lessonId).forEach { dao.deletePayment(it) }
            dao.deleteLesson(lessonId)
            NotificationHelper.cancel(context, lessonId)
            reconcilePackages() // frees the package / advance credit for the next lesson
        }
    }

    suspend fun deletePayment(payment: PaymentLog) {
        exclusive {
            dao.deletePayment(payment)
            // Deleting an advance's income entry deletes the advance too, otherwise its credit would live on.
            if (payment.lessonId == null) {
                dao.advancePaymentsOf(payment.studentId).firstOrNull { isIncomeOf(payment, it) }
                    ?.let { dao.deleteAdvancePayment(it) }
            }
            reconcilePackages()
        }
    }

    /** The day's lessons that are going to happen, earliest first, with the student's name. */
    suspend fun lessonsOfDay(day: Long): List<Pair<Lesson, String>> {
        val students = dao.studentsNow().associateBy { it.id }
        return dao.allLessonsNow()
            .filter { it.epochDay == day && it.status != LessonStatus.SKIPPED }
            .sortedBy { it.startMinutes }
            .map { it to (students[it.studentId]?.name ?: "") }
    }

    suspend fun widgetLessons(): List<Pair<Lesson, String>> {
        val today = today()
        val lessons = dao.allLessonsNow().filter { it.epochDay in today..(today + 1) && it.status != LessonStatus.SKIPPED }
        val students = dao.studentsNow().associateBy { it.id }
        return lessons.map { lesson ->
            val studentName = students[lesson.studentId]?.name ?: ""
            lesson to studentName
        }
    }

    suspend fun clearAllData() {
        exclusive {
            dao.allScheduled().forEach { NotificationHelper.cancel(context, it.id) }
            dao.deleteAllLessons()
            dao.deleteAllSlots()
            dao.deleteAllStudents()
            dao.deleteAllFamilies()
            dao.deleteAllTariffs()
            dao.deleteAllAdvancePayments()
            dao.deleteAllHolidays()
            dao.deleteAllDebits()
            dao.deleteAllPayments()
            dao.deleteAllPackages()
            dao.deleteAllDeletedSlots()
            dao.deleteAllTeacherHolidays()
            dao.deleteAllSettings()
            DefaultTariffs.build(context).forEach { dao.upsertTariff(it) }
        }
    }
}
