package de.sprobst.laermwerk.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import de.sprobst.laermwerk.R
import java.util.Locale
import kotlin.math.roundToInt

/** Ongoing notification of the measurement foreground service (plan 2.6). */
object MeasurementNotification {
    const val CHANNEL_ID = "measurement"
    const val NOTIFICATION_ID = 1001

    /** Android sheds updates above ~5/s per app; the live level text changes ~10/s. */
    const val MIN_UPDATE_INTERVAL_MS = 1000L

    fun updateDue(lastUpdateMs: Long, nowMs: Long): Boolean =
        nowMs - lastUpdateMs >= MIN_UPDATE_INTERVAL_MS

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
                setShowBadge(false)
            },
        )
    }

    /** Text shown for [state]; also used to skip redundant notification updates. */
    fun text(context: Context, state: MeasurementState): String = when (state) {
        is MeasurementState.Countdown -> context.getString(R.string.notif_countdown, state.secondsLeft)
        is MeasurementState.Running -> {
            val level = if (state.liveLafDbfs.isFinite()) {
                val offset = state.calibrationOffsetDb
                val v = String.format(Locale.GERMANY, "%.1f", state.liveLafDbfs + (offset ?: 0.0))
                context.getString(if (offset != null) R.string.notif_level_calibrated else R.string.notif_level_relative, v)
            } else {
                ""
            }
            "${clock(state.elapsedS.toInt())} / ${clock(state.durationS)}$level"
        }
        MeasurementState.Finishing -> context.getString(R.string.notif_finishing)
        MeasurementState.Idle, is MeasurementState.Finished, is MeasurementState.Failed -> context.getString(R.string.notif_done)
    }

    fun build(context: Context, state: MeasurementState): Notification {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(text(context, state))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(null as Icon?, context.getString(R.string.notif_abort), abortIntent(context)).build(),
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            launch.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            builder.setContentIntent(
                PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
        if (state is MeasurementState.Running && state.durationS > 0) {
            builder.setProgress(state.durationS, state.elapsedS.roundToInt().coerceAtMost(state.durationS), false)
        }
        return builder.build()
    }

    private fun abortIntent(context: Context): PendingIntent = PendingIntent.getService(
        context,
        1,
        Intent(context, MeasurementService::class.java).setAction(MeasurementService.ACTION_ABORT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun clock(seconds: Int): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
