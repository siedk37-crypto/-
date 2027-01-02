package com.example.data.analytics

import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import kotlin.math.abs

enum class ShiftSeverity {
    CRITICAL,
    WATCH,
}

data class ReportComparisonResult(
    val left: MarsedReport,
    val right: MarsedReport,
    val positiveDelta: Int,
    val neutralDelta: Int,
    val negativeDelta: Int,
    val confidenceDelta: Int,
    val sharedIntentTypes: List<String>,
    val leftOnlyIntents: List<String>,
    val rightOnlyIntents: List<String>,
    val sharedCountries: List<String>,
    val sharedKeywords: List<String>,
    val summaryLineAr: String,
)

data class TopicTrendSeries(
    val normalizedTopic: String,
    val displayTopic: String,
    val points: List<MarsedReport>,
    val latestPositiveDelta: Int,
    val latestNegativeDelta: Int,
)

data class SentimentShiftAlert(
    val topic: String,
    val severity: ShiftSeverity,
    val messageAr: String,
    val positiveDelta: Int,
    val negativeDelta: Int,
    val highPriorityIntentCount: Int,
    val reportsCount: Int,
    val targetReport: MarsedReport,
)

object ReportComparator {

    private val MULTI_SPACE_REGEX = Regex("\\s+")

    internal fun normalizeTopicKey(query: String): String =
        query.trim().lowercase().replace(MULTI_SPACE_REGEX, " ")

    fun compare(left: MarsedReport, right: MarsedReport): ReportComparisonResult {
        val posDelta = right.sentimentPositive - left.sentimentPositive
        val neuDelta = right.sentimentNeutral - left.sentimentNeutral
        val negDelta = right.sentimentNegative - left.sentimentNegative
        val confDelta = right.confidenceScore - left.confidenceScore

        val leftIntents = left.intents.map { it.type.trim() }.filter { it.isNotBlank() }.toSet()
        val rightIntents = right.intents.map { it.type.trim() }.filter { it.isNotBlank() }.toSet()
        val sharedIntents = leftIntents.intersect(rightIntents).sorted()
        val leftOnly = leftIntents.subtract(rightIntents).sorted()
        val rightOnly = rightIntents.subtract(leftIntents).sorted()

        val sharedCountries = left.countries.map { it.trim() }.filter { it.isNotBlank() }.toSet()
            .intersect(right.countries.map { it.trim() }.filter { it.isNotBlank() }.toSet())
            .sorted()

        val sharedKeywords = left.expandedKeywords.map { it.trim() }.filter { it.isNotBlank() }.toSet()
            .intersect(right.expandedKeywords.map { it.trim() }.filter { it.isNotBlank() }.toSet())
            .sorted()

        val summary = buildString {
            when {
                abs(posDelta) < 3 && abs(negDelta) < 3 ->
                    append("التوجه العام متقارب جداً بين التقريرين")
                posDelta > 0 && negDelta <= 0 ->
                    append("التقرير الثاني أكثر إيجابية بمقدار +$posDelta% وأقل معارضة بمقدار ${negDelta}%")
                negDelta > 0 ->
                    append("ارتفعت نبرة المعارضة في التقرير الثاني بمقدار +$negDelta% مقابل تغيّر الإيجابية بـ ${formatSigned(posDelta)}%")
                else ->
                    append("تغيّر المؤيد بـ ${formatSigned(posDelta)}% والمعارض بـ ${formatSigned(negDelta)}%")
            }
            if (sharedIntents.isNotEmpty()) {
                append("، مع ${sharedIntents.size} نوايا مشتركة.")
            } else {
                append("، دون تطابق مباشر في فئات النوايا.")
            }
        }

        return ReportComparisonResult(
            left = left,
            right = right,
            positiveDelta = posDelta,
            neutralDelta = neuDelta,
            negativeDelta = negDelta,
            confidenceDelta = confDelta,
            sharedIntentTypes = sharedIntents,
            leftOnlyIntents = leftOnly,
            rightOnlyIntents = rightOnly,
            sharedCountries = sharedCountries,
            sharedKeywords = sharedKeywords,
            summaryLineAr = summary,
        )
    }

