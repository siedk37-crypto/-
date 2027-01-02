package com.example.monitor

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.model.MarsedReport
import com.example.data.model.RelatedSourceItem
import com.example.data.network.RelatedSourcesFetcher
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class MonitoredTopic(
    val query: String,
    val countries: List<String>,
    val lastFingerprint: String = "",
    val lastSentimentPositive: Int = 0,
    val lastSentimentNeutral: Int = 0,
    val lastSentimentNegative: Int = 0,
    val lastKeywords: List<String> = emptyList(),
    val lastProArguments: List<String> = emptyList(),
    val lastConArguments: List<String> = emptyList(),
    val lastSourceTerms: List<String> = emptyList(),
    val lastReportId: String = "",
    val lastChangeSummary: String = "",
)

data class TopicShiftAssessment(
    val sentimentPositiveDelta: Int = 0,
    val sentimentNegativeDelta: Int = 0,
    val addedTopics: List<String> = emptyList(),
    val removedTopics: List<String> = emptyList(),
    val addedProArguments: List<String> = emptyList(),
    val addedConArguments: List<String> = emptyList(),
    val newSourceTerms: List<String> = emptyList(),
    val newSourceCategories: List<String> = emptyList(),
    val headlineFingerprintChanged: Boolean = false,
) {
    val hasMeaningfulShift: Boolean
        get() = abs(sentimentPositiveDelta) >= 10 ||
            abs(sentimentNegativeDelta) >= 10 ||
            addedTopics.isNotEmpty() ||
            addedProArguments.isNotEmpty() ||
            addedConArguments.isNotEmpty() ||
            newSourceTerms.isNotEmpty() ||
            headlineFingerprintChanged

    fun toArabicSummary(): String {
        val parts = buildList {
            if (abs(sentimentNegativeDelta) >= 10) {
                val sign = if (sentimentNegativeDelta > 0) "+$sentimentNegativeDelta" else "$sentimentNegativeDelta"
                add("المعارضة $sign%")
            }
            if (abs(sentimentPositiveDelta) >= 10) {
                val sign = if (sentimentPositiveDelta > 0) "+$sentimentPositiveDelta" else "$sentimentPositiveDelta"
                add("المؤيد $sign%")
            }
            if (addedTopics.isNotEmpty()) {
                add("موضوعات جديدة: ${addedTopics.take(3).joinToString("، ")}")
            }
            if (addedConArguments.isNotEmpty()) {
                add("${addedConArguments.size} حجج معارضة جديدة")
            }
            if (addedProArguments.isNotEmpty()) {
                add("${addedProArguments.size} حجج مؤيدة جديدة")
            }
            if (newSourceTerms.isNotEmpty()) {
                add("محاور ناشئة في المصادر: ${newSourceTerms.take(3).joinToString("، ")}")
            }
            if (newSourceCategories.isNotEmpty()) {
                add("فئات أدلة جديدة: ${newSourceCategories.joinToString("، ")}")
            }
            if (isEmpty() && headlineFingerprintChanged) {
                add("تحديث في عناوين التغطية")
            }
        }
        return parts.joinToString(" • ")
    }
}

data class MonitorSnapshot(
    val enabled: Boolean,
    val topicsCount: Int,
    val lastCheckedAtMillis: Long,
    val lastNewItemsCount: Int,
    val lastSummaryLine: String = "",
)

object OpinionShiftAnalyzer {
    private val STOP_WORDS = setOf(
        "في", "من", "على", "إلى", "عن", "مع", "هذا", "هذه", "التي", "الذي", "كما", "لكن", "أو",
        "the", "and", "for", "with", "that", "from", "this", "are", "was", "have", "about", "into",
    )
    private val SPLIT_REGEX = Regex("[^\\p{L}\\p{N}]+")

