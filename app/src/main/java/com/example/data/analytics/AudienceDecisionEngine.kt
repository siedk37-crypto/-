package com.example.data.analytics

import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport

/** Evidence-aware decision support. Recommendations are advisory, not automatic decisions. */
data class DecisionAssessment(
    val recommendation: String,
    val rationale: String,
    val confidenceLabel: String,
    val evidenceLabel: String,
    val priorityLabel: String,
    val alternatives: List<String>,
    val caveat: String,
)

object AudienceDecisionEngine {
    fun assess(report: MarsedReport): DecisionAssessment {
        val directSample = report.fetchedCommentsCount.coerceAtLeast(0)
        val strongestIntent = report.intents
            .filter {
                it.priorityEnum() == IntentPriority.HIGH &&
                    it.count > 0 &&
                    it.evidenceQuotes.any(String::isNotBlank)
            }
            .maxWithOrNull(
            compareBy<com.example.data.model.AudienceIntent> {
                when (it.priorityEnum()) { IntentPriority.HIGH -> 3; IntentPriority.MEDIUM -> 2; IntentPriority.LOW -> 1 }
            }.thenBy { it.count }
        )
        val confidence = report.confidenceScore.coerceIn(0, 100)
        val recommendation: String
        val rationale: String
        val priority: String
        val alternatives = mutableListOf<String>()
        when {
            confidence < 45 || directSample == 0 -> {
                recommendation = "لا تتخذ قراراً تنفيذياً نهائياً الآن؛ اجمع أدلة مباشرة إضافية أولاً."
                rationale = "الأدلة الحالية أو درجة الثقة لا تكفيان لتبرير تدخل واسع."
                priority = "أولوية التحقق"
                alternatives += "إجراء مقابلات أو استطلاع قصير مع الجمهور المستهدف."
                alternatives += "جمع عينة تعليقات أكبر ومتنوعة من أكثر من مصدر."
            }
            report.sentimentNegative >= 45 && report.conArguments.isNotEmpty() -> {
                recommendation = "ابدأ باختبار معالجة أبرز اعتراض متكرر قبل توسيع النشاط."
                rationale = "ارتفاع التوجه السلبي مع وجود اعتراضات موثقة يشير إلى ضرورة اختبار سبب الرفض."
                priority = "مرتفعة"
                alternatives += "نشر توضيح موثق إذا كان الاعتراض ناتجاً عن نقص معلومات."
                alternatives += "تعديل المنتج أو الرسالة إذا دعمت الأدلة وجود مشكلة فعلية."
            }
            strongestIntent != null && strongestIntent.priorityEnum() == IntentPriority.HIGH -> {
                recommendation = strongestIntent.recommendation.ifBlank { "اختبر استجابة محدودة لنية الجمهور ذات الأولوية العالية: " + strongestIntent.type + "." }
                rationale = "توجد نية مصنفة عالية الأولوية مدعومة بـ " + strongestIntent.count + " تعليقاً مباشراً مطابقاً للاقتباسات."
                priority = "مرتفعة"
                alternatives += "تنفيذ تجربة محدودة قبل اعتماد التغيير على نطاق واسع."
                alternatives += "مقارنة الاستجابة بين شرائح أو مصادر مختلفة."
            }
            report.unansweredQuestions.isNotEmpty() -> {
                recommendation = "أجب عن أكثر الأسئلة تكراراً، ثم قِس تغير الأسئلة والاعتراضات."
                rationale = "الأسئلة غير المجابة تمثل فجوة معلومات يمكن التعامل معها بتكلفة محدودة."
                priority = "متوسطة"
                alternatives += "إضافة إجابات موثقة إلى المحتوى أو صفحة الأسئلة الشائعة."
            }
            else -> {
                recommendation = "ابدأ بتجربة صغيرة قابلة للقياس، ولا تعمم النتيجة قبل مقارنة بيانات ما بعد التنفيذ."
                rationale = "لا توجد إشارة واحدة كافية لترجيح قرار كبير على البدائل."
                priority = "متوسطة"
                alternatives += "اختبار رسالتين أو إجراءين ومقارنة الاستجابة."
            }
        }
        val verifiedQuoteCount = report.intents.flatMap { it.evidenceQuotes }
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().size
        val evidenceLabel = when {
            directSample > 0 -> "تعليقات مباشرة مجلوبة: $directSample | اقتباسات مطابقة: $verifiedQuoteCount"
            else -> "لا يوجد عدد مثبت لتعليقات مباشرة في التقرير"
        }
        val confidenceLabel = "تقدير النموذج غير معاير إحصائياً: $confidence%"
        return DecisionAssessment(
            recommendation, rationale, confidenceLabel, evidenceLabel, priority, alternatives,
            "هذه توصية مساعدة وليست قراراً آلياً. التعليقات المنشورة لا تمثل بالضرورة جميع الجمهور، ويجب مراجعة جودة العينة والسياق والتكلفة قبل التنفيذ."
        )
    }
}