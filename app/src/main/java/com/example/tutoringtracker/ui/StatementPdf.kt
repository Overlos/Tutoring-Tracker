package com.example.tutoringtracker.ui

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File

/**
 * Writes the statement lines to an A4 PDF (as many pages as needed) in the cache folder and opens the
 * share sheet. The first line is the title. Files are shared through FileProvider (see the manifest).
 */
fun shareStatementPdf(context: Context, studentName: String, lines: List<String>) {
    val pageWidth = 595
    val pageHeight = 842
    val margin = 48f
    val bodyPaint = Paint().apply { textSize = 12f; isAntiAlias = true }
    val titlePaint = Paint().apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
    val lineHeight = 20f

    val doc = PdfDocument()
    var pageNumber = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var y = margin + 18f

    lines.forEachIndexed { index, text ->
        val paint = if (index == 0) titlePaint else bodyPaint
        // Break long lines so they never run off the page.
        val maxChars = if (index == 0) 48 else 80
        text.chunked(maxChars).forEach { chunk ->
            if ((y > pageHeight - margin)) {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                y = margin + 18f
            }
            page.canvas.drawText(chunk, margin, y, paint)
            y += if (index == 0) lineHeight + 10f else lineHeight
        }
    }
    doc.finishPage(page)

    val dir = File(context.cacheDir, "statements").apply { mkdirs() }
    val safeName = studentName.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "statement" }
    val file = File(dir, "statement_$safeName.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}
