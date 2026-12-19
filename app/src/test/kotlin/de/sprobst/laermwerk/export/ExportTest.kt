package de.sprobst.laermwerk.export

import android.content.Intent
import android.net.Uri
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneId

/** Robolectric SDK 35: same reason as LaermwerkDatabaseTest (Robolectric SDK 36+ needs JDK 21). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExportTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun measurement(
        id: Long = 1,
        note: String? = null,
        spectrum: String = "[-30.5,-28.0,-25.25]",
    ) = Measurement(
        id = id,
        status = MeasurementStatus.SAVED,
        startedAt = 0L,
        endedAt = 60_000L,
        durationS = 60.0,
        placeId = 2,
        positionNote = null,
        levelChosen = NoiseLevel.REDUCED,
        haStatus = HaStatus.OK,
        haLevelStart = "reduced",
        haLevelEnd = "reduced",
        relVentStart = 0.5,
        relVentEnd = null,
        bypassStart = false,
        bypassEnd = null,
        haLevelLastChanged = null,
        laeqDbfs = -23.01,
        lafmaxDbfs = -10.0,
        lafminDbfs = -50.0,
        l10Dbfs = -20.0,
        l90Dbfs = -40.0,
        l95Dbfs = -41.5,
        calibrationOffsetDb = null,
        calibrationId = null,
        spectrumZJson = spectrum,
        blockLeqJson = "[-23.0,-24.0]",
        peakHz = 120.0,
        peakProminenceDb = 18.5,
        tonalBandsJson = "[]",
        floorLaeqDbfs = null,
        flags = 0,
        audioSource = "UNPROCESSED",
        sampleRate = 48_000,
        encoding = "PCM_FLOAT",
        effectiveBits = 24,
        effectsJson = "{\"agc\":false}",
        deviceModel = "motorola defy",
        appVersion = "0.1.0",
        note = note,
    )

    private fun loudMark(id: Long = 1, note: String? = null) = LoudMark(
        id = id,
        at = 1_000L,
        placeId = null,
        rating = 4,
        haStatus = HaStatus.UNREACHABLE,
        haLevel = null,
        relVent = 0.25,
        bypass = true,
        note = note,
    )

    @Test
    fun csvStartsWithBomAndExactHeader() {
        val csv = CsvExporter.measurements(listOf(measurement()), berlin)
        assertTrue(csv.startsWith(CsvExporter.BOM))
        val header = csv.removePrefix(CsvExporter.BOM).lineSequence().first()
        assertEquals(CsvExporter.MEASUREMENT_HEADER.joinToString(";"), header)
        assertEquals(
            "id;status;startedAt;endedAt;durationS;placeId;positionNote;levelChosen;haStatus;haLevelStart;" +
                "haLevelEnd;relVentStart;relVentEnd;bypassStart;bypassEnd;haLevelLastChanged;laeqDbfs;lafmaxDbfs;" +
                "lafminDbfs;l10Dbfs;l90Dbfs;l95Dbfs;calibrationOffsetDb;calibrationId;spectrumZJson;blockLeqJson;" +
                "peakHz;peakProminenceDb;tonalBandsJson;floorLaeqDbfs;flags;audioSource;sampleRate;encoding;" +
                "effectiveBits;effectsJson;deviceModel;appVersion;note",
            header,
        )
    }

    @Test
    fun csvUsesDecimalCommaAndIsoTimestamps() {
        val row = CsvExporter.measurements(listOf(measurement()), berlin).lineSequence().drop(1).first()
        val cells = row.split(";")
        assertEquals("1970-01-01T01:00:00+01:00", cells[2])
        assertEquals("1970-01-01T01:01:00+01:00", cells[3])
        assertEquals("60", cells[4])
        assertEquals("-23,01", cells[16]) // laeqDbfs
        assertEquals("[-30.5,-28.0,-25.25]", cells[24]) // spectrumZJson, JSON array kept verbatim
    }

    @Test
    fun csvEscapesSeparatorAndQuotesInNotes() {
        val csv = CsvExporter.measurements(listOf(measurement(note = "laut; \"Kind\"")), berlin)
        assertTrue(csv.contains("\"laut; \"\"Kind\"\"\""))
        assertEquals("\"a;b\"", CsvExporter.escape("a;b"))
        assertEquals("plain", CsvExporter.escape("plain"))
    }

    @Test
    fun csvLoudMarksAreASeparateDocument() {
        val csv = CsvExporter.loudMarks(listOf(loudMark()), berlin)
        val lines = csv.removePrefix(CsvExporter.BOM).lines().filter { it.isNotEmpty() }
        assertEquals("id;at;placeId;rating;haStatus;haLevel;relVent;bypass;note", lines[0])
        assertEquals("1;1970-01-01T01:00:01+01:00;;4;UNREACHABLE;;0,25;true;", lines[1])
        assertEquals(2, lines.size)
    }

    @Test
    fun numbersAreNotWrittenInExponentNotation() {
        assertEquals("0,000001", CsvExporter.num(0.000001))
        assertEquals("100", CsvExporter.num(100.0))
        assertEquals("", CsvExporter.num(null))
        assertEquals("", CsvExporter.num(Double.NaN))
    }

    @Test
    fun jsonRoundtripKeepsFieldsAndStructuredArrays() {
        val text = JsonExporter.export(
            measurements = listOf(measurement(note = "ok"), measurement(id = 2, spectrum = "[]")),
            loudMarks = listOf(loudMark(note = null)),
            zone = berlin,
            exportedAtMillis = 0L,
        )
        val doc = JsonExporter.parse(text)

        assertEquals(JsonExporter.SCHEMA_VERSION, doc.schemaVersion)
        assertEquals("1970-01-01T01:00:00+01:00", doc.exportedAt)
        assertEquals(2, doc.measurements.size)
        val first = doc.measurements[0]
        assertEquals("SAVED", first.status)
        assertEquals("ok", first.note)
        assertEquals(-23.01, first.laeqDbfs!!, 0.0)
        assertEquals(3, (first.spectrumZ as JsonArray).size)
        assertTrue(doc.measurements[1].spectrumZ is JsonArray)
        assertEquals(0, (doc.measurements[1].spectrumZ as JsonArray).size)
        assertEquals("UNREACHABLE", doc.loudMarks.single().haStatus)
        assertNull(doc.loudMarks.single().note)
        assertEquals(true, doc.loudMarks.single().bypass)
    }

    @Test
    fun shareIntentUsesSendForOneFileAndSendMultipleForSeveral() {
        // One test method on purpose: FileProvider caches its path roots per authority statically, and
        // Robolectric gives each test method a new cacheDir, which would make a second method fail.
        val context = RuntimeEnvironment.getApplication()
        val csv = ExportShare.writeFile(context, "measurements.csv", CsvExporter.measurements(listOf(measurement())))
        val json = ExportShare.writeFile(context, "export.json", "{}")

        val single = ExportShare.shareIntent(context, listOf(csv))
        assertEquals(Intent.ACTION_SEND, single.action)
        assertEquals("text/csv", single.type)
        assertTrue(single.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = single.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("${context.packageName}.exports", uri.authority)
        assertTrue(uri.lastPathSegment!!.endsWith("measurements.csv"))

        val multiple = ExportShare.shareIntent(context, listOf(csv, json))
        assertEquals(Intent.ACTION_SEND_MULTIPLE, multiple.action)
        assertEquals("*/*", multiple.type)
        val uris = multiple.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(2, uris.size)
        assertEquals(2, multiple.clipData!!.itemCount)

        // Complete export as wired to the home screen: two CSV documents plus JSON, old files removed.
        val all = ExportShare.exportAll(
            context, listOf(measurement()), listOf(loudMark()),
            nowMillis = 1_766_170_800_000L, zone = ZoneId.of("Europe/Berlin"),
        )
        assertEquals(Intent.ACTION_SEND_MULTIPLE, all.action)
        val names = all.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)!!.map { it.lastPathSegment!! }
        assertEquals(
            listOf("laermwerk-messungen-20251219-200000.csv", "laermwerk-markierungen-20251219-200000.csv", "laermwerk-20251219-200000.json"),
            names.map { it.substringAfterLast('/') },
        )
        val dir = java.io.File(context.cacheDir, ExportShare.EXPORT_DIR)
        assertEquals(3, dir.listFiles()!!.size)
        val json2 = JsonExporter.parse(java.io.File(dir, "laermwerk-20251219-200000.json").readText())
        assertEquals(1, json2.measurements.size)
        assertEquals(1, json2.loudMarks.size)
    }
}
