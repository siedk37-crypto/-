package com.example

import com.example.data.analytics.AudienceDecisionEngine
import com.example.data.model.AudienceIntent
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import com.example.data.model.SourceMode
import org.junit.Assert.assertTrue
import org.junit.Test

class AudienceDecisionEngineTest {
    @Test
    fun lowConfidenceWithoutDirectEvidence_recommendsMoreEvidence() {
        val result = AudienceDecisionEngine.assess(
            MarsedReport(query = "اختبار", confidenceScore = 30, sourceMode = SourceMode.EXPLORATORY_AI.name)
        )
        assertTrue(result.recommendation.contains("اجمع أدلة مباشرة"))
        assertTrue(result.priorityLabel.contains("التحقق"))
        assertTrue(result.caveat.contains("ليست قراراً آلياً"))
    }

    @Test
    fun negativeSentimentAndObjections_recommendsTestingObjectionResponse() {
        val result = AudienceDecisionEngine.assess(
            MarsedReport(
                confidenceScore = 80,
                fetchedCommentsCount = 120,
                sentimentNegative = 52,
                conArguments = listOf("السعر مرتفع")
            )
        )
        assertTrue(result.recommendation.contains("معالجة أبرز اعتراض"))
        assertTrue(result.evidenceLabel.contains("120"))
        assertTrue(result.alternatives.isNotEmpty())
    }

    @Test
    fun highPriorityIntent_informsRecommendation() {
        val result = AudienceDecisionEngine.assess(
            MarsedReport(
                confidenceScore = 82,
                fetchedCommentsCount = 80,
                intents = listOf(
                    AudienceIntent(
                        type = "طلب مقارنة",
                        count = 18,
                        priority = IntentPriority.HIGH.name,
                        recommendation = "إعداد مقارنة موثقة بين البدائل.",
                        evidenceQuotes = listOf("أريد مقارنة موثقة بين البدائل")
                    )
                )
            )
        )
        assertTrue(result.recommendation.contains("مقارنة موثقة"))
        assertTrue(result.priorityLabel == "مرتفعة")
    }
    @Test
    fun highPriorityIntentWithoutVerifiedQuote_doesNotDriveDecision() {
        val result = AudienceDecisionEngine.assess(
            MarsedReport(
                confidenceScore = 88,
                fetchedCommentsCount = 15,
                intents = listOf(
                    AudienceIntent(
                        type = "سؤال يحتاج إجابة",
                        count = 4,
                        priority = IntentPriority.HIGH.name,
                        recommendation = "تثبيت تعليق يوضح اسم الفيلم."
                    )
                )
            )
        )
        assertTrue(result.recommendation.contains("تجربة صغيرة قابلة للقياس"))
    }

    @Test
    fun highPriorityIntentWithZeroSupportingComments_doesNotDriveDecision() {
        val result = AudienceDecisionEngine.assess(
            MarsedReport(
                confidenceScore = 88,
                fetchedCommentsCount = 15,
                intents = listOf(
                    AudienceIntent(
                        type = "طلب محتوى",
                        count = 0,
                        priority = IntentPriority.HIGH.name,
                        evidenceQuotes = listOf("أريد المزيد")
                    )
                )
            )
        )
        assertTrue(result.recommendation.contains("تجربة صغيرة قابلة للقياس"))
    }

    @Test
    fun zeroDirectComments_requiresEvidenceEvenWhenModelConfidenceIsHigh() {
        val result = AudienceDecisionEngine.assess(
            MarsedReport(
                confidenceScore = 88,
                intents = listOf(
                    AudienceIntent(
                        type = "طلب محتوى",
                        count = 7,
                        priority = IntentPriority.HIGH.name,
                        evidenceQuotes = listOf("مثال نمطي: أريد المزيد")
                    )
                )
            )
        )
        assertTrue(result.recommendation.contains("اجمع أدلة مباشرة"))
        assertTrue(result.evidenceLabel.contains("لا يوجد عدد مثبت"))
    }

}
