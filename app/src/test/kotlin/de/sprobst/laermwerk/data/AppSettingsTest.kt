package de.sprobst.laermwerk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test fun defaultsMatchPlanC4() {
        val s = AppSettings()
        assertEquals(120, s.measurementDurationS)
        assertEquals(10, s.countdownS)
        assertFalse(s.webhookEnabled)
    }

    @Test fun durationBoundsAreInclusive() {
        assertThrows(IllegalArgumentException::class.java) { AppSettings(measurementDurationS = 29) }
        assertEquals(30, AppSettings(measurementDurationS = 30).measurementDurationS)
        assertEquals(300, AppSettings(measurementDurationS = 300).measurementDurationS)
        assertThrows(IllegalArgumentException::class.java) { AppSettings(measurementDurationS = 301) }
    }

    @Test fun countdownBoundsAreInclusive() {
        assertThrows(IllegalArgumentException::class.java) { AppSettings(countdownS = 4) }
        assertEquals(5, AppSettings(countdownS = 5).countdownS)
        assertEquals(30, AppSettings(countdownS = 30).countdownS)
        assertThrows(IllegalArgumentException::class.java) { AppSettings(countdownS = 31) }
    }

    @Test fun entityIdsNeedDomainAndObject() {
        assertTrue(AppSettings.isValidEntityId("sensor.laermwerk_stufe"))
        assertFalse(AppSettings.isValidEntityId("sensor"))
        assertFalse(AppSettings.isValidEntityId("Sensor.X"))
        assertThrows(IllegalArgumentException::class.java) { AppSettings(levelEntityId = "nodot") }
    }

    @Test fun haUrlMustBeHttpOrHttps() {
        assertThrows(IllegalArgumentException::class.java) { AppSettings(haBaseUrl = "ftp://ha.local") }
        assertEquals("http://192.168.1.5:8123", AppSettings(haBaseUrl = "http://192.168.1.5:8123").haBaseUrl)
    }
}
