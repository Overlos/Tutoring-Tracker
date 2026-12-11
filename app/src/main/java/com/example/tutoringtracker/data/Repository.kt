package com.example.tutoringtracker.data

import android.content.Context
import androidx.room.withTransaction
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
    val studentDebits = dao.allDebits()
    val payments = dao.allPayments()
    val studentPackages: Flow<List<StudentPackage>> = dao.allPackages().map { limitFuturePackages(it) }
    val allLessons = dao.allLessons()

    companion object {
        /**
         * One writer at a time, shared by every Repository instance (UI, alarms, boot receiver, backup import).
         * The mutex is NOT reentrant: only public functions take it, private *Internal helpers never do.
         */
        private val writeLock = Mutex()

        suspend fun <T> withWriteLock(block: suspend () -> T): T = writeLock.withLock { block() }

        /** Never generate history further back than this (protects against a cycle start of 1970). */
        private const val MAX_PAST_DAYS = 730L

        private const val ADVANCE_DESC = "Advance Payment / Credit"
    }

    /** Mutex + ONE database transaction: a crash in the middle can no longer leave a half-saved state. */
    private suspend fun <T> exclusive(block: suspend () -> T): T {
        val result = writeLock.withLock { db.withTransaction { block() } }
        LessonWidgetProvider.requestUpdate(context)
        return result
    }

    private fun today(): Long = LocalDate.now().toEpochDay()

    /** Every income entry goes through here so the student's name is snapshotted (history survives deletion). */
    private suspend fun logPayment(p: PaymentLog) {
        dao.insertPayment(if (p.studentName.isBlank()) p.copy(studentName = dao.student(p.studentId)?.name ?: "") else p)
    }

    /**
     * Makes the income log match the lesson: exactly one entry (its cash share) while the lesson is held, paid in
     * cash and not covered by a package; none otherwise. Paid -> unpaid -> paid therefore never logs twice, and
     * reverting a lesson to scheduled / skipped takes its income back out. An unchanged entry keeps its date.
     */
    private suspend fun syncLessonPayment(lessonId: Long, description: String) {
        val lesson = dao.lesson(lessonId) ?: return
        val existing = dao.paymentsOfLesson(lessonId)
        val cash = if (lesson.status == LessonStatus.DONE && lesson.paid && lesson.packageId == null)
            round2(lesson.amountDue - lesson.creditApplied) else 0.0
        if (round2(existing.sumOf { it.amount }) == cash) return
        existing.forEach { dao.deletePayment(it) }
        if (cash > 0.0) {
            val student = dao.student(lesson.studentId)
            logPayment(
                PaymentLog(
                    studentId = lesson.studentId, familyId = student?.familyId, amount = cash,
                    epochDay = today(), description = description, lessonId = lessonId
                )
            )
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
            val rowId = dao.upsertTariff(tariff)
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
            // A shared package must not be orphaned: it becomes an individual package of whoever bought it.
            dao.packagesNow().filter { it.familyId == familyId }
                .forEach { dao.updatePackage(it.copy(familyId = null)) }
            dao.deleteFamily(familyId)
            reconcilePackages()
        }
    }

    // ---------------- Advance Payments (Credit Balance) ----------------

    suspend fun saveAdvancePayment(payment: AdvancePayment) {
        exclusive {
            dao.upsertAdvancePayment(payment)
            val student = dao.student(payment.studentId)
            logPayment(
                PaymentLog(
                    studentId = payment.studentId,
                    familyId = student?.familyId,
                    amount = payment.amount,
                    epochDay = payment.epochDay,
                    description = payment.note.ifBlank { ADVANCE_DESC }
                )
            )
            reconcilePackages() // also puts the new credit to work on unpaid lessons
        }
    }

    suspend fun deleteAdvancePayment(payment: AdvancePayment) {
        exclusive {
            dao.deleteAdvancePayment(payment)
            // The matching income entry goes away with it.
            dao.paymentsOf(payment.studentId).firstOrNull {
                it.amount == payment.amount && it.epochDay == payment.epochDay &&
                    it.description == payment.note.ifBlank { ADVANCE_DESC }
            }?.let { dao.deletePayment(it) }
            reconcilePackages()
        }
    }

    // ---------------- Student Debits ----------------

    suspend fun saveDebit(debit: StudentDebit) {
        exclusive {
            val before = if (debit.id != 0L) dao.debitsOf(debit.studentId).firstOrNull { it.id == debit.id } else null
            dao.upsertDebit(debit)
            // Log only the moment it becomes paid (saving an already-paid debit again must not log twice).
            if (debit.paid && before?.paid != true) {
                val student = dao.student(debit.studentId)
                logPayment(
                    PaymentLog(
                        studentId = debit.studentId,
                        familyId = student?.familyId,
                        amount = debit.amount,
                        epochDay = today(),
                        description = debit.note.ifBlank { "Debit Settlement" }
                    )
                )
            }
        }
    }

    suspend fun deleteDebit(debit: StudentDebit) {
        exclusive { dao.deleteDebit(debit) }
    }

    suspend fun markAllDebitsPaid(studentId: Long) {
        exclusive {
            val debits = dao.debitsOf(studentId).filter { !it.paid }
            dao.markAllDebitsPaid(studentId)
            val student = dao.student(studentId)
            for (debit in debits) {
                logPayment(
                    PaymentLog(
                        studentId = studentId,
                        familyId = student?.familyId,
                        amount = debit.amount,
                        epochDay = today(),
                        description = debit.note.ifBlank { "Debit Settlement" }
                    )
                )
            }
        }
    }

    // ---------------- Student Packages ----------------

    private suspend fun insertPackage(pkg: StudentPackage) {
        dao.upsertPackage(pkg.copy(usedLessons = 0, active = true))
        if (pkg.paid && pkg.totalPaid > 0.0) {
            val student = dao.student(pkg.studentId)
            logPayment(
                PaymentLog(
                    studentId = pkg.studentId,
                    familyId = pkg.familyId ?: student?.familyId,
                    amount = pkg.totalPaid,
                    epochDay = pkg.epochDay,
                    description = "Package Purchase (${pkg.totalLessons} lessons)"
                )
            )
        }
    }

    suspend fun savePackage(pkg: StudentPackage) {
        exclusive {
            if (dao.student(pkg.studentId) == null) return@exclusive
            insertPackage(pkg)
            reconcilePackages()
        }
    }

    suspend fun markPackagePaid(pkg: StudentPackage) {
        exclusive {
            val current = dao.packagesNow().firstOrNull { it.id == pkg.id } ?: return@exclusive
            if (current.paid) return@exclusive
            dao.updatePackage(current.copy(paid = true))
            val student = dao.student(current.studentId)
            logPayment(
                PaymentLog(
                    studentId = current.studentId,
                    familyId = current.familyId ?: student?.familyId,
                    amount = current.totalPaid,
                    epochDay = today(),
                    description = "Package Settlement (${current.totalLessons} lessons)"
                )
            )
            reconcilePackages()
        }
    }

    suspend fun deletePackage(pkg: StudentPackage) {
        exclusive {
            // Unpaid: the lessons it covered go back to normal billing (they are owed again).
            // Paid: the lessons stay paid and keep a dangling packageId, so they are never covered twice.
            if (!pkg.paid) dao.detachLessons(pkg.id)
            dao.deletePackage(pkg)
            reconcilePackages()
        }
    }

    /** Declares a package not valid anymore from [fromEpochDay] on (null makes it valid again). */
    suspend fun setPackageInvalidFrom(pkg: StudentPackage, fromEpochDay: Long?) {
        exclusive {
            val current = dao.packagesNow().firstOrNull { it.id == pkg.id } ?: return@exclusive
            dao.updatePackage(current.copy(invalidFromEpochDay = fromEpochDay))
            reconcilePackages()
        }
    }

    /**
     * Creates the packages implied by the student's (or family's) tariff cycle - but only the ones
     * that do not exist yet. Created in cycle order, so "Pack A" gets a lower id than "Pack B".
     */
    private suspend fun ensureCyclePackages(student: Student, paidMap: Map<Long, Boolean>) {
        ensureAllCyclePackages(paidMap)
    }

    private suspend fun ensurePackageForLesson(
        studentId: Long,
        tariffId: Long?,
        epochDay: Long,
        isDoneAndPaid: Boolean,
        isPackageRate: Boolean,
        payEntirePackage: Boolean
    ) {
        if (!isDoneAndPaid || !isPackageRate || tariffId == null) return
        val tariff = dao.tariffsNow().firstOrNull { it.id == tariffId && it.type == RateType.PACKAGE } ?: return
        val student = dao.student(studentId) ?: return
        val familyId = student.familyId
        val existingPkgs = dao.packagesForStudentOrFamily(studentId, familyId)
        val hasPkg = existingPkgs.any { it.tariffId == tariff.id && it.usedLessons < it.totalLessons }
        if (!hasPkg) {
            insertPackage(
                StudentPackage(
                    studentId = studentId,
                    familyId = familyId,
                    tariffId = tariff.id,
                    totalLessons = tariff.packageLessons,
                    usedLessons = 0,
                    totalPaid = tariff.amount,
                    epochDay = epochDay,
                    active = true,
                    paid = payEntirePackage
                )
            )
        } else if (payEntirePackage) {
            existingPkgs.firstOrNull { it.tariffId == tariff.id && !it.paid }?.let { unpaidPkg ->
                dao.updatePackage(unpaidPkg.copy(paid = true))
            }
        }
    }

    private suspend fun ensureAllCyclePackages(paidMap: Map<Long, Boolean> = emptyMap()) {
        val students = dao.studentsNow()
        val families = dao.familiesNow().associateBy { it.id }
        val tariffsById = dao.tariffsNow().associateBy { it.id }
        val allLessons = dao.allLessonsNow()
        val today = today()

        for (student in students) {
            val familyId = student.familyId
            val family = if (familyId != null) families[familyId] else null
            val isActiveCycle = family?.activeCycle ?: student.activeCycle
            val cycleStr = if (familyId != null) {
                family?.tariffCycle.takeIf { !it.isNullOrBlank() } ?: student.tariffCycle
            } else {
                student.tariffCycle
            }
            val startDay = if (familyId != null) {
                family?.cycleStartEpochDay ?: student.cycleStartEpochDay
            } else {
                student.cycleStartEpochDay
            }

            val cycleIds = cycleStr.split(",").mapNotNull { it.trim().toLongOrNull() }
                .filter { tariffsById[it]?.type == RateType.PACKAGE }
            if (cycleIds.isEmpty()) continue

            val studentLessons = allLessons.filter { it.studentId == student.id || (familyId != null && students.firstOrNull { s -> s.id == it.studentId }?.familyId == familyId) }
            val maxDay = maxOf(today + 84L, studentLessons.maxOfOrNull { it.epochDay } ?: today)
            val weeks = Math.floorDiv(mondayOf(maxDay) - mondayOf(startDay), 7L).coerceAtLeast(0L)
            val cycleSize = cycleIds.size
            if (cycleSize == 0) continue
            val maxK = 0L // Only create packages for the current cycle (k = 0), avoiding future unpaid packages

            var existing = mutableListOf<StudentPackage>().apply {
                addAll(dao.packagesNow().filter {
                    if (familyId != null) it.familyId == familyId else (it.studentId == student.id && it.familyId == null)
                })
            }

            for (k in 0..maxK) {
                for (i in cycleIds.indices) {
                    val tariffId = cycleIds[i]
                    val expectedEpochDay = startDay + (i + k * cycleSize) * 7
                    val exists = existing.any { pkg ->
                        pkg.tariffId == tariffId && Math.abs(pkg.epochDay - expectedEpochDay) <= (cycleSize * 7) / 2
                    }
                    if (!exists) {
                        val tariff = tariffsById.getValue(tariffId)
                        val isPaid = if (k == 0L) (paidMap[tariffId] ?: true) else false
                        insertPackage(
                            StudentPackage(
                                studentId = student.id,
                                familyId = familyId,
                                tariffId = tariff.id,
                                totalLessons = tariff.packageLessons,
                                usedLessons = 0,
                                totalPaid = tariff.amount,
                                epochDay = expectedEpochDay,
                                active = true,
                                paid = isPaid
                            )
                        )
                        existing = mutableListOf<StudentPackage>().apply {
                            addAll(dao.packagesNow().filter {
                                if (familyId != null) it.familyId == familyId else (it.studentId == student.id && it.familyId == null)
                            })
                        }
                    }
                }
            }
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

    // ---------------- Tariff Resolution ----------------

    /** Default tariff for a lesson on [day]: walks the student's or family's tariff cycle week by week. */
    fun defaultTariffFor(
        student: Student,
        day: Long,
        tariffs: List<Tariff>,
        familiesMap: Map<Long, Family>
    ): Tariff? {
        val fallback = tariffs.minByOrNull { it.id }
        val cycleStr = if (student.familyId != null) {
            familiesMap[student.familyId]?.tariffCycle.takeIf { !it.isNullOrBlank() } ?: student.tariffCycle
        } else {
            student.tariffCycle
        }
        val startDay = if (student.familyId != null) {
            familiesMap[student.familyId]?.cycleStartEpochDay ?: student.cycleStartEpochDay
        } else {
            student.cycleStartEpochDay
        }

        val ids = cycleStr.split(",").mapNotNull { it.trim().toLongOrNull() }
        if (ids.isEmpty()) return fallback
        val weeks = Math.floorDiv(mondayOf(day) - mondayOf(startDay), 7L)
        val id = ids[Math.floorMod(weeks, ids.size.toLong()).toInt()]
        return tariffs.firstOrNull { it.id == id } ?: fallback
    }

    private fun mondayOf(epochDay: Long): Long = epochDay - Math.floorMod(epochDay + 3, 7L)

    private fun nextOccurrence(slots: List<SlotDraft>, from: Long): Long {
        if (slots.isEmpty()) return from
        val dayOfWeek = LocalDate.ofEpochDay(from).dayOfWeek.value
        return slots.minOf { from + Math.floorMod(it.day - dayOfWeek, 7) }
    }

    // ---------------- Students & Ad-hoc Lessons ----------------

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
                    dao.upsertFamily(fam.copy(tariffCycle = resolved.tariffCycle, cycleStartEpochDay = start))
                }
            }

            val now = LocalTime.now()
            // Alarms of the lessons that are about to be deleted must be cancelled too.
            dao.allScheduled().filter { it.studentId == id && it.slotId != null }
                .forEach { NotificationHelper.cancel(context, it.id) }
            dao.deleteFutureScheduled(id, today, now.hour * 60 + now.minute)
            dao.deleteSlotsOf(id)
            slots.forEach {
                dao.insertSlot(WeeklySlot(studentId = id, dayOfWeek = it.day, startMinutes = it.start, durationMinutes = it.duration))
            }

            if (holidays != null) {
                dao.deleteHolidaysOf(id)
                holidays.forEach { dao.upsertHoliday(it.copy(id = 0, studentId = id)) }
            }

            ensureCyclePackages(resolved, packagePaidMap)

            generateLessonsInternal(
                fromEpochDay = if (generatePastLessons && start < today) start else null,
                markPastDone = generatePastLessons,
                onlyStudentId = id
            )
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
        receivedAmount: Double? = null
    ) {
        exclusive {
            val student = dao.student(studentId) ?: return@exclusive
            val tariff = tariffId?.let { id -> dao.tariffsNow().firstOrNull { it.id == id } }
            val matchesTariff = tariff != null && tariff.amount == rateAmount && tariff.type == rateType
            val effectiveTariffId = if (matchesTariff) tariff?.id else null
            val pkgLessons = tariff?.packageLessons ?: 4
            val amount = computeAmount(rateAmount, rateType, durationMinutes, pkgLessons)

            val isPackage = rateType == RateType.PACKAGE || tariff?.type == RateType.PACKAGE
            ensurePackageForLesson(studentId, tariff?.id ?: tariffId, epochDay, status == LessonStatus.DONE && paid, isPackage, payEntirePackage)

            val cashSettled = paid && status == LessonStatus.DONE && !isPackage
            val finalReceived = if (cashSettled && receivedAmount != null) receivedAmount else (if (cashSettled) amount else 0.0)

            val lesson = Lesson(
                studentId = studentId,
                slotId = null,
                epochDay = epochDay,
                startMinutes = startMinutes,
                durationMinutes = durationMinutes,
                status = status,
                tariffId = effectiveTariffId,
                rateAmount = rateAmount,
                rateType = rateType,
                amountDue = if (status == LessonStatus.SKIPPED) 0.0 else amount,
                paid = paid && status != LessonStatus.SKIPPED,
                amountPaid = if (cashSettled) minOf(finalReceived, amount) else 0.0
            )
            val newId = dao.insertLesson(lesson)
            if (newId <= 0L) return@exclusive

            if (cashSettled && finalReceived > amount) {
                val surplus = round2(finalReceived - amount)
                dao.upsertAdvancePayment(
                    AdvancePayment(
                        studentId = studentId,
                        amount = surplus,
                        epochDay = epochDay,
                        note = "Lesson overpayment credit"
                    )
                )
                logPayment(
                    PaymentLog(
                        studentId = studentId,
                        familyId = student.familyId,
                        amount = surplus,
                        epochDay = epochDay,
                        description = "Advance Credit (Overpayment)",
                        lessonId = newId
                    )
                )
            }

            if (status == LessonStatus.SCHEDULED) NotificationHelper.schedule(context, lesson.copy(id = newId))

            reconcilePackages()

            syncLessonPayment(newId, tariff?.name?.let { "Package / Ad-hoc: $it" } ?: "Ad-hoc Lesson")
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
            reconcilePackages()
        }
    }

    // ---------------- Lessons ----------------

    suspend fun generateLessons(weeksAhead: Int = 12, fromEpochDay: Long? = null, markPastDone: Boolean = false) {
        exclusive {
            generateLessonsInternal(weeksAhead, fromEpochDay, markPastDone, null)
            reconcilePackages()
        }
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
        val existing = dao.allLessonsNow().mapTo(HashSet()) { Triple(it.studentId, it.epochDay, it.startMinutes) }

        data class Candidate(
            val studentId: Long, val slotId: Long, val epochDay: Long,
            val startMinutes: Int, val durationMinutes: Int, val ended: Boolean
        )
        val candidates = mutableListOf<Candidate>()

        for (slot in dao.slotsNow()) {
            if (onlyStudentId != null && slot.studentId != onlyStudentId) continue
            val student = students[slot.studentId] ?: continue
            val studentHolidays = holidaysMap[student.id].orEmpty()

            val firstDay = startDay + Math.floorMod(slot.dayOfWeek - LocalDate.ofEpochDay(startDay).dayOfWeek.value, 7)
            for (d in firstDay..endDay step 7L) {
                if (studentHolidays.any { h -> d in h.startEpochDay..h.endEpochDay }) continue

                val end = LocalDate.ofEpochDay(d).atStartOfDay()
                    .plusMinutes((slot.startMinutes + slot.durationMinutes).toLong())
                val ended = end.isBefore(now)
                if (ended && !markPastDone) continue
                if (Triple(student.id, d, slot.startMinutes) in existing) continue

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

    private fun packageShare(pkg: StudentPackage, durationMinutes: Int): Double =
        if (pkg.totalLessons > 0) round2(pkg.totalPaid / pkg.totalLessons * durationMinutes / 60.0) else 0.0

    /**
     * Single source of truth for package usage AND for the price of generated lessons. Idempotent.
     *  - held lessons covered by a package are flagged paid (the package carries the money);
     *  - scheduled lessons preview the tariff of the package that will cover them;
     *  - generated scheduled lessons (slotId != null) follow the current tariff cycle; ad-hoc and custom
     *    lessons are never repriced;
     *  - finally advance credit is put to work on the held, unpaid lessons.
     * It always runs (no early return), so a tariff edit reprices future lessons even without any package.
     */
    private suspend fun reconcilePackages() {
        ensureAllCyclePackages()
        val packages = dao.packagesNow()
        val lessons = dao.allLessonsNow()

        val packageIds = packages.map { it.id }.toSet()
        val studentsMap = dao.studentsNow().associateBy { it.id }
        val tariffList = dao.tariffsNow()
        val familiesMap = dao.familiesNow().associateBy { it.id }
        val packagesById = packages.associateBy { it.id }

        // Lessons whose package was deleted while paid are left alone (already settled).
        val eligible = lessons.filter { it.packageId == null || it.packageId in packageIds }
        val result = PackageAllocator.allocate(eligible, packages, studentsMap.mapValues { it.value.familyId })

        for (pkg in packages) {
            val used = result.usedPerPackage[pkg.id] ?: 0
            val active = used < pkg.totalLessons
            if (pkg.usedLessons != used || pkg.active != active) {
                dao.updatePackage(pkg.copy(usedLessons = used, active = active))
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
                    amountDue = packageShare(donePkg, lesson.durationMinutes),
                    paid = true
                )
                tariffPkg != null && lesson.status == LessonStatus.SCHEDULED -> lesson.copy(
                    packageId = null,
                    tariffId = tariffPkg.tariffId,
                    rateAmount = tariffPkg.totalPaid,
                    rateType = RateType.PACKAGE,
                    amountDue = packageShare(tariffPkg, lesson.durationMinutes),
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
                lesson.status == LessonStatus.SCHEDULED && lesson.slotId != null -> {
                    // Only lessons generated from a weekly slot follow the cycle. Ad-hoc / custom ones keep their price.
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

    /**
     * Puts each payer's advance credit to work: oldest held, unpaid lessons first (also partially).
     * No income entry is written: the money was already counted when the advance was received.
     * If advances were deleted so that more credit was spent than received, the newest credit-paid lessons are released.
     */
    private suspend fun applyCreditInternal() {
        val studentsMap = dao.studentsNow().associateBy { it.id }
        fun scopeOf(studentId: Long): String? =
            studentsMap[studentId]?.let { BalanceCalculator.scopeKey(it.familyId, it.id) }

        val advancesByScope = dao.allAdvancePayments().first().groupBy { scopeOf(it.studentId) }
        for ((scope, advances) in advancesByScope) {
            if (scope == null) continue
            val received = advances.sumOf { it.amount }
            var scopeLessons = dao.allLessonsNow().filter { scopeOf(it.studentId) == scope }
            var pool = round2(received - scopeLessons.sumOf { it.creditApplied })

            if (pool < 0.0) {
                val newestFirst = scopeLessons.filter { it.creditApplied > 0.0 }
                    .sortedWith(compareByDescending<Lesson> { it.epochDay }.thenByDescending { it.startMinutes })
                for (l in newestFirst) {
                    if (pool >= 0.0) break
                    dao.updateLesson(
                        l.copy(
                            amountPaid = (l.amountPaid - l.creditApplied).coerceAtLeast(0.0),
                            creditApplied = 0.0, creditPaid = false, paid = false
                        )
                    )
                    pool = round2(pool + l.creditApplied)
                }
                scopeLessons = dao.allLessonsNow().filter { scopeOf(it.studentId) == scope }
            }
            if (pool <= 0.0) continue

            val candidates = scopeLessons.filter {
                it.status == LessonStatus.DONE && !it.paid && it.packageId == null && it.remaining() > 0.0
            }
            val applied = CreditAllocator.allocate(pool, candidates)
            for ((lessonId, amount) in applied) {
                val l = candidates.first { it.id == lessonId }
                val newPaid = round2(l.amountPaid + amount)
                val full = newPaid >= l.amountDue - 0.005
                dao.updateLesson(
                    l.copy(
                        amountPaid = newPaid,
                        creditApplied = round2(l.creditApplied + amount),
                        creditPaid = full,
                        paid = full
                    )
                )
            }
        }
    }

    /**
     * Closes a lesson as held (with the chosen tariff and paid flag), skipped, or puts it back to scheduled.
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
        receivedAmount: Double? = null
    ) {
        exclusive {
            val lesson = dao.lesson(lessonId) ?: return@exclusive
            val tariff = tariffId?.let { id -> dao.tariffsNow().firstOrNull { it.id == id } }
            val pkgLessons = tariff?.packageLessons ?: 4

            val held = status == LessonStatus.DONE
            val isPackage = type == RateType.PACKAGE || tariff?.type == RateType.PACKAGE
            ensurePackageForLesson(lesson.studentId, tariffId, lesson.epochDay, held && paid, isPackage, payEntirePackage)

            val amountDue = if (status == LessonStatus.SKIPPED) 0.0 else computeAmount(rate, type, lesson.durationMinutes, pkgLessons)
            val cashSettled = held && paid && !isPackage
            val finalReceived = if (cashSettled && receivedAmount != null) receivedAmount else (if (cashSettled) amountDue else 0.0)

            val updated = lesson.copy(
                status = status,
                tariffId = if (status == LessonStatus.SKIPPED) lesson.tariffId else tariffId,
                rateAmount = if (status == LessonStatus.SKIPPED) lesson.rateAmount else rate,
                rateType = if (status == LessonStatus.SKIPPED) lesson.rateType else type,
                amountDue = amountDue,
                paid = held && paid,
                packageId = null,
                amountPaid = if (cashSettled) minOf(finalReceived, amountDue) else 0.0,
                creditApplied = 0.0,
                creditPaid = false
            )
            dao.updateLesson(updated)

            if (cashSettled && finalReceived > amountDue) {
                val surplus = round2(finalReceived - amountDue)
                val student = dao.student(lesson.studentId)
                dao.upsertAdvancePayment(
                    AdvancePayment(
                        studentId = lesson.studentId,
                        amount = surplus,
                        epochDay = lesson.epochDay,
                        note = "Lesson overpayment credit"
                    )
                )
                logPayment(
                    PaymentLog(
                        studentId = lesson.studentId,
                        familyId = student?.familyId,
                        amount = surplus,
                        epochDay = lesson.epochDay,
                        description = "Advance Credit (Overpayment)",
                        lessonId = lesson.id
                    )
                )
            }

            NotificationHelper.cancel(context, lessonId)
            if (status == LessonStatus.SCHEDULED) NotificationHelper.schedule(context, updated)

            reconcilePackages()

            val saved = dao.lesson(lessonId) ?: return@exclusive
            val desc = if (saved.rateType == RateType.PACKAGE) "Package Paid (${tariff?.name ?: "Standard"})" else "Lesson Payment"
            syncLessonPayment(lessonId, desc)
        }
    }

    /** Used by the notification buttons: keeps the default tariff. Only acts on lessons still waiting for confirmation. */
    suspend fun quickClose(lessonId: Long, action: String?) {
        val lesson = dao.lesson(lessonId) ?: return
        if (lesson.status != LessonStatus.SCHEDULED) return
        when (action) {
            NotificationHelper.ACTION_PAID ->
                closeLesson(lessonId, LessonStatus.DONE, lesson.rateAmount, lesson.rateType, lesson.tariffId, true)
            NotificationHelper.ACTION_UNPAID ->
                closeLesson(lessonId, LessonStatus.DONE, lesson.rateAmount, lesson.rateType, lesson.tariffId, false)
            NotificationHelper.ACTION_SKIPPED ->
                closeLesson(lessonId, LessonStatus.SKIPPED, lesson.rateAmount, lesson.rateType, lesson.tariffId, false)
        }
    }

    suspend fun markAllPaid(studentId: Long) {
        exclusive {
            val unpaidList = dao.unpaidNow().filter { it.studentId == studentId }
            dao.markAllPaid(studentId) // paid = 1, amountPaid = amountDue
            unpaidList.forEach { syncLessonPayment(it.id, "Lesson Payment") }
        }
    }

    suspend fun markAllFamilyPaid(familyId: Long) {
        exclusive {
            val studentIds = dao.studentsNow().filter { it.familyId == familyId }.map { it.id }
            val unpaidList = dao.unpaidNow().filter { it.studentId in studentIds }
            dao.markAllFamilyPaid(familyId)
            unpaidList.forEach { syncLessonPayment(it.id, "Family Lesson Payment") }
        }
    }

    suspend fun assignLessonToPackage(lessonId: Long, packageId: Long?) {
        exclusive {
            val lesson = dao.lesson(lessonId) ?: return@exclusive
            val pkg = packageId?.let { pid -> dao.packagesNow().firstOrNull { it.id == pid } }
            if (packageId != null && pkg == null) return@exclusive

            val updated = if (pkg != null) {
                lesson.copy(
                    packageId = pkg.id,
                    tariffId = pkg.tariffId,
                    rateAmount = pkg.totalPaid,
                    rateType = RateType.PACKAGE,
                    amountDue = packageShare(pkg, lesson.durationMinutes),
                    paid = true
                )
            } else {
                val tariff = dao.studentsNow().firstOrNull { it.id == lesson.studentId }
                    ?.let { defaultTariffFor(it, lesson.epochDay, dao.tariffsNow(), dao.familiesNow().associateBy { f -> f.id }) }
                val rate = tariff?.amount ?: lesson.rateAmount
                val type = tariff?.type ?: lesson.rateType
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
            dao.updateLesson(updated)
            reconcilePackages()
        }
    }

    suspend fun deleteLesson(lessonId: Long) {
        exclusive {
            dao.deleteLesson(lessonId)
            NotificationHelper.cancel(context, lessonId)
            reconcilePackages() // frees the package / advance credit for the next lesson
        }
    }

    suspend fun deletePayment(payment: PaymentLog) {
        exclusive {
            dao.deletePayment(payment)
            // Deleting an advance's income entry deletes the advance too, otherwise its credit would live on.
            dao.advancePaymentsOf(payment.studentId).firstOrNull {
                it.amount == payment.amount && it.epochDay == payment.epochDay &&
                    it.note.ifBlank { ADVANCE_DESC } == payment.description
            }?.let { dao.deleteAdvancePayment(it) }
            reconcilePackages()
        }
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
            DefaultTariffs.build(context).forEach { dao.upsertTariff(it) }
        }
    }
}

fun limitFuturePackages(packages: List<StudentPackage>, today: Long = LocalDate.now().toEpochDay()): List<StudentPackage> {
    val grouped = packages.groupBy { if (it.familyId != null) "f_${it.familyId}" else "s_${it.studentId}" }
    val result = mutableListOf<StudentPackage>()
    for ((_, group) in grouped) {
        val sorted = group.sortedWith(compareBy<StudentPackage>({ it.epochDay }, { it.id }))
        val pastOrCurrent = sorted.filter { it.epochDay <= today }
        val future = sorted.filter { it.epochDay > today }
        result.addAll(pastOrCurrent)
        if (future.isNotEmpty()) {
            result.add(future.first())
        }
    }
    return result.sortedWith(compareByDescending<StudentPackage>({ it.active }).thenByDescending { it.epochDay }.thenByDescending { it.id })
}
