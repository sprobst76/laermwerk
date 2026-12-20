package de.sprobst.laermwerk.ui.common

import androidx.annotation.StringRes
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
