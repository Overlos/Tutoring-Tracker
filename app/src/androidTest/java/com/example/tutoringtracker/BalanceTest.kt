package com.example.tutoringtracker

import com.example.tutoringtracker.data.AdvancePayment
import com.example.tutoringtracker.data.BalanceCalculator
import com.example.tutoringtracker.data.CreditAllocator
import com.example.tutoringtracker.data.Family
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.remaining
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceTest {

    private fun lesson(id: Long, student: Long, day: Long, due: Double, creditPaid: Boolean = false) = Lesson(
        id = id, studentId = student, epochDay = day, startMinutes = 960, durationMinutes = 60,
        status = LessonStatus.DONE, tariffId = 1, amountDue = due, creditPaid = creditPaid,
        creditApplied = if (creditPaid) due else 0.0
    )

    @Test
    fun creditPaysOldestLessonsFirstAndPartiallyCoversTheLast() {
        val lessons = listOf(lesson(1, 1, 1, 15.0), lesson(2, 1, 2, 15.0), lesson(3, 1, 3, 15.0))
        val applied = CreditAllocator.allocate(35.0, lessons)
        assertEquals(mapOf(1L to 15.0, 2L to 15.0, 3L to 5.0), applied)
        assertEquals(mapOf(1L to 10.0), CreditAllocator.allocate(10.0, lessons))
        assertTrue(CreditAllocator.allocate(0.0, lessons).isEmpty())
    }

    @Test
    fun partiallyPaidLessonOnlyNeedsTheRest() {
        val lessons = listOf(lesson(1, 1, 1, 15.0).copy(amountPaid = 10.0))
        assertEquals(mapOf(1L to 5.0), CreditAllocator.allocate(50.0, lessons))
        assertEquals(5.0, lessons[0].remaining(), 0.001)
    }

    @Test
    fun partialPaymentLeavesOnlyTheRemainderDue() {
        val students = listOf(Student(id = 1, name = "Anna"))
        val partlyPaid = lesson(1, 1, 1, 15.0).copy(amountPaid = 10.0)
        val result = BalanceCalculator.compute(
            students = students, families = emptyList(), unpaidLessons = listOf(partlyPaid),
            creditPaidLessons = emptyList(), debits = emptyList(), packages = emptyList(), advances = emptyList()
        )
        assertEquals(5.0, result.first().net, 0.001)
    }

    @Test
    fun oneStudentsAdvanceNeverReducesAnotherStudentsDebt() {
        val students = listOf(Student(id = 1, name = "Anna"), Student(id = 2, name = "Luca"))
        val result = BalanceCalculator.compute(
            students = students, families = emptyList(),
            unpaidLessons = listOf(lesson(1, 2, 1, 30.0)),
            creditPaidLessons = emptyList(), debits = emptyList(), packages = emptyList(),
            advances = listOf(AdvancePayment(id = 1, studentId = 1, amount = 100.0, epochDay = 1))
        )
        val anna = result.first { it.id == 1L }
        val luca = result.first { it.id == 2L }
        assertEquals(100.0, anna.credit, 0.001)
        assertEquals(0.0, anna.net, 0.001)
        assertEquals(30.0, luca.net, 0.001)
    }

    @Test
    fun siblingsShareOneBalanceAndCreditSpentOnLessonsIsDeducted() {
        val students = listOf(Student(id = 1, familyId = 7, name = "Anna"), Student(id = 2, familyId = 7, name = "Luca"))
        val result = BalanceCalculator.compute(
            students = students, families = listOf(Family(id = 7, name = "Anna & Luca")),
            unpaidLessons = listOf(lesson(1, 1, 5, 15.0), lesson(2, 2, 6, 15.0)),
            creditPaidLessons = listOf(lesson(3, 1, 1, 15.0, creditPaid = true)),
            debits = emptyList(), packages = emptyList(),
            advances = listOf(AdvancePayment(id = 1, studentId = 2, amount = 20.0, epochDay = 1))
        )
        assertEquals(1, result.size)
        assertEquals(5.0, result[0].credit, 0.001)   // 20 received - 15 already spent
        assertEquals(30.0, result[0].due, 0.001)
        assertEquals(25.0, result[0].net, 0.001)
    }
}
