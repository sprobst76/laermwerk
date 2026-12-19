package de.sprobst.laermwerk.ui.common

import androidx.annotation.StringRes
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.ha.HaError
import de.sprobst.laermwerk.ha.WebhookFailure
import de.sprobst.laermwerk.ha.WebhookResult

/** Maps Home Assistant outcomes to German string resources (UI only, never persisted). */
object HaTexts {
    @StringRes
    fun webhookResult(result: WebhookResult): Int = when (result) {
        WebhookResult.Sent, WebhookResult.Disabled -> R.string.webhook_sent
        is WebhookResult.Failed -> when (result.reason) {
            WebhookFailure.NOT_CONFIGURED -> R.string.webhook_failed_not_configured
            WebhookFailure.INVALID_URL -> R.string.webhook_failed_invalid_url
            WebhookFailure.REJECTED -> R.string.webhook_failed_rejected
            WebhookFailure.TIMEOUT -> R.string.webhook_failed_timeout
            WebhookFailure.UNREACHABLE -> R.string.webhook_failed_unreachable
        }
    }

    @StringRes
    fun haStatus(status: HaStatus): Int = when (status) {
        HaStatus.OK -> R.string.ha_status_ok
        HaStatus.UNKNOWN -> R.string.ha_status_unknown
        HaStatus.UNAUTHORIZED -> R.string.ha_status_unauthorized
        HaStatus.TIMEOUT -> R.string.ha_status_timeout
        HaStatus.UNREACHABLE -> R.string.ha_status_unreachable
        HaStatus.DISABLED -> R.string.ha_status_disabled
    }

    @StringRes
    fun haError(error: HaError): Int = when (error) {
        HaError.NOT_CONFIGURED -> R.string.ha_err_not_configured
        HaError.INVALID_URL -> R.string.ha_err_invalid_url
        HaError.UNAUTHORIZED -> R.string.ha_err_unauthorized
        HaError.ENTITY_NOT_FOUND -> R.string.ha_err_entity_not_found
        HaError.TIMEOUT -> R.string.ha_err_timeout
        HaError.UNREACHABLE -> R.string.ha_err_unreachable
        HaError.UNEXPECTED_RESPONSE -> R.string.ha_err_unexpected
    }
}
