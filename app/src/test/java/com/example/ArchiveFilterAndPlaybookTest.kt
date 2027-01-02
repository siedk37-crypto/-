package com.example

import com.example.data.analytics.ActionPlaybookBuilder
import com.example.data.analytics.ArchiveFilterMode
import com.example.data.analytics.ArchiveQueryEngine
import com.example.data.analytics.ArchiveSortMode
import com.example.data.analytics.ReportComparator
import com.example.data.model.AudienceIntent
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import com.example.data.model.SourceMode
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveFilterAndPlaybookTest {

    private fun sampleReports(): List<MarsedReport> = listOf(
        MarsedReport(
            id = "r1",
            query = "السيارات الكهربائية",
            sourceMode = SourceMode.YOUTUBE_COMMENTS.name,
            countries = listOf("مصر", "السعودية"),
            confidenceScore = 88,
            sentimentPositive = 50,
            sentimentNeutral = 25,
            sentimentNegative = 25,
            expandedKeywords = listOf("شحن سريع", "أسعار البطاريات"),
            pinned = true,
            createdAt = Timestamp(1000L, 0),
        ),
        MarsedReport(
            id = "r2",
            query = "التعليم الرقمي",
            sourceMode = SourceMode.URL_FETCHED.name,
            countries = listOf("المغرب"),
            confidenceScore = 72,
            sentimentPositive = 30,
            sentimentNeutral = 20,
            sentimentNegative = 50,
            expandedKeywords = listOf("منصات تعليمية"),
            pinned = false,
            createdAt = Timestamp(2000L, 0),
        ),
        MarsedReport(
            id = "r3",
            query = "العمل عن بعد",
            sourceMode = SourceMode.EXPLORATORY_AI.name,
            countries = listOf("مصر"),
            confidenceScore = 58,
            sentimentPositive = 60,
            sentimentNeutral = 25,
            sentimentNegative = 15,
            expandedKeywords = listOf("إنتاجية"),
            pinned = false,
            createdAt = Timestamp(3000L, 0),
        ),
    )

    @Test
    fun archiveQueryEngine_filtersByModeCountryAndKeyword() {
        val reports = sampleReports()

        val pinnedOnly = ArchiveQueryEngine.filterAndSort(reports, "", ArchiveFilterMode.PINNED)
        assertEquals(listOf("r1"), pinnedOnly.map { it.id })

        val commentsOnly = ArchiveQueryEngine.filterAndSort(reports, "", ArchiveFilterMode.COMMENTS)
        assertEquals(listOf("r1"), commentsOnly.map { it.id })

        val linksOnly = ArchiveQueryEngine.filterAndSort(reports, "", ArchiveFilterMode.LINKS)
        assertEquals(listOf("r2"), linksOnly.map { it.id })

        val byCountry = ArchiveQueryEngine.filterAndSort(reports, "", ArchiveFilterMode.ALL, countryFilter = "مصر")
        assertEquals(listOf("r1", "r3"), byCountry.map { it.id })

        val byExpandedKeyword = ArchiveQueryEngine.filterAndSort(reports, "البطاريات", ArchiveFilterMode.ALL)
        assertEquals(listOf("r1"), byExpandedKeyword.map { it.id })
    }

    @Test
    fun archiveQueryEngine_sortsByConfidenceAndDissent() {
        val reports = sampleReports()

        val byConfidence = ArchiveQueryEngine.filterAndSort(
            reports, "", ArchiveFilterMode.ALL, sortMode = ArchiveSortMode.HIGHEST_CONFIDENCE
        )
        assertEquals(listOf("r1", "r2", "r3"), byConfidence.map { it.id })

        val byDissent = ArchiveQueryEngine.filterAndSort(
            reports, "", ArchiveFilterMode.ALL, sortMode = ArchiveSortMode.HIGHEST_DISSENT
        )
        assertEquals(listOf("r2", "r1", "r3"), byDissent.map { it.id })
    }

    @Test
    fun actionPlaybookBuilder_prioritizesHighIntentsQuestionsAndObjections() {
        val report = MarsedReport(
            id = "p1",
            query = "مراجعة هاتف اقتصادي",
            sourceMode = SourceMode.YOUTUBE_COMMENTS.name,
            confidenceScore = 82,
            sentimentPositive = 30,
            sentimentNeutral = 20,
            sentimentNegative = 50,
            intents = listOf(
                AudienceIntent(
                    type = "طلب محتوى",
                    description = "مقارنة مع منافس",
                    count = 5,
                    priority = IntentPriority.LOW.name,
                    recommendation = "إنتاج حلقة مقارنة مباشرة.",
                ),
                AudienceIntent(
                    type = "نية شراء",
                    description = "أسئلة متكررة عن السعر والضمان",
                    count = 14,
                    priority = IntentPriority.HIGH.name,
                    recommendation = "نشر جدول الأسعار ومنافذ البيع الرسمية.",
                ),
            ),
            unansweredQuestions = listOf("هل يدعم الشحن السريع؟"),
            conArguments = listOf("ضعف الكاميرا الليلية مقارنة بالسعر"),
        )

        val playbook = ActionPlaybookBuilder.build(report)
        assertTrue(playbook.executiveHeadline.contains("مؤشر معارضة تقديري مرتفع"))
        assertEquals("نية شراء", playbook.items.first().title)
        assertTrue(playbook.items.first().isHighPriority)
        assertTrue(playbook.shareableText.contains("خطة الاستجابة العملية"))
        assertTrue(playbook.shareableText.contains("هل يدعم الشحن السريع؟"))
        assertTrue(playbook.shareableText.contains("ضعف الكاميرا الليلية"))
    }

    @Test
    fun reportComparator_toShareableText_includesDeltasAndNewArguments() {
        val left = MarsedReport(
            id = "l",
            query = "الطاقة الشمسية",
            sentimentPositive = 55,
            sentimentNeutral = 25,
            sentimentNegative = 20,
            confidenceScore = 70,
            expandedKeywords = listOf("تركيب منزلي", "دعم حكومي"),
            proArguments = listOf("توفير طويل الأمد"),
            conArguments = listOf("تكلفة التأسيس"),
        )
        val right = MarsedReport(
            id = "r",
            query = "الطاقة الشمسية",
            sentimentPositive = 35,
            sentimentNeutral = 25,
            sentimentNegative = 40,
            confidenceScore = 80,
            expandedKeywords = listOf("تركيب منزلي", "صيانة البطاريات"),
            proArguments = listOf("توفير طويل الأمد", "استقلالية الطاقة"),
            conArguments = listOf("تكلفة التأسيس", "نقص قطع الغيار"),
        )

        val comparison = ReportComparator.compare(left, right)
        val shared = ReportComparator.toShareableText(comparison)
        assertTrue(shared.contains("مقارنة تقارير الرأي العام"))
        assertTrue(shared.contains("(-20%)"))
        assertTrue(shared.contains("(+20%)"))
        assertTrue(shared.contains("صيانة البطاريات"))
        assertTrue(shared.contains("نقص قطع الغيار"))
    }
}
