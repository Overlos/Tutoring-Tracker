package com.example.tutoringtracker.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Daily copy of the database into a folder the person picked; the newest [KEEP] copies are kept. */
object AutoBackup {
    private const val PREFS = "settings"
    private const val KEY_FOLDER = "backupFolder"
    private const val KEY_LAST = "backupLastDay"
    private const val KEEP = 7
    private val OUR_FILE = Regex("""tutoring-tracker-auto-\d{4}-\d{2}-\d{2}.*\.db""")

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun folder(context: Context): Uri? = prefs(context).getString(KEY_FOLDER, null)?.let { Uri.parse(it) }

    /** Epoch day of the last successful copy, or 0. */
    fun lastDay(context: Context): Long = prefs(context).getLong(KEY_LAST, 0L)

    fun setFolder(context: Context, uri: Uri?) {
        prefs(context).edit().putString(KEY_FOLDER, uri?.toString()).putLong(KEY_LAST, 0L).apply()
    }

    /** True when a folder is set and today's copy has not been made yet. */
    fun isDue(context: Context): Boolean = folder(context) != null && lastDay(context) < LocalDate.now().toEpochDay()

    /** Returns false when no folder was chosen or it can no longer be written. */
    suspend fun run(context: Context): Boolean = withContext(Dispatchers.IO) { copy(context) }

    private suspend fun copy(context: Context): Boolean {
        val tree = folder(context) ?: return false
        return try {
            // An empty database is never copied: after "delete all data" it would push the good copies out.
            if (AppDatabase.get(context).dao().studentsNow().isEmpty()) return true
            val resolver = context.contentResolver
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            val existing = mutableListOf<Pair<String, Uri>>()
            resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)
                    if (OUR_FILE.matches(name)) {
                        existing.add(name to DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(1)))
                    }
                }
            }

            val name = "tutoring-tracker-auto-${LocalDate.now()}.db"
            val today = existing.firstOrNull { it.first == name }?.second
            val target = today ?: DocumentsContract.createDocument(
                resolver, DocumentsContract.buildDocumentUriUsingTree(tree, treeId), "application/octet-stream", name
            ) ?: return false

            if (!BackupManager.export(context, target)) {
                if (today == null) DocumentsContract.deleteDocument(resolver, target)
                return false
            }
            prefs(context).edit().putLong(KEY_LAST, LocalDate.now().toEpochDay()).apply()
            existing.filter { it.first != name }.sortedByDescending { it.first }.drop(KEEP - 1)
                .forEach { DocumentsContract.deleteDocument(resolver, it.second) }
            true
        } catch (_: Exception) {
            false
        }
    }
}
