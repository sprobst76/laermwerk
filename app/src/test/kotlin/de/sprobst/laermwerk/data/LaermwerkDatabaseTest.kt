package de.sprobst.laermwerk.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Fails unless [block] throws a [T]. Inline so that suspend calls work inside the block. */
private inline fun <reified T : Throwable> assertFailsWith(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        if (e is T) return
        throw e
    }
    fail("expected ${T::class.java.simpleName}")
}

/**
 * Robolectric sandbox pinned to SDK 35: Robolectric's sandboxes for SDK 36 and newer need Java 21,
 * while the build runs on JDK 17 (see gradle.properties). Room behaviour does not depend on the SDK level.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LaermwerkDatabaseTest {
    private lateinit var db: LaermwerkDatabase

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun defaultPlacesExistAfterCreation() = runBlocking {
        val places = PlaceRepository(db).observeAll().first()
        assertEquals(LaermwerkDatabase.DEFAULT_PLACE_NAMES, places.map { it.name })
        assertTrue(places.all { it.builtIn })
        assertEquals(listOf(0, 1, 2, 3), places.map { it.sortOrder })
    }

    @Test
    fun draftIsInsertedThenMarkedSaved() = runBlocking {
        val repo = MeasurementRepository(db)
        val id = repo.insertDraft(measurement(placeId = 1))
        assertEquals(MeasurementStatus.DRAFT, repo.getMeasurement(id)?.status)

        repo.markSaved(id)
        assertEquals(MeasurementStatus.SAVED, repo.getMeasurement(id)?.status)
        assertFailsWith<IllegalArgumentException> { repo.markSaved(id) }
    }

    @Test
    fun insertDraftRejectsNonDraftStatus() = runBlocking {
        val repo = MeasurementRepository(db)
        assertFailsWith<IllegalArgumentException> {
            repo.insertDraft(measurement(placeId = 1).copy(status = MeasurementStatus.SAVED))
        }
    }

    @Test
    fun measurementFlowEmitsAfterInsertAndDelete() = runBlocking {
        val repo = MeasurementRepository(db)
        assertTrue(repo.observeMeasurements().first().isEmpty())

        val id = repo.insertDraft(measurement(placeId = 1))
        val afterInsert = withTimeout(5_000) { repo.observeMeasurements().first { it.isNotEmpty() } }
        assertEquals(listOf(id), afterInsert.map { it.id })

        repo.delete(afterInsert.single())
        val afterDelete = withTimeout(5_000) { repo.observeMeasurements().first { it.isEmpty() } }
        assertTrue(afterDelete.isEmpty())
    }

    @Test
    fun measurementsCanBeFilteredByPlaceAndLevel() = runBlocking {
        val repo = MeasurementRepository(db)
        repo.insertDraft(measurement(placeId = 1, level = NoiseLevel.OFF))
        repo.insertDraft(measurement(placeId = 1, level = NoiseLevel.PARTY))
        repo.insertDraft(measurement(placeId = 2, level = NoiseLevel.PARTY))

        assertEquals(3, repo.observeMeasurements().first().size)
        assertEquals(2, repo.observeMeasurements(placeId = 1).first().size)
        assertEquals(2, repo.observeMeasurements(level = NoiseLevel.PARTY).first().size)
        assertEquals(1, repo.observeMeasurements(placeId = 1, level = NoiseLevel.PARTY).first().size)
    }

    @Test
    fun placeWithMeasurementsCannotBeDeleted() = runBlocking {
        val repo = MeasurementRepository(db)
        repo.insertDraft(measurement(placeId = 1))
        val place = PlaceRepository(db).observeAll().first().first { it.id == 1L }
        assertFailsWith<Exception> { db.placeDao().delete(place) }
    }

    @Test
    fun loudMarkIsStoredAndValidatesRating() = runBlocking {
        val repo = LoudMarkRepository(db)
        assertFailsWith<IllegalArgumentException> {
            repo.add(loudMark(rating = 6))
        }
        repo.add(loudMark(rating = 4))
        val marks = withTimeout(5_000) { repo.observeAll().first { it.isNotEmpty() } }
        assertEquals(4, marks.single().rating)
        assertEquals(HaStatus.OK, marks.single().haStatus)
    }

    @Test
    fun activatingCalibrationReplacesOnlyTheSameKey() = runBlocking {
        val repo = CalibrationRepository(db)
        repo.activate(calibration(source = "VOICE_RECOGNITION", offset = 1.0))
        repo.activate(calibration(source = "VOICE_RECOGNITION", offset = 2.0))
        repo.activate(calibration(source = "UNPROCESSED", offset = 3.0))

        val voice = requireNotNull(repo.observeActive("VOICE_RECOGNITION", 48_000, "PCM_FLOAT").first())
        assertEquals(2.0, voice.offsetDb, 0.0)
        assertTrue(voice.active)

        val unprocessed = repo.observeActive("UNPROCESSED", 48_000, "PCM_FLOAT").first()
        assertEquals(3.0, unprocessed?.offsetDb)

        assertNull(repo.observeActive("VOICE_RECOGNITION", 44_100, "PCM_FLOAT").first())
    }

    @Test
    fun systemFloorReturnsNewestForKey() = runBlocking {
        val repo = SystemFloorRepository(db)
        assertNull(repo.observeLatest("VOICE_RECOGNITION", 48_000, "PCM_FLOAT").first())

        repo.add(floor(at = 1_000L, laeq = 30.0))
        repo.add(floor(at = 2_000L, laeq = 28.0))
        repo.add(floor(at = 3_000L, laeq = 99.0, source = "UNPROCESSED"))

        val latest = repo.observeLatest("VOICE_RECOGNITION", 48_000, "PCM_FLOAT").first()
        assertEquals(28.0, latest?.laeqDbfs)
    }

    private fun measurement(placeId: Long, level: NoiseLevel = NoiseLevel.NORMAL) = Measurement(
        status = MeasurementStatus.DRAFT,
        startedAt = 1_000L,
        endedAt = 121_000L,
        durationS = 120.0,
        placeId = placeId,
        positionNote = null,
        levelChosen = level,
        haStatus = HaStatus.OK,
        haLevelStart = "normal",
        haLevelEnd = "normal",
        relVentStart = 50.0,
        relVentEnd = 50.0,
        bypassStart = false,
        bypassEnd = false,
        haLevelLastChanged = null,
        laeqDbfs = -40.0,
        lafmaxDbfs = -35.0,
        lafminDbfs = -45.0,
        l10Dbfs = -38.0,
        l90Dbfs = -43.0,
        l95Dbfs = -44.0,
        calibrationOffsetDb = null,
        calibrationId = null,
        spectrumZJson = "[]",
        blockLeqJson = "[]",
        peakHz = null,
        peakProminenceDb = null,
        tonalBandsJson = "[]",
        floorLaeqDbfs = null,
        flags = 0,
        audioSource = "VOICE_RECOGNITION",
        sampleRate = 48_000,
        encoding = "PCM_FLOAT",
        effectiveBits = 24,
        effectsJson = "{}",
        deviceModel = "motorola defy",
        appVersion = "0.1.0",
        note = null,
    )

    private fun loudMark(rating: Int) = LoudMark(
        at = 5_000L,
        placeId = null,
        rating = rating,
        haStatus = HaStatus.OK,
        haLevel = "party",
        relVent = null,
        bypass = null,
        note = null,
    )

    private fun calibration(source: String, offset: Double) = Calibration(
        audioSource = source,
        sampleRate = 48_000,
        encoding = "PCM_FLOAT",
        offsetDb = offset,
        method = CalibrationMethod.CLASS2_METER,
        reference = 70.0,
        at = 10_000L,
        active = false,
    )

    private fun floor(at: Long, laeq: Double, source: String = "VOICE_RECOGNITION") = SystemFloor(
        audioSource = source,
        sampleRate = 48_000,
        encoding = "PCM_FLOAT",
        laeqDbfs = laeq,
        spectrumZJson = "[]",
        at = at,
        measurementId = 1,
    )
}
