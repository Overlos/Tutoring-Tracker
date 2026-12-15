package com.example.tutoringtracker.data

import java.time.LocalDateTime

/** The package a payer (a student, or a family) can be sold now that none of theirs has lessons left. */
data class PackageOffer(
    val key: String,
    /** Who the sale is recorded on. */
    val studentId: Long,
    val tariff: Tariff,
    /** True: next one in the tariff cycle. False: the same as the last package. */
    val fromCycle: Boolean,
    /** Lessons held since the last package ran out, not paid yet, oldest first. */
    val waiting: List<Lesson>
)

/** Still has credit and has not been closed. */
fun StudentPackage.hasRoom(today: Long): Boolean =
    usedCredits < totalLessons && (invalidFromEpochDay == null || invalidFromEpochDay > today)

/** The payer of a package: its family when shared, otherwise its student. */
fun StudentPackage.payerKey(students: Map<Long, Student>): String =
    BalanceCalculator.scopeKey(familyId ?: students[studentId]?.familyId, studentId)

/**
 * Packages with credit that are waiting for an older one of the same payer to be used up
 * (lessons are taken from the oldest package first).
 */
fun queuedPackageIds(packages: List<StudentPackage>, students: Map<Long, Student>, today: Long): Set<Long> =
    packages.filter { it.hasRoom(today) }
        .groupBy { it.payerKey(students) }
        .values
        .flatMap { list -> list.sortedWith(compareBy<StudentPackage>({ it.epochDay }, { it.id })).drop(1) }
        .mapTo(HashSet()) { it.id }

private fun Lesson.tookPlace(now: LocalDateTime): Boolean =
    status == LessonStatus.DONE || (status == LessonStatus.SCHEDULED && endDateTime().isBefore(now))

/** Lessons of [waiting] that a package of [size] lessons can hold, in order. */
fun fittingLessons(waiting: List<Lesson>, size: Int): List<Lesson> {
    var left = size.toDouble()
    return waiting.takeWhile { lesson ->
        left -= lesson.credits
        left >= 0.0
    }
}

/** Held lessons with no money on them that can be taken off [pkg] by hand, newest first. */
fun lessonsToTakeOff(
    pkg: StudentPackage,
    students: Map<Long, Student>,
    lessons: List<Lesson>,
    now: LocalDateTime
): List<Lesson> = lessons.filter { lesson ->
    val student = students[lesson.studentId] ?: return@filter false
    (lesson.studentId == pkg.studentId || (student.familyId != null && student.familyId == pkg.familyId)) &&
        lesson.tookPlace(now) && lesson.packageId == null && !lesson.paid &&
        lesson.amountPaid <= 0.0 && lesson.creditApplied <= 0.0 && lesson.credits <= pkg.creditsLeft &&
        (pkg.invalidFromEpochDay == null || lesson.epochDay < pkg.invalidFromEpochDay)
}.sortedWith(compareByDescending<Lesson> { it.epochDay }.thenByDescending { it.startMinutes })

/**
 * Suggests what to sell next. It only suggests: a package is created, and money recorded, only when the
 * person confirms the sale.
 */
object PackageOffers {

    fun compute(
        students: List<Student>,
        families: List<Family>,
        tariffs: List<Tariff>,
        packages: List<StudentPackage>,
        lessons: List<Lesson>,
        today: Long,
        now: LocalDateTime
    ): List<PackageOffer> {
        val familiesById = families.associateBy { it.id }
        val tariffsById = tariffs.associateBy { it.id }

        return students.filterNot { it.archived }
            .groupBy { BalanceCalculator.scopeKey(it.familyId, it.id) }
            .mapNotNull { (key, members) ->
                val family = members.first().familyId?.let { familiesById[it] }
                val everyId = students.filter { BalanceCalculator.scopeKey(it.familyId, it.id) == key }.map { it.id }.toSet()
                val own = packages.filter { it.studentId in everyId || (family != null && it.familyId == family.id) }
                if (own.any { it.hasRoom(today) }) return@mapNotNull null

                val last = own.maxWithOrNull(compareBy<StudentPackage>({ it.epochDay }, { it.id }))
                val cycle = (family?.tariffCycle?.takeIf { it.isNotBlank() } ?: members.first().tariffCycle)
                    .split(",").mapNotNull { it.trim().toLongOrNull() }
                    .filter { tariffsById[it]?.type == RateType.PACKAGE }
                val cycleOn = family?.activeCycle ?: members.first().activeCycle

                val fromCycle = cycleOn && cycle.isNotEmpty()
                val tariff = if (fromCycle) {
                    tariffsById[cycle[own.count { it.tariffId in cycle } % cycle.size]]
                } else {
                    // A package closed by hand is a choice to stop: nothing is offered again.
                    last?.takeIf { it.invalidFromEpochDay == null }
                        ?.let { tariffsById[it.tariffId] }
                        ?.takeIf { it.type == RateType.PACKAGE }
                } ?: return@mapNotNull null

                val ownIds = own.map { it.id }.toSet()
                val since = lessons.filter { it.packageId in ownIds }.maxOfOrNull { it.epochDay } ?: last?.epochDay
                val waiting = if (since == null) emptyList() else lessons
                    .filter {
                        it.studentId in everyId && it.epochDay >= since && it.packageId == null && !it.paid &&
                            it.tookPlace(now) && it.packageEligible()
                    }
                    .sortedWith(compareBy<Lesson>({ it.epochDay }, { it.startMinutes }))

                val buyer = members.firstOrNull { it.id == last?.studentId } ?: members.first()
                PackageOffer(key, buyer.id, tariff, fromCycle, waiting)
            }
    }
}
