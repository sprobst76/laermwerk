package de.sprobst.laermwerk.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Page breaking is pure (no Paint): long reports must flow onto more pages without losing or overflowing lines. */
class ReportPaginationTest {
    private fun line(size: Float = 11f, gap: Float = 0f) = ReportRenderer.Line("x", size, false, 0, 0f, gap)

    @Test
    fun shortContentIsOnePage() {
        assertEquals(1, ReportRenderer.paginate(List(10) { line() }).size)
    }

    @Test
    fun emptyContentStillYieldsOnePage() {
        assertEquals(1, ReportRenderer.paginate(emptyList()).size)
    }

    @Test
    fun longContentFlowsOntoSeveralPagesKeepingEveryLineInOrder() {
        val lines = List(200) { line(gap = 2f) }
        val pages = ReportRenderer.paginate(lines)
        assertTrue("pages=${pages.size}", pages.size > 2)
        assertEquals(200, pages.sumOf { it.size })
        // no page is empty, so no blank leading page
        assertTrue(pages.all { it.isNotEmpty() })
    }

    @Test
    fun noPageOverflowsTheBottomMargin() {
        val pages = ReportRenderer.paginate(List(300) { line(gap = 3f) })
        for (page in pages) {
            // same arithmetic as the renderer: banner space plus each line height and gap
            val used = 56f + 22f + page.sumOf { (it.size * 1.35f + it.gapBefore).toDouble() }
            assertTrue("used=$used", used <= ReportRenderer.BOTTOM + 0.01)
        }
    }

    @Test
    fun oneOversizedLineStillGetsAPageInsteadOfLoopingForever() {
        val pages = ReportRenderer.paginate(listOf(line(size = 2000f)))
        assertEquals(1, pages.size)
    }
}
