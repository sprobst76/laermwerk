package de.sprobst.laermwerk.ui.common

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.ui.measure.levelLabelRes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F5/L10: no enum constant may reach the UI as its raw name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EnumTextsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyHaStatusHasGermanText() {
        HaStatus.entries.forEach {
            val text = context.getString(HaTexts.haStatus(it))
            assertTrue(it.name, text.isNotBlank())
            assertFalse("$it shown as raw name", text == it.name)
        }
    }

    @Test
    fun everyNoiseLevelHasGermanText() {
        NoiseLevel.entries.forEach {
            val text = context.getString(levelLabelRes(it))
            assertTrue(it.name, text.isNotBlank())
            assertFalse("$it shown as raw name", text == it.name)
        }
    }
}
