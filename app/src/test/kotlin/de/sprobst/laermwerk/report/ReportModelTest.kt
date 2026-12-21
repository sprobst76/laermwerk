package de.sprobst.laermwerk.report

import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.Correction
import de.sprobst.laermwerk.ui.compare.Background
import de.sprobst.laermwerk.ui.compare.Bound
import de.sprobst.laermwerk.ui.compare.CompareRow
import de.sprobst.laermwerk.ui.compare.Comparison
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportModelTest {
    private fun cmp(delta: Double, bound: Bound = Bound.EXACT, robust: Boolean = true, a: Audibility = Audibility.CLEARLY) =
        Comparison(delta, bound, Correction.NotDeterminable(0.0), a, robust)

    private fun row(
        place: String = "Schlafzimmer",
        placeId: Long = 1,
        level: NoiseLevel,
        n: Int = 3,
        calibrated: Boolean = false,
        comparison: Comparison? = null,
        upper: Boolean = false,
        stale: Boolean = false,
    ) = CompareRow(
        placeId = placeId, placeName = place, level = level, mean = -40.0, stdDev = 0.4, n = n,
        upperBound = upper, calibrated = calibrated,
        background = comparison?.let { Background(-46.0, 0.3, 3, false, stale) },
        comparison = comparison,
    )

    private fun input(rows: List<CompareRow>, verified: Boolean = false) = ReportInput(
        rows = rows, deviceModel = "Motorola Defy", appVersion = "0.4.0", audioSource = "VOICE_RECOGNITION",
        createdAt = 1_766_000_000_000, periodFrom = 1_765_900_000_000, periodTo = 1_765_900_000_000,
        chainVerified = verified,
    )

    private val basic = listOf(
        row(level = NoiseLevel.OFF),
        row(level = NoiseLevel.NORMAL, comparison = cmp(6.2)),
        row(level = NoiseLevel.PARTY, comparison = cmp(11.4, a = Audibility.DOMINANT)),
    )

    @Test
    fun uncalibratedReportIsTierAAndProvisionalUntilChainVerified() {
        val r = ReportModel.build(input(basic))
        assertEquals(EvidenceTier.A, r.tier)
        assertEquals(ReportModel.PROVISIONAL, r.provisional)
        assertNull(ReportModel.build(input(basic, verified = true)).provisional)
    }

    @Test
    fun calibratedRowsAloneGiveTierBButMixedStaysA() {
        val allCal = basic.map { it.copy(calibrated = true) }
        assertEquals(EvidenceTier.B, ReportModel.build(input(allCal)).tier)
        val mixed = allCal.toMutableList().also { it[0] = it[0].copy(calibrated = false) }
        assertEquals(EvidenceTier.A, ReportModel.build(input(mixed)).tier)
    }

    @Test
    fun sentenceNamesLoudestLevelWithWholeDbAndRuleOfThumb() {
        val p = ReportModel.build(input(basic)).places.single()
        assertTrue(p.sentence, p.sentence.contains("Party"))
        assertTrue(p.sentence, p.sentence.contains("+11 dB"))
        assertTrue(p.sentence, p.sentence.contains("Faustregel"))
        assertTrue(p.sentence, p.sentence.contains("gegenüber „Aus“ am selben Ort"))
    }

    @Test
    fun placeWithoutOffSaysNoComparisonPossible() {
        val p = ReportModel.build(input(listOf(row(level = NoiseLevel.NORMAL)))).places.single()
        assertTrue(p.sentence, p.sentence.contains("kein Vergleich möglich"))
        assertTrue(ReportModel.build(input(listOf(row(level = NoiseLevel.NORMAL)))).empty)
    }

    @Test
    fun reliabilityWordsFollowRepetitionsAndRobustness() {
        val r = ReportModel.build(
            input(
                listOf(
                    row(level = NoiseLevel.OFF),
                    row(level = NoiseLevel.REDUCED, n = 2, comparison = cmp(4.0)),
                    row(level = NoiseLevel.NORMAL, comparison = cmp(1.0, robust = false, a = Audibility.NOT_PERCEPTIBLE)),
                    row(level = NoiseLevel.PARTY, comparison = cmp(8.0)),
                ),
            ),
        ).places.single().cells.associateBy { it.level }
        assertEquals("Bezugswert", r.getValue(NoiseLevel.OFF).reliability)
        assertTrue(r.getValue(NoiseLevel.REDUCED).reliability.startsWith("zu wenige Wiederholungen"))
        assertEquals("innerhalb der Streuung", r.getValue(NoiseLevel.NORMAL).reliability)
        assertEquals("belastbar", r.getValue(NoiseLevel.PARTY).reliability)
    }

    @Test
    fun boundsGetWordsInsteadOfFalsePrecision() {
        assertEquals("höchstens +6 dB", ReportModel.deltaText(6.2, Bound.AT_MOST))
        assertEquals("mindestens −3 dB", ReportModel.deltaText(-3.4, Bound.AT_LEAST))
        assertEquals("±0 dB", ReportModel.deltaText(0.2, Bound.EXACT))
    }

    @Test
    fun largeDeltaNoteIsAlwaysPresentUntilChainVerifiedThenOnlyWhenNeeded() {
        assertTrue(ReportModel.build(input(basic)).mandatory.contains(ReportModel.LARGE_DELTA_NOTE))
        // verified chain, but a 11 dB delta exists: the note stays
        assertTrue(ReportModel.build(input(basic, verified = true)).mandatory.contains(ReportModel.LARGE_DELTA_NOTE))
        val small = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(4.0)))
        assertFalse(ReportModel.build(input(small, verified = true)).mandatory.contains(ReportModel.LARGE_DELTA_NOTE))
        assertTrue(ReportModel.build(input(small)).mandatory.contains(ReportModel.DISCLAIMER))
    }

    @Test
    fun appendixFlagsMarkLimitsStaleBackgroundAndFewRepetitions() {
        val r = ReportModel.build(
            input(listOf(row(level = NoiseLevel.NORMAL, n = 2, upper = true, stale = true, comparison = cmp(5.0)))),
        )
        val flags = r.appendix.single().flags
        assertTrue(flags, flags.contains("Messgrenze"))
        assertTrue(flags, flags.contains("n < 3"))
        assertTrue(flags, flags.contains("Aus nicht zeitnah"))
    }

    @Test
    fun noForbiddenWordsAndNoNegativeDbfsInAnyText() {
        val forbidden = listOf("Nachweis", "Gutachten", "normgerecht", "mangelhaft", "überschreitet", "dBFS")
        for (verified in listOf(false, true)) {
            val r = ReportModel.build(input(basic, verified))
            // The mandatory disclaimer itself says "kein Gutachten" on purpose (D2); everything else must be clean.
            val text = ReportModel.allText(r).replace(ReportModel.DISCLAIMER, "")
            for (w in forbidden) assertFalse("found \"$w\" in:\n$text", text.contains(w, ignoreCase = true))
            assertFalse("negative level in text", Regex("-\\d+(,\\d+)? ?dB").containsMatchIn(text))
        }
    }

    @Test
    fun methodAndFooterCarryDeviceVersionAndPeriod() {
        val r = ReportModel.build(input(basic))
        assertTrue(r.methodLines.any { it.contains("Motorola Defy") && it.contains("VOICE_RECOGNITION") })
        assertTrue(r.footer.contains("Lärmwerk 0.4.0"))
        assertTrue(r.period.startsWith("Zeitraum: "))
        assertNotNull(r.title)
    }

    @Test
    fun zeroDifferenceReadsAsNoDifferenceNotPlusMinusSentence() {
        val rows = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(0.2, a = Audibility.NOT_PERCEPTIBLE)))
        val sentence = ReportModel.build(input(rows)).places.single().sentence
        assertTrue(sentence, sentence.contains("unterscheidet sich nicht von „Aus“"))
        assertFalse(sentence, sentence.contains("liegt ±0"))
    }

    private fun changeOf(before: List<CompareRow>, after: List<CompareRow>) =
        ReportChange(at = 1_765_950_000_000, text = "Schalldämpfer eingebaut", before = before, after = after)

    @Test
    fun beforeAfterShowsBothDeltasAndTheirDifference() {
        val before = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(8.0)))
        val after = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(4.0)))
        val ba = ReportModel.build(input(basic).copy(change = changeOf(before, after))).beforeAfter!!
        val line = ba.lines.single()
        assertEquals("+8 dB", line.before)
        assertEquals("+4 dB", line.after)
        assertEquals("−4 dB", line.change)
        assertTrue(ba.heading.contains("Schalldämpfer eingebaut"))
        assertTrue(ba.note.contains("Aus"))
    }

    @Test
    fun beforeAfterWithOneSidedLevelShowsDashAndNoChange() {
        val before = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(8.0)))
        val after = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.PARTY, comparison = cmp(9.0)))
        val lines = ReportModel.build(input(basic).copy(change = changeOf(before, after))).beforeAfter!!.lines
        val normal = lines.single { it.level == "Normal" }
        assertEquals("–", normal.after)
        assertEquals("–", normal.change)
    }

    @Test
    fun boundedDeltasGetNoInventedDifference() {
        val before = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(8.0, Bound.AT_MOST)))
        val after = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(4.0)))
        val line = ReportModel.build(input(basic).copy(change = changeOf(before, after))).beforeAfter!!.lines.single()
        assertEquals("höchstens +8 dB", line.before)
        assertEquals("–", line.change)
    }

    @Test
    fun noChangeMeansNoSectionAndForbiddenWordsStayOutWithOne() {
        assertNull(ReportModel.build(input(basic)).beforeAfter)
        val before = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(8.0)))
        val after = listOf(row(level = NoiseLevel.OFF), row(level = NoiseLevel.NORMAL, comparison = cmp(4.0)))
        val r = ReportModel.build(input(basic).copy(change = changeOf(before, after)))
        // the change text is the user's own words and is excluded; the generated wording must stay clean
        val text = ReportModel.allText(r).replace(ReportModel.DISCLAIMER, "").replace("Schalldämpfer eingebaut", "")
        for (w in listOf("Nachweis", "Gutachten", "normgerecht", "mangelhaft", "überschreitet", "dBFS")) {
            assertFalse("found \"$w\"", text.contains(w, ignoreCase = true))
        }
    }

    @Test
    fun quieterThanOffIsNamedAsSuchAndNotCalledImperceptible() {
        val rows = listOf(
            row(level = NoiseLevel.OFF),
            row(level = NoiseLevel.NORMAL, comparison = cmp(-16.0, a = Audibility.NOT_PERCEPTIBLE)),
        )
        val r = ReportModel.build(input(rows))
        val sentence = r.places.single().sentence
        assertTrue(sentence, sentence.contains("unter „Aus“"))
        assertTrue(sentence, sentence.contains("Messung prüfen"))
        assertFalse(sentence, sentence.contains("nicht wahrnehmbar"))
        assertEquals("leiser als „Aus“", r.places.single().cells.last().audibility)
    }
}
