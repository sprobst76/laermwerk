package de.sprobst.laermwerk.ui.help

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.ui.nav.AppScaffold

/** Help text for every validity flag. Exhaustive, so a new flag cannot ship without an explanation. */
@StringRes
fun ValidityFlag.helpTextRes(): Int = when (this) {
    ValidityFlag.CLIPPED -> R.string.help_flag_clipped
    ValidityFlag.DIGITAL_SILENCE -> R.string.help_flag_digital_silence
    ValidityFlag.SILENCED -> R.string.help_flag_silenced
    ValidityFlag.OVERRUN -> R.string.help_flag_overrun
    ValidityFlag.CAPTURE_ERROR -> R.string.help_flag_capture_error
    ValidityFlag.ABORTED -> R.string.help_flag_aborted
    ValidityFlag.NEAR_FLOOR -> R.string.help_flag_near_floor
    ValidityFlag.NO_FLOOR_REFERENCE -> R.string.help_flag_no_floor_reference
    ValidityFlag.UNSTABLE -> R.string.help_flag_unstable
    ValidityFlag.HA_LEVEL_CHANGED -> R.string.help_flag_ha_level_changed
    ValidityFlag.HA_UNKNOWN -> R.string.help_flag_ha_unknown
    ValidityFlag.LEVEL_RECENTLY_CHANGED -> R.string.help_flag_level_recently_changed
    ValidityFlag.UNCALIBRATED -> R.string.help_flag_uncalibrated
}

/** Static help: accuracy statement, measurement guide, meaning of flags and audibility levels. */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    AppScaffold(title = stringResource(R.string.nav_help), onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(R.string.help_accuracy_title) {
                Text(stringResource(R.string.help_accuracy_text))
                Text(stringResource(R.string.help_floor_text))
                Text(stringResource(R.string.help_uncalibrated_text))
            }

            HorizontalDivider()
            Section(R.string.help_guide_title) {
                stringArrayResource(R.array.help_guide_items).forEach { step ->
                    Text("• $step")
                }
            }

            HorizontalDivider()
            Section(R.string.help_flags_title) {
                Text(stringResource(R.string.help_flags_intro))
                ValidityFlag.entries.forEach { flag ->
                    val kind = if (flag.rejecting) R.string.help_flag_rejecting else R.string.help_flag_warning
                    Text(
                        "${stringResource(kind)}: ${stringResource(flag.helpTextRes())}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            HorizontalDivider()
            Section(R.string.help_audibility_title) {
                Text(stringResource(R.string.help_audibility_text))
            }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        content()
    }
}
