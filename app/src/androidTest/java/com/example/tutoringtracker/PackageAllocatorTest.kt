package com.example.tutoringtracker

import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.PackageAllocator
import com.example.tutoringtracker.data.StudentPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PackageAllocatorTest {

    private val family = 7L
    private val families: Map<Long, Long?> = mapOf(1L to family, 2L to family, 3L to null)

    private fun lesson(
        id: Long, student: Long, day: Long,
        status: LessonStatus = LessonStatus.DONE, tariffId: Long? = 10L
    ) = Lesson(
        id = id, studentId = student, epochDay = day, startMinutes = 960, durationMinutes = 60,
        status = status, tariffId = tariffId
    )

    private fun pack(id: Long, total: Int = 4, day: Long = 0, student: Long = 1L, familyId: Long? = family) =
        StudentPackage(id = id, studentId = student, familyId = familyId, tariffId = 100 + id,
            totalLessons = total, totalPaid = 60.0, epochDay = day)

    /** Two siblings, Pack A (4) then Pack B (4), cycle start in the past: 10 lessons already held. */
    @Test
    fun siblingsShareOnePoolInChronologicalOrder() {
        val lessons = (0 until 5).flatMap { w ->
            listOf(lesson(1L + w * 2, 1L, 7L * w), lesson(2L + w * 2, 2L, 7L * w + 1))
        }
        val r = PackageAllocator.allocate(lessons, listOf(pack(1), pack(2)), families)

        // First 4 lessons (chronologically, across both siblings) -> Pack A, next 4 -> Pack B, last 2 uncovered.
        val sorted = lessons.sortedBy { it.epochDay }
        sorted.take(4).forEach { assertEquals(1L, r.packageOf[it.id]) }
        sorted.drop(4).take(4).forEach { assertEquals(2L, r.packageOf[it.id]) }
        sorted.drop(8).forEach { assertNull(r.packageOf[it.id]) }
        assertEquals(4, r.usedPerPackage[1L])
        assertEquals(4, r.usedPerPackage[2L])
    }

    @Test
    fun scheduledSkippedAndCustomLessonsDoNotConsumeCredits() {
        val lessons = listOf(
            lesson(1, 1L, 1, status = LessonStatus.SCHEDULED),
            lesson(2, 1L, 2, status = LessonStatus.SKIPPED),
            lesson(3, 1L, 3, tariffId = null),
            lesson(4, 1L, 4)
        )
        val r = PackageAllocator.allocate(lessons, listOf(pack(1)), families)
        assertEquals(mapOf(4L to 1L), r.packageOf)
        assertEquals(1, r.usedPerPackage[1L])
    }

    @Test
    fun lessonsBeforeThePackageExistedAreNotCovered() {
        val r = PackageAllocator.allocate(listOf(lesson(1, 1L, 5), lesson(2, 1L, 20)), listOf(pack(1, day = 10)), families)
        assertNull(r.packageOf[1L])
        assertEquals(1L, r.packageOf[2L])
    }

    @Test
    fun familyPackageIsNotUsedByOutsiders() {
        val r = PackageAllocator.allocate(listOf(lesson(1, 3L, 5)), listOf(pack(1)), families)
        assertNull(r.packageOf[1L])
    }

    @Test
    fun individualPackageStaysWithItsStudent() {
        val individual = pack(1, student = 3L, familyId = null)
        val r = PackageAllocator.allocate(listOf(lesson(1, 3L, 5), lesson(2, 1L, 5)), listOf(individual), families)
        assertEquals(1L, r.packageOf[1L])
        assertNull(r.packageOf[2L])
    }

    @Test
    fun runningTwiceGivesTheSameResult() {
        val lessons = (1L..6L).map { lesson(it, if (it % 2 == 0L) 1L else 2L, it) }
        val a = PackageAllocator.allocate(lessons, listOf(pack(1), pack(2)), families)
        val b = PackageAllocator.allocate(lessons, listOf(pack(1), pack(2)), families)
        assertEquals(a.packageOf, b.packageOf)
        assertEquals(a.usedPerPackage, b.usedPerPackage)
    }

    @Test
    fun invalidatedPackageIsSkippedFromThatDayOnButKeepsEarlierLessons() {
        val old = pack(1).copy(invalidFromEpochDay = 10)
        val next = pack(2, day = 0)
        val lessons = listOf(lesson(1, 1L, 5), lesson(2, 1L, 12))
        val r = PackageAllocator.allocate(lessons, listOf(old, next), families)
        assertEquals(1L, r.packageOf[1L])   // before the cut-off: still the old package
        assertEquals(2L, r.packageOf[2L])   // after it: the next package
    }

    @Test
    fun partlyPaidLessonsAreNotPulledIntoAPackage() {
        val partly = lesson(1, 1L, 5).copy(amountPaid = 5.0)
        val r = PackageAllocator.allocate(listOf(partly), listOf(pack(1)), families)
        assertNull(r.packageOf[1L])
    }

    @Test
    fun scheduledLessonsAreAssignedToSecondBundleWhenFirstIsUsedUp() {
        val lessons = listOf(
            lesson(1, 1L, 1, status = LessonStatus.DONE),
            lesson(2, 1L, 2, status = LessonStatus.DONE),
            lesson(3, 1L, 3, status = LessonStatus.DONE),
            lesson(4, 1L, 4, status = LessonStatus.DONE),
            lesson(5, 1L, 5, status = LessonStatus.SCHEDULED),
            lesson(6, 1L, 6, status = LessonStatus.SCHEDULED)
        )
        val p1 = pack(1, total = 4, student = 1L)
        val p2 = pack(2, total = 4, student = 1L)
        val r = PackageAllocator.allocate(lessons, listOf(p1, p2), families)
        (1..4).forEach { assertEquals(1L, r.packageOf[it.toLong()]) }
        assertEquals(2L, r.tariffPackageOf[5L])
        assertEquals(2L, r.tariffPackageOf[6L])
        assertEquals(4, r.usedPerPackage[1L])
        assertNull(r.usedPerPackage[2L])
    }
}
