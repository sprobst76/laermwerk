package de.sprobst.laermwerk.export

import android.content.Intent
import android.net.Uri
import de.sprobst.laermwerk.data.Change
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.Series
import de.sprobst.laermwerk.data.SeriesState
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
    private val livingRoom = mapOf(2L to "Wohnzimmer")

    private fun measurement(
        id: Long = 1,
        placeId: Long = 2,
        purpose: MeasurementPurpose = MeasurementPurpose.NORMAL,
        note: String? = null,
        spectrum: String = "[-30.5,-28.0,-25.25]",
    ) = Measurement(
        id = id,
        status = MeasurementStatus.SAVED,
        startedAt = 0L,
        endedAt = 60_000L,
        durationS = 60.0,
        placeId = placeId,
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
        purpose = purpose,
    )

    private fun loudMark(id: Long = 1, placeId: Long? = null, note: String? = null) = LoudMark(
        id = id,
        at = 1_000L,
        placeId = placeId,
        rating = 4,
        haStatus = HaStatus.UNREACHABLE,
        haLevel = null,
        relVent = 0.25,
        bypass = true,
        note = note,
    )

    /** The single data row (line 2) of a CSV document, after the BOM. */
    private fun dataRow(csv: String): String = csv.removePrefix(CsvExporter.BOM).lineSequence().drop(1).first()

    /** Maps header names to the cells of one row; CSV cells here never contain quoted separators. */
    private fun columns(header: List<String>, row: String): Map<String, String> = header.zip(row.split(";")).toMap()

    @Test
    fun csvStartsWithBomAndExactHeader() {
        val csv = CsvExporter.measurements(listOf(measurement()), berlin)
        assertTrue(csv.startsWith(CsvExporter.BOM))
        val header = csv.removePrefix(CsvExporter.BOM).lineSequence().first()
        assertEquals(CsvExporter.MEASUREMENT_HEADER.joinToString(";"), header)
        assertEquals(
            "id;status;purpose;startedAt;endedAt;durationS;placeId;placeName;positionNote;levelChosen;" +
                "haStatus;haLevelStart;haLevelEnd;relVentStart;relVentEnd;bypassStart;bypassEnd;" +
                "haLevelLastChanged;laeqDbfs;lafmaxDbfs;lafminDbfs;l10Dbfs;l90Dbfs;l95Dbfs;calibrationOffsetDb;" +
                "calibrationId;spectrumZJson;blockLeqJson;peakHz;peakProminenceDb;tonalBandsJson;floorLaeqDbfs;" +
                "flags;audioSource;sampleRate;encoding;effectiveBits;effectsJson;deviceModel;appVersion;note;seriesId;seriesStep",
            header,
        )
    }

    @Test
    fun csvUsesDecimalCommaAndIsoTimestamps() {
        val c = columns(CsvExporter.MEASUREMENT_HEADER, dataRow(CsvExporter.measurements(listOf(measurement()), berlin)))
        assertEquals("1970-01-01T01:00:00+01:00", c["startedAt"])
        assertEquals("1970-01-01T01:01:00+01:00", c["endedAt"])
        assertEquals("60", c["durationS"])
        assertEquals("-23,01", c["laeqDbfs"])
        assertEquals("[-30.5,-28.0,-25.25]", c["spectrumZJson"]) // JSON array kept verbatim
    }

    @Test
    fun csvResolvesPlaceNameAndWritesPurpose() {
        val csv = CsvExporter.measurements(
            listOf(measurement(purpose = MeasurementPurpose.FLOOR)), berlin, livingRoom,
        )
        val c = columns(CsvExporter.MEASUREMENT_HEADER, dataRow(csv))
        assertEquals("2", c["placeId"])
        assertEquals("Wohnzimmer", c["placeName"])
        assertEquals("FLOOR", c["purpose"])
        assertEquals("SAVED", c["status"])
    }

    @Test
    fun csvUnknownPlaceIdYieldsEmptyPlaceName() {
        val measurementRow = dataRow(CsvExporter.measurements(listOf(measurement(placeId = 99)), berlin, livingRoom))
        assertEquals("", columns(CsvExporter.MEASUREMENT_HEADER, measurementRow)["placeName"])
        assertEquals("99", columns(CsvExporter.MEASUREMENT_HEADER, measurementRow)["placeId"])

        val markRow = dataRow(CsvExporter.loudMarks(listOf(loudMark(placeId = 99)), berlin, livingRoom))
        assertEquals("", columns(CsvExporter.LOUD_MARK_HEADER, markRow)["placeName"])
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
        assertEquals("id;at;placeId;placeName;rating;haStatus;haLevel;relVent;bypass;note;measurementId;spotOutcome", lines[0])
        assertEquals("1;1970-01-01T01:00:01+01:00;;;4;UNREACHABLE;;0,25;true;;;", lines[1])
        assertEquals(2, lines.size)
    }

    @Test
    fun csvLoudMarkResolvesPlaceName() {
        val row = dataRow(CsvExporter.loudMarks(listOf(loudMark(placeId = 2)), berlin, livingRoom))
        val c = columns(CsvExporter.LOUD_MARK_HEADER, row)
        assertEquals("2", c["placeId"])
        assertEquals("Wohnzimmer", c["placeName"])
    }

    @Test
    fun numbersAreNotWrittenInExponentNotation() {
        assertEquals("0,000001", CsvExporter.num(0.000001))
        assertEquals("100", CsvExporter.num(100.0))
        assertEquals("", CsvExporter.num(null))
        assertEquals("", CsvExporter.num(Double.NaN))
    }

    @Test
    fun jsonRoundtripKeepsFieldsExportInfoAndStructuredArrays() {
        val text = JsonExporter.export(
            measurements = listOf(
                measurement(note = "ok", purpose = MeasurementPurpose.CALIBRATION),
                measurement(id = 2, spectrum = "[]"),
                measurement(id = 3, placeId = 99),
            ),
            loudMarks = listOf(loudMark(note = null), loudMark(id = 2, placeId = 2)),
            appVersion = "0.1.0",
            zone = berlin,
            exportedAtMillis = 0L,
            placeNames = livingRoom,
        )
        assertTrue(text.contains("\"formatVersion\": 2"))
        val doc = JsonExporter.parse(text)

        assertEquals(JsonExporter.FORMAT_VERSION, doc.exportInfo.formatVersion)
        assertEquals(2, doc.exportInfo.formatVersion)
        assertEquals("0.1.0", doc.exportInfo.appVersion)
        assertEquals("1970-01-01T01:00:00+01:00", doc.exportInfo.exportedAt)
        assertTrue(doc.exportInfo.note.contains("DRAFT"))
        assertTrue(doc.exportInfo.note.contains("calibrationOffsetDb"))
        assertEquals(3, doc.measurements.size)
        val first = doc.measurements[0]
        assertEquals("SAVED", first.status)
        assertEquals("CALIBRATION", first.purpose)
        assertEquals("Wohnzimmer", first.placeName)
        assertEquals("ok", first.note)
        assertEquals(-23.01, first.laeqDbfs!!, 0.0)
        assertEquals(3, (first.spectrumZ as JsonArray).size)
        assertTrue(doc.measurements[1].spectrumZ is JsonArray)
        assertEquals(0, (doc.measurements[1].spectrumZ as JsonArray).size)
        assertEquals("NORMAL", doc.measurements[1].purpose)
        assertNull(doc.measurements[2].placeName) // unknown place id
        assertEquals(2, doc.loudMarks.size)
        assertNull(doc.loudMarks[0].placeName) // no place set
        assertEquals("Wohnzimmer", doc.loudMarks[1].placeName)
        assertEquals("UNREACHABLE", doc.loudMarks[0].haStatus)
        assertNull(doc.loudMarks[0].note)
        assertEquals(true, doc.loudMarks[0].bypass)
    }

    @Test
    fun jsonFormatVersion2CarriesSeriesChangesAndLinks() {
        val series = Series(
            id = 5, placeId = 1, startedAt = 0L, endedAt = 60_000L, state = SeriesState.DONE,
            planJson = """{"steps":[{"level":"OFF","repeats":3,"durationS":60}]}""",
            positionNote = "1 m vor dem Ventil", note = null,
        )
        val text = JsonExporter.export(
            measurements = listOf(measurement().copy(seriesId = 5, seriesStep = 2)),
            loudMarks = listOf(loudMark().copy(measurementId = 9, spotOutcome = "OK")),
            appVersion = "0.3.0",
            zone = berlin,
            exportedAtMillis = 0L,
            placeNames = livingRoom,
            extras = ExportExtras(listOf(series), listOf(Change(id = 1, at = 0L, text = "Filter getauscht"))),
        )
        val doc = JsonExporter.parse(text)
        assertEquals(5L, doc.measurements.single().seriesId)
        assertEquals(2, doc.measurements.single().seriesStep)
        assertEquals(9L, doc.loudMarks.single().measurementId)
        assertEquals("OK", doc.loudMarks.single().spotOutcome)
        val s = doc.series.single()
        assertEquals("DONE", s.state)
        assertEquals("1970-01-01T01:01:00+01:00", s.endedAt)
        assertTrue(s.plan.toString().contains("\"repeats\":3"))
        assertEquals("Filter getauscht", doc.changes.single().text)
        assertTrue(doc.exportInfo.note.contains("SPOT"))
    }

    @Test
    fun csvAppendsSeriesColumnsAtTheEndOnly() {
        assertEquals(listOf("seriesId", "seriesStep"), CsvExporter.MEASUREMENT_HEADER.takeLast(2))
        assertEquals(listOf("measurementId", "spotOutcome"), CsvExporter.LOUD_MARK_HEADER.takeLast(2))
        val row = columns(
            CsvExporter.MEASUREMENT_HEADER,
            dataRow(CsvExporter.measurements(listOf(measurement().copy(seriesId = 5, seriesStep = 2)), berlin)),
        )
        assertEquals("5", row["seriesId"])
        assertEquals("2", row["seriesStep"])
    }

    @Test
    fun oldVersion1FilesWithoutNewFieldsStillParse() {
        val current = JsonExporter.export(
            measurements = listOf(measurement()), loudMarks = emptyList(), appVersion = "0.2.1", zone = berlin,
            exportedAtMillis = 0L, placeNames = livingRoom,
        )
        // Empty lists stay in the file so the layout does not depend on the data.
        assertTrue(current.contains("\"series\": []"))
        assertTrue(current.contains("\"changes\": []"))
        val old = current.replace("\"seriesId\": null,", "").replace("\"seriesStep\": null,", "")
            .replace("\"formatVersion\": 2", "\"formatVersion\": 1")
        val doc = JsonExporter.parse(old)
        assertEquals(1, doc.exportInfo.formatVersion)
        assertTrue(doc.series.isEmpty())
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
            context, listOf(measurement()), listOf(loudMark()), livingRoom,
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
        assertEquals("Wohnzimmer", json2.measurements.single().placeName)
        assertEquals("NORMAL", json2.measurements.single().purpose)
        assertEquals(JsonExporter.FORMAT_VERSION, json2.exportInfo.formatVersion)
    }

    private class FakeWriter(private val failOn: Int = -1) : DownloadsWriter {
        val written = mutableListOf<Triple<String, String, ByteArray>>()
        override fun write(fileName: String, mimeType: String, content: ByteArray): String {
            if (written.size == failOn) throw java.io.IOException("disk full")
            written += Triple(fileName, mimeType, content)
            return fileName
        }
    }

    @Test
    fun downloadsExportWritesSameContentAndMimeTypesAsShareExport() {
        val context = RuntimeEnvironment.getApplication()
        val ms = listOf(measurement(note = "Ä ö"))
        val marks = listOf(loudMark(placeId = 2))
        val now = 1_766_170_800_000L
        val writer = FakeWriter()
        val result = ExportDownloads.saveAll(context, writer, ms, marks, livingRoom, now, berlin)
        assertEquals(3, result.getOrThrow())
        assertEquals(
            listOf("laermwerk-messungen-20251219-200000.csv", "laermwerk-markierungen-20251219-200000.csv", "laermwerk-20251219-200000.json"),
            writer.written.map { it.first },
        )
        assertEquals(listOf("text/csv", "text/csv", "application/json"), writer.written.map { it.second })
        val expected = ExportShare.buildDocuments(context, ms, marks, livingRoom, now, berlin)
        assertEquals(expected.map { it.content }, writer.written.map { String(it.third, Charsets.UTF_8) })
        assertEquals(CsvExporter.measurements(ms, berlin, livingRoom), String(writer.written[0].third, Charsets.UTF_8))
        assertEquals(CsvExporter.loudMarks(marks, berlin, livingRoom), String(writer.written[1].third, Charsets.UTF_8))
    }

    @Test
    fun downloadsExportReturnsFailureInsteadOfThrowing() {
        val context = RuntimeEnvironment.getApplication()
        val result = ExportDownloads.saveAll(context, FakeWriter(failOn = 1), listOf(measurement()), emptyList())
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is java.io.IOException)
    }

    @Test
    fun mediaStoreWriterInsertsIntoDownloadLaermwerkAndStoresBytes() {
        val context = RuntimeEnvironment.getApplication()
        val resolver = context.contentResolver
        val writer = MediaStoreDownloadsWriter(resolver)
        val bytes = "a;b\r\n".toByteArray()
        val name = writer.write("test.csv", "text/csv", bytes)
        assertTrue(name.startsWith("test.csv")) // Robolectric shadow may append the extension again
        val cursor = resolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.MIME_TYPE,
                android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
            ),
            null, null, null,
        )!!
        cursor.use {
            assertTrue(it.moveToFirst())
            assertTrue(it.getString(0).startsWith("test.csv"))
            assertEquals("text/csv", it.getString(1))
            assertTrue(it.getString(2).startsWith("Download/Laermwerk"))
        }
    }
}