    fun buildTrendSeries(reports: List<MarsedReport>): List<TopicTrendSeries> {
        if (reports.size < 2) return emptyList()
        return reports
            .filter { it.query.isNotBlank() }
            .groupBy { normalizeTopicKey(it.query) }
            .mapNotNull { (key, group) ->
                if (group.size < 2) return@mapNotNull null
                val ordered = group.sortedWith(
                    compareBy<MarsedReport> { it.createdAt?.seconds ?: Long.MAX_VALUE }
                        .thenBy { it.createdAt?.nanoseconds ?: 0 }
                )
                val first = ordered.first()
                val last = ordered.last()
                TopicTrendSeries(
                    normalizedTopic = key,
                    displayTopic = last.query.trim(),
                    points = ordered,
                    latestPositiveDelta = last.sentimentPositive - first.sentimentPositive,
                    latestNegativeDelta = last.sentimentNegative - first.sentimentNegative,
                )
            }
            .sortedByDescending { abs(it.latestNegativeDelta) + abs(it.latestPositiveDelta) }
    }

    fun detectShiftAlerts(
        reports: List<MarsedReport>,
        thresholdPercent: Int = 15,
    ): List<SentimentShiftAlert> {
        val alerts = mutableListOf<SentimentShiftAlert>()
        val seenAlertTopics = mutableSetOf<String>()

        // 1. Multi-snapshot sentiment swing alerts
        buildTrendSeries(reports).forEach { series ->
            val prev = series.points[series.points.size - 2]
            val latest = series.points.last()
            val posDelta = latest.sentimentPositive - prev.sentimentPositive
            val negDelta = latest.sentimentNegative - prev.sentimentNegative
            val highPrioCount = latest.intents.count { it.priorityEnum() == IntentPriority.HIGH }

            if (negDelta >= thresholdPercent) {
                seenAlertTopics.add(series.normalizedTopic)
                alerts.add(
                    SentimentShiftAlert(
                        topic = series.displayTopic,
                        severity = if (negDelta >= thresholdPercent + 10 || latest.sentimentNegative >= 55) {
                            ShiftSeverity.CRITICAL
                        } else {
                            ShiftSeverity.WATCH
                        },
                        messageAr = "ارتفاع المعارضة بمقدار +$negDelta% مقارنة بالتقرير السابق (وصلت إلى ${latest.sentimentNegative}%).",
                        positiveDelta = posDelta,
                        negativeDelta = negDelta,
                        highPriorityIntentCount = highPrioCount,
                        reportsCount = series.points.size,
                        targetReport = latest,
                    )
                )
            } else if (posDelta <= -thresholdPercent) {
                seenAlertTopics.add(series.normalizedTopic)
                alerts.add(
                    SentimentShiftAlert(
                        topic = series.displayTopic,
                        severity = ShiftSeverity.WATCH,
                        messageAr = "تراجع النبرة المؤيدة بمقدار $posDelta% مقارنة بالتقرير السابق (حالياً ${latest.sentimentPositive}%).",
                        positiveDelta = posDelta,
                        negativeDelta = negDelta,
                        highPriorityIntentCount = highPrioCount,
                        reportsCount = series.points.size,
                        targetReport = latest,
                    )
                )
            }
        }

        // 2. Single-report high-negative / high-priority intent watch
        reports.forEach { report ->
            val key = normalizeTopicKey(report.query)
            if (key in seenAlertTopics) return@forEach
            val highPrioCount = report.intents.count { it.priorityEnum() == IntentPriority.HIGH }
            if (report.sentimentNegative >= 55 && highPrioCount >= 2) {
                seenAlertTopics.add(key)
                alerts.add(
                    SentimentShiftAlert(
                        topic = report.query.trim(),
                        severity = ShiftSeverity.WATCH,
                        messageAr = "معارضة مرتفعة (${report.sentimentNegative}%) مع $highPrioCount نوايا عالية الأولوية تتطلب متابعة.",
                        positiveDelta = 0,
                        negativeDelta = 0,
                        highPriorityIntentCount = highPrioCount,
                        reportsCount = 1,
                        targetReport = report,
                    )
                )
            }
        }

        return alerts.sortedBy { if (it.severity == ShiftSeverity.CRITICAL) 0 else 1 }.take(5)
    }

    fun formatSigned(value: Int): String = if (value > 0) "+$value" else "$value"
}
