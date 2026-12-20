package de.sprobst.laermwerk.export

import de.sprobst.laermwerk.data.Change
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.Series
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.time.ZoneId

private fun Double.finiteOrNull(): Double? = takeIf { it.isFinite() }

/**
 * JSON export with all fields. Serialized array columns (spectrum, block Leq, tonal bands, effects)
 * are embedded as real JSON structures, not as strings. Timestamps are ISO-8601 with offset.
 */
object JsonExporter {
    /** Version of the JSON layout; bump on any breaking change. */
    const val FORMAT_VERSION = 2

    /** Shipped in `exportInfo.note` so the file explains its own semantics. */
    const val EXPORT_NOTE =
        "status DRAFT = unbestätigter Entwurf, SAVED = bestätigt. " +
            "Pegel mit Suffix Dbfs sind rohe Werte ohne Kalibrieroffset; der Offset steht separat in calibrationOffsetDb. " +
            "purpose SPOT = Spontanmessung, nicht im Stufenvergleich. seriesId/seriesStep ordnen eine Messung einer Messreihe zu."

    private val json = Json {
        prettyPrint = true
        explicitNulls = true
        // Empty lists (series, changes) and null links stay visible, so the layout of format version 2 is stable.
        encodeDefaults = true
    }

    fun export(
        measurements: List<Measurement>,
        loudMarks: List<LoudMark>,
        appVersion: String,
        extras: ExportExtras = ExportExtras(),
        zone: ZoneId = ZoneId.systemDefault(),
        exportedAtMillis: Long = System.currentTimeMillis(),
        placeNames: Map<Long, String> = emptyMap(),
    ): String {
        val document = ExportDocument(
            exportInfo = ExportInfo(
                appVersion = appVersion,
                exportedAt = isoTime(exportedAtMillis, zone),
                formatVersion = FORMAT_VERSION,
                note = EXPORT_NOTE,
            ),
            measurements = measurements.map { it.toDto(zone, placeNames) },
            loudMarks = loudMarks.map { it.toDto(zone, placeNames) },
            series = extras.series.map { it.toDto(zone, placeNames) },
            changes = extras.changes.map { ChangeDto(it.id, isoTime(it.at, zone), it.text) },
        )
        return json.encodeToString(ExportDocument.serializer(), document)
    }

    fun parse(text: String): ExportDocument = json.decodeFromString(ExportDocument.serializer(), text)

    private fun Measurement.toDto(zone: ZoneId, placeNames: Map<Long, String>) = MeasurementDto(
        id = id,
        status = status.name,
        purpose = purpose.name,
        startedAt = isoTime(startedAt, zone),
        endedAt = isoTime(endedAt, zone),
        durationS = durationS.finiteOrNull(),
        placeId = placeId,
        placeName = placeNames[placeId],
        positionNote = positionNote,
        levelChosen = levelChosen.name,
        haStatus = haStatus.name,
        haLevelStart = haLevelStart,
        haLevelEnd = haLevelEnd,
        relVentStart = relVentStart?.finiteOrNull(),
        relVentEnd = relVentEnd?.finiteOrNull(),
        bypassStart = bypassStart,
        bypassEnd = bypassEnd,
        haLevelLastChanged = haLevelLastChanged?.let { isoTime(it, zone) },
        laeqDbfs = laeqDbfs.finiteOrNull(),
        lafmaxDbfs = lafmaxDbfs.finiteOrNull(),
        lafminDbfs = lafminDbfs.finiteOrNull(),
        l10Dbfs = l10Dbfs.finiteOrNull(),
        l90Dbfs = l90Dbfs.finiteOrNull(),
        l95Dbfs = l95Dbfs.finiteOrNull(),
        calibrationOffsetDb = calibrationOffsetDb?.finiteOrNull(),
        calibrationId = calibrationId,
        spectrumZ = json.parseToJsonElement(spectrumZJson),
        blockLeq = json.parseToJsonElement(blockLeqJson),
        peakHz = peakHz?.finiteOrNull(),
        peakProminenceDb = peakProminenceDb?.finiteOrNull(),
        tonalBands = json.parseToJsonElement(tonalBandsJson),
        floorLaeqDbfs = floorLaeqDbfs?.finiteOrNull(),
        flags = flags,
        audioSource = audioSource,
        sampleRate = sampleRate,
        encoding = encoding,
        effectiveBits = effectiveBits,
        effects = json.parseToJsonElement(effectsJson),
        deviceModel = deviceModel,
        appVersion = appVersion,
        note = note,
        seriesId = seriesId,
        seriesStep = seriesStep,
    )

