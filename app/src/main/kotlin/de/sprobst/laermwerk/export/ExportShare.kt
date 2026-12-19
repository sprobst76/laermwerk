package de.sprobst.laermwerk.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Writes export documents into the app cache and builds a share intent for them.
 * Files are only reachable through the FileProvider authority `<applicationId>.exports` (see manifest).
 */
object ExportShare {
    /** Subdirectory of `cacheDir`; must match `<cache-path>` in `res/xml/export_file_paths.xml`. */
    const val EXPORT_DIR = "exports"

    fun authority(context: Context): String = "${context.packageName}.exports"

    /** Writes [content] as UTF-8 bytes; BOM handling is up to the caller's content. */
    fun writeFile(context: Context, fileName: String, content: String): File {
        val dir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
        return File(dir, fileName).apply { writeBytes(content.toByteArray(Charsets.UTF_8)) }
    }

    /**
     * ACTION_SEND for one file, ACTION_SEND_MULTIPLE for several. Read permission is granted to the
     * receiving app via FLAG_GRANT_READ_URI_PERMISSION and ClipData. Callers wrap it in a chooser if wanted.
     */
    fun shareIntent(context: Context, files: List<File>): Intent {
        require(files.isNotEmpty()) { "nothing to share" }
        val uris = files.map { FileProvider.getUriForFile(context, authority(context), it) }
        val mimeTypes = files.map { mimeFor(it) }.distinct()
        val mime = mimeTypes.singleOrNull() ?: "*/*"

        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mime
        intent.clipData = ClipData.newRawUri(null, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return intent
    }

    internal fun mimeFor(file: File): String = when (file.extension.lowercase()) {
        "csv" -> "text/csv"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }
}
