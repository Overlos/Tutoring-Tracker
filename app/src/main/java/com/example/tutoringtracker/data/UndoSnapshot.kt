package com.example.tutoringtracker.data

import kotlinx.coroutines.flow.first

/** A copy of every table, taken just before an action so it can be undone. */
class Snapshot(
    val tariffs: List<Tariff>,
    val families: List<Family>,
    val students: List<Student>,
    val slots: List<WeeklySlot>,
    val lessons: List<Lesson>,
    val packages: List<StudentPackage>,
    val advances: List<AdvancePayment>,
    val debits: List<StudentDebit>,
    val holidays: List<Holiday>,
    val payments: List<PaymentLog>,
    val deletedSlots: List<DeletedSlotLesson>,
    val teacherHolidays: List<TeacherHoliday>,
    val settings: List<AppSetting>
)

suspend fun AppDao.snapshot() = Snapshot(
    tariffsNow(), familiesNow(), studentsNow(), slotsNow(), allLessonsNow(), packagesNow(),
    allAdvancePayments().first(), allDebits().first(), allHolidays().first(), allPayments().first(), deletedSlotsNow(),
    teacherHolidaysNow(), settingsNow()
)

/** Puts every table back. Children are removed before their parents and inserted after them. */
suspend fun AppDao.restore(s: Snapshot) {
    deleteAllLessons()
    deleteAllSlots()
    deleteAllPackages()
    deleteAllAdvancePayments()
    deleteAllDebits()
    deleteAllHolidays()
    deleteAllPayments()
    deleteAllDeletedSlots()
    deleteAllTeacherHolidays()
    deleteAllSettings()
    deleteAllStudents()
    deleteAllFamilies()
    deleteAllTariffs()
    insertTariffs(s.tariffs)
    insertFamilies(s.families)
    insertStudents(s.students)
    insertSlots(s.slots)
    insertLessons(s.lessons)
    insertPackages(s.packages)
    insertAdvances(s.advances)
    insertDebits(s.debits)
    insertHolidays(s.holidays)
    insertPayments(s.payments)
    insertDeletedSlots(s.deletedSlots)
    insertTeacherHolidays(s.teacherHolidays)
    insertSettings(s.settings)
}
