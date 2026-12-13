package com.example.tutoringtracker.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.example.tutoringtracker.notif.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Backup export / import. Import never touches the live database until the picked file has been
 * fully validated on a staging copy, runs under the repository write lock, and rolls back on any failure.
 */
object BackupManager {

    private const val SQLITE_MAGIC = "SQLite format 3\u0000"
    private val REQUIRED_TABLES = listOf("Student", "Lesson", "Tariff", "PaymentLog", "StudentPackage")

    suspend fun export(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            Repository.withWriteLock {
                // The newest changes live in the -wal file until a checkpoint: a backup without one would miss them.
                if (!checkpoint(context)) return@withWriteLock false
                val dbFile = context.getDatabasePath(AppDatabase.FILE_NAME)
                if (!dbFile.exists()) return@withWriteLock false
                // "wt" truncates: overwriting a larger old backup must not leave its tail behind.
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: return@withWriteLock false
                out.use { o -> dbFile.inputStream().use { it.copyTo(o) } }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Moves everything from the write-ahead log into the database file. The cursor must be read: Android
     * only executes the PRAGMA when the first row is fetched. Returns false when readers kept it busy.
     */
    private fun checkpoint(context: Context): Boolean =
        AppDatabase.get(context).openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
            !c.moveToFirst() || c.getInt(0) == 0
        }

    /** Throws with a technical message when the file is not an acceptable backup. */
    private fun validate(file: File) {
        val header = ByteArray(16)
        file.inputStream().use { if (it.read(header) < 16) error("File too small") }
        if (String(header, Charsets.ISO_8859_1) != SQLITE_MAGIC) error("Not a SQLite file")

        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val version = db.rawQuery("PRAGMA user_version", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            if (version < AppDatabase.MIN_SUPPORTED_VERSION) error("Backup schema v$version is too old")
            if (version > AppDatabase.VERSION) error("Backup comes from a newer app (v$version)")
            val integrity = db.rawQuery("PRAGMA integrity_check", null).use { c -> if (c.moveToFirst()) c.getString(0) else "?" }
            if (integrity != "ok") error("Integrity check failed: $integrity")
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
            REQUIRED_TABLES.firstOrNull { it !in tables }?.let { error("Missing table $it") }
        } finally {
            db.close()
        }
    }

    /**
     * Replaces the database with the file at [uri]. On success the caller must create a fresh Repository
     * (the old one pointed at a closed database).
     */
    suspend fun import(context: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "import_staging.db")
        val rollback = File(context.cacheDir, "import_rollback.db")
        val dbFile = context.getDatabasePath(AppDatabase.FILE_NAME)
        val wal = File(dbFile.path + "-wal")
        val shm = File(dbFile.path + "-shm")
        runCatching {
            // 1. Copy to staging and validate: the live data is still untouched here.
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open file")
            input.use { i -> staging.outputStream().use { i.copyTo(it) } }
            validate(staging)

            Repository.withWriteLock {
                // 2. Make the live file self-contained and keep a rollback copy. Reminders of the old
                //    lessons are cancelled: their ids mean different lessons in the imported data.
                try {
                    AppDatabase.get(context).dao().allScheduled().forEach { NotificationHelper.cancel(context, it.id) }
                    checkpoint(context)
                } catch (_: Exception) {}
                AppDatabase.resetInstance(context)
                if (dbFile.exists()) dbFile.copyTo(rollback, overwrite = true)
                try {
                    // 3. Swap, then let Room open it (runs migrations, checks the schema identity).
                    staging.copyTo(dbFile, overwrite = true)
                    wal.delete(); shm.delete()
                    AppDatabase.get(context).openHelper.writableDatabase.query("SELECT count(*) FROM Student").close()
                } catch (e: Exception) {
                    AppDatabase.resetInstance(context)
                    if (rollback.exists()) rollback.copyTo(dbFile, overwrite = true)
                    wal.delete(); shm.delete()
                    throw e
                }
            }
        }.also {
            staging.delete()
            rollback.delete()
        }
    }
}
