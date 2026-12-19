package de.sprobst.laermwerk.service

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Placeholder so the manifest resolves; replaced by the real foreground service in T09. */
class MeasurementService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
