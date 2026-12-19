package de.sprobst.laermwerk.export

import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * CSV export: `;` separator, decimal comma, ISO-8601 timestamps, UTF-8 with BOM (opens cleanly in
 * spreadsheet apps with German locale). Measurements and loud marks are separate documents because
 * their columns differ. Header names are the entity field names, so they stay stable.
 */
object CsvExporter {
    const val BOM = "\uFEFF"
    private const val NEWLINE = "\r\n"

    val MEASUREMENT_HEADER: List<String> = listOf(
        "id", "status", "startedAt", "endedAt", "durationS", "placeId", "positionNote",
        "levelChosen", "haStatus", "haLevelStart", "haLevelEnd", "relVentStart", "relVentEnd",
        "bypassStart", "bypassEnd", "haLevelLastChanged", "laeqDbfs", "lafmaxDbfs", "lafminDbfs",
        "l10Dbfs", "l90Dbfs", "l95Dbfs", "calibrationOffsetDb", "calibrationId", "spectrumZJson",
        "blockLeqJson", "peakHz", "peakProminenceDb", "tonalBandsJson", "floorLaeqDbfs", "flags",
        "audioSource", "sampleRate", "encoding", "effectiveBits", "effectsJson", "deviceModel",
        "appVersion", "note",
    )

    val LOUD_MARK_HEADER: List<String> = listOf(
        "id", "at", "placeId", "rating", "haStatus", "haLevel", "relVent", "bypass", "note",
    )

    fun measurements(rows: List<Measurement>, zone: ZoneId = ZoneId.systemDefault()): String =
        document(MEASUREMENT_HEADER, rows.map { measurementRow(it, zone) })

    fun loudMarks(rows: List<LoudMark>, zone: ZoneId = ZoneId.systemDefault()): String =
        document(LOUD_MARK_HEADER, rows.map { loudMarkRow(it, zone) })

    private fun document(header: List<String>, rows: List<List<String>>): String = buildString {
        append(BOM)
        append(header.joinToString(SEPARATOR))
        append(NEWLINE)
        for (row in rows) {
            append(row.joinToString(SEPARATOR) { escape(it) })
            append(NEWLINE)
        }
    }

    private const val SEPARATOR = ";"

    private fun measurementRow(m: Measurement, zone: ZoneId): List<String> = listOf(
        m.id.toString(),
        m.status.name,
        time(m.startedAt, zone),
        time(m.endedAt, zone),
        num(m.durationS),
        m.placeId.toString(),
        plain(m.positionNote),
        m.levelChosen.name,
        m.haStatus.name,
        plain(m.haLevelStart),
        plain(m.haLevelEnd),
        num(m.relVentStart),
        num(m.relVentEnd),
        plain(m.bypassStart),
        plain(m.bypassEnd),
        m.haLevelLastChanged?.let { time(it, zone) }.orEmpty(),
        num(m.laeqDbfs),
        num(m.lafmaxDbfs),
        num(m.lafminDbfs),
        num(m.l10Dbfs),
        num(m.l90Dbfs),
        num(m.l95Dbfs),
        num(m.calibrationOffsetDb),
        plain(m.calibrationId),
        m.spectrumZJson,
        m.blockLeqJson,
        num(m.peakHz),
        num(m.peakProminenceDb),
        m.tonalBandsJson,
        num(m.floorLaeqDbfs),
        m.flags.toString(),
        m.audioSource,
        m.sampleRate.toString(),
        m.encoding,
        m.effectiveBits.toString(),
        m.effectsJson,
        m.deviceModel,
        m.appVersion,
        plain(m.note),
    )

    private fun loudMarkRow(l: LoudMark, zone: ZoneId): List<String> = listOf(
        l.id.toString(),
        time(l.at, zone),
        plain(l.placeId),
        plain(l.rating),
        l.haStatus.name,
        plain(l.haLevel),
        num(l.relVent),
        plain(l.bypass),
        plain(l.note),
    )

    /** Quotes a cell that contains the separator, quotes or line breaks; doubles embedded quotes. */
    internal fun escape(cell: String): String =
        if (cell.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + cell.replace("\"", "\"\"") + "\""
        } else {
            cell
        }

    /** Decimal comma, plain notation (no exponent), exact shortest repr of the double. Null/NaN -> empty. */
    internal fun num(value: Double?): String =
        if (value == null || !value.isFinite()) {
            ""
        } else {
            BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', ',')
        }

    private fun plain(value: Any?): String = value?.toString().orEmpty()

    private fun time(epochMillis: Long, zone: ZoneId): String = isoTime(epochMillis, zone)
}

/** ISO-8601 with offset, e.g. `2026-12-19T21:04:05.123+01:00`. Shared by the CSV and JSON exporters. */
internal fun isoTime(epochMillis: Long, zone: ZoneId): String =
    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(epochMillis).atZone(zone))
