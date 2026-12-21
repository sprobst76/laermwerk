package de.sprobst.laermwerk.report

import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.ui.compare.Bound
import de.sprobst.laermwerk.ui.compare.CompareRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure model of the K3 report (D2 section 3): selection, numbers and every sentence. No Android
 * dependencies, so the wording and the forbidden-word rule are unit-testable. Drawing is done elsewhere.
 *
 * Statement level (D1 A.5): only A ("Vergleich") and B ("grob") are produced here. C needs a Class-2
 * calibration plus a passed chain check (K0) and is deliberately not claimed yet.
 */
enum class EvidenceTier(val label: String) {
    A("A · Vergleich"),
    B("B · grob"),
}

data class ReportInput(
    val rows: List<CompareRow>,
    val deviceModel: String,
    val appVersion: String,
    val audioSource: String,
    val createdAt: Long,
    val periodFrom: Long?,
    val periodTo: Long?,
    /** Free label for the report header; not stored anywhere. */
    val title: String = "Wohnung",
    /** True once the measurement chain check (K0) has passed; until then every page says "Vorläufig". */
    val chainVerified: Boolean = false,
    /** Latest installation change with comparison rows before and after it; null without usable data on both sides. */
    val change: ReportChange? = null,
)

/** A dated change (e.g. "Schalldämpfer eingebaut") with the comparison rows of the time before and after it. */
data class ReportChange(val at: Long, val text: String, val before: List<CompareRow>, val after: List<CompareRow>)

/** One place x level line of the before/after table; the difference needs a comparison on both sides. */
data class BeforeAfterLine(val place: String, val level: String, val before: String, val after: String, val change: String)

data class BeforeAfter(val heading: String, val lines: List<BeforeAfterLine>, val note: String)

/** One place x level cell of the matrix. */
data class ReportCell(
    val level: NoiseLevel,
    val n: Int,
    /** "+6 dB", "höchstens +6 dB", or null when no "Aus" exists at the place. */
    val delta: String?,
    /** Rule-of-thumb word (never a verdict), or null without a comparison. */
    val audibility: String?,
    val reliability: String,
)

data class ReportPlace(val name: String, val sentence: String, val cells: List<ReportCell>)

/** One line of the appendix table. */
data class AppendixRow(
    val place: String,
    val level: String,
    val n: Int,
    val delta: String,
    val spread: String,
    val flags: String,
)

data class Report(
    val title: String,
    /** Banner for every page while the measurement chain is not fully checked; null when it is. */
    val provisional: String?,
    val tier: EvidenceTier,
    val period: String,
    val places: List<ReportPlace>,
    val methodLines: List<String>,
    val mandatory: List<String>,
    val appendix: List<AppendixRow>,
    val beforeAfter: BeforeAfter?,
    val footer: String,
    /** True if no place had a usable comparison at all. */
    val empty: Boolean,
)

object ReportModel {
    const val PROVISIONAL = "Vorläufig – Messkette nicht vollständig geprüft"
    const val DISCLAIMER =
        "Relative Vergleichsmessung mit einem Smartphone; kein Gutachten und keine Aussage über Grenzwerte."
    const val LARGE_DELTA_NOTE = "Differenzen über 10 dB sind auf diesem Gerät nicht überprüft."

    private val levelLabel = mapOf(
        NoiseLevel.OFF to "Aus",
        NoiseLevel.REDUCED to "Reduziert",
        NoiseLevel.NORMAL to "Normal",
        NoiseLevel.PARTY to "Party",
    )

