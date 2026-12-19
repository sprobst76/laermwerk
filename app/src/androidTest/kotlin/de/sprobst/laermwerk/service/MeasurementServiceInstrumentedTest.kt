package de.sprobst.laermwerk.service

import android.Manifest
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.dsp.analysis.Validity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real 30 s measurement through the foreground service on the device. Leaves a DRAFT row in the app
 * database (intended: the device check in T09 verifies it via run-as). The host may turn the screen
 * off while this runs (`adb shell input keyevent 26`) to check that the measurement still completes.
 */
@RunWith(AndroidJUnit4::class)
class MeasurementServiceInstrumentedTest {

    @Test
    fun thirtySecondMeasurementEndsAsDraft() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ctx = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(ctx.packageName, Manifest.permission.RECORD_AUDIO)

        val db = MeasurementRuntime.database(ctx)
        val placeId = PlaceRepository(db).observeAll().first().first().id
        val controller = MeasurementRuntime.controller(ctx)
        controller.reset()

        MeasurementService.start(
            ctx,
            MeasurementRequest(placeId = placeId, level = NoiseLevel.OFF, durationS = 30, countdownS = 5, note = "T09 device test"),
        )
        val running = withTimeout(20_000) { controller.state.first { it is MeasurementState.Running } }
        Log.i(TAG, "running: $running")
        val end = withTimeout(90_000) {
            controller.state.first { it is MeasurementState.Finished || it is MeasurementState.Failed }
        }
        Log.i(TAG, "end: $end")
        assertTrue("ended with $end", end is MeasurementState.Finished)

        val m = MeasurementRepository(db).getMeasurement((end as MeasurementState.Finished).measurementId)!!
        Log.i(
            TAG,
            "stored id=${m.id} laeq=${m.laeqDbfs} lafmax=${m.lafmaxDbfs} dur=${m.durationS} src=${m.audioSource} " +
                "rate=${m.sampleRate} enc=${m.encoding} bits=${m.effectiveBits} flags=${Validity.decode(m.flags)} " +
                "effects=${m.effectsJson}",
        )
        assertEquals(MeasurementStatus.DRAFT, m.status)
        assertEquals(30.0, m.durationS, 0.2)
        controller.reset()
    }

    private companion object {
        const val TAG = "LaermwerkT09"
    }
}
