package de.sprobst.laermwerk.export

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import java.io.IOException
import java.time.ZoneId

/** One export file: [name] includes the timestamp, [content] is written as UTF-8. */
data class ExportFile(val name: String, val content: String)

/** Target for "save to Downloads"; a fake in tests, [MediaStoreDownloadsWriter] on the device. */
fun interface DownloadsWriter {
    /** Writes one document and returns the name it was stored under; throws [IOException] on failure. */
    @Throws(IOException::class)
    fun write(fileName: String, mimeType: String, content: ByteArray): String
}

/**
 * Writes into `Download/Laermwerk` through MediaStore (API 29+, no storage permission needed).
 * MediaStore never overwrites an existing entry of the same name: it appends " (1)" etc. on insert.
 * IS_PENDING hides the file until its content is complete; failed entries are removed again.
 */
class MediaStoreDownloadsWriter(private val resolver: ContentResolver) : DownloadsWriter {
    override fun write(fileName: String, mimeType: String, content: ByteArray): String {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = try {
            resolver.insert(collection, values)
        } catch (e: RuntimeException) {
            throw IOException("insert failed", e)
        } ?: throw IOException("insert returned null")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("no output stream")
            out.use { it.write(content) }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw if (e is IOException) e else IOException("write failed", e)
        }
        return resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: fileName
    }

    companion object {
        const val RELATIVE_PATH = "Download/Laermwerk"
        const val DISPLAY_FOLDER = "Download/Laermwerk"
    }
}

object ExportDownloads {
    /**
     * Saves the complete export (same three documents as the share export) via [writer].
     * Returns the number of saved files, or the failure; never throws.
     */
    fun saveAll(
        context: Context,
        writer: DownloadsWriter,
        measurements: List<Measurement>,
        loudMarks: List<LoudMark>,
        placeNames: Map<Long, String> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        extras: ExportExtras = ExportExtras(),
    ): Result<Int> = runCatching {
        val docs = ExportShare.buildDocuments(context, measurements, loudMarks, placeNames, nowMillis, zone, extras)
        docs.forEach { writer.write(it.name, ExportShare.mimeForName(it.name), it.content.toByteArray(Charsets.UTF_8)) }
        docs.size
    }
}
