package com.example.tutoringtracker.data

/**
 * Lessons a package may ever touch: not skipped, billed with a regular tariff (custom / ad-hoc prices
 * have tariffId == null and are never rewritten), with no money received yet (cash or credit), and not
 * already marked paid outside a package.
 */
fun Lesson.packageEligible(): Boolean =
    status != LessonStatus.SKIPPED && tariffId != null && amountPaid <= 0.0 && creditApplied <= 0.0 &&
        !(paid && packageId == null)

/**
 * Decides which package pays for which lesson. Pure function: no database, easy to unit-test.
 *
 * Rules:
 *  - only [packageEligible] lessons take part, in chronological order (date, start time, id);
 *  - pass 1: held (DONE) lessons consume the credits (usedPerPackage / packageOf);
 *  - pass 2: scheduled lessons take what is LEFT, only to preview the package tariff (tariffPackageOf).
 *    They can therefore never steal a credit from a held lesson that comes later in time;
 *  - a lesson takes [Lesson.credits] credits, all from the same package;
 *  - packages are used FIFO (purchase / cycle-start date, then id);
 *  - a package belongs to its student, or is a shared pool for every sibling of its family;
 *  - automatically, a lesson can only use a package that existed on the lesson date; an assignment that
 *    is already stored (also one made by hand for an earlier lesson) is kept;
 *  - no lesson can use a package from the day it was invalidated.
 */
object PackageAllocator {

    class Result(
        /** lessonId -> packageId for every DONE lesson covered by a package. */
        val packageOf: Map<Long, Long>,
        /** packageId -> credits consumed by DONE lessons. */
        val usedPerPackage: Map<Long, Double>,
        /** lessonId -> packageId used for tariff/rate assignment (held lessons and the scheduled ones that follow). */
        val tariffPackageOf: Map<Long, Long>
    )

    fun allocate(
        lessons: List<Lesson>,
        packages: List<StudentPackage>,
        familyOfStudent: Map<Long, Long?>,
        /** Credits already consumed per package by lessons that no longer take part (dissolved family). */
        reserved: Map<Long, Double> = emptyMap()
    ): Result {
        val orderedPackages = packages.sortedWith(compareBy<StudentPackage>({ it.epochDay }, { it.id }))
        val remaining = HashMap<Long, Double>()
        orderedPackages.forEach { remaining[it.id] = it.totalLessons - (reserved[it.id] ?: 0.0) }

        val packageOf = HashMap<Long, Long>()
        val used = HashMap<Long, Double>()
        reserved.forEach { (id, credits) -> used[id] = credits }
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
                    (pkg.invalidFromEpochDay == null || lesson.epochDay < pkg.invalidFromEpochDay) &&
                    (pkg.studentId == lesson.studentId || (familyId != null && pkg.familyId == familyId))

                if (isValid && (remaining[pkg!!.id] ?: 0.0) >= lesson.credits) {
                    remaining[pkg.id] = (remaining[pkg.id] ?: 0.0) - lesson.credits
                    packageOf[lesson.id] = pkg.id
                    used[pkg.id] = (used[pkg.id] ?: 0.0) + lesson.credits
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
                (remaining[p.id] ?: 0.0) >= lesson.credits &&
                    lesson.epochDay >= p.epochDay &&
                    (invalidFrom == null || lesson.epochDay < invalidFrom) &&
                    (p.studentId == lesson.studentId || (familyId != null && p.familyId == familyId))
            } ?: return null
            remaining[pkg.id] = (remaining[pkg.id] ?: 0.0) - lesson.credits
            tariffPackageOf[lesson.id] = pkg.id
            return pkg
        }

        for (lesson in unassigned) {
            if (lesson.status != LessonStatus.DONE) continue
            val pkg = take(lesson) ?: continue
            packageOf[lesson.id] = pkg.id
            used[pkg.id] = (used[pkg.id] ?: 0.0) + lesson.credits
        }
        for (lesson in eligible) {
            if (lesson.status != LessonStatus.SCHEDULED) continue
            take(lesson)
        }
        return Result(packageOf, used, tariffPackageOf)
    }
}
