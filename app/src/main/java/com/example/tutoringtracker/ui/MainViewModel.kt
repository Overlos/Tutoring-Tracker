package com.example.tutoringtracker.ui

import android.app.Application
import android.net.Uri
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.AutoBackup
import com.example.tutoringtracker.data.buildIcs
import com.example.tutoringtracker.data.buildIncomeCsv
import com.example.tutoringtracker.data.TeacherHoliday
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tutoringtracker.data.AdvancePayment
import com.example.tutoringtracker.data.Family
import com.example.tutoringtracker.data.Holiday
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.PaymentLog
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.Repository
import com.example.tutoringtracker.data.SlotDraft
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.StudentDebit
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.endDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _repositoryFlow = MutableStateFlow(Repository(application))
    private val repository get() = _repositoryFlow.value

    private fun <T> Flow<T>.asState(initialValue: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue)

    @OptIn(ExperimentalCoroutinesApi::class)
    val tariffs = _repositoryFlow.flatMapLatest { it.tariffs }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val students = _repositoryFlow.flatMapLatest { it.students }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val families = _repositoryFlow.flatMapLatest { it.families }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val slots = _repositoryFlow.flatMapLatest { it.slots }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val unpaid = _repositoryFlow.flatMapLatest { it.unpaid }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val advancePayments = _repositoryFlow.flatMapLatest { it.advancePayments }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val holidays = _repositoryFlow.flatMapLatest { it.holidays }.asState(emptyList())

    val teacherHolidays = _repositoryFlow.flatMapLatest { it.teacherHolidays }.asState(emptyList())

    val skipPublicHolidays = _repositoryFlow.flatMapLatest { it.skipPublicHolidays }.asState(false)
    @OptIn(ExperimentalCoroutinesApi::class)
    val studentDebits = _repositoryFlow.flatMapLatest { it.studentDebits }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val payments = _repositoryFlow.flatMapLatest { it.payments }.asState(emptyList())
    @OptIn(ExperimentalCoroutinesApi::class)
    val studentPackages = _repositoryFlow.flatMapLatest { it.studentPackages }.asState(emptyList())

    /** Every lesson, live: the student detail screen is built from this, so it is always up to date. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val allLessons = _repositoryFlow.flatMapLatest { it.allLessons }.asState(emptyList())

    // Calendar state
    val month = MutableStateFlow(YearMonth.now())
    val selectedDay = MutableStateFlow(LocalDate.now())

    /** Exactly the lessons of [month]: used by the reports. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val monthLessons = combine(_repositoryFlow, month) { repo, yearMonth ->
        repo to yearMonth
    }.flatMapLatest { (repo, yearMonth) ->
        repo.lessonsBetween(yearMonth.atDay(1).toEpochDay(), yearMonth.atEndOfMonth().toEpochDay())
    }.asState(emptyList())

    /**
     * The lessons of [month] plus a week on each side, so the week view never shows an empty
     * week when it crosses the end (or the start) of a month.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val calendarLessons = combine(_repositoryFlow, month) { repo, yearMonth ->
        repo to yearMonth
    }.flatMapLatest { (repo, yearMonth) ->
        repo.lessonsBetween(
            yearMonth.atDay(1).minusDays(7).toEpochDay(),
            yearMonth.atEndOfMonth().plusDays(7).toEpochDay()
        )
    }.map { lessons ->
        val today = LocalDate.now().toEpochDay()
        val currentYearMonth = YearMonth.now()
        val nextYearMonth = currentYearMonth.plusMonths(1)
        lessons.filter { lesson ->
            // A lesson booked by hand is always shown; the month limit applies to generated weekly lessons.
            if (lesson.status != LessonStatus.SCHEDULED || lesson.epochDay <= today || lesson.slotId == null) {
                true
            } else {
                val lessonYM = YearMonth.from(LocalDate.ofEpochDay(lesson.epochDay))
                val isPackageLesson = lesson.rateType == RateType.PACKAGE || lesson.packageId != null
                if (isPackageLesson) {
                    lessonYM == currentYearMonth || lessonYM == nextYearMonth
                } else {
                    lessonYM == currentYearMonth
                }
            }
        }
    }.asState(emptyList())

    private val tick = flow { while (true) { emit(Unit); delay(60_000) } }
    val monthlyIncome = combine(payments, tick) { list, _ ->
        val ym = YearMonth.now()
        list.filter { YearMonth.from(LocalDate.ofEpochDay(it.epochDay)) == ym }.sumOf { it.amount }
    }.asState(0.0)

    val yearlyIncome = combine(payments, tick) { list, _ ->
        val year = LocalDate.now().year
        list.filter { LocalDate.ofEpochDay(it.epochDay).year == year }.sumOf { it.amount }
    }.asState(0.0)

    // Lessons whose end time has passed but that were never marked held/skipped.
    @OptIn(ExperimentalCoroutinesApi::class)
    val pending = combine(
        _repositoryFlow.flatMapLatest { it.scheduledUpTo(LocalDate.now().toEpochDay() + 1) },
        tick
    ) { list, _ ->
        val now = LocalDateTime.now()
        list.filter { it.endDateTime().isBefore(now) }
    }.asState(emptyList())

    fun goToMonth(yearMonth: YearMonth) {
        month.value = yearMonth
        selectedDay.value = if (yearMonth == YearMonth.now()) LocalDate.now() else yearMonth.atDay(1)
    }

    /** Selects a day and moves the loaded month with it (used by the week view). */
    fun selectDay(date: LocalDate) {
        selectedDay.value = date
        month.value = YearMonth.from(date)
    }

    // Lesson dialog (opened from calendar, due list, or a notification tap)
    val openLessonId = MutableStateFlow<Long?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val openLesson = combine(_repositoryFlow, openLessonId) { repo, id ->
        repo to id
    }.flatMapLatest { (repo, id) ->
        if (id == null) flowOf<Lesson?>(null) else repo.lessonFlow(id)
    }.asState(null)

    // ---- Undo: offered after marking something paid or deleting it ----
    class UndoOffer(val message: Int, val point: Repository.UndoPoint)

    val undoOffer = MutableStateFlow<UndoOffer?>(null)

    private fun undoable(message: Int, action: suspend (Repository) -> Unit) = viewModelScope.launch {
        val repo = repository
        val point = repo.undoPoint()
        action(repo)
        if (repo.canUndo(point)) undoOffer.value = UndoOffer(message, point)
    }

    fun undo(offer: UndoOffer) = viewModelScope.launch { repository.undo(offer.point) }

    fun undoShown(offer: UndoOffer) {
        if (undoOffer.value === offer) undoOffer.value = null
    }

    // Actions
    fun receivePayment(studentId: Long, amount: Double, note: String) =
        undoable(R.string.undo_payment) { it.receivePayment(studentId, amount, note) }

    fun markDebitPaid(debit: StudentDebit) =
        undoable(R.string.undo_marked_paid) { it.saveDebit(debit.copy(paid = true)) }

    fun rescheduleLesson(id: Long, day: Long, start: Int, onResult: (Boolean) -> Unit) =
        viewModelScope.launch { onResult(repository.rescheduleLesson(id, day, start)) }

    fun bookMakeup(id: Long, day: Long, start: Int, onResult: (Boolean) -> Unit) =
        viewModelScope.launch { onResult(repository.bookMakeup(id, day, start)) }

    fun chooseBackupFolder(folder: Uri?, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val context = getApplication<Application>()
        AutoBackup.setFolder(context, folder)
        onResult(folder == null || AutoBackup.run(context))
    }

    fun addTeacherHoliday(start: Long, end: Long) =
        viewModelScope.launch { repository.addTeacherHoliday(TeacherHoliday(startEpochDay = start, endEpochDay = end)) }

    fun deleteTeacherHoliday(holiday: TeacherHoliday) =
        undoable(R.string.undo_deleted) { it.deleteTeacherHoliday(holiday) }

    fun setSkipPublicHolidays(skip: Boolean) = viewModelScope.launch { repository.setSkipPublicHolidays(skip) }

    fun exportIncome(uri: Uri, year: Int, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val context = getApplication<Application>()
        val repo = repository
        val ok = withContext(Dispatchers.IO) {
            try {
                val names = repo.students.first().associate { it.id to it.name }
                val headers = listOf(R.string.csv_date, R.string.csv_student, R.string.csv_description, R.string.csv_amount)
                    .map { context.getString(it) }
                val text = buildIncomeCsv(repo.payments.first(), names, year, headers, context.getString(R.string.csv_total))
                val out = context.contentResolver.openOutputStream(uri, "wt")
                out?.use { it.write(text.toByteArray()) }
                out != null
            } catch (_: Exception) {
                false
            }
        }
        onResult(ok)
    }

    fun exportCalendar(uri: Uri, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val context = getApplication<Application>()
        val repo = repository
        val ok = withContext(Dispatchers.IO) {
            try {
                val names = repo.students.first().associate { it.id to it.name }
                val text = buildIcs(repo.allLessons.first(), names) { context.getString(R.string.ics_summary, it) }
                val out = context.contentResolver.openOutputStream(uri, "wt")
                out?.use { it.write(text.toByteArray()) }
                out != null
            } catch (_: Exception) {
                false
            }
        }
        onResult(ok)
    }
    fun refresh() = viewModelScope.launch {
        repository.generateLessons()
        // Some phones delay background work, so opening the app also makes today's copy if it is missing.
        val context = getApplication<Application>()
        if (AutoBackup.isDue(context)) AutoBackup.run(context)
    }

    suspend fun getStudent(id: Long) = repository.student(id)
    suspend fun getFamily(id: Long) = repository.family(id)
    suspend fun getSlotsOf(studentId: Long) = repository.slotsOf(studentId)
    suspend fun getHolidaysOf(studentId: Long) = repository.holidaysOf(studentId)
    suspend fun getDebitsOf(studentId: Long) = repository.debitsOf(studentId)
    suspend fun getPaymentsOf(studentId: Long) = repository.paymentsOf(studentId)
    suspend fun getLessonsOfStudent(studentId: Long) = repository.lessonsOfStudent(studentId)
    suspend fun getPackagesForStudent(studentId: Long) = repository.packagesForStudent(studentId)

    fun saveStudent(student: Student, slots: List<SlotDraft>, restartCycle: Boolean, generatePastLessons: Boolean = false) =
        viewModelScope.launch { repository.saveStudent(student, slots, restartCycle, generatePastLessons) }

    /**
     * [holidays] = null leaves the stored holidays untouched (existing students save their holidays
     * immediately); a list replaces them (new students: the holidays picked before the first save).
     */
    fun saveStudentWithPackages(
        student: Student,
        slots: List<SlotDraft>,
        restartCycle: Boolean,
        generatePastLessons: Boolean,
        packagePaidMap: Map<Long, Boolean>,
        holidays: List<Holiday>? = null
    ) = viewModelScope.launch {
        repository.saveStudentWithPackages(student, slots, restartCycle, generatePastLessons, packagePaidMap, holidays)
    }

    fun deleteStudent(id: Long) = undoable(R.string.undo_deleted) { it.deleteStudent(id) }

    fun saveFamily(family: Family, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.saveFamily(family)
            onCreated(id)
        }
    }
    fun deleteFamily(familyId: Long) = undoable(R.string.undo_deleted) { it.deleteFamily(familyId) }

    fun saveAdvancePayment(payment: AdvancePayment) = viewModelScope.launch { repository.saveAdvancePayment(payment) }
    fun deleteAdvancePayment(payment: AdvancePayment) = viewModelScope.launch { repository.deleteAdvancePayment(payment) }

    fun saveDebit(debit: StudentDebit) = viewModelScope.launch { repository.saveDebit(debit) }
    fun deleteDebit(debit: StudentDebit) = undoable(R.string.undo_deleted) { it.deleteDebit(debit) }
    fun markAllDebitsPaid(studentId: Long) = undoable(R.string.undo_marked_paid) { it.markAllDebitsPaid(studentId) }

    fun savePackage(pkg: StudentPackage) = viewModelScope.launch { repository.savePackage(pkg) }
    fun sellPackage(pkg: StudentPackage) = undoable(R.string.pk_sold) { it.sellPackage(pkg) }
    fun markPackagePaid(pkg: StudentPackage) = undoable(R.string.undo_marked_paid) { it.markPackagePaid(pkg) }
    fun deletePackage(pkg: StudentPackage) = undoable(R.string.undo_deleted) { it.deletePackage(pkg) }
    fun setPackageInvalid(pkg: StudentPackage, invalid: Boolean) =
        viewModelScope.launch { repository.setPackageInvalid(pkg, invalid) }

    fun saveHoliday(holiday: Holiday) = viewModelScope.launch { repository.saveHoliday(holiday) }
    fun deleteHoliday(holiday: Holiday) = viewModelScope.launch { repository.deleteHoliday(holiday) }

    fun createAdHocLesson(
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
    ) = viewModelScope.launch {
        repository.createAdHocLesson(
            studentId, epochDay, startMinutes, durationMinutes, rateAmount, rateType, tariffId, status, paid,
            payEntirePackage, receivedAmount, credits, notes
        )
    }

    fun closeLesson(
        id: Long,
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
        val save: suspend (Repository) -> Unit = {
            it.closeLesson(id, status, rate, type, tariffId, paid, payEntirePackage, receivedAmount, credits, notes)
        }
        // Undo is offered when this save is what marks the lesson as paid, not when it only edits a paid one.
        val newlyPaid = paid && openLesson.value?.takeIf { it.id == id }?.paid != true
        if (newlyPaid) undoable(R.string.undo_marked_paid, save) else viewModelScope.launch { save(repository) }
    }

    /** Closes a held lesson and takes it off the chosen package. */
    fun closeLessonFromPackage(
        id: Long,
        rate: Double,
        type: RateType,
        tariffId: Long?,
        credits: Double,
        notes: String,
        packageId: Long
    ) = viewModelScope.launch {
        val repo = repository
        repo.closeLesson(id, LessonStatus.DONE, rate, type, tariffId, false, false, null, credits, notes)
        repo.assignLessonToPackage(id, packageId, credits)
    }

    fun assignLessonToPackage(lessonId: Long, packageId: Long?, credits: Double? = null) =
        viewModelScope.launch { repository.assignLessonToPackage(lessonId, packageId, credits) }

    fun deleteLesson(id: Long) = undoable(R.string.undo_lesson_deleted) { it.deleteLesson(id) }
    fun deletePayment(payment: PaymentLog) = undoable(R.string.undo_deleted) { it.deletePayment(payment) }
    fun clearAllData() = viewModelScope.launch { repository.clearAllData() }

    fun markAllPaid(studentId: Long) = undoable(R.string.undo_marked_paid) { it.markAllPaid(studentId) }
    fun markAllFamilyPaid(familyId: Long) = undoable(R.string.undo_marked_paid) { it.markAllFamilyPaid(familyId) }

    /** [onSaved] receives the id of the saved tariff (so a tariff created in the student editor can be added to the cycle). */
    fun saveTariff(tariff: Tariff, onSaved: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.saveTariff(tariff)
            onSaved(id)
        }
    }
    fun deleteTariff(tariff: Tariff) = undoable(R.string.undo_deleted) { it.deleteTariff(tariff) }

    fun exportBackup(uri: android.net.Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(com.example.tutoringtracker.data.BackupManager.export(getApplication<Application>(), uri))
        }
    }

    fun importBackup(uri: android.net.Uri, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.tutoringtracker.data.BackupManager.import(getApplication<Application>(), uri)
            // Always a fresh Repository: the old one points at a database that was closed.
            _repositoryFlow.value = Repository(getApplication<Application>())
            if (result.isSuccess) repository.generateLessons()
            onResult(result.isSuccess, result.exceptionOrNull()?.localizedMessage)
        }
    }
}
