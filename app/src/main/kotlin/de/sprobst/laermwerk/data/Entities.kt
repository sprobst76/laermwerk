package de.sprobst.laermwerk.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Timestamps are epoch milliseconds. `*Json` columns hold serialized arrays (spectrum, block Leq, ...)
 * and are only parsed by the export/UI layers.
 */
@Entity(
    tableName = "measurement",
    foreignKeys = [
        ForeignKey(
            entity = Place::class,
            parentColumns = ["id"],
            childColumns = ["placeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("placeId"), Index("startedAt"), Index("seriesId")],
)
data class Measurement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val status: MeasurementStatus,
    val startedAt: Long,
    val endedAt: Long,
    /** Effective duration in seconds (after silencing/overrun handling). */
    val durationS: Double,
    val placeId: Long,
    val positionNote: String?,
    val levelChosen: NoiseLevel,
    val haStatus: HaStatus,
    val haLevelStart: String?,
    val haLevelEnd: String?,
    val relVentStart: Double?,
    val relVentEnd: Double?,
    val bypassStart: Boolean?,
    val bypassEnd: Boolean?,
    val haLevelLastChanged: Long?,
    val laeqDbfs: Double,
    val lafmaxDbfs: Double,
    val lafminDbfs: Double,
    val l10Dbfs: Double,
    val l90Dbfs: Double,
    val l95Dbfs: Double,
    val calibrationOffsetDb: Double?,
    val calibrationId: Long?,
    val spectrumZJson: String,
    val blockLeqJson: String,
    val peakHz: Double?,
    val peakProminenceDb: Double?,
    val tonalBandsJson: String,
    val floorLaeqDbfs: Double?,
    /** Bit mask of validity flags (plan 2.4.6). */
    val flags: Int,
    val audioSource: String,
    val sampleRate: Int,
    val encoding: String,
    val effectiveBits: Int,
    val effectsJson: String,
    val deviceModel: String,
    val appVersion: String,
    val note: String?,
    /** Why this was measured; rows from before schema v2 default to NORMAL (R2 M1). */
    @ColumnInfo(defaultValue = "NORMAL") val purpose: MeasurementPurpose = MeasurementPurpose.NORMAL,
    /** Schema v3 (K2): the measurement series this belongs to, and its position in the plan. No FK on purpose. */
    val seriesId: Long? = null,
    val seriesStep: Int? = null,
)

@Entity(
    tableName = "loud_mark",
    foreignKeys = [
        ForeignKey(
            entity = Place::class,
            parentColumns = ["id"],
            childColumns = ["placeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("placeId"), Index("at"), Index("measurementId")],
)
data class LoudMark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val placeId: Long?,
    /** Subjective rating 1..5, validated in [LoudMarkRepository]. */
    val rating: Int?,
    val haStatus: HaStatus,
    val haLevel: String?,
    val relVent: Double?,
    val bypass: Boolean?,
    val note: String?,
    /** Schema v3 (K4): the 30 s spot measurement started by this mark, and how that went. */
    val measurementId: Long? = null,
    val spotOutcome: String? = null,
)

@Entity(tableName = "place")
data class Place(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val builtIn: Boolean,
)

@Entity(
    tableName = "calibration",
    indices = [Index("audioSource", "sampleRate", "encoding", "active")],
)
data class Calibration(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val audioSource: String,
    val sampleRate: Int,
    val encoding: String,
    val offsetDb: Double,
    val method: CalibrationMethod,
    /** Reference level in dB(A) that the offset was derived from. */
    val reference: Double,
    val at: Long,
    val active: Boolean,
    /** Schema v3 (D1 A.4): provenance and uncertainty of the calibration; all optional. */
    val referenceDevice: String? = null,
    val signal: String? = null,
    val positionNote: String? = null,
    val runs: Int? = null,
    val offsetSpreadDb: Double? = null,
    val uncertaintyDb: Double? = null,
    val validFromDbA: Double? = null,
    val validToDbA: Double? = null,
    val osBuild: String? = null,
    val appVersion: String? = null,
    val bandOffsetsJson: String? = null,
    val controlSourceDbfs: Double? = null,
)

@Entity(
    tableName = "system_floor",
    indices = [Index("audioSource", "sampleRate", "encoding", "at")],
)
data class SystemFloor(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val audioSource: String,
    val sampleRate: Int,
    val encoding: String,
    val laeqDbfs: Double,
    val spectrumZJson: String,
    val at: Long,
    val measurementId: Long,
)

/** Schema v3 (K2): a guided measurement series at one place; progress derives from [planJson] and the measurements. */
@Entity(
    tableName = "series",
    foreignKeys = [
        ForeignKey(
            entity = Place::class,
            parentColumns = ["id"],
            childColumns = ["placeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("placeId"), Index("startedAt")],
)
data class Series(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val placeId: Long,
    val startedAt: Long,
    val endedAt: Long?,
    val state: SeriesState,
    val planJson: String,
    val positionNote: String?,
    val note: String?,
)

/** Schema v3 (K3b): a dated change to the installation (before/after comparison). */
@Entity(tableName = "change")
data class Change(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val text: String,
)
