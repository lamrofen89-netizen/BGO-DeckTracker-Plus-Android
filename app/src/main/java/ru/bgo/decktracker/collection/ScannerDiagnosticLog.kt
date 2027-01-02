package ru.bgo.decktracker.collection

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object ScannerDiagnosticLog {
    fun save(context: Context, content: String): String {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Saving to Downloads through MediaStore requires Android 10 or newer"
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "BGO_Collection_OCR_Log_$stamp.txt"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore could not create the OCR log")
        try {
            resolver.openOutputStream(uri)?.use {
                it.write(content.toByteArray(Charsets.UTF_8))
                it.flush()
            } ?: error("Could not open OCR log output stream")
            val published = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, published, null, null)
            return filename
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}
