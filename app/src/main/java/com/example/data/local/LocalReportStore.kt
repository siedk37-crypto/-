package com.example.data.local

import android.content.Context
import com.example.data.model.MarsedReport
import com.google.firebase.Timestamp
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.Date
import java.util.UUID

/**
 * Private on-device copy of the most recently saved reports.
 *
 * Files live in the app's internal storage and are not shared with other apps.
 * Firebase server timestamps are intentionally cleared in the local representation.
 */
class LocalReportStore(context: Context) {
    data class StoredReport(val localId: String, val report: MarsedReport)

    private val directory = File(context.applicationContext.filesDir, "marsed-reports")
    private val latestFile = File(directory, "latest")
    private val adapter: JsonAdapter<MarsedReport> = Moshi.Builder()
        .add(Timestamp::class.java, TimestampJsonAdapter())
        .addLast(KotlinJsonAdapterFactory())
        .build()
        .adapter(MarsedReport::class.java)

    @Synchronized
    fun save(report: MarsedReport, existingLocalId: String? = null): String {
        check(directory.exists() || directory.mkdirs()) {
            "تعذر إنشاء مساحة حفظ التقارير على الجهاز."
        }
        val localId = existingLocalId?.takeIf { it.matches(Regex("[a-fA-F0-9-]{36}")) }
            ?: UUID.randomUUID().toString()
        val target = File(directory, "$localId.json")
        val temporary = File(directory, "$localId.tmp")
        val safeReport = report.copy(createdAt = null, updatedAt = null)
        temporary.writeText(adapter.toJson(safeReport), Charsets.UTF_8)
        if (target.exists() && !target.delete()) {
            temporary.delete()
            error("تعذر تحديث النسخة المحلية من التقرير.")
        }
        if (!temporary.renameTo(target)) {
            temporary.delete()
            error("تعذر إتمام حفظ التقرير على الجهاز.")
        }
        latestFile.writeText(localId, Charsets.UTF_8)
        return localId
    }

    @Synchronized
    fun loadAll(): List<StoredReport> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles { candidate -> candidate.isFile && candidate.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { file ->
                runCatching {
                    val localId = file.name.removeSuffix(".json")
                    val report = adapter.fromJson(file.readText(Charsets.UTF_8)) ?: return@runCatching null
                    StoredReport(localId, report)
                }.getOrNull()
            }.orEmpty()
    }

    @Synchronized
    fun loadLatest(): StoredReport? {
        if (!directory.exists()) return null
        val preferredId = latestFile.takeIf { it.isFile }?.readText(Charsets.UTF_8)?.trim()
        val file = preferredId
            ?.takeIf { it.matches(Regex("[a-fA-F0-9-]{36}")) }
            ?.let { File(directory, "$it.json") }
            ?.takeIf { it.isFile }
            ?: directory.listFiles { candidate -> candidate.isFile && candidate.name.endsWith(".json") }
                ?.maxByOrNull { it.lastModified() }
            ?: return null
        val localId = file.name.removeSuffix(".json")
        val report = adapter.fromJson(file.readText(Charsets.UTF_8)) ?: return null
        return StoredReport(localId, report)
    }

    private class TimestampJsonAdapter : JsonAdapter<Timestamp>() {
        override fun fromJson(reader: JsonReader): Timestamp? {
            if (reader.peek() == JsonReader.Token.NULL) return reader.nextNull()
            return Timestamp(Date(reader.nextLong()))
        }

        override fun toJson(writer: JsonWriter, value: Timestamp?) {
            if (value == null) writer.nullValue()
            else writer.value(value.toDate().time)
        }
    }
}