    internal fun extractSalientTerms(sources: List<RelatedSourceItem>, limit: Int = 12): List<String> {
        if (sources.isEmpty()) return emptyList()
        val counts = linkedMapOf<String, Int>()
        sources.forEach { src ->
            SPLIT_REGEX.split(src.title.lowercase())
                .map { it.trim() }
                .filter { it.length >= 4 && it !in STOP_WORDS && it.none(Char::isDigit) }
                .distinct()
                .forEach { token ->
                    counts[token] = (counts[token] ?: 0) + 1
                }
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    fun compareReportBaseline(
        previous: MonitoredTopic,
        latest: MarsedReport,
    ): TopicShiftAssessment {
        val hasPreviousReport = previous.lastReportId.isNotBlank() ||
            previous.lastKeywords.isNotEmpty() ||
            previous.lastProArguments.isNotEmpty() ||
            previous.lastConArguments.isNotEmpty() ||
            previous.lastSentimentPositive > 0 ||
            previous.lastSentimentNegative > 0
        if (!hasPreviousReport) return TopicShiftAssessment()

        val prevKeywords = previous.lastKeywords.map { MonitorPreferences.normalizeKey(it) }.toSet()
        val latestKeywords = (latest.expandedKeywords + latest.intents.map { it.type })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { MonitorPreferences.normalizeKey(it) }
        val addedTopics = latestKeywords.filter { MonitorPreferences.normalizeKey(it) !in prevKeywords }.take(5)
        val removedTopics = previous.lastKeywords.filter { prev ->
            val norm = MonitorPreferences.normalizeKey(prev)
            latestKeywords.none { MonitorPreferences.normalizeKey(it) == norm }
        }.take(5)

        val prevPro = previous.lastProArguments.map { MonitorPreferences.normalizeKey(it) }.toSet()
        val prevCon = previous.lastConArguments.map { MonitorPreferences.normalizeKey(it) }.toSet()
        val addedPro = latest.proArguments.filter { it.isNotBlank() && MonitorPreferences.normalizeKey(it) !in prevPro }.take(5)
        val addedCon = latest.conArguments.filter { it.isNotBlank() && MonitorPreferences.normalizeKey(it) !in prevCon }.take(5)

        return TopicShiftAssessment(
            sentimentPositiveDelta = latest.sentimentPositive - previous.lastSentimentPositive,
            sentimentNegativeDelta = latest.sentimentNegative - previous.lastSentimentNegative,
            addedTopics = addedTopics,
            removedTopics = removedTopics,
            addedProArguments = addedPro,
            addedConArguments = addedCon,
        )
    }

    fun compareSourceCheck(
        previous: MonitoredTopic,
        sources: List<RelatedSourceItem>,
        newFingerprint: String,
    ): TopicShiftAssessment {
        val fpChanged = previous.lastFingerprint.isNotBlank() &&
            newFingerprint.isNotBlank() &&
            previous.lastFingerprint != newFingerprint
        if (!fpChanged) return TopicShiftAssessment()

        val latestTerms = extractSalientTerms(sources)
        val prevTerms = previous.lastSourceTerms.map { it.lowercase() }.toSet()
        val newTerms = if (prevTerms.isNotEmpty()) {
            latestTerms.filter { it.lowercase() !in prevTerms }.take(4)
        } else {
            emptyList()
        }
        val categories = sources.map { it.evidenceCategory().shortLabelAr }.distinct()
        return TopicShiftAssessment(
            newSourceTerms = newTerms,
            newSourceCategories = if (newTerms.isNotEmpty()) categories else emptyList(),
            headlineFingerprintChanged = true,
        )
    }
}

object MonitorPreferences {
    private const val PREFS_NAME = "marsed_topic_monitor_prefs"
    private const val KEY_ENABLED = "monitor_enabled"
    private const val KEY_TOPICS_JSON = "monitored_topics_json"
    private const val KEY_LAST_CHECKED = "last_checked_at"
    private const val KEY_LAST_NEW_COUNT = "last_new_items_count"
    private const val KEY_LAST_SUMMARY = "last_shift_summary"
    private const val MAX_MONITORED_TOPICS = 3

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getSnapshot(context: Context): MonitorSnapshot {
        val p = prefs(context)
        return MonitorSnapshot(
            enabled = p.getBoolean(KEY_ENABLED, false),
            topicsCount = loadTopics(context).size,
            lastCheckedAtMillis = p.getLong(KEY_LAST_CHECKED, 0L),
            lastNewItemsCount = p.getInt(KEY_LAST_NEW_COUNT, 0),
            lastSummaryLine = p.getString(KEY_LAST_SUMMARY, "").orEmpty(),
        )
    }

    fun recordCheckResult(
        context: Context,
        timestampMillis: Long,
        newItemsCount: Int,
        summaryLine: String = "",
    ) {
        prefs(context).edit()
            .putLong(KEY_LAST_CHECKED, timestampMillis)
            .putInt(KEY_LAST_NEW_COUNT, newItemsCount.coerceAtLeast(0))
            .putString(KEY_LAST_SUMMARY, summaryLine.take(300))
            .apply()
    }

    fun loadTopics(context: Context): List<MonitoredTopic> {
        val raw = prefs(context).getString(KEY_TOPICS_JSON, "[]").orEmpty()
        return parseTopicsJson(raw)
    }

    fun saveTopics(context: Context, topics: List<MonitoredTopic>) {
        val json = serializeTopicsJson(topics.take(MAX_MONITORED_TOPICS))
        prefs(context).edit().putString(KEY_TOPICS_JSON, json).apply()
    }

    fun syncFromReports(context: Context, reports: List<MarsedReport>): List<MonitoredTopic> {
        val existingByKey = loadTopics(context).associateBy { normalizeKey(it.query) }
        val pinnedUnique = reports
            .filter { it.pinned && it.query.isNotBlank() }
            .groupBy { normalizeKey(it.query) }
            .values
            .take(MAX_MONITORED_TOPICS)
            .map { group ->
                val ordered = group.sortedWith(
                    compareBy<MarsedReport> { it.createdAt?.seconds ?: Long.MAX_VALUE }
                        .thenBy { it.createdAt?.nanoseconds ?: 0 }
                )
                val latest = ordered.last()
                val key = normalizeKey(latest.query)
                val existing = existingByKey[key]
                val baseline = when {
                    existing != null && existing.lastReportId != latest.id -> existing
                    ordered.size >= 2 -> {
                        val prev = ordered[ordered.size - 2]
                        MonitoredTopic(
                            query = prev.query,
                            countries = prev.countries,
                            lastSentimentPositive = prev.sentimentPositive,
                            lastSentimentNeutral = prev.sentimentNeutral,
                            lastSentimentNegative = prev.sentimentNegative,
                            lastKeywords = (prev.expandedKeywords + prev.intents.map { it.type }).distinct().take(12),
                            lastProArguments = prev.proArguments.take(8),
                            lastConArguments = prev.conArguments.take(8),
                            lastReportId = prev.id,
                        )
                    }
                    else -> existing
                }
                val shiftSummary = baseline?.let {
                    val assessment = OpinionShiftAnalyzer.compareReportBaseline(it, latest)
                    if (assessment.hasMeaningfulShift) assessment.toArabicSummary() else existing?.lastChangeSummary.orEmpty()
                } ?: existing?.lastChangeSummary.orEmpty()

                MonitoredTopic(
                    query = latest.query.trim().take(160),
                    countries = latest.countries.ifEmpty { listOf("مصر", "السعودية") }.take(6),
                    lastFingerprint = existing?.lastFingerprint.orEmpty(),
                    lastSentimentPositive = latest.sentimentPositive,
                    lastSentimentNeutral = latest.sentimentNeutral,
                    lastSentimentNegative = latest.sentimentNegative,
                    lastKeywords = (latest.expandedKeywords + latest.intents.map { it.type })
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinctBy { normalizeKey(it) }
                        .take(12),
                    lastProArguments = latest.proArguments.take(8),
                    lastConArguments = latest.conArguments.take(8),
                    lastSourceTerms = existing?.lastSourceTerms.orEmpty(),
                    lastReportId = latest.id,
                    lastChangeSummary = shiftSummary.take(260),
                )
            }
        saveTopics(context, pinnedUnique)
        return pinnedUnique
    }

    internal fun normalizeKey(query: String): String =
        query.trim().lowercase().replace(Regex("\\s+"), " ")

    internal fun computeFingerprint(titles: List<String>): String {
        if (titles.isEmpty()) return ""
        val joined = titles.map { normalizeKey(it) }.distinct().sorted().take(12).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(joined.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    internal fun serializeTopicsJson(topics: List<MonitoredTopic>): String {
        val arr = JSONArray()
        topics.forEach { t ->
            val obj = JSONObject()
            obj.put("query", t.query.take(160))
            obj.put("countries", JSONArray(t.countries.take(6)))
            obj.put("lastFingerprint", t.lastFingerprint.take(64))
            obj.put("lastSentimentPositive", t.lastSentimentPositive)
            obj.put("lastSentimentNeutral", t.lastSentimentNeutral)
            obj.put("lastSentimentNegative", t.lastSentimentNegative)
            obj.put("lastKeywords", JSONArray(t.lastKeywords.take(12)))
            obj.put("lastProArguments", JSONArray(t.lastProArguments.take(8)))
            obj.put("lastConArguments", JSONArray(t.lastConArguments.take(8)))
            obj.put("lastSourceTerms", JSONArray(t.lastSourceTerms.take(12)))
            obj.put("lastReportId", t.lastReportId.take(128))
            obj.put("lastChangeSummary", t.lastChangeSummary.take(260))
            arr.put(obj)
        }
        return arr.toString()
    }

    internal fun parseTopicsJson(raw: String): List<MonitoredTopic> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until minOf(arr.length(), MAX_MONITORED_TOPICS)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val query = obj.optString("query").trim()
                    if (query.isBlank()) continue
                    val countries = obj.optJSONArray("countries").toCleanStringList(6)
                        .ifEmpty { listOf("مصر", "السعودية") }
                    add(
                        MonitoredTopic(
                            query = query,
                            countries = countries,
                            lastFingerprint = obj.optString("lastFingerprint"),
                            lastSentimentPositive = obj.optInt("lastSentimentPositive", 0),
                            lastSentimentNeutral = obj.optInt("lastSentimentNeutral", 0),
                            lastSentimentNegative = obj.optInt("lastSentimentNegative", 0),
                            lastKeywords = obj.optJSONArray("lastKeywords").toCleanStringList(12),
                            lastProArguments = obj.optJSONArray("lastProArguments").toCleanStringList(8),
                            lastConArguments = obj.optJSONArray("lastConArguments").toCleanStringList(8),
                            lastSourceTerms = obj.optJSONArray("lastSourceTerms").toCleanStringList(12),
                            lastReportId = obj.optString("lastReportId"),
                            lastChangeSummary = obj.optString("lastChangeSummary"),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun JSONArray?.toCleanStringList(maxItems: Int): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(length(), maxItems)) {
                val value = optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    }
}

object TopicMonitorScheduler {
    private const val PERIODIC_WORK_NAME = "marsed_pinned_topic_monitor_periodic"
    private const val IMMEDIATE_WORK_NAME = "marsed_pinned_topic_monitor_now"
    const val CHANNEL_ID = "marsed_topic_monitor_channel"

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "متابعة الموضوعات المثبّتة",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "تنبيهات محلية عند تغيّر الموضوعات أو الحجج أو ظهور أدلة جديدة حول موضوعاتك المثبّتة."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun setMonitoringEnabled(context: Context, enabled: Boolean) {
        MonitorPreferences.setEnabled(context, enabled)
        val wm = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            ensureNotificationChannel(context)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<PinnedTopicMonitorWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        }
    }

    fun triggerImmediateCheck(context: Context) {
        ensureNotificationChannel(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<PinnedTopicMonitorWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun syncPinnedTopics(context: Context, reports: List<MarsedReport>) {
        MonitorPreferences.syncFromReports(context, reports)
    }
}

class PinnedTopicMonitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val topics = MonitorPreferences.loadTopics(applicationContext)
        if (topics.isEmpty()) {
            MonitorPreferences.recordCheckResult(applicationContext, System.currentTimeMillis(), 0)
            return Result.success()
        }

        val fetcher = RelatedSourcesFetcher(maxPerCountry = 2, maxTotal = 8)
        val updatedTopics = mutableListOf<MonitoredTopic>()
        val changedSummaries = mutableListOf<Pair<String, String>>()

        for (topic in topics) {
            val sources = fetcher.fetchAllOpenSources(topic.query, topic.countries)
            val newFingerprint = MonitorPreferences.computeFingerprint(sources.map { it.title })
            val assessment = OpinionShiftAnalyzer.compareSourceCheck(topic, sources, newFingerprint)
            val latestTerms = OpinionShiftAnalyzer.extractSalientTerms(sources)

            val changeNote = if (assessment.hasMeaningfulShift) {
                assessment.toArabicSummary().also { summary ->
                    changedSummaries.add(topic.query to summary)
                }
            } else {
                topic.lastChangeSummary
            }

            updatedTopics.add(
                topic.copy(
                    lastFingerprint = newFingerprint.ifBlank { topic.lastFingerprint },
                    lastSourceTerms = latestTerms.ifEmpty { topic.lastSourceTerms },
                    lastChangeSummary = changeNote.take(260),
                )
            )
        }

        val aggregateSummary = changedSummaries.joinToString(" | ") { (q, note) ->
            "${q.take(28)}: $note"
        }

        MonitorPreferences.saveTopics(applicationContext, updatedTopics)
        MonitorPreferences.recordCheckResult(
            applicationContext,
            System.currentTimeMillis(),
            changedSummaries.size,
            aggregateSummary,
        )

        if (changedSummaries.isNotEmpty() && canPostNotifications()) {
            postSummaryNotification(changedSummaries)
        }
        return Result.success()
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun postSummaryNotification(changed: List<Pair<String, String>>) {
        TopicMonitorScheduler.ensureNotificationChannel(applicationContext)
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = if (changed.size == 1) {
            "«${changed[0].first.take(45)}» — ${changed[0].second}"
        } else {
            "رُصدت تحولات في ${changed.size} موضوعات مثبّتة: ${changed.joinToString(" • ") { it.first.take(24) }}"
        }

        val notification = NotificationCompat.Builder(applicationContext, TopicMonitorScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_marsed)
            .setContentTitle("تحول في الرأي العام — مرصد MARSED")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(2042, notification)
        }
    }
}
