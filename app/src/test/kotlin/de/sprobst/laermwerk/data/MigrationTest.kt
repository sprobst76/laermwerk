package de.sprobst.laermwerk.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Room migration 1 -> 2 (purpose column) keeps existing rows; schemas come from `app/schemas`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LaermwerkDatabase::class.java,
    )

    @Test
    fun migration1To2KeepsDataAndDefaultsPurposeToNormal() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL("INSERT INTO place (id, name, sortOrder, builtIn) VALUES (1, 'Gerät', 0, 1)")
            db.execSQL(
                "INSERT INTO measurement (id, status, startedAt, endedAt, durationS, placeId, levelChosen, haStatus, " +
                    "laeqDbfs, lafmaxDbfs, lafminDbfs, l10Dbfs, l90Dbfs, l95Dbfs, spectrumZJson, blockLeqJson, " +
                    "tonalBandsJson, flags, audioSource, sampleRate, encoding, effectiveBits, effectsJson, " +
                    "deviceModel, appVersion) VALUES (7, 'DRAFT', 1000, 2000, 120.0, 1, 'NORMAL', 'DISABLED', " +
                    "-50.5, -40.0, -60.0, -45.0, -55.0, -56.0, '[]', '[]', '[]', 0, 'VOICE_RECOGNITION', 48000, " +
                    "'FLOAT', 24, '{}', 'Defy', '1.0')",
            )
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 2, true, LaermwerkDatabase.MIGRATION_1_2)
        db.query("SELECT id, status, laeqDbfs, purpose FROM measurement").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(7L, c.getLong(0))
            assertEquals("DRAFT", c.getString(1))
            assertEquals(-50.5, c.getDouble(2), 1e-9)
            assertEquals("NORMAL", c.getString(3))
        }
    }

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
