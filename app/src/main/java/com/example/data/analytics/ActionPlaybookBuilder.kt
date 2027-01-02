package com.example.data.analytics

import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport

data class PlaybookActionItem(
    val title: String,
    val detail: String,
    val categoryLabel: String,
    val isHighPriority: Boolean,
)

data class ReportActionPlaybook(
    val topic: String,
    val executiveHeadline: String,
    val items: List<PlaybookActionItem>,
    val shareableText: String,
    val decision: DecisionAssessment,
)

object ActionPlaybookBuilder {

    fun build(report: MarsedReport): ReportActionPlaybook {
        val actions = mutableListOf<PlaybookActionItem>()
        val decision = AudienceDecisionEngine.assess(report)

        // 1. Prioritize actionable recommendations directly from Audience Intent Engine
        val orderedIntents = report.intents.sortedWith(
            compareBy<com.example.data.model.AudienceIntent> {
                when (it.priorityEnum()) {
                    IntentPriority.HIGH -> 0
                    IntentPriority.MEDIUM -> 1
                    IntentPriority.LOW -> 2
                }
            }.thenByDescending { it.count }
        )

        orderedIntents.take(5).forEach { intent ->
            val detail = intent.recommendation.trim().ifBlank { intent.description.trim() }
            if (detail.isNotBlank()) {
                actions.add(
                    PlaybookActionItem(
                        title = intent.type.ifBlank { "استجابة لنية جمهور" },
                        detail = detail,
                        categoryLabel = "نية • ${intent.priorityEnum().labelAr}",
                        isHighPriority = intent.priorityEnum() == IntentPriority.HIGH,
                    )
                )
            }
        }

        // 2. Add unanswered questions requiring factual clarification
        report.unansweredQuestions.take(3).forEach { question ->
            if (question.isNotBlank()) {
                actions.add(
                    PlaybookActionItem(
                        title = "إجابة على سؤال معلّق",
                        detail = question.trim(),
                        categoryLabel = "توضيح مباشر",
                        isHighPriority = false,
                    )
                )
            }
        }

        // 3. Flag top counter-argument to address respectfully when dissent is elevated
        if (report.sentimentNegative >= 30 && report.conArguments.isNotEmpty()) {
            report.conArguments.take(2).forEach { con ->
                if (con.isNotBlank()) {
                    actions.add(
                        PlaybookActionItem(
                            title = "معالجة اعتراض رئيسي",
                            detail = con.trim(),
                            categoryLabel = "احتواء نقد",
                            isHighPriority = report.sentimentNegative >= 45,
                        )
                    )
                }
            }
        }

        val headline = when {
            report.sentimentNegative >= 50 ->
                "مؤشر معارضة تقديري مرتفع (${report.sentimentNegative}%) — يُنصح بمراجعة الاعتراضات والأسئلة المعلّقة أولاً."
            report.sentimentPositive >= 55 ->
                "مؤشر إيجابي تقديري (${report.sentimentPositive}%) — فرصة لاختبار تعزيز المحتوى التفاعلي وتلبية طلبات الجمهور."
            else ->
                "نقاش متوازن أو متباين — ركّز على توضيح الأسئلة المتكررة والاستجابة للنوايا ذات الأولوية العالية."
        }

        val shareable = buildString {
            appendLine("خطة الاستجابة العملية — MARSED")
            appendLine("الموضوع: ${report.query}")
            appendLine("التقييم: $headline")
            appendLine()
            appendLine("القرار المقترح (${decision.priorityLabel}): ${decision.recommendation}")
            appendLine("مبرراته: ${decision.rationale}")
            appendLine("الثقة: ${decision.confidenceLabel} | الأدلة: ${decision.evidenceLabel}")
            decision.alternatives.forEach { appendLine("بديل: $it") }
            appendLine("تنبيه: ${decision.caveat}")
            appendLine()
            if (actions.isEmpty()) {
                appendLine("لا توجد إجراءات تفصيلية مستخرجة لهذا التقرير بعد.")
            } else {
                actions.forEachIndexed { idx, item ->
                    val prio = if (item.isHighPriority) " [أولوية عالية]" else ""
                    appendLine("${idx + 1}. ${item.title}$prio (${item.categoryLabel})")
                    appendLine("   - ${item.detail}")
                }
            }
            if (report.confidenceScore > 0) {
                appendLine()
                appendLine("ملاحظة: مبني على تقرير بدرجة ثقة ${report.confidenceScore}% (${report.sourceModeEnum().labelAr}).")
            }
        }.trim()

        return ReportActionPlaybook(
            topic = report.query,
            executiveHeadline = headline,
            items = actions,
            shareableText = shareable,
            decision = decision,
        )
    }
}
