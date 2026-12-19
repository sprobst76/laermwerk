package de.sprobst.laermwerk.ui.help

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HelpScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private val packageName get() = RuntimeEnvironment.getApplication().packageName

    @Test
    fun everyValidityFlagHasNamedHelpStringThatIsNotBlank() {
        ValidityFlag.entries.forEach { flag ->
            val key = "help_flag_${flag.name.lowercase()}"
            val id = resources.getIdentifier(key, "string", packageName)
            assertNotEquals("missing string resource $key", 0, id)
            assertEquals("mapping for ${flag.name} points at $key", id, flag.helpTextRes())
            assertTrue("empty help text for ${flag.name}", resources.getString(id).isNotBlank())
        }
    }

    /** Spec §6: every element of the accuracy statement must be in the help text. */
    @Test
    fun accuracyStatementCoversSpecSection6() {
        val text = resources.getString(de.sprobst.laermwerk.R.string.help_accuracy_text)
        listOf(
            "kein kalibriertes Messgerät", "Frequenzgang", "Richtwirkung", "bearbeiten das Audiosignal",
            "demselben Handy im selben Aufbau", "3 dB(A)", "nicht als Nachweis", "25 dB(A)",
            "vor der Verwendung prüfen", "Klasse 2", "mieten oder leihen",
        ).forEach { assertTrue("missing \"$it\" in accuracy text", text.contains(it)) }
    }

    @Test
    fun helpScreenShowsAccuracySectionGuideAndFlags() {
        composeRule.setContent {
            LaermwerkTheme {
                HelpScreen(onBack = {})
            }
        }
        composeRule.onNodeWithText("Genauigkeit").assertIsDisplayed()
        composeRule.onNodeWithText("Messanleitung").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Hörbarkeitsstufen").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ablehnung: Übersteuerung: Das Signal war zu laut und wurde abgeschnitten.")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
