package de.sprobst.laermwerk.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/**
 * Draws a [Report] as an A4 PDF (595 x 842 pt) with the framework [PdfDocument]. All wording comes from
 * [ReportModel]; this class only lays out and paints. Text is wrapped and paginated first, so the footer
 * can say "Seite x von y".
 */
object ReportRenderer {
    private const val PAGE_W = 595
    internal const val PAGE_H = 842
    private const val MARGIN = 48f
    private const val TOP = 56f
    internal const val BOTTOM = PAGE_H - 56f

    private val INK = 0xFF161D1F.toInt()
    private val TEAL = 0xFF006A6A.toInt()
    private val WARN = 0xFFB03A00.toInt()

    /** One wrapped line to paint. */
    internal data class Line(val text: String, val size: Float, val bold: Boolean, val color: Int, val indent: Float, val gapBefore: Float)

    fun render(report: Report): ByteArray {
        val measure = Paint(Paint.ANTI_ALIAS_FLAG)
        val lines = layout(report, measure)
        val pages = paginate(lines)
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, page ->
                val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, i + 1).create()
                val p = doc.startPage(info)
                draw(p.canvas, report, page, i + 1, pages.size)
                doc.finishPage(p)
            }
            return ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
        } finally {
            doc.close()
        }
    }

    private fun paint(size: Float, bold: Boolean, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun layout(r: Report, measure: Paint): List<Line> {
        val out = mutableListOf<Line>()
        val width = PAGE_W - 2 * MARGIN

        fun add(text: String, size: Float = 11f, bold: Boolean = false, color: Int = INK, indent: Float = 0f, gap: Float = 0f) {
            val p = paint(size, bold, color)
            val avail = width - indent
            var first = true
            for (para in text.split('\n')) {
                var rest = para
                if (rest.isEmpty()) {
                    out += Line("", size, bold, color, indent, if (first) gap else 0f); first = false; continue
                }
                while (rest.isNotEmpty()) {
                    var n = p.breakText(rest, true, avail, null)
                    if (n < rest.length) {
                        val cut = rest.lastIndexOf(' ', n - 1)
                        if (cut > 0) n = cut + 1
                    }
                    out += Line(rest.substring(0, n).trimEnd(), size, bold, color, indent, if (first) gap else 0f)
                    first = false
                    rest = rest.substring(n)
                }
            }
        }

        add(r.title, 18f, true, TEAL)
        add(r.period, 11f, gap = 4f)
        add("Aussagestufe ${r.tier.label}", 15f, true, TEAL, gap = 10f)

        add("Kernaussagen", 14f, true, gap = 14f)
        if (r.empty) add("Es liegt noch kein Vergleich vor: je Ort fehlt eine passende Messung „Aus“.", gap = 4f)
        for (p in r.places) {
            add(p.sentence, 11f, true, gap = 8f)
            for (c in p.cells) {
                val parts = listOfNotNull(c.delta, c.audibility?.let { "($it)" }, c.reliability).joinToString(" · ")
                add("${levelName(c)}  n=${c.n}  $parts", 10.5f, indent = 12f, gap = 2f)
            }
        }

        r.beforeAfter?.let { ba ->
            add("Vorher / nachher", 14f, true, gap = 16f)
            add(ba.heading.removePrefix("Vorher / nachher: "), 11f, true, gap = 4f)
            ba.lines.forEach {
                add("${it.place} · ${it.level}: vorher ${it.before} · nachher ${it.after} · Änderung ${it.change}", 10.5f, indent = 12f, gap = 2f)
            }
            add(ba.note, 9.5f, gap = 4f)
        }

        add("Methode und Grenzen", 14f, true, gap = 16f)
        r.methodLines.forEach { add("• $it", 10.5f, indent = 6f, gap = 3f) }
        r.mandatory.forEach { add(it, 10.5f, true, WARN, gap = 8f) }

        if (r.appendix.isNotEmpty()) {
            add("Einzelwerte (Anhang)", 14f, true, gap = 16f)
            r.appendix.forEach { a ->
                add("${a.place} · ${a.level} · n=${a.n} · ΔL ${a.delta} · Streuung ${a.spread} · ${a.flags}", 9.5f, indent = 6f, gap = 2f)
            }
        }
        return out
    }

    private fun levelName(c: ReportCell): String = when (c.level) {
        de.sprobst.laermwerk.data.NoiseLevel.OFF -> "Aus"
        de.sprobst.laermwerk.data.NoiseLevel.REDUCED -> "Reduziert"
        de.sprobst.laermwerk.data.NoiseLevel.NORMAL -> "Normal"
        de.sprobst.laermwerk.data.NoiseLevel.PARTY -> "Party"
    }

    internal fun paginate(lines: List<Line>): List<List<Line>> {
        val pages = mutableListOf<MutableList<Line>>()
        var cur = mutableListOf<Line>()
        var y = TOP + 22f // room for the provisional banner on every page
        for (l in lines) {
            val h = l.size * 1.35f + l.gapBefore
            if (y + h > BOTTOM && cur.isNotEmpty()) {
                pages += cur; cur = mutableListOf(); y = TOP + 22f
            }
            cur += l
            y += h
        }
        if (cur.isNotEmpty() || pages.isEmpty()) pages += cur
        return pages
    }

    private fun draw(canvas: Canvas, r: Report, lines: List<Line>, pageNo: Int, pageCount: Int) {
        r.provisional?.let { canvas.drawText(it, MARGIN, 36f, paint(10.5f, true, WARN)) }
        var y = TOP + 22f
        for (l in lines) {
            y += l.gapBefore + l.size * 1.35f
            if (l.text.isNotEmpty()) canvas.drawText(l.text, MARGIN + l.indent, y - l.size * 0.3f, paint(l.size, l.bold, l.color))
        }
        canvas.drawText("Seite $pageNo von $pageCount · ${r.footer}", MARGIN, PAGE_H - 28f, paint(8.5f, false, Color.GRAY))
    }
}
