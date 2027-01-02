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
    val addedKeywords: List<String> = emptyList(),
    val removedKeywords: List<String> = emptyList(),
    val addedProArguments: List<String> = emptyList(),
    val addedConArguments: List<String> = emptyList(),
    val summaryLineAr: String,
)

data class TopicTrendSeries(
    val normalizedTopic: String,
    val displayTopic: String,
    val points: List<MarsedReport>,
    val latestPositiveDelta: Int,
    val latestNegativeDelta: Int,
    val emergingKeywords: List<String> = emptyList(),
    val newArgumentsCount: Int = 0,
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
    val addedTopics: List<String> = emptyList(),
    val addedArgumentsCount: Int = 0,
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

        val leftKeywords = left.expandedKeywords.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val rightKeywords = right.expandedKeywords.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val sharedKeywords = leftKeywords.intersect(rightKeywords).sorted()
        val addedKeywords = rightKeywords.subtract(leftKeywords).sorted()
        val removedKeywords = leftKeywords.subtract(rightKeywords).sorted()

        val leftProNorm = left.proArguments.map { normalizeTopicKey(it) }.toSet()
        val leftConNorm = left.conArguments.map { normalizeTopicKey(it) }.toSet()
        val addedProArgs = right.proArguments
            .filter { it.isNotBlank() && normalizeTopicKey(it) !in leftProNorm }
        val addedConArgs = right.conArguments
            .filter { it.isNotBlank() && normalizeTopicKey(it) !in leftConNorm }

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
                append("، مع ${sharedIntents.size} نوايا مشتركة")
            } else {
                append("، دون تطابق مباشر في فئات النوايا")
            }
            if (addedKeywords.isNotEmpty()) {
                append("، وظهرت موضوعات جديدة (${addedKeywords.take(3).joinToString("، ")})")
            }
            if (addedConArgs.isNotEmpty()) {
                append("، و${addedConArgs.size} اعتراضات جديدة")
            }
            append(".")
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
            addedKeywords = addedKeywords,
            removedKeywords = removedKeywords,
            addedProArguments = addedProArgs,
            addedConArguments = addedConArgs,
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
                val prev = ordered[ordered.size - 2]
                val last = ordered.last()
                val prevKw = prev.expandedKeywords.map { normalizeTopicKey(it) }.toSet()
                val emergingKw = last.expandedKeywords
                    .filter { it.isNotBlank() && normalizeTopicKey(it) !in prevKw }
                    .take(5)
                val prevArgs = (prev.proArguments + prev.conArguments).map { normalizeTopicKey(it) }.toSet()
                val newArgsCount = (last.proArguments + last.conArguments)
                    .count { it.isNotBlank() && normalizeTopicKey(it) !in prevArgs }

                TopicTrendSeries(
                    normalizedTopic = key,
                    displayTopic = last.query.trim(),
                    points = ordered,
                    latestPositiveDelta = last.sentimentPositive - first.sentimentPositive,
                    latestNegativeDelta = last.sentimentNegative - first.sentimentNegative,
                    emergingKeywords = emergingKw,
                    newArgumentsCount = newArgsCount,
                )
            }
            .sortedByDescending { abs(it.latestNegativeDelta) + abs(it.latestPositiveDelta) + it.newArgumentsCount * 2 }
    }

    fun detectShiftAlerts(
        reports: List<MarsedReport>,
        thresholdPercent: Int = 15,
    ): List<SentimentShiftAlert> {
        val alerts = mutableListOf<SentimentShiftAlert>()
        val seenAlertTopics = mutableSetOf<String>()

        // 1. Multi-snapshot sentiment, topic, and argument shift alerts
        buildTrendSeries(reports).forEach { series ->
            val prev = series.points[series.points.size - 2]
            val latest = series.points.last()
            val comp = compare(prev, latest)
            val posDelta = comp.positiveDelta
            val negDelta = comp.negativeDelta
            val highPrioCount = latest.intents.count { it.priorityEnum() == IntentPriority.HIGH }
            val newArgsTotal = comp.addedProArguments.size + comp.addedConArguments.size

            val extras = buildList {
                if (comp.addedKeywords.isNotEmpty()) {
                    add("موضوعات جديدة: ${comp.addedKeywords.take(3).joinToString("، ")}")
                }
                if (comp.addedConArguments.isNotEmpty()) {
                    add("${comp.addedConArguments.size} حجج معارضة جديدة")
                } else if (comp.addedProArguments.isNotEmpty()) {
                    add("${comp.addedProArguments.size} حجج مؤيدة جديدة")
                }
            }
            val extraSuffix = if (extras.isNotEmpty()) " • ${extras.joinToString(" | ")}" else ""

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
                        messageAr = "ارتفاع المعارضة بمقدار +$negDelta% مقارنة بالتقرير السابق (وصلت إلى ${latest.sentimentNegative}%)$extraSuffix.",
                        positiveDelta = posDelta,
                        negativeDelta = negDelta,
                        highPriorityIntentCount = highPrioCount,
                        reportsCount = series.points.size,
                        targetReport = latest,
                        addedTopics = comp.addedKeywords.take(5),
                        addedArgumentsCount = newArgsTotal,
                    )
                )
            } else if (posDelta <= -thresholdPercent) {
                seenAlertTopics.add(series.normalizedTopic)
                alerts.add(
                    SentimentShiftAlert(
                        topic = series.displayTopic,
                        severity = ShiftSeverity.WATCH,
                        messageAr = "تراجع النبرة المؤيدة بمقدار $posDelta% مقارنة بالتقرير السابق (حالياً ${latest.sentimentPositive}%)$extraSuffix.",
                        positiveDelta = posDelta,
                        negativeDelta = negDelta,
                        highPriorityIntentCount = highPrioCount,
                        reportsCount = series.points.size,
                        targetReport = latest,
                        addedTopics = comp.addedKeywords.take(5),
                        addedArgumentsCount = newArgsTotal,
                    )
                )
            } else if (comp.addedKeywords.size >= 2 || newArgsTotal >= 2) {
                seenAlertTopics.add(series.normalizedTopic)
                alerts.add(
                    SentimentShiftAlert(
                        topic = series.displayTopic,
                        severity = ShiftSeverity.WATCH,
                        messageAr = "رُصد تغيّر في بنية النقاش دون قفزة حادة في المشاعر${extraSuffix}.",
                        positiveDelta = posDelta,
                        negativeDelta = negDelta,
                        highPriorityIntentCount = highPrioCount,
                        reportsCount = series.points.size,
                        targetReport = latest,
                        addedTopics = comp.addedKeywords.take(5),
                        addedArgumentsCount = newArgsTotal,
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

    fun toShareableText(comparison: ReportComparisonResult): String = buildString {
        appendLine("مقارنة تقارير الرأي العام — MARSED")
        appendLine("التقرير (أ): ${comparison.left.query}")
        appendLine("التقرير (ب): ${comparison.right.query}")
        appendLine()
        appendLine("الخلاصة: ${comparison.summaryLineAr}")
        appendLine()
        appendLine("تغيّر المؤشرات (ب مقابل أ):")
        appendLine("- المؤيد: ${comparison.left.sentimentPositive}% ← ${comparison.right.sentimentPositive}% (${formatSigned(comparison.positiveDelta)}%)")
        appendLine("- المحايد: ${comparison.left.sentimentNeutral}% ← ${comparison.right.sentimentNeutral}% (${formatSigned(comparison.neutralDelta)}%)")
        appendLine("- المعارض: ${comparison.left.sentimentNegative}% ← ${comparison.right.sentimentNegative}% (${formatSigned(comparison.negativeDelta)}%)")
        appendLine("- الثقة: ${comparison.left.confidenceScore}% ← ${comparison.right.confidenceScore}% (${formatSigned(comparison.confidenceDelta)}%)")
        if (comparison.sharedIntentTypes.isNotEmpty()) {
            appendLine()
            appendLine("نوايا مشتركة: ${comparison.sharedIntentTypes.joinToString("، ")}")
        }
        if (comparison.addedKeywords.isNotEmpty()) {
            appendLine("موضوعات جديدة في (ب): ${comparison.addedKeywords.take(8).joinToString("، ")}")
        }
        if (comparison.removedKeywords.isNotEmpty()) {
            appendLine("موضوعات تراجعت عن (أ): ${comparison.removedKeywords.take(6).joinToString("، ")}")
        }
        if (comparison.addedProArguments.isNotEmpty()) {
            appendLine()
            appendLine("حجج مؤيدة جديدة في (ب):")
            comparison.addedProArguments.take(4).forEach { appendLine("- $it") }
        }
        if (comparison.addedConArguments.isNotEmpty()) {
            appendLine()
            appendLine("اعتراضات جديدة في (ب):")
            comparison.addedConArguments.take(4).forEach { appendLine("- $it") }
        }
    }.trim()
}
