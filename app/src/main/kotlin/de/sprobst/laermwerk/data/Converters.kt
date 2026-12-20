package de.sprobst.laermwerk.data

import androidx.room.TypeConverter

/** Stores enums by their name, so the database stays readable and independent of ordinal order. */
class Converters {
    @TypeConverter
    fun measurementStatusToString(value: MeasurementStatus): String = value.name

    @TypeConverter
    fun stringToMeasurementStatus(value: String): MeasurementStatus = MeasurementStatus.valueOf(value)

    @TypeConverter
    fun haStatusToString(value: HaStatus): String = value.name

    @TypeConverter
    fun stringToHaStatus(value: String): HaStatus = HaStatus.valueOf(value)

    @TypeConverter
    fun noiseLevelToString(value: NoiseLevel): String = value.name

    @TypeConverter
    fun stringToNoiseLevel(value: String): NoiseLevel = NoiseLevel.valueOf(value)

    @TypeConverter
    fun calibrationMethodToString(value: CalibrationMethod): String = value.name

    @TypeConverter
    fun stringToCalibrationMethod(value: String): CalibrationMethod = CalibrationMethod.valueOf(value)

    @TypeConverter
    fun measurementPurposeToString(value: MeasurementPurpose): String = value.name

    @TypeConverter
    fun stringToMeasurementPurpose(value: String): MeasurementPurpose = MeasurementPurpose.valueOf(value)

    @TypeConverter
    fun seriesStateToString(value: SeriesState): String = value.name

    @TypeConverter
    fun stringToSeriesState(value: String): SeriesState = SeriesState.valueOf(value)
}
