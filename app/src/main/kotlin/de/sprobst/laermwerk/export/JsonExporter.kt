package de.sprobst.laermwerk.export

import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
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
    const val SCHEMA_VERSION = 1

    private val json = Json {
        prettyPrint = true
        explicitNulls = true
    }

    fun export(
        measurements: List<Measurement>,
        loudMarks: List<LoudMark>,
        zone: ZoneId = ZoneId.systemDefault(),
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): String {
        val document = ExportDocument(
            schemaVersion = SCHEMA_VERSION,
            exportedAt = isoTime(exportedAtMillis, zone),
            measurements = measurements.map { it.toDto(zone) },
            loudMarks = loudMarks.map { it.toDto(zone) },
        )
        return json.encodeToString(ExportDocument.serializer(), document)
    }

    fun parse(text: String): ExportDocument = json.decodeFromString(ExportDocument.serializer(), text)

    private fun Measurement.toDto(zone: ZoneId) = MeasurementDto(
        id = id,
        status = status.name,
        startedAt = isoTime(startedAt, zone),
        endedAt = isoTime(endedAt, zone),
        durationS = durationS.finiteOrNull(),
        placeId = placeId,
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
    )

    private fun LoudMark.toDto(zone: ZoneId) = LoudMarkDto(
        id = id,
        at = isoTime(at, zone),
        placeId = placeId,
        rating = rating,
        haStatus = haStatus.name,
        haLevel = haLevel,
        relVent = relVent,
        bypass = bypass,
        note = note,
    )
}

@Serializable
data class ExportDocument(
    val schemaVersion: Int,
    val exportedAt: String,
    val measurements: List<MeasurementDto>,
    val loudMarks: List<LoudMarkDto>,
)

@Serializable
data class MeasurementDto(
    val id: Long,
    val status: String,
    val startedAt: String,
    val endedAt: String,
    val durationS: Double?,
    val placeId: Long,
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
)

@Serializable
data class LoudMarkDto(
    val id: Long,
    val at: String,
    val placeId: Long?,
    val rating: Int?,
    val haStatus: String,
    val haLevel: String?,
    val relVent: Double?,
    val bypass: Boolean?,
    val note: String?,
)
