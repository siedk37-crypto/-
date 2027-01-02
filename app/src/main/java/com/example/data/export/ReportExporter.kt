package com.example.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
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
        report.relatedSources.forEach { src ->
            row("related_source", src.title, "${src.sourceTypeLabelAr()} | ${src.country}", "", src.publisher, src.publishedAt, src.url)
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

    fun exportPdfFile(context: Context, report: MarsedReport): File {
        val outFile = File(exportDir(context), "marsed_report_${fileStamp()}.pdf")
        val document = PdfDocument()
        val contentWidth = (PDF_PAGE_WIDTH - PDF_MARGIN * 2).toInt()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0D2B3E")
            textSize = 18f
            isFakeBoldText = true
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00796B")
            textSize = 13f
            isFakeBoldText = true
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 10.5f
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 9.5f
        }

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

        fun drawTextBlock(text: String, paint: TextPaint, spacingAfter: Float = 8f) {
            if (text.isBlank()) return
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.15f)
                .build()
            if (cursorY + layout.height > PDF_PAGE_HEIGHT - PDF_MARGIN && cursorY > PDF_MARGIN + 20f) {
                newPage()
            }
            page.canvas.save()
            page.canvas.translate(PDF_MARGIN, cursorY)
            layout.draw(page.canvas)
            page.canvas.restore()
            cursorY += layout.height + spacingAfter
        }

        drawTextBlock("تقرير MARSED — Open Opinion Intelligence", titlePaint, 4f)
        drawTextBlock(report.query, headingPaint, 4f)
        drawTextBlock(
            "المصدر: ${report.sourceModeEnum().labelAr} | الثقة: ${report.confidenceScore}% | ${report.sampleCountLabel}",
            mutedPaint,
            4f,
        )
        if (report.commentStatsLabel.isNotBlank()) {
            drawTextBlock(report.commentStatsLabel, mutedPaint, 6f)
        }
        drawTextBlock("توزيع التوجهات: مؤيد ${report.sentimentPositive}% | محايد ${report.sentimentNeutral}% | معارض ${report.sentimentNegative}%", bodyPaint, 10f)

        drawTextBlock("الملخص التنفيذي", headingPaint, 3f)
        drawTextBlock(report.summary, bodyPaint, 10f)

        if (report.contentVsCommentsSummary.isNotBlank()) {
            drawTextBlock("مضمون المحتوى مقابل تعليقات الجمهور", headingPaint, 3f)
            drawTextBlock(report.contentVsCommentsSummary, bodyPaint, 10f)
        }
        if (report.emotions.isNotEmpty()) {
            drawTextBlock("توزيع المشاعر الدقيقة", headingPaint, 3f)
            report.emotions.forEach { emo ->
                drawTextBlock("• ${emo.emotion}: ${emo.percentage}% — ${emo.note}", bodyPaint, 3f)
            }
            cursorY += 6f
        }
        if (report.intents.isNotEmpty()) {
            drawTextBlock("نوايا الجمهور", headingPaint, 3f)
            report.intents.forEachIndexed { idx, intent ->
                drawTextBlock(
                    "${idx + 1}. ${intent.type} [${intent.priorityEnum().labelAr} | التكرار: ${intent.count}]\n${intent.description}\nتوصية: ${intent.recommendation}",
                    bodyPaint,
                    6f,
                )
            }
            cursorY += 4f
        }
        if (report.timestampInsights.isNotEmpty()) {
            drawTextBlock("أبرز الطوابع الزمنية", headingPaint, 3f)
            report.timestampInsights.forEach { ts ->
                drawTextBlock("• [${ts.timestamp}] ${ts.topic} (${ts.count}) — ${ts.sampleComment}", bodyPaint, 3f)
            }
            cursorY += 6f
        }
        if (report.proArguments.isNotEmpty()) {
            drawTextBlock("حجج المؤيدين", headingPaint, 3f)
            report.proArguments.forEach { drawTextBlock("• $it", bodyPaint, 3f) }
            cursorY += 6f
        }
        if (report.conArguments.isNotEmpty()) {
            drawTextBlock("اعتراضات المعارضين", headingPaint, 3f)
            report.conArguments.forEach { drawTextBlock("• $it", bodyPaint, 3f) }
            cursorY += 6f
        }
        if (report.unansweredQuestions.isNotEmpty()) {
            drawTextBlock("الأسئلة المتكررة التي لم تجد إجابة", headingPaint, 3f)
            report.unansweredQuestions.forEach { drawTextBlock("• $it", bodyPaint, 3f) }
            cursorY += 6f
        }
        if (report.relatedSources.isNotEmpty()) {
            drawTextBlock("تغطية ونقاشات مستقلة مرتبطة", headingPaint, 3f)
            report.relatedSources.forEach { src ->
                drawTextBlock("• [${src.sourceTypeLabelAr()} | ${src.country} | ${src.publisher}] ${src.title}", bodyPaint, 3f)
            }
            cursorY += 6f
        }
        if (report.limitations.isNotBlank()) {
            drawTextBlock("القيود المنهجية وحدود الاستنتاج", headingPaint, 3f)
            drawTextBlock(report.limitations, mutedPaint, 6f)
        }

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
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}
