package com.veiller.app.data.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.veiller.app.core.model.DataPoint
import java.io.File

/** Dibuja el [HistoryReport] en una página A4 con PdfDocument y lo guarda en la caché compartible. */
object HistoryPdfWriter {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 48f
    const val AUTHORITY_SUFFIX = ".fileprovider"

    fun write(context: Context, report: HistoryReport): File {
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
        draw(page.canvas, report)
        document.finishPage(page)

        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        // Un solo reporte a la vez: los anteriores contienen datos de salud y no deben quedarse.
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, report.fileName())
        file.outputStream().use { document.writeTo(it) }
        document.close()
        return file
    }

    fun uriFor(context: Context, file: File) =
        FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, file)

    private fun draw(canvas: android.graphics.Canvas, report: HistoryReport) {
        val title = Paint().apply { textSize = 20f; isFakeBoldText = true; color = Color.rgb(0x12, 0x4B, 0x57); isAntiAlias = true }
        val h2 = Paint().apply { textSize = 14f; isFakeBoldText = true; color = Color.BLACK; isAntiAlias = true }
        val body = Paint().apply { textSize = 12f; color = Color.DKGRAY; isAntiAlias = true }
        val small = Paint().apply { textSize = 9f; color = Color.GRAY; isAntiAlias = true }

        var y = MARGIN + 10
        canvas.drawText("Veiller", MARGIN, y, small); y += 26
        canvas.drawText(report.title, MARGIN, y, title); y += 20
        canvas.drawText(report.subtitle, MARGIN, y, body); y += 36

        canvas.drawText("Frecuencia cardíaca en reposo", MARGIN, y, h2); y += 20
        report.heartLines().forEach { canvas.drawText(it, MARGIN, y, body); y += 16 }
        y += 6
        y = bars(canvas, report.history.restingHeartRate, y, highlightMax = true) + 30

        canvas.drawText("Horas de sueño", MARGIN, y, h2); y += 20
        report.sleepLines().forEach { canvas.drawText(it, MARGIN, y, body); y += 16 }
        y += 6
        bars(canvas, report.history.sleepHours, y, highlightMax = false)

        canvas.drawText(report.disclaimer, MARGIN, PAGE_H - MARGIN, small)
    }

    /** Barras con etiqueta; devuelve la y donde terminan. La barra máxima va en rojo si [highlightMax]. */
    private fun bars(canvas: android.graphics.Canvas, points: List<DataPoint>, top: Float, highlightMax: Boolean): Float {
        val height = 90f
        val values = points.mapNotNull { it.value }
        if (values.isEmpty()) return top
        val max = values.max().takeIf { it > 0f } ?: 1f
        val slot = (PAGE_W - 2 * MARGIN) / points.size
        val label = Paint().apply { textSize = 8f; color = Color.GRAY; isAntiAlias = true; textAlign = Paint.Align.CENTER }
        val normal = Paint().apply { color = Color.rgb(0x1D, 0x6B, 0x72); isAntiAlias = true }
        val peak = Paint().apply { color = Color.rgb(0xC6, 0x46, 0x3D); isAntiAlias = true }
        points.forEachIndexed { i, p ->
            val x = MARGIN + i * slot
            p.value?.let { v ->
                val h = height * v / (max * 1.05f)
                val paint = if (highlightMax && v == max) peak else normal
                canvas.drawRoundRect(x + slot * 0.14f, top + height - h, x + slot * 0.86f, top + height, 4f, 4f, paint)
            }
            canvas.drawText(p.label, x + slot / 2, top + height + 12, label)
        }
        return top + height + 14
    }
}
