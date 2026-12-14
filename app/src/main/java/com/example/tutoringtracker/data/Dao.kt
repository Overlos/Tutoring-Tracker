package com.example.tutoringtracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {

    // ----- Bulk restore (undo) -----
    @Insert
    suspend fun insertTariffs(rows: List<Tariff>)

    @Insert
    suspend fun insertFamilies(rows: List<Family>)

    @Insert
    suspend fun insertStudents(rows: List<Student>)

    @Insert
    suspend fun insertSlots(rows: List<WeeklySlot>)

    @Insert
    suspend fun insertLessons(rows: List<Lesson>)

    @Insert
    suspend fun insertPackages(rows: List<StudentPackage>)

    @Insert
    suspend fun insertAdvances(rows: List<AdvancePayment>)

    @Insert
    suspend fun insertDebits(rows: List<StudentDebit>)

    @Insert
    suspend fun insertHolidays(rows: List<Holiday>)

    @Insert
    suspend fun insertPayments(rows: List<PaymentLog>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDeletedSlots(rows: List<DeletedSlotLesson>)

    // ----- Tariffs -----
    @Query("SELECT * FROM Tariff ORDER BY name")
    fun tariffs(): Flow<List<Tariff>>

    @Query("SELECT * FROM Tariff ORDER BY id")
    suspend fun tariffsNow(): List<Tariff>

    @Upsert
    suspend fun upsertTariff(tariff: Tariff): Long

    @Delete
    suspend fun deleteTariff(tariff: Tariff)

    @Query("DELETE FROM Tariff")
    suspend fun deleteAllTariffs()

    // ----- Families -----
    @Query("SELECT * FROM Family ORDER BY name")
    fun families(): Flow<List<Family>>

    @Query("SELECT * FROM Family")
    suspend fun familiesNow(): List<Family>

    @Query("SELECT * FROM Family WHERE id = :id")
    suspend fun family(id: Long): Family?

    @Upsert
    suspend fun upsertFamily(family: Family): Long

    @Query("DELETE FROM Family WHERE id = :id")
    suspend fun deleteFamily(id: Long)

    @Query("DELETE FROM Family")
    suspend fun deleteAllFamilies()

    // ----- Students -----
    @Query("SELECT * FROM Student ORDER BY name")
    fun students(): Flow<List<Student>>

    @Query("SELECT * FROM Student")
    suspend fun studentsNow(): List<Student>

    @Query("SELECT * FROM Student WHERE id = :id")
    suspend fun student(id: Long): Student?

    @Upsert
    suspend fun upsertStudent(student: Student): Long

    @Query("DELETE FROM Student WHERE id = :id")
    suspend fun deleteStudent(id: Long)

    @Query("DELETE FROM Student")
    suspend fun deleteAllStudents()

    // ----- Advance Payments / Credit -----
    @Query("SELECT * FROM AdvancePayment ORDER BY epochDay DESC")
    fun allAdvancePayments(): Flow<List<AdvancePayment>>

    @Query("SELECT * FROM AdvancePayment WHERE studentId = :studentId ORDER BY epochDay DESC")
    suspend fun advancePaymentsOf(studentId: Long): List<AdvancePayment>

    @Upsert
    suspend fun upsertAdvancePayment(payment: AdvancePayment): Long

    @Delete
    suspend fun deleteAdvancePayment(payment: AdvancePayment)

    @Query("DELETE FROM AdvancePayment")
    suspend fun deleteAllAdvancePayments()

    // ----- Student Debits -----
    @Query("SELECT * FROM StudentDebit ORDER BY epochDay DESC")
    fun allDebits(): Flow<List<StudentDebit>>

    @Query("SELECT * FROM StudentDebit WHERE studentId = :studentId ORDER BY epochDay DESC")
    suspend fun debitsOf(studentId: Long): List<StudentDebit>

    @Upsert
    suspend fun upsertDebit(debit: StudentDebit): Long

    @Delete
    suspend fun deleteDebit(debit: StudentDebit)

    @Query("UPDATE StudentDebit SET paid = 1 WHERE studentId = :studentId")
    suspend fun markAllDebitsPaid(studentId: Long)

    @Query("DELETE FROM StudentDebit")
    suspend fun deleteAllDebits()

    // ----- Payment Logs / History -----
    @Query("SELECT * FROM PaymentLog ORDER BY epochDay DESC, id DESC")
    fun allPayments(): Flow<List<PaymentLog>>

    @Query("SELECT * FROM PaymentLog WHERE studentId = :studentId ORDER BY epochDay DESC, id DESC")
    suspend fun paymentsOf(studentId: Long): List<PaymentLog>

    @Upsert
    suspend fun insertPayment(payment: PaymentLog): Long

    @Delete
    suspend fun deletePayment(payment: PaymentLog)

    @Query("DELETE FROM PaymentLog")
    suspend fun deleteAllPayments()

    /** Income entries written for one lesson (normally zero or one). */
    @Query("SELECT * FROM PaymentLog WHERE lessonId = :lessonId")
    suspend fun paymentsOfLesson(lessonId: Long): List<PaymentLog>

    /** A lesson covered by a package carries no cash of its own: its income entry (if any) must go. */
    @Query("DELETE FROM PaymentLog WHERE lessonId IN (SELECT id FROM Lesson WHERE packageId IS NOT NULL)")
    suspend fun deleteCashPaymentsOfPackageLessons()

    // ----- Student Packages -----
    @Query("SELECT * FROM StudentPackage ORDER BY epochDay DESC")
    fun allPackages(): Flow<List<StudentPackage>>

    @Query("SELECT * FROM StudentPackage WHERE active = 1 ORDER BY epochDay DESC")
    suspend fun activePackagesNow(): List<StudentPackage>

    @Query("SELECT * FROM StudentPackage")
    suspend fun packagesNow(): List<StudentPackage>

    @Upsert
    suspend fun upsertPackage(pkg: StudentPackage): Long

    @Update
    suspend fun updatePackage(pkg: StudentPackage)

    /** A removed unpaid package must give its lessons back to normal billing. */
    @Query("UPDATE Lesson SET packageId = NULL, paid = 0 WHERE packageId = :packageId")
    suspend fun detachLessons(packageId: Long)

    /** When the student who bought a shared family package is deleted, hand the pool to a sibling. */
    @Query("UPDATE StudentPackage SET studentId = :newStudentId WHERE studentId = :oldStudentId AND familyId = :familyId")
    suspend fun reassignFamilyPackages(oldStudentId: Long, newStudentId: Long, familyId: Long)

    @Delete
    suspend fun deletePackage(pkg: StudentPackage)

    @Query("DELETE FROM StudentPackage")
    suspend fun deleteAllPackages()

    // ----- Own time off and settings -----
    @Query("SELECT * FROM TeacherHoliday ORDER BY startEpochDay")
    fun allTeacherHolidays(): Flow<List<TeacherHoliday>>

    @Query("SELECT * FROM TeacherHoliday ORDER BY startEpochDay")
    suspend fun teacherHolidaysNow(): List<TeacherHoliday>

    @Upsert
    suspend fun upsertTeacherHoliday(holiday: TeacherHoliday): Long

    @Delete
    suspend fun deleteTeacherHoliday(holiday: TeacherHoliday)

    @Query("DELETE FROM TeacherHoliday")
    suspend fun deleteAllTeacherHolidays()

    @Insert
    suspend fun insertTeacherHolidays(rows: List<TeacherHoliday>)

    @Query("SELECT value FROM AppSetting WHERE name = :name")
    fun settingFlow(name: String): Flow<String?>

    @Query("SELECT * FROM AppSetting")
    suspend fun settingsNow(): List<AppSetting>

    @Upsert
    suspend fun putSetting(setting: AppSetting)

    @Query("DELETE FROM AppSetting")
    suspend fun deleteAllSettings()

    @Insert
    suspend fun insertSettings(rows: List<AppSetting>)

    // ----- Holidays -----
    @Query("SELECT * FROM Holiday ORDER BY startEpochDay")
    fun allHolidays(): Flow<List<Holiday>>

    @Query("SELECT * FROM Holiday WHERE studentId = :studentId ORDER BY startEpochDay")
    suspend fun holidaysOf(studentId: Long): List<Holiday>

    @Upsert
    suspend fun upsertHoliday(holiday: Holiday): Long

    @Delete
    suspend fun deleteHoliday(holiday: Holiday)

    @Query("DELETE FROM Holiday WHERE studentId = :studentId")
    suspend fun deleteHolidaysOf(studentId: Long)

    @Query("DELETE FROM Holiday")
    suspend fun deleteAllHolidays()

    // ----- Weekly slots -----
    @Query("SELECT * FROM WeeklySlot")
    fun allSlots(): Flow<List<WeeklySlot>>

    @Query("SELECT * FROM WeeklySlot")
    suspend fun slotsNow(): List<WeeklySlot>

    @Query("SELECT * FROM WeeklySlot WHERE studentId = :studentId")
    suspend fun slotsOf(studentId: Long): List<WeeklySlot>

    @Insert
    suspend fun insertSlot(slot: WeeklySlot): Long

    @Query("DELETE FROM WeeklySlot WHERE studentId = :studentId")
    suspend fun deleteSlotsOf(studentId: Long)

    @Query("DELETE FROM WeeklySlot")
    suspend fun deleteAllSlots()

    // ----- Deleted slot lessons -----
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDeletedSlot(row: DeletedSlotLesson): Long

    @Query("SELECT * FROM DeletedSlotLesson")
    suspend fun deletedSlotsNow(): List<DeletedSlotLesson>

    @Query("DELETE FROM DeletedSlotLesson WHERE studentId = :studentId")
    suspend fun deleteDeletedSlotsOf(studentId: Long)

    @Query("DELETE FROM DeletedSlotLesson")
    suspend fun deleteAllDeletedSlots()

    // ----- Lessons -----
    @Query("SELECT * FROM Lesson WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay, startMinutes")
    fun lessonsBetween(from: Long, to: Long): Flow<List<Lesson>>

    @Query("SELECT * FROM Lesson")
    suspend fun allLessonsNow(): List<Lesson>

    @Query("SELECT * FROM Lesson WHERE packageId = :packageId ORDER BY epochDay, startMinutes")
    suspend fun lessonsOfPackage(packageId: Long): List<Lesson>

    @Query("SELECT * FROM Lesson WHERE id = :id")
    suspend fun lesson(id: Long): Lesson?

    @Query("SELECT * FROM Lesson WHERE id = :id")
    fun lessonFlow(id: Long): Flow<Lesson?>

    @Query("SELECT * FROM Lesson WHERE status = 'SCHEDULED'")
    suspend fun allScheduled(): List<Lesson>

    @Query("SELECT * FROM Lesson WHERE status = 'SCHEDULED' AND epochDay <= :limit ORDER BY epochDay, startMinutes")
    fun scheduledUpTo(limit: Long): Flow<List<Lesson>>

    @Query("SELECT * FROM Lesson WHERE status = 'DONE' AND paid = 0 ORDER BY epochDay, startMinutes")
    fun unpaid(): Flow<List<Lesson>>

    @Query("SELECT * FROM Lesson WHERE status = 'DONE' AND paid = 0 ORDER BY epochDay, startMinutes")
    suspend fun unpaidNow(): List<Lesson>

    @Query("SELECT * FROM Lesson ORDER BY epochDay, startMinutes")
    fun allLessons(): Flow<List<Lesson>>

    @Query("SELECT * FROM Lesson WHERE studentId = :studentId ORDER BY epochDay DESC, startMinutes DESC")
    suspend fun lessonsOfStudent(studentId: Long): List<Lesson>

    @Query("SELECT * FROM StudentPackage WHERE studentId = :studentId OR familyId = :familyId ORDER BY epochDay DESC")
    suspend fun packagesForStudentOrFamily(studentId: Long, familyId: Long?): List<StudentPackage>

    @Query("SELECT COUNT(*) FROM Lesson WHERE studentId = :studentId AND epochDay = :day AND startMinutes = :start")
    suspend fun countAt(studentId: Long, day: Long, start: Int): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLesson(lesson: Lesson): Long

    @Update
    suspend fun updateLesson(lesson: Lesson)

    @Query("DELETE FROM Lesson WHERE id = :id")
    suspend fun deleteLesson(id: Long)

    @Query("DELETE FROM Lesson")
    suspend fun deleteAllLessons()

    @Query(
        "DELETE FROM Lesson WHERE studentId = :studentId AND status = 'SCHEDULED' AND slotId IS NOT NULL " +
            "AND priceLocked = 0 " +
            "AND (epochDay > :today OR (epochDay = :today AND startMinutes > :nowMin))"
    )
    suspend fun deleteFutureScheduled(studentId: Long, today: Long, nowMin: Int)

    /** Cash-settles every held, unpaid lesson of the student (amountPaid = amountDue, so packages can't absorb it). */
    @Query("UPDATE Lesson SET paid = 1, amountPaid = amountDue WHERE studentId = :studentId AND status = 'DONE' AND paid = 0")
    suspend fun markAllPaid(studentId: Long)

    @Query(
        "UPDATE Lesson SET paid = 1, amountPaid = amountDue " +
            "WHERE studentId IN (SELECT id FROM Student WHERE familyId = :familyId) AND status = 'DONE' AND paid = 0"
    )
    suspend fun markAllFamilyPaid(familyId: Long)
}
