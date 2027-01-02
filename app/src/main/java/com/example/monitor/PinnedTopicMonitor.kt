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
import com.example.data.network.RelatedSourcesFetcher
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class MonitoredTopic(
    val query: String,
    val countries: List<String>,
    val lastFingerprint: String = "",
)

data class MonitorSnapshot(
    val enabled: Boolean,
    val topicsCount: Int,
    val lastCheckedAtMillis: Long,
    val lastNewItemsCount: Int,
)

object MonitorPreferences {
    private const val PREFS_NAME = "marsed_topic_monitor_prefs"
    private const val KEY_ENABLED = "monitor_enabled"
    private const val KEY_TOPICS_JSON = "monitored_topics_json"
    private const val KEY_LAST_CHECKED = "last_checked_at"
    private const val KEY_LAST_NEW_COUNT = "last_new_items_count"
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
        )
    }

    fun recordCheckResult(context: Context, timestampMillis: Long, newItemsCount: Int) {
        prefs(context).edit()
            .putLong(KEY_LAST_CHECKED, timestampMillis)
            .putInt(KEY_LAST_NEW_COUNT, newItemsCount.coerceAtLeast(0))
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
            .distinctBy { normalizeKey(it.query) }
            .take(MAX_MONITORED_TOPICS)
            .map { report ->
                val key = normalizeKey(report.query)
                MonitoredTopic(
                    query = report.query.trim().take(160),
                    countries = report.countries.ifEmpty { listOf("مصر", "السعودية") }.take(4),
                    lastFingerprint = existingByKey[key]?.lastFingerprint.orEmpty(),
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
            obj.put("countries", JSONArray(t.countries.take(4)))
            obj.put("lastFingerprint", t.lastFingerprint.take(64))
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
                    val countriesArr = obj.optJSONArray("countries")
                    val countries = buildList {
                        if (countriesArr != null) {
                            for (j in 0 until minOf(countriesArr.length(), 4)) {
                                val c = countriesArr.optString(j).trim()
                                if (c.isNotBlank()) add(c)
                            }
                        }
                    }.ifEmpty { listOf("مصر", "السعودية") }
                    add(
                        MonitoredTopic(
                            query = query,
                            countries = countries,
                            lastFingerprint = obj.optString("lastFingerprint"),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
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
                description = "تنبيهات محلية عند ظهور تغطية أو نقاشات جديدة حول موضوعاتك المثبّتة."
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
        val changedTopics = mutableListOf<Pair<String, Int>>()

        for (topic in topics) {
            val sources = fetcher.fetchAllOpenSources(topic.query, topic.countries)
            val newFingerprint = MonitorPreferences.computeFingerprint(sources.map { it.title })
            if (newFingerprint.isNotBlank() &&
                topic.lastFingerprint.isNotBlank() &&
                newFingerprint != topic.lastFingerprint
            ) {
                changedTopics.add(topic.query to sources.size)
            }
            updatedTopics.add(
                topic.copy(
                    lastFingerprint = newFingerprint.ifBlank { topic.lastFingerprint }
                )
            )
        }

        MonitorPreferences.saveTopics(applicationContext, updatedTopics)
        MonitorPreferences.recordCheckResult(
            applicationContext,
            System.currentTimeMillis(),
            changedTopics.size,
        )

        if (changedTopics.isNotEmpty() && canPostNotifications()) {
            postSummaryNotification(changedTopics)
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

    private fun postSummaryNotification(changed: List<Pair<String, Int>>) {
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
            "ظهرت تغطية أو نقاشات جديدة حول «${changed[0].first.take(60)}» (${changed[0].second} مصادر)."
        } else {
            "رُصدت تحديثات جديدة حول ${changed.size} موضوعات مثبّتة في أرشيف مرصد."
        }

        val notification = NotificationCompat.Builder(applicationContext, TopicMonitorScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("تحديث من مرصد MARSED")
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
