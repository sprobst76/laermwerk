package de.sprobst.laermwerk.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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

    /**
     * Writes the complete export (measurements CSV, loud marks CSV, JSON with both) and returns the
     * share intent for the three files. Older export files are removed first so the cache stays small.
     */
    fun exportAll(
        context: Context,
        measurements: List<Measurement>,
        loudMarks: List<LoudMark>,
        placeNames: Map<Long, String> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        extras: ExportExtras = ExportExtras(),
    ): Intent {
        File(context.cacheDir, EXPORT_DIR).listFiles()?.forEach { it.delete() }
        val files = buildDocuments(context, measurements, loudMarks, placeNames, nowMillis, zone, extras)
            .map { writeFile(context, it.name, it.content) }
        return shareIntent(context, files)
    }

    /** The three export documents (names carry the timestamp); shared by share-sheet and Downloads export. */
    fun buildDocuments(
        context: Context,
        measurements: List<Measurement>,
        loudMarks: List<LoudMark>,
        placeNames: Map<Long, String> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        extras: ExportExtras = ExportExtras(),
    ): List<ExportFile> {
        val stamp = FILE_STAMP.format(Instant.ofEpochMilli(nowMillis).atZone(zone))
        return listOf(
            ExportFile("laermwerk-messungen-$stamp.csv", CsvExporter.measurements(measurements, zone, placeNames)),
            ExportFile("laermwerk-markierungen-$stamp.csv", CsvExporter.loudMarks(loudMarks, zone, placeNames)),
            ExportFile(
                "laermwerk-$stamp.json",
                JsonExporter.export(
                    measurements = measurements,
                    loudMarks = loudMarks,
                    appVersion = appVersionName(context),
                    extras = extras,
                    zone = zone,
                    exportedAtMillis = nowMillis,
                    placeNames = placeNames,
                ),
            ),
        )
    }

    private fun appVersionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "unknown"

    /** File stamp `yyyyMMdd-HHmmss` contains the date (e.g. `laermwerk-messungen-20261219-210405.csv`). */
    private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    internal fun mimeFor(file: File): String = mimeForName(file.name)

    internal fun mimeForName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "csv" -> "text/csv"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }
}
