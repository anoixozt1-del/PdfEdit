package com.pdfedit.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

object PdfEngine {
    const val SCALE = 2f // 1 PDF nokady = 2 piksel

    /** Sahypany surat edip gaýtarýar: (bitmap, sahypa sany) */
    fun render(file: File, pageIndex: Int): Pair<Bitmap, Int> {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        try {
            val count = renderer.pageCount
            val page = renderer.openPage(pageIndex.coerceIn(0, count - 1))
            try {
                val bmp = Bitmap.createBitmap(
                    (page.width * SCALE).toInt(), (page.height * SCALE).toInt(),
                    Bitmap.Config.ARGB_8888
                )
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bmp to count
            } finally {
                page.close()
            }
        } finally {
            renderer.close()
            pfd.close()
        }
    }

    /**
     * rect: PDF nokatlarynda, çep-ýokarky burçdan başlaýan gönüburçluk.
     * Köne tekstiň üstüne ak gönüburçluk çekýär, soň täze tekst ýazýar.
     */
    fun applyEdit(ctx: Context, file: File, pageIndex: Int, rect: RectF, newText: String) {
        val tmp = File(file.parentFile, "tmp_out.pdf")
        PDDocument.load(file).use { doc ->
            val page = doc.getPage(pageIndex)
            val box = page.mediaBox
            val x = box.lowerLeftX + rect.left
            val yBottom = box.lowerLeftY + box.height - rect.bottom
            val w = rect.width()
            val h = rect.height()

            PDPageContentStream(
                doc, page, PDPageContentStream.AppendMode.APPEND, true, true
            ).use { cs ->
                cs.setNonStrokingColor(255, 255, 255)
                cs.addRect(x, yBottom, w, h)
                cs.fill()

                if (newText.isNotBlank()) {
                    val font = loadFont(ctx, doc)
                    var size = (h * 0.7f).coerceIn(6f, 48f)
                    // tekst gönüburçluga sygmasa, kiçeldýäris
                    val textW = font.getStringWidth(newText) / 1000f * size
                    if (textW > w && textW > 0) size = (size * w / textW).coerceAtLeast(4f)
                    cs.beginText()
                    cs.setFont(font, size)
                    cs.setNonStrokingColor(0, 0, 0)
                    cs.newLineAtOffset(x, yBottom + (h - size) / 2f + size * 0.2f)
                    cs.showText(newText)
                    cs.endText()
                }
            }
            doc.save(tmp)
        }
        file.delete()
        tmp.renameTo(file)
    }

    /** PDF-däki ähli teksti okaýar */
    fun extractText(file: File): String =
        PDDocument.load(file).use { PDFTextStripper().getText(it) }

    /** Görkezilen sahypany pozýar */
    fun deletePage(file: File, pageIndex: Int) {
        val tmp = File(file.parentFile, "tmp_out.pdf")
        PDDocument.load(file).use { doc ->
            if (doc.numberOfPages <= 1) throw IllegalStateException("Ýekeje sahypa galdy, pozup bolmaýar")
            doc.removePage(pageIndex)
            doc.save(tmp)
        }
        file.delete()
        tmp.renameTo(file)
    }

    private fun loadFont(ctx: Context, doc: PDDocument): PDFont {
        // 1) assets/font.ttf (isleseň öz fontuňy goý)
        try {
            ctx.assets.open("font.ttf").use { return PDType0Font.load(doc, it) }
        } catch (_: Exception) {}
        // 2) telefonyň öz fontlary (ä ž ň ý ş ç ö ü üçin)
        val candidates = listOf(
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/RobotoStatic-Regular.ttf",
            "/system/fonts/NotoSans-Regular.ttf",
            "/system/fonts/DroidSans.ttf"
        )
        for (path in candidates) {
            val f = File(path)
            if (f.exists()) {
                try { return PDType0Font.load(doc, f) } catch (_: Exception) {}
            }
        }
        // 3) iň soňky çäre
        return PDType1Font.HELVETICA
    }
}
