package com.example.tutoringtracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RateType { PER_HOUR, PER_LESSON, PACKAGE }
enum class LessonStatus { SCHEDULED, DONE, SKIPPED }

/** A reusable price, e.g. "Standard" 15 €/h, "Per Lesson" 20 €, or "Package" 100 € for 4 lessons. */
@Entity
data class Tariff(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amount: Double,
    val type: RateType = RateType.PER_HOUR,
    val packageLessons: Int = 4
)

/** Family / Siblings group sharing tariffs and collective payment. */
@Entity
data class Family(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val tariffCycle: String = "",
    val cycleStartEpochDay: Long = 0,
    val activeCycle: Boolean = true
)

/**
 * tariffCycle = comma separated tariff ids that repeat week by week.
 * If familyId is set, inherits tariff cycle and start from the Family.
 */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Family::class,
        parentColumns = ["id"],
        childColumns = ["familyId"],
        onDelete = ForeignKey.SET_NULL
    )],
    indices = [Index("familyId")]
)
data class Student(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val familyId: Long? = null,
    val name: String,
    val phone: String = "",
    val notes: String = "",
    val tariffCycle: String = "",
    val cycleStartEpochDay: Long = 0,
    val activeCycle: Boolean = true,
    /** An old student: history is kept, but no new weekly lessons are generated. */
    val archived: Boolean = false
)

/** Recurring weekly slot. dayOfWeek: 1 = Monday ... 7 = Sunday (java.time). */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Student::class,
        parentColumns = ["id"],
        childColumns = ["studentId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("studentId")]
)
data class WeeklySlot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val dayOfWeek: Int,
    val startMinutes: Int,
    val durationMinutes: Int = 60
)

/**
 * One concrete lesson on the calendar (or ad-hoc lesson for non-routine/special occasions).
 * tariffId == null means "custom price": such a lesson is never touched by tariff refreshes or packages.
 */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Student::class,
        parentColumns = ["id"],
        childColumns = ["studentId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("studentId"), Index(value = ["slotId", "epochDay"], unique = true)]
)
data class Lesson(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val slotId: Long? = null,
    val epochDay: Long,
    val startMinutes: Int,
    val durationMinutes: Int,
    val status: LessonStatus = LessonStatus.SCHEDULED,
    val tariffId: Long? = null,
    val rateAmount: Double = 0.0,
    val rateType: RateType = RateType.PER_HOUR,
    val amountDue: Double = 0.0,
    val paid: Boolean = false,
    val amountPaid: Double = 0.0,
    val creditPaid: Boolean = false,
    val creditApplied: Double = 0.0,
    /** Package that pays for this lesson (null = billed normally). Maintained by Repository.reconcilePackages(). */
    val packageId: Long? = null,
    /** The price of this upcoming lesson was chosen by hand: the tariff cycle must not overwrite it. */
    val priceLocked: Boolean = false,
    /** How many package credits this lesson uses when a package pays for it. */
    val credits: Double = 1.0,
    val notes: String = ""
)

/**
 * A lesson of a weekly slot that was deleted by hand. Without this memory the calendar generator would
 * create it again at the next app start.
 */
@Entity(primaryKeys = ["studentId", "epochDay", "startMinutes"])
data class DeletedSlotLesson(
    val studentId: Long,
    val epochDay: Long,
    val startMinutes: Int
)

/** Advance payment / credit balance entry for future lessons. */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Student::class,
        parentColumns = ["id"],
        childColumns = ["studentId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("studentId")]
)
data class AdvancePayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val amount: Double,
    val epochDay: Long,
    val note: String = ""
)

/** Holiday date range when a student is on holiday (lessons omitted). */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Student::class,
        parentColumns = ["id"],
        childColumns = ["studentId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("studentId")]
)
data class Holiday(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val startEpochDay: Long,
    val endEpochDay: Long
)

/** The tutor's own time off: no weekly lessons for anyone on these days. */
@Entity
data class TeacherHoliday(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startEpochDay: Long,
    val endEpochDay: Long
)

/** A setting that belongs with the data, so that backups keep it. */
@Entity
data class AppSetting(
    @PrimaryKey val name: String,
    val value: String
)

/** Manual debit / previous unpaid lesson entry. */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Student::class,
        parentColumns = ["id"],
        childColumns = ["studentId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("studentId")]
)
data class StudentDebit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val amount: Double,
    val note: String = "",
    val epochDay: Long,
    val paid: Boolean = false,
    /** Part already covered by advance credit. */
    val creditApplied: Double = 0.0,
    /** Cash received towards it while it is not fully paid. */
    val cashPaid: Double = 0.0
)

