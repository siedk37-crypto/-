package com.example.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.model.EvidenceCategory
import com.example.data.model.MarsedReport
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private const val EXPORT_DIR_NAME = "exports"
    private const val PDF_PAGE_WIDTH = 595   // A4 points
    private const val PDF_PAGE_HEIGHT = 842  // A4 points
    private const val PDF_MARGIN = 40f

    internal fun escapeCsvField(value: String): String {
        val cleaned = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        val escaped = cleaned.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    internal fun buildCsvContent(report: MarsedReport): String = buildString {
        // UTF-8 BOM so Microsoft Excel / Google Sheets display Arabic text correctly.
        append('\uFEFF')
        appendLine("section,label,priority_or_tag,count_or_percent,detail,secondary_detail,url")

        fun row(
            section: String,
            label: String = "",
            tag: String = "",
            metric: String = "",
            detail: String = "",
            secondary: String = "",
            url: String = "",
        ) {
            appendLine(
                listOf(section, label, tag, metric, detail, secondary, url)
                    .joinToString(",") { escapeCsvField(it) }
            )
        }

        row("report", report.query, report.sourceModeEnum().labelAr, "${report.confidenceScore}%", report.summary, report.sampleCountLabel, report.sourceUrl.orEmpty())
        if (report.contentBasis.isNotBlank()) row("content_basis", "أساس قراءة المادة", "", "", report.contentBasis)
        if (report.contentSummary.isNotBlank()) row("content_summary", "ملخص المادة الأصلية", "", "", report.contentSummary)
        report.contentTopics.forEach { row("content_topic", "محور رئيسي", "", "", it) }
        report.contentKeyPoints.forEach { row("content_key_point", "نقطة أساسية", "", "", it) }
        row("sentiment", "مؤيد / إيجابي", "", "${report.sentimentPositive}%")
        row("sentiment", "محايد / متوازن", "", "${report.sentimentNeutral}%")
        row("sentiment", "معارض / ناقد", "", "${report.sentimentNegative}%")
        if (report.fetchedCommentsCount > 0 || report.filteredSpamCount > 0) {
            row("comments_stats", "تعليقات محللة", "", "${report.fetchedCommentsCount}", report.commentStatsLabel, "سبام مصفى: ${report.filteredSpamCount}")
        }
        if (report.contentVsCommentsSummary.isNotBlank()) {
            row("content_vs_comments", "مضمون المحتوى مقابل التعليقات", "", "", report.contentVsCommentsSummary)
        }
        report.emotions.forEach { emo ->
            row("emotion", emo.emotion, "", "${emo.percentage}%", emo.note)
        }
        report.intents.forEach { intent ->
            row(
                "intent",
                intent.type,
                intent.priorityEnum().labelAr,
                "${intent.count}",
                intent.description,
                intent.recommendation,
                intent.evidenceQuotes.joinToString(" | "),
            )
        }
        report.timestampInsights.forEach { ts ->
            row("timestamp", ts.timestamp, "", "${ts.count}", ts.topic, ts.sampleComment)
        }
        report.highlightComments.forEach { c ->
            row("highlight_comment", c.author, c.tag, "likes=${c.likes}|replies=${c.replies}", c.text)
        }
        report.proArguments.forEach { row("pro_argument", "", "", "", it) }
        report.conArguments.forEach { row("con_argument", "", "", "", it) }
        report.unansweredQuestions.forEach { row("unanswered_question", "", "", "", it) }
        report.unexpectedInsights.forEach { row("unexpected_insight", "", "", "", it) }
        val breakdown = report.evidenceBreakdown()
        breakdown.news.forEach { src ->
            row("evidence_news", src.title, "${EvidenceCategory.NEWS.labelAr} | ${src.country}", "", src.publisher, src.publishedAt, src.url)
        }
        breakdown.discussions.forEach { src ->
            row("evidence_discussion", src.title, "${EvidenceCategory.DISCUSSIONS.labelAr} | ${src.country}", "", src.publisher, src.publishedAt, src.url)
        }
        breakdown.references.forEach { src ->
            row("evidence_reference", src.title, "${EvidenceCategory.ENCYCLOPEDIA.labelAr} | ${src.country}", "", src.publisher, src.publishedAt, src.url)
        }
        report.countryComparisons.forEach { cc ->
            row("country_comparison", cc.country, cc.tone, "", cc.localConcerns, cc.priorities, cc.dialectNote)
        }
        if (report.limitations.isNotBlank()) {
            row("limitations", "القيود المنهجية", "", "", report.limitations)
        }
    }

    private fun exportDir(context: Context): File {
        return File(context.cacheDir, EXPORT_DIR_NAME).apply { mkdirs() }
    }

    private fun fileStamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun exportCsvFile(context: Context, report: MarsedReport): File {
        val outFile = File(exportDir(context), "marsed_report_${fileStamp()}.csv")
        outFile.writeText(buildCsvContent(report), Charsets.UTF_8)
        return outFile
    }

    internal enum class PdfTextStyle {
        TITLE,
        HEADING,
        BODY,
        MUTED,
    }

    internal data class PdfBlock(
        val text: String,
        val style: PdfTextStyle,
        val spacingAfter: Float = 6f,
        val isRtl: Boolean = text.any { it in '\u0600'..'\u06FF' },
    )

    internal data class PdfPlacedBlock(
        val pageIndex: Int,
        val y: Float,
        val text: String,
        val style: PdfTextStyle,
        val isRtl: Boolean,
        val estimatedHeight: Float,
    )

    internal fun buildPdfBlocks(report: MarsedReport): List<PdfBlock> = buildList {
        add(PdfBlock("تقرير MARSED — Open Opinion Intelligence", PdfTextStyle.TITLE, 4f))
        add(PdfBlock(report.query, PdfTextStyle.HEADING, 4f))
        add(
            PdfBlock(
                "المصدر: ${report.sourceModeEnum().labelAr} | الثقة: ${report.confidenceScore}% | ${report.sampleCountLabel}",
                PdfTextStyle.MUTED,
                4f,
            )
        )
        if (report.commentStatsLabel.isNotBlank()) {
            add(PdfBlock(report.commentStatsLabel, PdfTextStyle.MUTED, 6f))
        }
        add(
            PdfBlock(
                "توزيع التوجهات: مؤيد ${report.sentimentPositive}% | محايد ${report.sentimentNeutral}% | معارض ${report.sentimentNegative}%",
                PdfTextStyle.BODY,
                10f,
            )
        )

        add(PdfBlock("الملخص التنفيذي", PdfTextStyle.HEADING, 3f))
        add(PdfBlock(report.summary, PdfTextStyle.BODY, 10f))

        if (report.contentBasis.isNotBlank() || report.contentSummary.isNotBlank() || report.contentTopics.isNotEmpty() || report.contentKeyPoints.isNotEmpty()) {
            add(PdfBlock("أولاً: تحليل المادة الأصلية", PdfTextStyle.HEADING, 3f))
            if (report.contentBasis.isNotBlank()) add(PdfBlock("أساس القراءة: ${report.contentBasis}", PdfTextStyle.MUTED, 5f))
            if (report.contentSummary.isNotBlank()) add(PdfBlock(report.contentSummary, PdfTextStyle.BODY, 6f))
            if (report.contentTopics.isNotEmpty()) {
                add(PdfBlock("المحاور الرئيسية", PdfTextStyle.HEADING, 3f))
                report.contentTopics.forEach { add(PdfBlock("• $it", PdfTextStyle.BODY, 3f)) }
            }
            if (report.contentKeyPoints.isNotEmpty()) {
                add(PdfBlock("أهم النقاط", PdfTextStyle.HEADING, 3f))
                report.contentKeyPoints.forEach { add(PdfBlock("• $it", PdfTextStyle.BODY, 3f)) }
            }
        }

        if (report.contentVsCommentsSummary.isNotBlank()) {
            add(PdfBlock("مضمون المحتوى مقابل تعليقات الجمهور", PdfTextStyle.HEADING, 3f))
            add(PdfBlock(report.contentVsCommentsSummary, PdfTextStyle.BODY, 10f))
        }
        if (report.emotions.isNotEmpty()) {
            add(PdfBlock("توزيع المشاعر الدقيقة", PdfTextStyle.HEADING, 3f))
            report.emotions.forEach { emo ->
                add(PdfBlock("• ${emo.emotion}: ${emo.percentage}% — ${emo.note}", PdfTextStyle.BODY, 3f))
            }
        }
        if (report.intents.isNotEmpty()) {
            add(PdfBlock("نوايا الجمهور", PdfTextStyle.HEADING, 3f))
            report.intents.forEachIndexed { idx, intent ->
                add(
                    PdfBlock(
                        "${idx + 1}. ${intent.type} [${intent.priorityEnum().labelAr} | التكرار: ${intent.count}]\n${intent.description}\nتوصية: ${intent.recommendation}",
                        PdfTextStyle.BODY,
                        6f,
                    )
                )
            }
        }
        if (report.timestampInsights.isNotEmpty()) {
            add(PdfBlock("أبرز الطوابع الزمنية", PdfTextStyle.HEADING, 3f))
            report.timestampInsights.forEach { ts ->
                add(PdfBlock("• [${ts.timestamp}] ${ts.topic} (${ts.count}) — ${ts.sampleComment}", PdfTextStyle.BODY, 3f))
            }
        }
        if (report.proArguments.isNotEmpty()) {
            add(PdfBlock("حجج المؤيدين", PdfTextStyle.HEADING, 3f))
            report.proArguments.forEach { add(PdfBlock("• $it", PdfTextStyle.BODY, 3f)) }
        }
        if (report.conArguments.isNotEmpty()) {
            add(PdfBlock("اعتراضات المعارضين", PdfTextStyle.HEADING, 3f))
            report.conArguments.forEach { add(PdfBlock("• $it", PdfTextStyle.BODY, 3f)) }
        }
        if (report.unansweredQuestions.isNotEmpty()) {
            add(PdfBlock("الأسئلة المتكررة التي لم تجد إجابة", PdfTextStyle.HEADING, 3f))
            report.unansweredQuestions.forEach { add(PdfBlock("• $it", PdfTextStyle.BODY, 3f)) }
        }
        if (report.highlightComments.isNotEmpty()) {
            add(PdfBlock("تعليقات الجمهور البارزة (أدلة مباشرة)", PdfTextStyle.HEADING, 3f))
            report.highlightComments.forEach { c ->
                val meta = if (c.author.isNotBlank()) " (${c.author})" else ""
                add(PdfBlock("• [${c.tag.ifBlank { "تعليق" }}]$meta ${c.text}", PdfTextStyle.BODY, 3f))
            }
        }
        val breakdown = report.evidenceBreakdown()
        listOf(
            EvidenceCategory.NEWS to breakdown.news,
            EvidenceCategory.DISCUSSIONS to breakdown.discussions,
            EvidenceCategory.ENCYCLOPEDIA to breakdown.references,
        ).forEach { (category, items) ->
            if (items.isNotEmpty()) {
                add(PdfBlock("${category.labelAr} (${items.size})", PdfTextStyle.HEADING, 3f))
                items.forEach { src ->
                    val meta = listOf(src.country, src.publisher).filter { it.isNotBlank() }.joinToString(" | ")
                    add(PdfBlock("• ${if (meta.isNotBlank()) "[$meta] " else ""}${src.title}", PdfTextStyle.BODY, 3f))
                }
            }
        }
        if (report.limitations.isNotBlank()) {
            add(PdfBlock("القيود المنهجية وحدود الاستنتاج", PdfTextStyle.HEADING, 3f))
            add(PdfBlock(report.limitations, PdfTextStyle.MUTED, 6f))
        }
    }

    internal fun paginatePdfBlocks(blocks: List<PdfBlock>): List<PdfPlacedBlock> {
        val placed = mutableListOf<PdfPlacedBlock>()
        var pageIndex = 0
        var cursorY = PDF_MARGIN
        val maxBottom = PDF_PAGE_HEIGHT - PDF_MARGIN
        val usableWidthCharsPerLine = mapOf(
            PdfTextStyle.TITLE to 42,
            PdfTextStyle.HEADING to 58,
            PdfTextStyle.BODY to 78,
            PdfTextStyle.MUTED to 86,
        )
        val lineHeightForStyle = mapOf(
            PdfTextStyle.TITLE to 25f,
            PdfTextStyle.HEADING to 19f,
            PdfTextStyle.BODY to 15f,
            PdfTextStyle.MUTED to 13.5f,
        )

        fun wrapLogicalLines(text: String, maxChars: Int): List<String> {
            val out = mutableListOf<String>()
            text.split('\n').forEach { para ->
                val trimmed = para.trim()
                if (trimmed.isEmpty()) {
                    out.add("")
                } else {
                    val words = trimmed.split(Regex("\\s+"))
                    var current = StringBuilder()
                    for (word in words) {
                        if (current.isEmpty()) {
                            current.append(word)
                        } else if (current.length + 1 + word.length <= maxChars) {
                            current.append(' ').append(word)
                        } else {
                            out.add(current.toString())
                            current = StringBuilder(word)
                        }
                    }
                    if (current.isNotEmpty()) out.add(current.toString())
                }
            }
            return out
        }

        for (block in blocks) {
            if (block.text.isBlank()) continue
            val maxChars = usableWidthCharsPerLine[block.style] ?: 78
            val lineHeight = lineHeightForStyle[block.style] ?: 15f
            val lines = wrapLogicalLines(block.text, maxChars)
            var idx = 0
            while (idx < lines.size) {
                val remaining = maxBottom - cursorY
                val maxLinesHere = (remaining / lineHeight).toInt()
                if (maxLinesHere <= 0) {
                    pageIndex++
                    cursorY = PDF_MARGIN
                    continue
                }
                val takeCount = minOf(maxLinesHere, lines.size - idx)
                val chunk = lines.subList(idx, idx + takeCount).joinToString("\n")
                val height = takeCount * lineHeight
                placed.add(
                    PdfPlacedBlock(
                        pageIndex = pageIndex,
                        y = cursorY,
                        text = chunk,
                        style = block.style,
                        isRtl = block.isRtl,
                        estimatedHeight = height,
                    )
                )
                cursorY += height
                idx += takeCount
                if (idx < lines.size) {
                    pageIndex++
                    cursorY = PDF_MARGIN
                }
            }
            cursorY += block.spacingAfter
        }
        return placed
    }

    fun exportPdfFile(context: Context, report: MarsedReport): File {
        val outFile = File(exportDir(context), "marsed_report_${fileStamp()}.pdf")
        val document = PdfDocument()
        val contentWidth = (PDF_PAGE_WIDTH - PDF_MARGIN * 2).toInt()

        val paints = mapOf(
            PdfTextStyle.TITLE to TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0D2B3E")
                textSize = 18f
                isFakeBoldText = true
            },
            PdfTextStyle.HEADING to TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00796B")
                textSize = 13f
                isFakeBoldText = true
            },
            PdfTextStyle.BODY to TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 10.5f
            },
            PdfTextStyle.MUTED to TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 9.5f
            },
        )

        val blocks = buildPdfBlocks(report)
        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, pageNumber).create()
        )
        var cursorY = PDF_MARGIN

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, PDF_PAGE_HEIGHT, pageNumber).create()
            )
            cursorY = PDF_MARGIN
        }

        fun drawTextBlock(block: PdfBlock) {
            if (block.text.isBlank()) return
            val paint = paints.getValue(block.style)
            val direction = if (block.isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
            val layout = StaticLayout.Builder
                .obtain(block.text, 0, block.text.length, paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(direction)
                .setLineSpacing(2f, 1.15f)
                .build()
            val maxPageHeight = PDF_PAGE_HEIGHT - PDF_MARGIN * 2
            if (layout.height <= maxPageHeight) {
                if (cursorY + layout.height > PDF_PAGE_HEIGHT - PDF_MARGIN && cursorY > PDF_MARGIN + 20f) {
                    newPage()
                }
                page.canvas.save()
                page.canvas.translate(PDF_MARGIN, cursorY)
                layout.draw(page.canvas)
                page.canvas.restore()
                cursorY += layout.height + block.spacingAfter
            } else {
                var startLine = 0
                while (startLine < layout.lineCount) {
                    val remaining = PDF_PAGE_HEIGHT - PDF_MARGIN - cursorY
                    if (remaining < 24f) {
                        newPage()
                        continue
                    }
                    val startOffset = layout.getLineStart(startLine)
                    val startTop = layout.getLineTop(startLine)
                    var endLine = startLine
                    while (endLine < layout.lineCount &&
                        (layout.getLineBottom(endLine) - startTop) <= remaining
                    ) {
                        endLine++
                    }
                    if (endLine == startLine) endLine = startLine + 1
                    val endOffset = layout.getLineEnd(endLine - 1)
                    val chunkText = block.text.substring(startOffset, endOffset)
                    val chunkLayout = StaticLayout.Builder
                        .obtain(chunkText, 0, chunkText.length, paint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setTextDirection(direction)
                        .setLineSpacing(2f, 1.15f)
                        .build()
                    page.canvas.save()
                    page.canvas.translate(PDF_MARGIN, cursorY)
                    chunkLayout.draw(page.canvas)
                    page.canvas.restore()
                    cursorY += chunkLayout.height + 2f
                    startLine = endLine
                    if (startLine < layout.lineCount) newPage()
                }
                cursorY += block.spacingAfter
            }
        }

        blocks.forEach { drawTextBlock(it) }

        document.finishPage(page)
        FileOutputStream(outFile).use { stream ->
            document.writeTo(stream)
        }
        document.close()
        return outFile
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}
