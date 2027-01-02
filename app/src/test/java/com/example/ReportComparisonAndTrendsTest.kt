package com.example

import com.example.data.analytics.ReportComparator
import com.example.data.analytics.ShiftSeverity
import com.example.data.model.AudienceIntent
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReportComparisonAndTrendsTest {

    @Test
    fun compare_computesExactDeltasAndSharedIntentsKeywordsCountries() {
        val left = MarsedReport(
            id = "r1",
            query = "السيارات الكهربائية",
            countries = listOf("مصر", "السعودية"),
            sentimentPositive = 55,
            sentimentNeutral = 25,
            sentimentNegative = 20,
            confidenceScore = 65,
            intents = listOf(
                AudienceIntent(type = "سؤال يحتاج إجابة", priority = IntentPriority.HIGH.name),
                AudienceIntent(type = "نية شراء أو اهتمام تجاري", priority = IntentPriority.HIGH.name),
            ),
            expandedKeywords = listOf("شحن", "سعر", "بطارية"),
        )
        val right = MarsedReport(
            id = "r2",
            query = "أسعار السيارات الكهربائية",
            countries = listOf("مصر", "المغرب"),
            sentimentPositive = 35,
            sentimentNeutral = 25,
            sentimentNegative = 40,
            confidenceScore = 80,
            intents = listOf(
                AudienceIntent(type = "سؤال يحتاج إجابة", priority = IntentPriority.HIGH.name),
                AudienceIntent(type = "اعتراض أو رفض", priority = IntentPriority.LOW.name),
            ),
            expandedKeywords = listOf("سعر", "ضرائب"),
        )

        val result = ReportComparator.compare(left, right)
        assertEquals(-20, result.positiveDelta)
        assertEquals(0, result.neutralDelta)
        assertEquals(20, result.negativeDelta)
        assertEquals(15, result.confidenceDelta)
        assertEquals(listOf("سؤال يحتاج إجابة"), result.sharedIntentTypes)
        assertEquals(listOf("نية شراء أو اهتمام تجاري"), result.leftOnlyIntents)
        assertEquals(listOf("اعتراض أو رفض"), result.rightOnlyIntents)
        assertEquals(listOf("مصر"), result.sharedCountries)
        assertEquals(listOf("سعر"), result.sharedKeywords)
        assertTrue(result.summaryLineAr.contains("+20%"))
    }

    @Test
    fun buildTrendSeries_ordersChronologicallyAndGroupsNormalizedTopics() {
        val older = MarsedReport(
            id = "t1",
            query = "  الذكاء   الاصطناعي ",
            sentimentPositive = 60,
            sentimentNegative = 15,
            createdAt = Timestamp(1_700_000_000L, 0),
        )
        val newer = MarsedReport(
            id = "t2",
            query = "الذكاء الاصطناعي",
            sentimentPositive = 40,
            sentimentNegative = 42,
            createdAt = Timestamp(1_700_086_400L, 0),
        )
        val singleTopic = MarsedReport(
            id = "t3",
            query = "موضوع منفرد",
            sentimentPositive = 50,
            sentimentNegative = 20,
            createdAt = Timestamp(1_700_050_000L, 0),
        )

        val trends = ReportComparator.buildTrendSeries(listOf(newer, singleTopic, older))
        assertEquals(1, trends.size)
        assertEquals(listOf("t1", "t2"), trends[0].points.map { it.id })
        assertEquals(-20, trends[0].latestPositiveDelta)
        assertEquals(27, trends[0].latestNegativeDelta)
    }

    @Test
    fun detectShiftAlerts_detectsNegativeSpikeAndSingleReportCrisisWatch() {
        val older = MarsedReport(
            id = "a1",
            query = "خدمة التوصيل",
            sentimentPositive = 60,
            sentimentNegative = 15,
            createdAt = Timestamp(1_700_000_000L, 0),
        )
        val newerSpike = MarsedReport(
            id = "a2",
            query = "خدمة التوصيل",
            sentimentPositive = 30,
            sentimentNegative = 45,
            createdAt = Timestamp(1_700_086_400L, 0),
        )
        val singleCrisis = MarsedReport(
            id = "c1",
            query = "تطبيق البنك",
            sentimentPositive = 15,
            sentimentNegative = 65,
            intents = listOf(
                AudienceIntent(type = "نقد مفيد / اقتراح تحسين", priority = IntentPriority.HIGH.name),
                AudienceIntent(type = "سؤال يحتاج إجابة", priority = IntentPriority.HIGH.name),
            ),
            createdAt = Timestamp(1_700_090_000L, 0),
        )
        val calmReport = MarsedReport(
            id = "ok1",
            query = "موضوع هادئ",
            sentimentPositive = 70,
            sentimentNegative = 10,
        )

        val alerts = ReportComparator.detectShiftAlerts(listOf(older, newerSpike, singleCrisis, calmReport))
        assertEquals(2, alerts.size)
        assertEquals("خدمة التوصيل", alerts[0].topic)
        assertEquals(ShiftSeverity.CRITICAL, alerts[0].severity)
        assertEquals(30, alerts[0].negativeDelta)

        assertEquals("تطبيق البنك", alerts[1].topic)
        assertEquals(ShiftSeverity.WATCH, alerts[1].severity)
        assertEquals(2, alerts[1].highPriorityIntentCount)
    }

    @Test
    fun detectShiftAlerts_detectsTopicAndArgumentShiftWithoutSentimentSpike() {
        val older = MarsedReport(
            id = "s1",
            query = "الدفع الإلكتروني",
            sentimentPositive = 50,
            sentimentNegative = 25,
            expandedKeywords = listOf("محفظة", "بطاقة"),
            proArguments = listOf("سهولة الدفع"),
            conArguments = listOf("انقطاع الشبكة"),
            createdAt = Timestamp(1_700_000_000L, 0),
        )
        val newer = MarsedReport(
            id = "s2",
            query = "الدفع الإلكتروني",
            sentimentPositive = 48,
            sentimentNegative = 27,
            expandedKeywords = listOf("محفظة", "رسوم التحويل", "حدود السحب"),
            proArguments = listOf("سهولة الدفع"),
            conArguments = listOf("انقطاع الشبكة", "ارتفاع رسوم التحويل", "ضعف الدعم الفني"),
            createdAt = Timestamp(1_700_086_400L, 0),
        )

        val alerts = ReportComparator.detectShiftAlerts(listOf(older, newer))
        assertEquals(1, alerts.size)
        assertEquals(ShiftSeverity.WATCH, alerts[0].severity)
        assertTrue(alerts[0].addedTopics.contains("رسوم التحويل"))
        assertEquals(2, alerts[0].addedArgumentsCount)
        assertTrue(alerts[0].messageAr.contains("تغيّر في بنية النقاش"))
    }
}
