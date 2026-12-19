package de.sprobst.laermwerk.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Microphone foreground service (plan 2.6). It only keeps the process in the foreground, holds the
 * wake lock and mirrors [MeasurementController.state] into the notification; the measurement itself
 * (including the countdown) runs in the app-wide [MeasurementController]. Not bound.
 */
class MeasurementService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastText: String? = null
    private var lastNotifyMs: Long = Long.MIN_VALUE / 2

    private val controller by lazy { MeasurementRuntime.controller(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_ABORT -> {
                controller.abort()
                if (observer == null) stopSelf()
            }
            else -> if (observer == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        val request = intent.getStringExtra(EXTRA_REQUEST)?.let { runCatching { MeasurementRequest.fromJson(it) }.getOrNull() }
        MeasurementNotification.ensureChannel(this)
        val initial = MeasurementState.Countdown(request?.countdownS ?: 0, request?.countdownS ?: 0)
        // startForeground must come first: startForegroundService() requires it within a few seconds.
        try {
            ServiceCompat.startForeground(
                this,
                MeasurementNotification.NOTIFICATION_ID,
                MeasurementNotification.build(this, initial),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: Exception) { // ForegroundServiceStartNotAllowedException, SecurityException
            Log.w(TAG, "startForeground failed", e)
            controller.reportStartFailure("foreground service not allowed: ${e.javaClass.simpleName}")
            stopSelf()
            return
        }
        if (request == null) {
            Log.w(TAG, "start without valid request")
            shutdown()
            return
        }
        if (controller.start(request)) {
            val req = request.normalized()
            acquireWakeLock((req.countdownS + req.durationS + MeasurementController.DISCARD_S.toInt() + 60) * 1000L)
        }
        observe()
    }

    private fun observe() {
        if (observer != null) return
        observer = scope.launch {
            controller.state.collect { state ->
                if (state.isActive) {
                    val text = MeasurementNotification.text(this@MeasurementService, state)
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (text != lastText && MeasurementNotification.updateDue(lastNotifyMs, now)) {
                        lastText = text
                        lastNotifyMs = now
                        getSystemService(NotificationManager::class.java)
                            .notify(MeasurementNotification.NOTIFICATION_ID, MeasurementNotification.build(this@MeasurementService, state))
                    }
                } else {
                    shutdown()
                }
            }
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        releaseWakeLock()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "laermwerk:measurement")
            .apply {
                setReferenceCounted(false)
                acquire(timeoutMs)
            }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun shutdown() {
        observer?.cancel()
        observer = null
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LaermwerkService"
        const val ACTION_START = "de.sprobst.laermwerk.action.START_MEASUREMENT"
        const val ACTION_ABORT = "de.sprobst.laermwerk.action.ABORT_MEASUREMENT"
        const val EXTRA_REQUEST = "request"

        /**
         * Entry point for the UI: call while the activity is in the foreground and after
         * RECORD_AUDIO (and POST_NOTIFICATIONS on 33+) were granted. Observe
         * [MeasurementRuntime.controller]`.state` for progress.
         */
        fun start(context: Context, request: MeasurementRequest) {
            val intent = Intent(context, MeasurementService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_REQUEST, request.toJson())
            ContextCompat.startForegroundService(context, intent)
        }

        /** Aborts a running countdown/measurement (e.g. back button after confirmation). */
        fun abort(context: Context) = MeasurementRuntime.controller(context).abort()
    }
}
