package com.example.tutoringtracker

import com.example.tutoringtracker.data.Family
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.PackageOffers
import com.example.tutoringtracker.data.RateType
import com.example.tutoringtracker.data.Student
import com.example.tutoringtracker.data.StudentPackage
import com.example.tutoringtracker.data.Tariff
import com.example.tutoringtracker.data.fittingLessons
import com.example.tutoringtracker.data.queuedPackageIds
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageOffersTest {
    private val now = LocalDateTime.of(2026, 12, 15, 12, 0)
    private val today = now.toLocalDate().toEpochDay()

    private val hourly = Tariff(id = 1, name = "Standard", amount = 15.0, type = RateType.PER_HOUR)
    private val pkgA = Tariff(id = 2, name = "Package A", amount = 60.0, type = RateType.PACKAGE, packageLessons = 4)
    private val pkgB = Tariff(id = 3, name = "Package B", amount = 50.0, type = RateType.PACKAGE, packageLessons = 4)
    private val tariffs = listOf(hourly, pkgA, pkgB)

    private fun student(id: Long, cycle: String = "2,3", familyId: Long? = null) =
        Student(id = id, name = "S$id", tariffCycle = cycle, familyId = familyId)

    private fun pkg(id: Long, studentId: Long, tariff: Long = 2, used: Double = 0.0, day: Long = today - 40, paid: Boolean = true,
                    invalidFrom: Long? = null, familyId: Long? = null) =
        StudentPackage(id = id, studentId = studentId, familyId = familyId, tariffId = tariff, totalLessons = 4, totalPaid = 60.0,
            epochDay = day, usedCredits = used, paid = paid, invalidFromEpochDay = invalidFrom)

    private fun lesson(id: Long, studentId: Long, day: Long, packageId: Long? = null, status: LessonStatus = LessonStatus.DONE,
                       paid: Boolean = false) =
        Lesson(id = id, studentId = studentId, epochDay = day, startMinutes = 600, durationMinutes = 60, status = status,
            tariffId = 2, packageId = packageId, paid = paid)

    private fun offers(students: List<Student>, packages: List<StudentPackage>, lessons: List<Lesson>, families: List<Family> = emptyList()) =
        PackageOffers.compute(students, families, tariffs, packages, lessons, today, now)

    @Test fun nothingOfferedWhileAPackageHasRoom() {
        assertTrue(offers(listOf(student(1)), listOf(pkg(1, 1, used = 3.0)), emptyList()).isEmpty())
    }

    @Test fun usedUpPackageOffersTheNextOneOfTheCycle() {
        val result = offers(listOf(student(1)), listOf(pkg(1, 1, tariff = 2, used = 4.0)), emptyList())
        assertEquals(1, result.size)
        assertEquals(3L, result[0].tariff.id) // cycle is 2,3 and one package of the cycle exists
        assertTrue(result[0].fromCycle)
    }

    @Test fun heldLessonsAfterTheLastPackageAreListedAsWaiting() {
        val covered = lesson(1, 1, today - 10, packageId = 1)
        val waiting = lesson(2, 1, today - 3)
        val future = lesson(3, 1, today + 3, status = LessonStatus.SCHEDULED)
        val result = offers(listOf(student(1)), listOf(pkg(1, 1, used = 4.0)), listOf(covered, waiting, future))
        assertEquals(listOf(2L), result[0].waiting.map { it.id })
    }

    @Test fun closedPackageWithoutCycleIsNotOfferedAgain() {
        val s = student(1, cycle = "")
        assertTrue(offers(listOf(s), listOf(pkg(1, 1, used = 1.0, invalidFrom = today - 1)), emptyList()).isEmpty())
        assertEquals(2L, offers(listOf(s), listOf(pkg(1, 1, used = 4.0)), emptyList())[0].tariff.id)
    }

    @Test fun archivedStudentGetsNoOffer() {
        assertTrue(offers(listOf(student(1).copy(archived = true)), listOf(pkg(1, 1, used = 4.0)), emptyList()).isEmpty())
    }

    @Test fun familyIsOneBuyer() {
        val family = Family(id = 9, name = "Conti", tariffCycle = "2")
        val kids = listOf(student(1, cycle = "", familyId = 9), student(2, cycle = "", familyId = 9))
        val result = offers(kids, listOf(pkg(1, 1, used = 4.0, familyId = 9)), emptyList(), listOf(family))
        assertEquals(1, result.size)
        assertEquals("f9", result[0].key)
        // A sibling's package with room means no offer.
        assertTrue(offers(kids, listOf(pkg(1, 1, used = 4.0, familyId = 9), pkg(2, 2, familyId = 9, day = today)), emptyList(), listOf(family)).isEmpty())
    }

    @Test fun secondPackageWithRoomIsQueued() {
        val students = mapOf(1L to student(1))
        val queued = queuedPackageIds(listOf(pkg(1, 1, used = 2.0, day = today - 20), pkg(2, 1, day = today - 5)), students, today)
        assertEquals(setOf(2L), queued)
    }

    @Test fun onlyWhatFitsGoesIntoANewPackage() {
        val ls = (1L..6L).map { lesson(it, 1, today - it) }.sortedBy { it.epochDay }
        assertEquals(4, fittingLessons(ls, 4).size)
        assertNull(offers(listOf(student(1)), listOf(pkg(1, 1, used = 1.0)), ls).firstOrNull())
    }
}
