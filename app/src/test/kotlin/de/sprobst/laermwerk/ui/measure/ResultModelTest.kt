package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultModelTest {
    @Test
    fun nonFiniteValuesFormatAsDash() {
        assertEquals("–", ResultModel.format(Double.NaN))
        assertEquals("–", ResultModel.format(Double.NEGATIVE_INFINITY))
        assertEquals("–", ResultModel.format(null))
        assertEquals("–", ResultModel.formatLevel(Double.NEGATIVE_INFINITY, 94.0))
    }

    @Test
    fun formatsWithDecimalCommaAndOffset() {
        assertEquals("-42,3", ResultModel.formatLevel(-42.34, null))
        assertEquals("51,7", ResultModel.formatLevel(-42.34, 94.0))
    }

    @Test
    fun nearFloorLimitIsFloorPlusThreeWithOffset() {
        val m = TestMeasurements.measurement(floorLaeqDbfs = -55.0, calibrationOffsetDb = 94.0)
        assertEquals(42.0, ResultModel.nearFloorLimit(m)!!, 1e-9)
        assertNull(ResultModel.nearFloorLimit(TestMeasurements.measurement(floorLaeqDbfs = null)))
        assertNull(ResultModel.nearFloorLimit(TestMeasurements.measurement(floorLaeqDbfs = Double.NEGATIVE_INFINITY)))
    }

    @Test
    fun splitsFlagsIntoRejectingAndWarnings() {
        val m = TestMeasurements.measurement(
            flags = TestMeasurements.flags(ValidityFlag.CLIPPED, ValidityFlag.UNSTABLE),
        )
        assertTrue(ResultModel.isRejected(m))
        assertEquals(listOf(ValidityFlag.CLIPPED), ResultModel.rejectingFlags(m))
        assertEquals(listOf(ValidityFlag.UNSTABLE), ResultModel.warningFlags(m))
        assertFalse(ResultModel.isRejected(TestMeasurements.measurement(flags = TestMeasurements.flags(ValidityFlag.NEAR_FLOOR))))
    }

    @Test
    fun parsesSpectrumWithNullsAndRejectsWrongLength() {
        val json = (0 until 27).joinToString(prefix = "[", postfix = "]") { if (it == 3) "null" else "-50.5" }
        val parsed = ResultModel.parseSpectrum(json)!!
        assertEquals(Double.NEGATIVE_INFINITY, parsed[3], 0.0)
        assertEquals(-50.5, parsed[0], 0.0)
        assertNull(ResultModel.parseSpectrum("[1,2,3]"))
        assertNull(ResultModel.parseSpectrum("garbage"))
    }

    @Test
    fun nearFloorBandsCompareAgainstFloorSpectrum() {
        val z = DoubleArray(27) { -50.0 }
        z[2] = -60.0
        z[5] = Double.NEGATIVE_INFINITY
        val floor = DoubleArray(27) { -61.0 } // 11 dB below, except band 2 (1 dB)
        val near = ResultModel.nearFloorBands(z, floor)
        assertTrue(near[2])
        assertFalse(near[0])
        assertFalse(near[5])
        assertArrayEquals(BooleanArray(27), ResultModel.nearFloorBands(z, null))
    }

    @Test
    fun uncertainBandsAreBelow100Hz() {
        assertTrue(ResultModel.isUncertainBand(1)) // 31.5 Hz
        assertTrue(ResultModel.isUncertainBand(5)) // 80 Hz
        assertFalse(ResultModel.isUncertainBand(6)) // 100 Hz
    }

    @Test
    fun axisRangeIgnoresNonFiniteAndHandlesEmpty() {
        val levels = DoubleArray(27) { Double.NEGATIVE_INFINITY }
        assertNull(ResultModel.axisRange(levels))
        levels[10] = -40.0
        val (lo, hi) = ResultModel.axisRange(levels)!!
        assertTrue(hi - lo >= 10.0)
        assertTrue(-40.0 in lo..hi)
        assertNotNull(ResultModel.axisRange(DoubleArray(27) { -30.0 }))
    }

    @Test
    fun tonalBandLabelsUseNominalFrequenciesAndSkipGarbage() {
        val m = TestMeasurements.measurement()
        assertEquals(listOf("31,5 Hz", "125 Hz", "1000 Hz"), ResultModel.tonalBandLabels(m.copy(tonalBandsJson = "[1, 7, 16, 99]")))
        assertEquals(emptyList<String>(), ResultModel.tonalBandLabels(m))
        assertEquals(emptyList<String>(), ResultModel.tonalBandLabels(m.copy(tonalBandsJson = "not json")))
    }

    @Test
    fun peakHintNeedsFiniteValues() {
        assertNull(ResultModel.peakHint(TestMeasurements.measurement()))
        assertNull(ResultModel.peakHint(TestMeasurements.measurement(peakHz = 500.0, peakProminenceDb = Double.NaN)))
        assertEquals(500.0 to 9.0, ResultModel.peakHint(TestMeasurements.measurement(peakHz = 500.0, peakProminenceDb = 9.0)))
    }
}
