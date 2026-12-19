package de.sprobst.laermwerk.audio

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** State of one pre-processing effect after we tried to disable it (plan 2.3 step 3). */
@Serializable
data class EffectState(
    val available: Boolean,
    val created: Boolean = false,
    /** `getEnabled()` after `setEnabled(false)`; null if not created. */
    val enabledAfterDisable: Boolean? = null,
    val error: String? = null,
)

/** Descriptor of an effect reported by `AudioRecordingConfiguration`. */
@Serializable
data class EffectInfo(val name: String, val type: String, val implementor: String)

/** Format as reported by `AudioRecordingConfiguration.getFormat()/getClientFormat()`. */
@Serializable
data class FormatInfo(val sampleRate: Int, val encoding: Int, val channelMask: Int)

/** Everything we know about the capture setup; stored as `effectsJson` on a measurement. */
@Serializable
data class EffectsReport(
    val source: String,
    val unprocessedProperty: String?,
    val sampleRate: Int,
    val encoding: String,
    val bufferBytes: Int,
    val agc: EffectState,
    val ns: EffectState,
    val aec: EffectState,
    /** Null if `getActiveRecordingConfiguration()` was unavailable. */
    val clientEffects: List<EffectInfo>? = null,
    val deviceEffects: List<EffectInfo>? = null,
    val deviceFormat: FormatInfo? = null,
    val clientFormat: FormatInfo? = null,
    val inputDeviceType: Int? = null,
    val inputDeviceName: String? = null,
    val silencedAtStart: Boolean? = null,
) {
    fun toJson(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val JSON = Json { encodeDefaults = true }
        fun fromJson(json: String): EffectsReport = JSON.decodeFromString(serializer(), json)
    }
}
