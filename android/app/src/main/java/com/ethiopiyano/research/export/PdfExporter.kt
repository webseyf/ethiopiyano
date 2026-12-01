package com.ethiopiyano.research.export

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.ethiopiyano.research.data.local.DocumentEntity
import com.ethiopiyano.research.data.local.FileStorageManager
import com.ethiopiyano.research.data.local.TagEntity
import com.ethiopiyano.research.data.model.BlockType
import com.ethiopiyano.research.data.model.ImageBlock
import com.ethiopiyano.research.data.model.RichContentCodec
import com.ethiopiyano.research.data.model.TextBlock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PdfExporter(private val fileStorage: FileStorageManager) {

    fun exportDocumentToPdf(
        document: DocumentEntity,
        folderName: String?,
        tags: List<TagEntity>
    ): File {
        val safeTitle = document.title.ifBlank { "Untitled_Research" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(40)
        val outFile = fileStorage.getExportFile("${safeTitle}_${System.currentTimeMillis()}.pdf")

        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val contentWidth = (pageWidth - margin * 2).toInt()

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas: Canvas = page.canvas
        var y = margin

        fun newPage() {
            pdf.finishPage(page)
            pageNumber++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = margin
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > pageHeight - margin) {
                newPage()
            }
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#132238")
            textSize = 20f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#666D78")
            textSize = 10f
        }
        val h1Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#132238")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val h2Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E3454")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E232B")
            textSize = 11.5f
        }

        // Title
        val titleLayout = StaticLayout.Builder.obtain(
            document.title.ifBlank { "Untitled Document" },
            0,
            document.title.ifBlank { "Untitled Document" }.length,
            titlePaint,
            contentWidth
        ).build()
        canvas.save()
        canvas.translate(margin, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 8f

        // Metadata line
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val metaParts = buildList {
            if (!folderName.isNullOrBlank()) add("Folder: $folderName")
            if (tags.isNotEmpty()) add("Tags: ${tags.joinToString(", ") { it.name }}")
            add("Updated: ${df.format(Date(document.updatedAt))}")
        }
        val metaText = metaParts.joinToString("  |  ")
        val metaLayout = StaticLayout.Builder.obtain(metaText, 0, metaText.length, metaPaint, contentWidth).build()
        canvas.save()
        canvas.translate(margin, y)
        metaLayout.draw(canvas)
        canvas.restore()
        y += metaLayout.height + 16f

        // Divider
        val linePaint = Paint().apply {
            color = Color.parseColor("#C9A24B")
            strokeWidth = 1.5f
        }
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 16f

        val blocks = RichContentCodec.decode(document.contentJson)
        var numberedIndex = 1
        for (block in blocks) {
            when (block) {
                is TextBlock -> {
                    val paint = when (block.type) {
                        BlockType.HEADING_1 -> h1Paint
                        BlockType.HEADING_2 -> h2Paint
                        else -> bodyPaint
                    }
                    val prefix = when (block.type) {
                        BlockType.BULLET_LIST -> "•  "
                        BlockType.NUMBERED_LIST -> "${numberedIndex++}.  "
                        else -> {
                            numberedIndex = 1
                            ""
                        }
                    }
                    val text = (prefix + block.text).ifBlank { " " }
                    val alignment = when (block.alignment) {
                        com.ethiopiyano.research.data.model.TextAlignType.CENTER -> Layout.Alignment.ALIGN_CENTER
                        com.ethiopiyano.research.data.model.TextAlignType.END -> Layout.Alignment.ALIGN_OPPOSITE
                        else -> Layout.Alignment.ALIGN_NORMAL
                    }
                    val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                        .setAlignment(alignment)
                        .setLineSpacing(2f, 1.15f)
                        .build()
                    ensureSpace(layout.height.toFloat() + 10f)
                    canvas.save()
                    canvas.translate(margin, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 10f
                }

                is ImageBlock -> {
                    numberedIndex = 1
                    val imgFile = File(block.localPath)
                    if (imgFile.exists()) {
                        val bmp = BitmapFactory.decodeFile(imgFile.absolutePath)
                        if (bmp != null) {
                            val maxImgWidth = contentWidth * block.widthFraction.coerceIn(0.4f, 1.0f)
                            val scale = minOf(maxImgWidth / bmp.width.toFloat(), 300f / bmp.height.toFloat(), 1f)
                            val drawW = (bmp.width * scale).toInt()
                            val drawH = (bmp.height * scale).toInt()
                            ensureSpace(drawH + 28f)
                            val dest = android.graphics.Rect(
                                margin.toInt(),
                                y.toInt(),
                                margin.toInt() + drawW,
                                y.toInt() + drawH
                            )
                            canvas.drawBitmap(bmp, null, dest, null)
                            bmp.recycle()
                            y += drawH + 6f
                            if (block.caption.isNotBlank()) {
                                val capLayout = StaticLayout.Builder.obtain(
                                    block.caption, 0, block.caption.length, metaPaint, contentWidth
                                ).build()
                                canvas.save()
                                canvas.translate(margin, y)
                                capLayout.draw(canvas)
                                canvas.restore()
                                y += capLayout.height + 10f
                            } else {
                                y += 8f
                            }
                        }
                    }
                }
            }
        }

        pdf.finishPage(page)
        outFile.outputStream().use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }
}

