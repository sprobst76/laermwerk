package de.sprobst.laermwerk.data

/** Lifecycle of a measurement: DRAFT is written when the measurement ends, SAVED after user confirmation. */
enum class MeasurementStatus { DRAFT, SAVED }

/** Result of reading the Home Assistant state at start/end of a measurement (plan 2.5). */
enum class HaStatus { OK, UNKNOWN, UNAUTHORIZED, TIMEOUT, UNREACHABLE, DISABLED }

/** Noise level the user chose for a measurement (HA level mapping, plan 2.7). */
enum class NoiseLevel { OFF, REDUCED, NORMAL, PARTY }

/** How a calibration offset was determined (plan 2.5, T17). */
enum class CalibrationMethod { CLASS2_METER, REFERENCE_APP }