    fun build(input: ReportInput): Report {
        val rows = input.rows
        // Any row without a calibration offset keeps the whole report at tier A; B needs all rows calibrated.
        val tier = if (rows.isNotEmpty() && rows.all { it.calibrated }) EvidenceTier.B else EvidenceTier.A
        val byPlace = rows.groupBy { it.placeId to it.placeName }
        val places = byPlace.map { (key, placeRows) -> place(key.second, placeRows) }
        val withComparison = rows.any { it.comparison != null }
        val hasLarge = rows.any { (it.comparison?.deltaL ?: 0.0) > 10.0 }
        val mandatory = buildList {
            add(DISCLAIMER)
            if (!input.chainVerified || hasLarge) add(LARGE_DELTA_NOTE)
        }
        return Report(
            title = "Messprotokoll Lüftungsgeräusche · ${input.title}",
            provisional = if (input.chainVerified) null else PROVISIONAL,
            tier = tier,
            period = period(input.periodFrom, input.periodTo),
            places = places,
            methodLines = method(input, rows, tier),
            mandatory = mandatory,
            appendix = rows.map(::appendixRow),
            beforeAfter = input.change?.let(::beforeAfter),
            footer = "erstellt am ${date(input.createdAt)} · Lärmwerk ${input.appVersion}",
            empty = !withComparison,
        )
    }

    private fun place(name: String, rows: List<CompareRow>): ReportPlace {
        val cells = rows.map(::cell)
        val loudest = rows.filter { it.comparison != null }.maxByOrNull { it.comparison!!.deltaL }
        val sentence = when {
            loudest == null -> "$name: kein Vergleich möglich (keine passende Messung „Aus“ am selben Ort)."
            else -> {
                val c = loudest.comparison!!
                val stufe = levelLabel.getValue(loudest.level)
                if (c.bound == Bound.EXACT && c.deltaL.roundToInt() < 0) {
                    // A level quieter than "Aus" at the same place is implausible for a ventilation step.
                    "$name: Stufe $stufe liegt ${deltaText(c.deltaL, c.bound)} unter „Aus“ am selben Ort " +
                        "(leiser als „Aus“, Messung prüfen)."
                } else if (c.bound == Bound.EXACT && c.deltaL.roundToInt() == 0) {
                    "$name: Stufe $stufe unterscheidet sich nicht von „Aus“ am selben Ort " +
                        "(${deltaText(c.deltaL, c.bound)}, ${audibilityWord(c.audibility)}, Faustregel)."
                } else {
                    "$name: Stufe $stufe liegt ${deltaText(c.deltaL, c.bound)} " +
                        "gegenüber „Aus“ am selben Ort (${audibilityWord(c.audibility)}, Faustregel)."
                }
            }
        }
        return ReportPlace(name, sentence, cells)
    }

    private fun cell(row: CompareRow): ReportCell {
        val c = row.comparison
        return ReportCell(
            level = row.level,
            n = row.n,
            delta = c?.let { deltaText(it.deltaL, it.bound) },
            audibility = c?.let {
                if (it.bound == Bound.EXACT && it.deltaL.roundToInt() < 0) {
                    "leiser als „Aus“"
                } else {
                    audibilityWord(it.audibility)
                }
            },
            reliability = when {
                row.level == NoiseLevel.OFF -> "Bezugswert"
                c == null -> "kein Vergleich möglich"
                row.fewRepetitions -> "zu wenige Wiederholungen (n = ${row.n})"
                c.robust -> "belastbar"
                else -> "innerhalb der Streuung"
            },
        )
    }

    private fun appendixRow(row: CompareRow): AppendixRow {
        val c = row.comparison
        val flags = buildList {
            if (row.upperBound) add("Messgrenze")
            if (row.fewRepetitions) add("n < 3")
            if (row.background?.stale == true) add("Aus nicht zeitnah")
        }.joinToString(", ").ifEmpty { "–" }
        return AppendixRow(
            place = row.placeName,
            level = levelLabel.getValue(row.level),
            n = row.n,
            delta = c?.let { deltaText(it.deltaL, it.bound) } ?: "–",
            spread = "±${format1(row.stdDev)} dB",
            flags = flags,
        )
    }

