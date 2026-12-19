package de.sprobst.laermwerk.dsp.analysis

/**
 * Validity flags of a measurement (plan 2.4.6), stored as a bit mask (`Measurement.flags`).
 *
 * Bit positions are persisted: never reorder or reuse them, only append.
 * [rejecting] flags make a measurement invalid; the others are warnings.
 *
 * Set by [MeasurementAnalyzer]: [CLIPPED], [DIGITAL_SILENCE], [NEAR_FLOOR], [NO_FLOOR_REFERENCE], [UNSTABLE],
 * and [CAPTURE_ERROR] for non-finite (NaN/Inf) float samples (anywhere, including the discard period).
 * Set by the app: [SILENCED], [OVERRUN], [CAPTURE_ERROR], [ABORTED], [HA_LEVEL_CHANGED], [HA_UNKNOWN],
 * [LEVEL_RECENTLY_CHANGED], [UNCALIBRATED].
 */
enum class ValidityFlag(val bitIndex: Int, val rejecting: Boolean) {
    CLIPPED(0, true),
    DIGITAL_SILENCE(1, true),
    SILENCED(2, true),
    OVERRUN(3, true),
    CAPTURE_ERROR(4, true),
    ABORTED(5, true),
    NEAR_FLOOR(8, false),
    NO_FLOOR_REFERENCE(9, false),
    UNSTABLE(10, false),
    HA_LEVEL_CHANGED(11, false),
    HA_UNKNOWN(12, false),
    LEVEL_RECENTLY_CHANGED(13, false),
    UNCALIBRATED(14, false);

    val mask: Int get() = 1 shl bitIndex
}

/** Helpers for the flag bit mask. */
object Validity {

    /** Mask of all rejecting flags. */
    val REJECTION_MASK: Int = ValidityFlag.entries.filter { it.rejecting }.fold(0) { m, f -> m or f.mask }

    /** Mask of all warning flags. */
    val WARNING_MASK: Int = ValidityFlag.entries.filter { !it.rejecting }.fold(0) { m, f -> m or f.mask }

    fun maskOf(vararg flags: ValidityFlag): Int = flags.fold(0) { m, f -> m or f.mask }

    fun maskOf(flags: Collection<ValidityFlag>): Int = flags.fold(0) { m, f -> m or f.mask }

    fun has(flags: Int, flag: ValidityFlag): Boolean = flags and flag.mask != 0

    /** True if any rejecting flag is set. */
    fun isRejected(flags: Int): Boolean = flags and REJECTION_MASK != 0

    /** Decodes a mask into its flags (unknown bits are ignored). */
    fun decode(flags: Int): Set<ValidityFlag> = ValidityFlag.entries.filterTo(LinkedHashSet()) { has(flags, it) }
}
