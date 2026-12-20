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

    @Test
    fun migration2To3KeepsDataAndAddsSeriesColumnsAndTables() {
        helper.createDatabase(DB_NAME, 2).use { db ->
            db.execSQL("INSERT INTO place (id, name, sortOrder, builtIn) VALUES (1, 'Lüftungsgerät', 0, 1)")
            db.execSQL(MEASUREMENT_INSERT)
            db.execSQL(
                "INSERT INTO loud_mark (id, at, placeId, rating, haStatus, note) VALUES (3, 5000, 1, 4, 'DISABLED', 'x')",
            )
            db.execSQL(
                "INSERT INTO calibration (id, audioSource, sampleRate, encoding, offsetDb, method, reference, at, active) " +
                    "VALUES (2, 'VOICE_RECOGNITION', 48000, 'FLOAT', 94.0, 'REFERENCE_APP', 50.0, 1, 1)",
            )
        }

        val db = helper.runMigrationsAndValidate(DB_NAME, 3, true, LaermwerkDatabase.MIGRATION_2_3)
        db.query("SELECT id, laeqDbfs, purpose, seriesId, seriesStep FROM measurement").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(7L, c.getLong(0))
            assertEquals(-50.5, c.getDouble(1), 1e-9)
            assertEquals("NORMAL", c.getString(2))
            assertEquals(true, c.isNull(3))
            assertEquals(true, c.isNull(4))
        }
        db.query("SELECT note, measurementId, spotOutcome FROM loud_mark WHERE id = 3").use { c ->
            c.moveToFirst()
            assertEquals("x", c.getString(0))
            assertEquals(true, c.isNull(1))
            assertEquals(true, c.isNull(2))
        }
        db.query("SELECT offsetDb, referenceDevice, uncertaintyDb FROM calibration WHERE id = 2").use { c ->
            c.moveToFirst()
            assertEquals(94.0, c.getDouble(0), 1e-9)
            assertEquals(true, c.isNull(1))
            assertEquals(true, c.isNull(2))
        }
        db.execSQL("INSERT INTO series (placeId, startedAt, state, planJson) VALUES (1, 10, 'RUNNING', '{}')")
        db.execSQL("INSERT INTO change (at, text) VALUES (10, 'Filter getauscht')")
        db.query("SELECT COUNT(*) FROM series").use { c ->
            c.moveToFirst()
            assertEquals(1, c.getInt(0))
        }
    }

    @Test
    fun migration1To3RunsBothSteps() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL("INSERT INTO place (id, name, sortOrder, builtIn) VALUES (1, 'Gerät', 0, 1)")
        }
        val db = helper.runMigrationsAndValidate(
            DB_NAME, 3, true, LaermwerkDatabase.MIGRATION_1_2, LaermwerkDatabase.MIGRATION_2_3,
        )
        db.query("SELECT name FROM place").use { c ->
            c.moveToFirst()
            assertEquals("Gerät", c.getString(0))
        }
    }

    private companion object {
        const val MEASUREMENT_INSERT =
            "INSERT INTO measurement (id, status, startedAt, endedAt, durationS, placeId, levelChosen, haStatus, " +
                "laeqDbfs, lafmaxDbfs, lafminDbfs, l10Dbfs, l90Dbfs, l95Dbfs, spectrumZJson, blockLeqJson, " +
                "tonalBandsJson, flags, audioSource, sampleRate, encoding, effectiveBits, effectsJson, " +
                "deviceModel, appVersion, purpose) VALUES (7, 'SAVED', 1000, 2000, 120.0, 1, 'NORMAL', 'DISABLED', " +
                "-50.5, -40.0, -60.0, -45.0, -55.0, -56.0, '[]', '[]', '[]', 0, 'VOICE_RECOGNITION', 48000, " +
                "'FLOAT', 24, '{}', 'Defy', '1.0', 'NORMAL')"

        const val DB_NAME = "migration-test"
    }
}
