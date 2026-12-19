package de.sprobst.laermwerk.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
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
            NotificationChannel(CHANNEL_ID, "Laufende Messung", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Zeigt Countdown und Fortschritt einer laufenden Lärmmessung"
                setShowBadge(false)
            },
        )
    }

    /** Text shown for [state]; also used to skip redundant notification updates. */
    fun text(state: MeasurementState): String = when (state) {
        is MeasurementState.Countdown -> "Start in ${state.secondsLeft} s"
        is MeasurementState.Running -> {
            val level = if (state.liveLafDbfs.isFinite()) {
                val offset = state.calibrationOffsetDb
                val v = String.format(Locale.GERMANY, "%.1f", state.liveLafDbfs + (offset ?: 0.0))
                if (offset != null) " · $v dB(A)" else " · $v dB(A) rel."
            } else {
                ""
            }
            "${clock(state.elapsedS.toInt())} / ${clock(state.durationS)}$level"
        }
        MeasurementState.Finishing -> "Auswertung …"
        MeasurementState.Idle, is MeasurementState.Finished, is MeasurementState.Failed -> "Messung beendet"
    }

    fun build(context: Context, state: MeasurementState): Notification {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Lärmwerk-Messung")
            .setContentText(text(state))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(
                Notification.Action.Builder(null as Icon?, "Abbrechen", abortIntent(context)).build(),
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
