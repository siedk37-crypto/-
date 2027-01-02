package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.model.MarsedReport
import com.example.data.model.SourceMode
import com.example.monitor.MonitorPreferences
import com.example.monitor.MonitoredTopic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PinnedTopicMonitorTest {

    @Test
    fun serializeAndParseTopics_roundTripsAndHandlesBadJson() {
        val topics = listOf(
            MonitoredTopic("السيارات الكهربائية", listOf("مصر", "السعودية"), "abc123"),
            MonitoredTopic("الذكاء الاصطناعي", listOf("عالمي"), "def456"),
        )
        val raw = MonitorPreferences.serializeTopicsJson(topics)
        val parsed = MonitorPreferences.parseTopicsJson(raw)
        assertEquals(2, parsed.size)
        assertEquals("السيارات الكهربائية", parsed[0].query)
        assertEquals(listOf("مصر", "السعودية"), parsed[0].countries)
        assertEquals("abc123", parsed[0].lastFingerprint)
        assertTrue(MonitorPreferences.parseTopicsJson("{invalid").isEmpty())
    }

    @Test
    fun computeFingerprint_isOrderAndCaseInvariant() {
        val fp1 = MonitorPreferences.computeFingerprint(listOf("News One", "News  Two"))
        val fp2 = MonitorPreferences.computeFingerprint(listOf("news two", "NEWS ONE"))
        val fp3 = MonitorPreferences.computeFingerprint(listOf("News One", "News Three"))
        assertTrue(fp1.isNotBlank())
        assertEquals(fp1, fp2)
        assertNotEquals(fp1, fp3)
        assertEquals("", MonitorPreferences.computeFingerprint(emptyList()))
    }

    @Test
    fun syncFromReports_keepsOnlyPinnedPreservesFingerprintAndCapsAtThree() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        MonitorPreferences.saveTopics(
            context,
            listOf(MonitoredTopic("السيارات الكهربائية", listOf("مصر"), lastFingerprint = "kept-fp")),
        )

        val reports = listOf(
            MarsedReport(id = "1", query = "غير مثبت", pinned = false),
            MarsedReport(id = "2", query = "السيارات الكهربائية", countries = listOf("مصر"), pinned = true),
            MarsedReport(id = "3", query = "التعليم في مصر", countries = listOf("مصر"), pinned = true),
            MarsedReport(id = "4", query = "الذكاء الاصطناعي", countries = listOf("السعودية"), pinned = true),
            MarsedReport(id = "5", query = "رابع يتجاوز الحد", countries = listOf("المغرب"), pinned = true),
        )

        val synced = MonitorPreferences.syncFromReports(context, reports)
        assertEquals(3, synced.size)
        assertEquals("kept-fp", synced[0].lastFingerprint)
        assertFalse(synced.any { it.query == "غير مثبت" })
        assertFalse(synced.any { it.query == "رابع يتجاوز الحد" })

        MonitorPreferences.setEnabled(context, true)
        MonitorPreferences.recordCheckResult(context, 1_700_000_000_000L, 2)
        val snap = MonitorPreferences.getSnapshot(context)
        assertTrue(snap.enabled)
        assertEquals(3, snap.topicsCount)
        assertEquals(2, snap.lastNewItemsCount)
        assertEquals(SourceMode.YOUTUBE_COMMENTS, SourceMode.fromRaw("YOUTUBE_COMMENTS"))
    }
}
