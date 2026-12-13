package com.example.tutoringtracker.data

import kotlin.math.round

fun round2(value: Double): Double = round(value * 100.0) / 100.0

fun Lesson.remaining(): Double = round2((amountDue - amountPaid).coerceAtLeast(0.0))

/** What one payer (a single student, or a whole family of siblings) owes or has in advance. */
data class ScopeBalance(
    val key: String,
    val id: Long,
    val isFamily: Boolean,
    val name: String,
    val unpaidLessons: List<Lesson>,
    val unpaidPackages: List<StudentPackage>,
    val debits: List<StudentDebit>,
    /** Advance money still available (advances received - lessons already settled from them). */
    val credit: Double,
) {
    val due: Double
        get() = round2(unpaidLessons.sumOf { it.remaining() } + unpaidPackages.sumOf { it.remaining() } + debits.sumOf { it.remaining() })

    /** What is really still to collect once the available credit is used. */
    val net: Double get() = round2((due - credit).coerceAtLeast(0.0))

    /** Credit left over after covering everything due. */
    @Suppress("unused")
    val creditLeft: Double get() = round2((credit - due).coerceAtLeast(0.0))
}

object BalanceCalculator {

    fun scopeKey(familyId: Long?, studentId: Long): String = if (familyId != null) "f$familyId" else "s$studentId"

    /**
     * Totals per payer. Replaces the old global "everything minus all advances" sum, which let one
     * student's advance reduce another student's debt and never ran out.
     */
    fun compute(
        students: List<Student>,
        families: List<Family>,
        unpaidLessons: List<Lesson>,
        creditPaidLessons: List<Lesson>,
        debits: List<StudentDebit>,
        packages: List<StudentPackage>,
        advances: List<AdvancePayment>,
    ): List<ScopeBalance> {
        val studentsById = students.associateBy { it.id }
        val familiesById = families.associateBy { it.id }

        fun keyOfStudent(studentId: Long): String? =
            studentsById[studentId]?.let { scopeKey(it.familyId, it.id) }

        val keys = LinkedHashSet<String>()
        val lessonsBy = unpaidLessons.asSequence().filter { it.packageId == null }.groupBy { keyOfStudent(it.studentId) }
        val debitsBy = debits.asSequence().filter { !it.paid }.groupBy { keyOfStudent(it.studentId) }
        fun keyOfPackage(p: StudentPackage): String? {
            val fam = p.familyId ?: studentsById[p.studentId]?.familyId
            return if (fam != null) scopeKey(fam, p.studentId) else keyOfStudent(p.studentId)
        }
        val packagesBy = packages.asSequence().filter { !it.paid }.groupBy { keyOfPackage(it) }
        val spentOnPackages = packages.groupBy { keyOfPackage(it) }
        val spentOnDebits = debits.groupBy { keyOfStudent(it.studentId) }
        val advanceBy = advances.groupBy { keyOfStudent(it.studentId) }
        val spentBy = creditPaidLessons.groupBy { keyOfStudent(it.studentId) }

        listOf(lessonsBy.keys, debitsBy.keys, packagesBy.keys, advanceBy.keys).forEach { set ->
            set.filterNotNull().forEach { keys.add(it) }
        }

        return keys.map { key ->
            val isFamily = key.startsWith("f")
            val id = key.substring(1).toLong()
            val name = if (isFamily) familiesById[id]?.name ?: "Family" else studentsById[id]?.name ?: "?"
            ScopeBalance(
                key = key,
                id = id,
                isFamily = isFamily,
                name = name,
                unpaidLessons = lessonsBy[key].orEmpty().sortedWith(compareBy({ it.epochDay }, { it.startMinutes })),
                unpaidPackages = packagesBy[key].orEmpty(),
                debits = debitsBy[key].orEmpty(),
                credit = round2(
                    advanceBy[key].orEmpty().sumOf { it.amount } - spentBy[key].orEmpty().sumOf { it.creditApplied } -
                        spentOnPackages[key].orEmpty().sumOf { it.creditApplied } -
                        spentOnDebits[key].orEmpty().sumOf { it.creditApplied }
                ).coerceAtLeast(0.0),
            )
        }
    }
}

object CreditAllocator {
    /**
     * Pays the oldest lessons first from [pool], also partially: the last lesson reached may get only
     * what is left. Returns lessonId -> amount settled from credit. Only held lessons that still need
     * money (amountDue - amountPaid > 0) should be passed in.
     */
    fun allocate(pool: Double, candidates: List<Lesson>): Map<Long, Double> {
        var left = round2(pool)
        val result = LinkedHashMap<Long, Double>()
        val ordered = candidates.sortedWith(compareBy({ it.epochDay }, { it.startMinutes }, { it.id }))
        for (lesson in ordered) {
            if (left <= 0.0) break
            val need = round2((lesson.amountDue - lesson.amountPaid).coerceAtLeast(0.0))
            if (need <= 0.0) continue
            val apply = minOf(left, need)
            result[lesson.id] = apply
            left = round2(left - apply)
        }
        return result
    }
}
