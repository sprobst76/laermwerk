package de.sprobst.laermwerk.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.sprobst.laermwerk.ui.measure.Delta
import java.util.Locale
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility

/** Display name of a ventilation level. */
@StringRes
fun NoiseLevel.labelRes(): Int = when (this) {
    NoiseLevel.OFF -> R.string.level_off
    NoiseLevel.REDUCED -> R.string.level_reduced
    NoiseLevel.NORMAL -> R.string.level_normal
    NoiseLevel.PARTY -> R.string.level_party
}

/** Audibility word of a level difference (rule of thumb, never a statement about a person's hearing). */
@StringRes
fun Audibility.labelRes(): Int = when (this) {
    Audibility.NOT_PERCEPTIBLE -> R.string.compare_audibility_none
    Audibility.PERCEPTIBLE -> R.string.compare_audibility_perceptible
    Audibility.CLEARLY -> R.string.compare_audibility_clearly
    Audibility.DOMINANT -> R.string.compare_audibility_dominant
}

/** Headline of a measurement: the difference to "Aus" with the audibility word; details are secondary. */
@Composable
fun deltaHeadline(delta: Delta): String {
    val rounded = String.format(Locale.GERMANY, "%.0f", kotlin.math.abs(delta.deltaDb))
    return when {
        !delta.atLeast && kotlin.math.abs(delta.deltaDb) < 0.5 -> stringResource(R.string.home_delta_equal)
        delta.atLeast -> stringResource(R.string.home_delta_atleast, rounded)
        delta.deltaDb >= 0 -> stringResource(R.string.home_delta_headline, rounded)
        else -> stringResource(R.string.home_delta_headline_negative, rounded)
    }
}