    private fun Series.toDto(zone: ZoneId, placeNames: Map<Long, String>) = SeriesDto(
        id = id,
        placeId = placeId,
        placeName = placeNames[placeId],
        startedAt = isoTime(startedAt, zone),
        endedAt = endedAt?.let { isoTime(it, zone) },
        state = state.name,
        plan = json.parseToJsonElement(planJson),
        positionNote = positionNote,
        note = note,
    )

    private fun LoudMark.toDto(zone: ZoneId, placeNames: Map<Long, String>) = LoudMarkDto(
        id = id,
        at = isoTime(at, zone),
        placeId = placeId,
        placeName = placeId?.let { placeNames[it] },
        rating = rating,
        haStatus = haStatus.name,
        haLevel = haLevel,
        relVent = relVent,
        bypass = bypass,
        note = note,
        measurementId = measurementId,
        spotOutcome = spotOutcome,
    )
}

@Serializable
data class ExportDocument(
    val exportInfo: ExportInfo,
    val measurements: List<MeasurementDto>,
    val loudMarks: List<LoudMarkDto>,
    /** Format version 2; empty in older files. */
    val series: List<SeriesDto> = emptyList(),
    val changes: List<ChangeDto> = emptyList(),
)

/** Series and installation changes that go into the JSON export (format version 2). */
data class ExportExtras(val series: List<Series> = emptyList(), val changes: List<Change> = emptyList())

@Serializable
data class SeriesDto(
    val id: Long,
    val placeId: Long,
    val placeName: String?,
    val startedAt: String,
    val endedAt: String?,
    /** RUNNING, DONE or ABORTED. */
    val state: String,
    val plan: JsonElement,
    val positionNote: String?,
    val note: String?,
)

@Serializable
data class ChangeDto(val id: Long, val at: String, val text: String)

@Serializable
data class ExportInfo(
    val appVersion: String,
    /** ISO-8601 with offset, local zone at export time. */
    val exportedAt: String,
    val formatVersion: Int,
    val note: String,
)

@Serializable
data class MeasurementDto(
    val id: Long,
    /** DRAFT = unconfirmed, SAVED = confirmed. */
    val status: String,
    /** NORMAL, FLOOR (quiet reference) or CALIBRATION (pink noise). */
    val purpose: String,
    val startedAt: String,
    val endedAt: String,
    val durationS: Double?,
    val placeId: Long,
    /** Null if the place no longer exists. */
    val placeName: String?,
    val positionNote: String?,
    val levelChosen: String,
    val haStatus: String,
    val haLevelStart: String?,
    val haLevelEnd: String?,
    val relVentStart: Double?,
    val relVentEnd: Double?,
    val bypassStart: Boolean?,
    val bypassEnd: Boolean?,
    val haLevelLastChanged: String?,
    val laeqDbfs: Double?,
    val lafmaxDbfs: Double?,
    val lafminDbfs: Double?,
    val l10Dbfs: Double?,
    val l90Dbfs: Double?,
    val l95Dbfs: Double?,
    val calibrationOffsetDb: Double?,
    val calibrationId: Long?,
    /** Array over third-octave bands n = -16..10. */
    val spectrumZ: JsonElement,
    val blockLeq: JsonElement,
    val peakHz: Double?,
    val peakProminenceDb: Double?,
    val tonalBands: JsonElement,
    val floorLaeqDbfs: Double?,
    val flags: Int,
    val audioSource: String,
    val sampleRate: Int,
    val encoding: String,
    val effectiveBits: Int,
    val effects: JsonElement,
    val deviceModel: String,
    val appVersion: String,
    val note: String?,
    /** Format version 2: series membership; null for single measurements. */
    val seriesId: Long? = null,
    val seriesStep: Int? = null,
)

@Serializable
data class LoudMarkDto(
    val id: Long,
    val at: String,
    val placeId: Long?,
    /** Null if no place is set or the place no longer exists. */
    val placeName: String?,
    val rating: Int?,
    val haStatus: String,
    val haLevel: String?,
    val relVent: Double?,
    val bypass: Boolean?,
    val note: String?,
    /** Format version 2: the spot measurement started by this mark and its outcome. */
    val measurementId: Long? = null,
    val spotOutcome: String? = null,
)
