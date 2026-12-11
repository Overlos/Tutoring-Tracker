package com.example.tutoringtracker.data

/** A held lesson with a regular (non-custom) tariff draws one credit from a package. */
fun Lesson.usesPackageCredit(): Boolean = status == LessonStatus.DONE && tariffId != null

/**
 * Lessons a package may ever touch: not skipped, billed with a regular tariff (custom / ad-hoc prices
 * have tariffId == null and are never rewritten), and with no money received yet (cash or credit: amountPaid is written whenever a lesson is settled).
 */
fun Lesson.packageEligible(): Boolean =
    status != LessonStatus.SKIPPED && tariffId != null && amountPaid <= 0.0 && creditApplied <= 0.0

/**
 * Decides which package pays for which lesson. Pure function: no database, easy to unit-test.
 *
 * Rules:
 *  - only [packageEligible] lessons take part, in chronological order (date, start time, id);
 *  - pass 1: held (DONE) lessons consume the credits (usedPerPackage / packageOf);
 *  - pass 2: scheduled lessons take what is LEFT, only to preview the package tariff (tariffPackageOf).
 *    They can therefore never steal a credit from a held lesson that comes later in time;
 *  - packages are used FIFO (purchase / cycle-start date, then id);
 *  - a package belongs to its student, or is a shared pool for every sibling of its family;
 *  - a lesson can only use a package that existed on the lesson date and was not invalidated before it.
 */
object PackageAllocator {

    class Result(
        /** lessonId -> packageId for every DONE lesson covered by a package. */
        val packageOf: Map<Long, Long>,
        /** packageId -> credits consumed by DONE lessons. */
        val usedPerPackage: Map<Long, Int>,
        /** lessonId -> packageId used for tariff/rate assignment (held lessons and the scheduled ones that follow). */
        val tariffPackageOf: Map<Long, Long>
    )

    fun allocate(
        lessons: List<Lesson>,
        packages: List<StudentPackage>,
        familyOfStudent: Map<Long, Long?>
    ): Result {
        val orderedPackages = packages.sortedWith(compareBy<StudentPackage>({ it.epochDay }, { it.id }))
        val remaining = HashMap<Long, Int>()
        orderedPackages.forEach { remaining[it.id] = it.totalLessons }

        val packageOf = HashMap<Long, Long>()
        val used = HashMap<Long, Int>()
        val tariffPackageOf = HashMap<Long, Long>()

        val eligible = lessons
            .filter { it.packageEligible() }
            .sortedWith(compareBy<Lesson>({ it.epochDay }, { it.startMinutes }, { it.id }))

        val unassigned = mutableListOf<Lesson>()
        for (lesson in eligible) {
            if (lesson.status != LessonStatus.DONE) continue
            val preAssignedPkgId = lesson.packageId
            if (preAssignedPkgId != null) {
                val pkg = orderedPackages.firstOrNull { it.id == preAssignedPkgId }
                val familyId = familyOfStudent[lesson.studentId]
                val isValid = pkg != null &&
                    lesson.epochDay >= pkg.epochDay &&
                    (pkg.invalidFromEpochDay == null || lesson.epochDay < pkg.invalidFromEpochDay) &&
                    (pkg.studentId == lesson.studentId || (familyId != null && pkg.familyId == familyId))

                if (isValid && (remaining[pkg.id] ?: 0) > 0) {
                    remaining[pkg.id] = (remaining[pkg.id] ?: 0) - 1
                    packageOf[lesson.id] = pkg.id
                    used[pkg.id] = (used[pkg.id] ?: 0) + 1
                    tariffPackageOf[lesson.id] = pkg.id
                    continue
                }
            }
            unassigned.add(lesson)
        }

        fun take(lesson: Lesson): StudentPackage? {
            val familyId = familyOfStudent[lesson.studentId]
            val pkg = orderedPackages.firstOrNull { p ->
                val invalidFrom = p.invalidFromEpochDay
                (remaining[p.id] ?: 0) > 0 &&
                    lesson.epochDay >= p.epochDay &&
                    (invalidFrom == null || lesson.epochDay < invalidFrom) &&
                    (p.studentId == lesson.studentId || (familyId != null && p.familyId == familyId))
            } ?: return null
            remaining[pkg.id] = (remaining[pkg.id] ?: 0) - 1
            tariffPackageOf[lesson.id] = pkg.id
            return pkg
        }

        for (lesson in unassigned) {
            if (lesson.status != LessonStatus.DONE) continue
            val pkg = take(lesson) ?: continue
            packageOf[lesson.id] = pkg.id
            used[pkg.id] = (used[pkg.id] ?: 0) + 1
        }
        for (lesson in eligible) {
            if (lesson.status != LessonStatus.SCHEDULED) continue
            take(lesson)
        }
        return Result(packageOf, used, tariffPackageOf)
    }
}
