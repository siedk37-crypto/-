package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.export.ReportExporter
import com.example.data.model.AudienceIntent
import com.example.data.model.CountryComparison
import com.example.data.model.EmotionBreakdown
import com.example.data.model.HighlightComment
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import com.example.data.model.RelatedSourceItem
import com.example.data.model.TimestampInsight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExportStressTest {

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun exportArabicReport_csvValidAndPdfPlanSeparatesEvidenceWithRtl() {
        val report = MarsedReport(
            query = "مراجعة هاتف ذكي اقتصادي في مصر والسعودية",
            sourceMode = "YOUTUBE_COMMENTS",
            sourceUrl = "https://www.youtube.com/watch?v=fNcqwgIhTHs",
            countries = listOf("مصر", "السعودية"),
            summary = "ملخص عربي واضح يجمع بين انطباعات الجمهور حول \"البطارية\" والسعر، مع فصل كامل بين التعليقات والأخبار.",
            sentimentPositive = 52,
            sentimentNeutral = 28,
            sentimentNegative = 20,
            confidenceScore = 84,
            sampleCountLabel = "42 تعليقاً فعلياً",
            fetchedCommentsCount = 42,
            filteredSpamCount = 7,
            commentStatsLabel = "42 تعليقاً من YouTube Data API (تمت تصفية 7 سبام/مكرر)",
            contentVsCommentsSummary = "الفيديو ركّز على التصميم، بينما ركّزت التعليقات على السعر وضمان الوكيل.",
            emotions = listOf(
                EmotionBreakdown("حماس", 40, "إشادة بالأداء مقابل السعر"),
                EmotionBreakdown("قلق", 35, "تساؤلات حول الكاميرا الليلية"),
            ),
            intents = listOf(
                AudienceIntent(
                    type = "نية شراء أو اهتمام تجاري",
                    description = "الجمهور يطلب سعر الإطلاق الرسمي وروابط الشراء الموثوقة.",
                    count = 11,
                    priority = IntentPriority.HIGH.name,
                    recommendation = "إضافة جدول أسعار رسمي في الوصف.",
                    evidenceQuotes = listOf("بكام السعر في مصر؟"),
                )
            ),
            highlightComments = listOf(
                HighlightComment("هل يوجد شاحن سريع في العلبة؟", likes = 31, replies = 4, author = "أحمد", tag = "سؤال بارز"),
            ),
            relatedSources = listOf(
                RelatedSourceItem("خبر إطلاق الهاتف محلياً", "اليوم السابع", "مصر", "https://example.com/news-1", "2027-01-01", "news"),
                RelatedSourceItem("نقاش المستخدمين عن عمر البطارية", "Hacker News", "عالمي", "https://news.ycombinator.com/item?id=1", "2027-01-01", "community"),
                RelatedSourceItem("هاتف ذكي — تعريف ومواصفات", "ويكيبيديا العربية", "مرجع عربي", "https://ar.wikipedia.org/wiki/هاتف_ذكي", "2027-01-01", "encyclopedia"),
            ),
            limitations = "لا تمثل التعليقات الرقمية مسحاً إحصائياً شاملاً لجميع المشترين.",
        )

        val csvFile = ReportExporter.exportCsvFile(context(), report)
        assertTrue(csvFile.exists() && csvFile.length() > 200)
        val csvText = csvFile.readText(Charsets.UTF_8)
        assertTrue(csvText.startsWith("\uFEFFsection,label,priority_or_tag"))
        assertTrue(csvText.contains("\"highlight_comment\",\"أحمد\""))
        assertTrue(csvText.contains("\"evidence_news\",\"خبر إطلاق الهاتف محلياً\""))
        assertTrue(csvText.contains("\"evidence_discussion\",\"نقاش المستخدمين عن عمر البطارية\""))
        assertTrue(csvText.contains("\"evidence_reference\",\"هاتف ذكي — تعريف ومواصفات\""))
        assertTrue(csvText.contains("\"\"البطارية\"\""))

        val blocks = ReportExporter.buildPdfBlocks(report)
        assertTrue(blocks.any { it.text.contains("تعليقات الجمهور البارزة") && it.isRtl })
        assertTrue(blocks.any { it.text == "أخبار مستقلة (1)" && it.isRtl })
        assertTrue(blocks.any { it.text == "نقاشات مجتمعية (1)" && it.isRtl })
        assertTrue(blocks.any { it.text == "مراجع معرفية (1)" && it.isRtl })
        val placed = ReportExporter.paginatePdfBlocks(blocks)
        assertTrue(placed.isNotEmpty())
        assertTrue(placed.all { it.y + it.estimatedHeight <= 842f - 40f + 0.5f })
    }

    @Test
    fun exportEnglishReport_csvPreservesQuotesAndPdfPlanUsesLtrForEnglishBlocks() {
        val report = MarsedReport(
            query = "Electric Vehicle Adoption: Pricing, Charging & Warranty",
            sourceMode = "YOUTUBE_COMMENTS",
            countries = listOf("الولايات المتحدة", "المملكة المتحدة"),
            summary = "Viewers praised efficiency, \"real-world\" range, and quiet cabins, while raising concerns about fast-charging reliability.\nLine two retained cleanly.",
            sentimentPositive = 48,
            sentimentNeutral = 27,
            sentimentNegative = 25,
            confidenceScore = 81,
            sampleCountLabel = "85 verified comments",
            intents = listOf(
                AudienceIntent(
                    type = "سؤال يحتاج إجابة",
                    description = "Repeated questions about battery degradation after 100,000 miles.",
                    count = 14,
                    priority = IntentPriority.HIGH.name,
                    recommendation = "Publish warranty benchmarks and third-party lab links.",
                    evidenceQuotes = listOf("How does fast charging affect winter range?"),
                )
            ),
            proArguments = listOf("Lower total cost of ownership", "Instant torque and quiet ride"),
            conArguments = listOf("Inconsistent highway chargers", "Higher upfront insurance"),
            relatedSources = listOf(
                RelatedSourceItem("EV charging reliability study", "Reuters", "الولايات المتحدة", "https://example.com/ev", "2027-01-01", "news"),
                RelatedSourceItem("Ask HN: Living with an EV in winter", "Hacker News", "عالمي", "https://news.ycombinator.com/item?id=2", "2027-01-01", "community"),
            ),
            limitations = "Online comments skew toward early adopters and enthusiasts.",
        )

        val csv = ReportExporter.buildCsvContent(report)
        assertTrue(csv.contains("\"Electric Vehicle Adoption: Pricing, Charging & Warranty\""))
        assertTrue(csv.contains("\"\"real-world\"\" range"))
        assertFalse(csv.contains("cabins, while raising concerns about fast-charging reliability.\nLine two"))
        assertTrue(csv.contains("Line two retained cleanly."))
        assertTrue(csv.contains("\"evidence_news\",\"EV charging reliability study\""))
        assertTrue(csv.contains("\"evidence_discussion\",\"Ask HN: Living with an EV in winter\""))

        val blocks = ReportExporter.buildPdfBlocks(report)
        val summaryBlock = blocks.first { it.text.startsWith("Viewers praised efficiency") }
        assertFalse("Pure English block must use LTR direction", summaryBlock.isRtl)
        val titleBlock = blocks.first { it.text.startsWith("Electric Vehicle Adoption") }
        assertFalse(titleBlock.isRtl)
        val placed = ReportExporter.paginatePdfBlocks(blocks)
        assertTrue(placed.isNotEmpty())
        assertTrue(placed.any { it.text.contains("Line two retained cleanly.") })
    }

    @Test
    fun exportLongBilingualReport_paginatesAcrossMultiplePagesWithoutClippingOrDroppingCsvRows() {
        val longParagraph = (1..45).joinToString(" ") { idx ->
            "الفقرة رقم $idx: تحليل تفصيلي لتغيرات الرأي العام حول البنية التحتية للسيارات الكهربائية charging infrastructure cost and reliability benchmark #$idx."
        }
        val report = MarsedReport(
            query = "تقرير طويل مزدوج اللغة — Long Bilingual Stress Test Report",
            sourceMode = "YOUTUBE_COMMENTS",
            countries = listOf("مصر", "السعودية", "المغرب", "الولايات المتحدة"),
            summary = longParagraph,
            sentimentPositive = 40,
            sentimentNeutral = 30,
            sentimentNegative = 30,
            confidenceScore = 88,
            sampleCountLabel = "100 comments",
            fetchedCommentsCount = 100,
            filteredSpamCount = 14,
            contentVsCommentsSummary = longParagraph.take(1200),
            emotions = (1..6).map { EmotionBreakdown("شعور $it / Emotion $it", 15, "ملاحظة تفصيلية رقم $it حول سبب ظهور الشعور.") },
            intents = (1..16).map { idx ->
                AudienceIntent(
                    type = "نية جمهور رقم $idx",
                    description = "وصف موسّع للنية رقم $idx يتضمن مقارنة بين السوق العربي والعالمي وتفاصيل السعر والخدمة والدعم الفني.",
                    count = idx + 2,
                    priority = if (idx % 3 == 0) IntentPriority.HIGH.name else IntentPriority.MEDIUM.name,
                    recommendation = "توصية تنفيذية واضحة رقم $idx تتطلب متابعة فريق المحتوى والمنتج.",
                    evidenceQuotes = listOf("اقتباس دليل رقم $idx من تعليقات YouTube الحقيقية"),
                )
            },
            timestampInsights = (1..8).map { TimestampInsight("0$it:15", "محور نقاش عند الدقيقة 0$it:15", "تعليق مرجعي طويل رقم $it", it * 2) },
            highlightComments = (1..10).map { HighlightComment("تعليق بارز رقم $it — Detailed viewer feedback #$it", it * 5, it, "مستخدم $it", "أكثر تفاعلاً") },
            proArguments = (1..20).map { "حجة مؤيدة رقم $it: جودة ممتازة وتوفير ملموس في التكاليف اليومية (Supporting argument #$it)." },
            conArguments = (1..20).map { "اعتراض معارض رقم $it: ضعف تغطية الصيانة وارتفاع سعر قطع الغيار (Counter-argument #$it)." },
            unansweredQuestions = (1..20).map { "سؤال لم يُجب رقم $it: متى يتوفر التحديث الجديد رسمياً في السوق المحلي؟" },
            relatedSources = (1..12).map { idx ->
                val type = when (idx % 3) {
                    0 -> "encyclopedia"
                    1 -> "news"
                    else -> "community"
                }
                RelatedSourceItem("مصدر دليل رقم $idx — Evidence item #$idx", "ناشر $idx", "مصر", "https://example.com/src/$idx", "2027-01-01", type)
            },
            countryComparisons = (1..5).map { CountryComparison("دولة $it", "نبرة متوازنة", "هموم محلية $it", "ملاحظة لهجة $it", "أولوية $it") },
            limitations = "قيود منهجية مفصّلة: هذا التقرير يختبر تصدير PDF متعدد الصفحات وملفات CSV الكبيرة.",
        )

        val csvFile = ReportExporter.exportCsvFile(context(), report)
        val csvLines = csvFile.readText(Charsets.UTF_8).lines().filter { it.isNotBlank() }
        // 1 header + 1 report + 3 sentiment + 1 stats + 1 content_vs_comments + 6 emotions + 16 intents
        // + 8 timestamps + 10 highlight_comments + 20 pro + 20 con + 20 questions + 12 evidence + 5 country + 1 limitations = 125
        assertEquals(125, csvLines.size)

        val placed = ReportExporter.paginatePdfBlocks(ReportExporter.buildPdfBlocks(report))
        val pageCount = (placed.maxOfOrNull { it.pageIndex } ?: -1) + 1
        assertTrue("Expected multi-page pagination (>=3 pages), got $pageCount", pageCount >= 3)
        // Verify start and end of the ultra-long paragraph both survived pagination
        val combinedText = placed.joinToString("\n") { it.text }
        assertTrue(combinedText.contains("الفقرة رقم 1:"))
        assertTrue(combinedText.contains("الفقرة رقم 45:"))
        assertTrue(combinedText.contains("قيود منهجية مفصّلة"))
        assertTrue(placed.all { it.y + it.estimatedHeight <= 842f - 40f + 0.5f })
    }
}
