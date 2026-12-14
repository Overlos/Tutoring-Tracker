package com.example.tutoringtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Tariff::class, Family::class, Student::class, WeeklySlot::class, Lesson::class, AdvancePayment::class, Holiday::class, StudentDebit::class, PaymentLog::class, StudentPackage::class, DeletedSlotLesson::class, TeacherHoliday::class, AppSetting::class],
    version = AppDatabase.VERSION,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        const val VERSION = 16
        /** Oldest schema a migration path exists for (also used to validate imported backups). */
        const val MIN_SUPPORTED_VERSION = 8
        const val FILE_NAME = "tutoring_tracker.db"

        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: build(context.applicationContext).also { INSTANCE = it }
        }

        private fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, FILE_NAME)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        DefaultTariffs.build(context).forEach { t ->
                            db.execSQL(
                                "INSERT INTO Tariff (name, amount, type, packageLessons) VALUES (?, ?, ?, ?)",
                                arrayOf<Any?>(t.name, t.amount, t.type.name, t.packageLessons)
                            )
                        }
                    }
                })
                .addMigrations(migration8to9(context), migration9to10(), migration10to11(), migration11to12(), migration12to13(), migration13to14(), migration14to15(), migration15to16())
                // Only truly ancient development schemas may be wiped. A newer or unknown version now fails
                // loudly instead of silently erasing the user's data.
                .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5, 6, 7)
                .build()

        private fun migration8to9(context: Context) = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Lesson ADD COLUMN packageId INTEGER")
                DefaultTariffs.build(context).forEach { t ->
                    db.execSQL(
                        "INSERT INTO Tariff (name, amount, type, packageLessons) " +
                            "SELECT ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM Tariff WHERE type = ? AND amount = ?)",
                        arrayOf<Any?>(t.name, t.amount, t.type.name, t.packageLessons, t.type.name, t.amount)
                    )
                }
            }
        }

        private fun migration9to10() = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Lesson ADD COLUMN amountPaid REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE Lesson ADD COLUMN creditPaid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE Lesson ADD COLUMN creditApplied REAL NOT NULL DEFAULT 0.0")
            }
        }

        /** v11: a package can be declared "not valid anymore" from a given day. */
        private fun migration10to11() = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE StudentPackage ADD COLUMN invalidFromEpochDay INTEGER")
            }
        }

        /** v12: PaymentLog loses its cascade FK (history survives student deletion), gains lessonId + studentName. */
        private fun migration11to12() = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE PaymentLog_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, studentId INTEGER NOT NULL, " +
                        "familyId INTEGER, amount REAL NOT NULL, epochDay INTEGER NOT NULL, description TEXT NOT NULL, " +
                        "lessonId INTEGER, studentName TEXT NOT NULL)"
                )
                db.execSQL(
                    "INSERT INTO PaymentLog_new (id, studentId, familyId, amount, epochDay, description, lessonId, studentName) " +
                        "SELECT p.id, p.studentId, p.familyId, p.amount, p.epochDay, p.description, NULL, " +
                        "COALESCE((SELECT s.name FROM Student s WHERE s.id = p.studentId), '') FROM PaymentLog p"
                )
                db.execSQL("DROP TABLE PaymentLog")
                db.execSQL("ALTER TABLE PaymentLog_new RENAME TO PaymentLog")
                db.execSQL("CREATE INDEX index_PaymentLog_studentId ON PaymentLog (studentId)")
                db.execSQL("CREATE INDEX index_PaymentLog_lessonId ON PaymentLog (lessonId)")
            }
        }

        /** v13: activeCycle flag for Student and Family. */
        private fun migration12to13() = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Student ADD COLUMN activeCycle INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE Family ADD COLUMN activeCycle INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * v14: hand-picked lesson prices are remembered, deleted weekly lessons stay deleted, and two kinds of
         * inconsistent lesson rows left by earlier versions are repaired (bookkeeping only, no money changes).
         */
        private fun migration13to14() = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Lesson ADD COLUMN priceLocked INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS DeletedSlotLesson (studentId INTEGER NOT NULL, epochDay INTEGER NOT NULL, " +
                        "startMinutes INTEGER NOT NULL, PRIMARY KEY(studentId, epochDay, startMinutes))"
                )
                // Paid outside a package but with no amount recorded: record the amount.
                db.execSQL(
                    "UPDATE Lesson SET amountPaid = amountDue WHERE status = 'DONE' AND paid = 1 " +
                        "AND packageId IS NULL AND amountPaid <= 0 AND creditApplied <= 0"
                )
                // Fully received but flagged unpaid.
                db.execSQL(
                    "UPDATE Lesson SET paid = 1 WHERE status = 'DONE' AND paid = 0 AND packageId IS NULL " +
                        "AND amountDue > 0 AND amountPaid >= amountDue"
                )
            }
        }

        private fun migration14to15() = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Lesson ADD COLUMN credits REAL NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE Lesson ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE Student ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE StudentPackage ADD COLUMN usedCredits REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE StudentPackage ADD COLUMN creditApplied REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE StudentPackage ADD COLUMN cashPaid REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE StudentDebit ADD COLUMN creditApplied REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE StudentDebit ADD COLUMN cashPaid REAL NOT NULL DEFAULT 0")
                db.execSQL("UPDATE StudentPackage SET usedCredits = usedLessons")
                // Money is kept to the cent: clear any rounding drift left by earlier versions.
                db.execSQL(
                    "UPDATE Lesson SET rateAmount = ROUND(rateAmount, 2), amountDue = ROUND(amountDue, 2), " +
                        "amountPaid = ROUND(amountPaid, 2), creditApplied = ROUND(creditApplied, 2)"
                )
                db.execSQL("UPDATE Tariff SET amount = ROUND(amount, 2)")
                db.execSQL("UPDATE StudentPackage SET totalPaid = ROUND(totalPaid, 2)")
                db.execSQL("UPDATE StudentDebit SET amount = ROUND(amount, 2)")
                db.execSQL("UPDATE AdvancePayment SET amount = ROUND(amount, 2)")
                db.execSQL("UPDATE PaymentLog SET amount = ROUND(amount, 2)")
            }
        }

        /** v16: the tutor's own time off, and settings kept with the data. */
        private fun migration15to16() = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS TeacherHoliday (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "startEpochDay INTEGER NOT NULL, endEpochDay INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS AppSetting (name TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(name))"
                )
            }
        }

        fun resetInstance(context: Context) {
            synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (_: Exception) {}
                INSTANCE = null
            }
        }
    }
}
