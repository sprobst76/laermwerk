package de.sprobst.laermwerk.ui.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

/** Renders PDF bytes to one white-backed bitmap per page with the framework [PdfRenderer] (no new dependency). */
internal object ReportPreview {
    /** Width in px; height follows the page aspect ratio. Enough for a phone screen, small enough for memory. */
    private const val WIDTH_PX = 900

    fun pages(context: Context, pdf: ByteArray): List<Bitmap> {
        val file = File.createTempFile("report-preview", ".pdf", context.cacheDir)
        try {
            file.writeBytes(pdf)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    return List(renderer.pageCount) { i ->
                        renderer.openPage(i).use { page ->
                            val h = (WIDTH_PX.toLong() * page.height / page.width).toInt()
                            Bitmap.createBitmap(WIDTH_PX, h, Bitmap.Config.ARGB_8888).also {
                                it.eraseColor(Color.WHITE) // pages render transparent otherwise
                                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                }
            }
        } finally {
            file.delete()
        }
    }
}