/**
 * Audit log of all money collected (lesson payments, packages, advances).
 * Deliberately NO foreign key on studentId: deleting a student must not rewrite historical income, so the
 * student's name is kept as a snapshot. [lessonId] links a lesson payment to its lesson so it can be reversed.
 */
@Entity(indices = [Index("studentId"), Index("lessonId")])
data class PaymentLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val familyId: Long? = null,
    val amount: Double,
    val epochDay: Long,
    val description: String = "",
    val lessonId: Long? = null,
    val studentName: String = ""
)

/** Prepaid lesson package memory system (supports family shared pools). */
@Entity(
    foreignKeys = [ForeignKey(
        entity = Student::class,
        parentColumns = ["id"],
        childColumns = ["studentId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("studentId"), Index("familyId")]
)
data class StudentPackage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val studentId: Long,
    val familyId: Long? = null,
    val tariffId: Long,
    val totalLessons: Int = 4,
    /** Old whole-number counter, kept only so the column stays; [usedCredits] is the real one. */
    val usedLessons: Int = 0,
    val totalPaid: Double,
    val epochDay: Long,
    val active: Boolean = true,
    val paid: Boolean = true,
    /** Lessons from this day on can no longer use the package (null = always valid). */
    val invalidFromEpochDay: Long? = null,
    val usedCredits: Double = 0.0,
    /** Part of the price already covered by advance credit. */
    val creditApplied: Double = 0.0,
    /** Cash received towards the price while the package is not fully paid. */
    val cashPaid: Double = 0.0
)

fun StudentPackage.remaining(): Double =
    if (paid) 0.0 else round2((totalPaid - cashPaid - creditApplied).coerceAtLeast(0.0))

fun StudentDebit.remaining(): Double =
    if (paid) 0.0 else round2((amount - cashPaid - creditApplied).coerceAtLeast(0.0))

val StudentPackage.creditsLeft: Double get() = (totalLessons - usedCredits).coerceAtLeast(0.0)

/** "1", "1.5" - credits are counted in halves at most. */
fun formatCredits(credits: Double): String =
    if (credits % 1.0 == 0.0) credits.toInt().toString() else String.format(Locale.getDefault(), "%.1f", credits)

/** True when a lesson on [day] may still take a credit from this package. */
fun StudentPackage.canCover(day: Long): Boolean =
    active && (invalidFromEpochDay == null || day < invalidFromEpochDay)

/** Used by the student editor before saving. */
data class SlotDraft(val day: Int, val start: Int, val duration: Int)

// ---------- helpers ----------

fun computeAmount(rate: Double, type: RateType, durationMinutes: Int, packageLessons: Int = 4): Double =
    round2(
        when (type) {
            RateType.PER_HOUR -> rate * durationMinutes / 60.0
            RateType.PER_LESSON -> rate
            RateType.PACKAGE -> if (packageLessons > 0) (rate / packageLessons) * (durationMinutes / 60.0) else rate
        }
    )

/** Epoch day of the Monday of the week that contains [epochDay] (1970-01-01 was a Thursday). */
fun mondayOf(epochDay: Long): Long = epochDay - Math.floorMod(epochDay + 3, 7L)

/** Default tariff for a lesson on [day]: walks the student's or family's tariff cycle week by week. */
fun defaultTariffFor(
    student: Student,
    day: Long,
    tariffs: List<Tariff>,
    familiesMap: Map<Long, Family>
): Tariff? {
    val fallback = tariffs.minByOrNull { it.id }
    val family = student.familyId?.let { familiesMap[it] }
    val cycleStr = family?.tariffCycle?.takeIf { it.isNotBlank() } ?: student.tariffCycle
    val startDay = family?.cycleStartEpochDay ?: student.cycleStartEpochDay

    val ids = cycleStr.split(",").mapNotNull { it.trim().toLongOrNull() }
    if (ids.isEmpty()) return fallback
    val weeks = Math.floorDiv(mondayOf(day) - mondayOf(startDay), 7L)
    val id = ids[Math.floorMod(weeks, ids.size.toLong()).toInt()]
    return tariffs.firstOrNull { it.id == id } ?: fallback
}

fun formatCurrency(amount: Double): String =
    String.format(Locale.getDefault(), "%.2f €", amount)

fun formatTime(minutes: Int): String {
    val normalizedMinutes = ((minutes % 1440) + 1440) % 1440
    return String.format(Locale.getDefault(), "%02d:%02d", normalizedMinutes / 60, normalizedMinutes % 60)
}

fun formatDateLabel(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()))

fun Lesson.startDateTime(): LocalDateTime =
    LocalDate.ofEpochDay(epochDay).atStartOfDay().plusMinutes(startMinutes.toLong())

fun Lesson.endDateTime(): LocalDateTime =
    startDateTime().plusMinutes(durationMinutes.toLong())
