package de.sprobst.laermwerk.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementNotificationThrottleTest {
    @Test
    fun firstUpdateIsAlwaysDue() {
        assertTrue(MeasurementNotification.updateDue(Long.MIN_VALUE / 2, 0L))
    }

    @Test
    fun updatesWithinIntervalAreSkipped() {
        assertFalse(MeasurementNotification.updateDue(10_000L, 10_100L))
        assertFalse(MeasurementNotification.updateDue(10_000L, 10_999L))
    }

    @Test
    fun updateDueAfterInterval() {
        assertTrue(MeasurementNotification.updateDue(10_000L, 11_000L))
    }
}