    private fun beforeAfter(c: ReportChange): BeforeAfter? {
        fun key(r: CompareRow) = r.placeName to r.level
        val before = c.before.filter { it.comparison != null }.associateBy(::key)
        val after = c.after.filter { it.comparison != null }.associateBy(::key)
        val lines = (before.keys + after.keys)
            .sortedWith(compareBy({ it.first }, { it.second.ordinal }))
            .map { k ->
                val b = before[k]?.comparison
                val a = after[k]?.comparison
                BeforeAfterLine(
                    place = k.first,
                    level = levelLabel.getValue(k.second),
                    before = b?.let { deltaText(it.deltaL, it.bound) } ?: "–",
                    after = a?.let { deltaText(it.deltaL, it.bound) } ?: "–",
                    change = if (b != null && a != null && b.bound == Bound.EXACT && a.bound == Bound.EXACT) {
                        deltaText(a.deltaL - b.deltaL, Bound.EXACT)
                    } else {
                        "–"
                    },
                )
            }
        if (lines.isEmpty()) return null
        return BeforeAfter(
            heading = "Vorher / nachher: ${c.text} (${date(c.at)})",
            lines = lines,
            note = "Verglichen wird die Differenz gegenüber „Aus“ vor und nach der Änderung; dafür muss „Aus“ in beiden Zeiträumen gemessen sein.",
        )
    }

    private fun method(input: ReportInput, rows: List<CompareRow>, tier: EvidenceTier): List<String> = buildList {
        add("Gerät: ${input.deviceModel}; Mikrofonquelle: ${input.audioSource}")
        add("App: Lärmwerk ${input.appVersion}")
        add(
            if (tier == EvidenceTier.A) {
                "Kalibrierung: keine; die Werte sind Differenzen gegenüber „Aus“ am selben Ort (Aussagestufe A)."
            } else {
                "Kalibrierung: grob (Aussagestufe B); Absolutwerte nur als ungefähre Orientierung."
            },
        )
        add(
            if (input.chainVerified) {
                "Messkette: geprüft (Rauschunterdrückung und Linearität)."
            } else {
                "Messkette: Rauschunterdrückung und Linearität noch nicht abschließend geprüft."
            },
        )
        add("Gemessen wird je Ort und Stufe in Wiederholungen; verglichen wird mit „Aus“ am selben Ort.")
        add("Hörbarkeit (Faustregel): ab 3 dB wahrnehmbar, ab 5 dB deutlich, ab 10 dB dominant.")
        add("Messungen: ${rows.sumOf { it.n }} in ${rows.map { it.placeId }.distinct().size} Ort(en).")
    }

    /** Whole dB with sign; a bound gets a word instead of a false precision. */
    internal fun deltaText(delta: Double, bound: Bound): String {
        val v = delta.roundToInt()
        val s = (if (v > 0) "+" else if (v < 0) "−" else "±") + abs(v) + " dB"
        return when (bound) {
            Bound.EXACT -> s
            Bound.AT_MOST -> "höchstens $s"
            Bound.AT_LEAST -> "mindestens $s"
        }
    }

    internal fun audibilityWord(a: Audibility): String = when (a) {
        Audibility.NOT_PERCEPTIBLE -> "nicht wahrnehmbar"
        Audibility.PERCEPTIBLE -> "wahrnehmbar"
        Audibility.CLEARLY -> "deutlich"
        Audibility.DOMINANT -> "dominant"
    }

    private fun format1(v: Double) = String.format(Locale.GERMANY, "%.1f", v)

    private fun date(ms: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(ms))

    private fun period(from: Long?, to: Long?): String = when {
        from == null || to == null -> "Zeitraum: –"
        date(from) == date(to) -> "Zeitraum: ${date(from)}"
        else -> "Zeitraum: ${date(from)} bis ${date(to)}"
    }

    /** All text a reader sees, for the forbidden-word check. */
    fun allText(r: Report): String = buildList {
        add(r.title); r.provisional?.let(::add); add(r.tier.label); add(r.period)
        r.places.forEach { p ->
            add(p.name); add(p.sentence)
            p.cells.forEach { c -> add(listOfNotNull(c.delta, c.audibility, c.reliability).joinToString(" ")) }
        }
        addAll(r.methodLines); addAll(r.mandatory)
        r.appendix.forEach { a -> add("${a.place} ${a.level} ${a.delta} ${a.spread} ${a.flags}") }
        r.beforeAfter?.let { ba -> add(ba.heading); ba.lines.forEach { add("${it.place} ${it.level} ${it.before} ${it.after} ${it.change}") }; add(ba.note) }
        add(r.footer)
    }.joinToString("\n")
}
