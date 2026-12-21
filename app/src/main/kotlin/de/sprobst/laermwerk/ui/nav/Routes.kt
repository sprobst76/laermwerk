package de.sprobst.laermwerk.ui.nav

import kotlinx.serialization.Serializable

/** Typed navigation routes (Navigation Compose with kotlinx.serialization). */
@Serializable object HomeRoute
@Serializable object MeasureSetupRoute
@Serializable object MeasuringRoute
@Serializable data class ResultRoute(val id: Long)
@Serializable object DraftsRoute
@Serializable object HistoryRoute
@Serializable object SeriesSetupRoute
@Serializable data class SeriesRoute(val id: Long)
@Serializable object CompareRoute
@Serializable object LoudMarkRoute
@Serializable object CalibrationRoute
@Serializable data class CalibrationResultRoute(val id: Long, val purpose: de.sprobst.laermwerk.data.MeasurementPurpose)
@Serializable object SettingsRoute
@Serializable object HelpRoute
@Serializable object ReportRoute
@Serializable object ChangesRoute

/** Debug entry (adb intent extras), see MainActivity. */
@Serializable data class DiagnosticsRoute(val source: String? = null, val autoStart: Boolean = false)
