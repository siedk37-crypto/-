package com.example

import com.example.data.model.RelatedSourceItem
import com.example.data.network.HackerNewsDiscussionConnector
import com.example.data.network.OpenSourceConnector
import com.example.data.network.OpenSourcesAggregator
import com.example.data.network.RelatedSourcesFetcher
import com.example.data.network.WikimediaContextConnector
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpenSourceConnectorsTest {

    @Test
    fun hackerNewsParser_handlesValidHitsFallbackUrlAndBadJson() {
        val connector = HackerNewsDiscussionConnector(maxItems = 2)
        val json = """
            {
              "hits": [
                {
                  "objectID": "12345",
                  "title": "EV adoption debates in emerging markets",
                  "url": "https://example.com/ev-debate",
                  "points": 142,
                  "num_comments": 58,
                  "created_at": "2027-01-01T12:30:00Z"
                },
                {
                  "objectID": "67890",
                  "title": "Ask HN: Best charging setups?",
                  "url": "",
                  "points": 19,
                  "num_comments": 0,
                  "created_at": "2027-01-02T08:00:00Z"
                },
                {
                  "objectID": "99999",
                  "title": "Ignored due to maxItems",
                  "points": 5
                }
              ]
            }
        """.trimIndent()

        val items = connector.parseResponse(json)
        assertEquals(2, items.size)
        assertEquals("community", items[0].sourceType)
        assertEquals("نقاشات مجتمعية", items[0].sourceTypeLabelAr())
        assertEquals("https://example.com/ev-debate", items[0].url)
        assertEquals("Hacker News · 142 نقطة · 58 تعليق", items[0].publisher)
        assertEquals("2027-01-01", items[0].publishedAt)

        assertEquals("https://news.ycombinator.com/item?id=67890", items[1].url)
        assertEquals("Hacker News · 19 نقطة", items[1].publisher)

        assertTrue(connector.parseResponse("{not-json").isEmpty())
    }

    @Test
    fun wikimediaParser_stripsHtmlBuildsCanonicalUrlAndLocalizes() {
        val connector = WikimediaContextConnector(maxItems = 2)
        val json = """
            {
              "query": {
                "search": [
                  {
                    "title": "سيارة كهربائية",
                    "snippet": "<span class=\"searchmatch\">سيارة</span> تعمل بمحرك كهربائي &amp; بطارية قابلة للشحن",
                    "timestamp": "2027-01-01T09:15:00Z"
                  }
                ]
              }
            }
        """.trimIndent()

        val items = connector.parseResponse(json, isArabic = true)
        assertEquals(1, items.size)
        assertEquals("encyclopedia", items[0].sourceType)
        assertEquals("مراجع معرفية", items[0].sourceTypeLabelAr())
        assertEquals("ويكيبيديا العربية", items[0].publisher)
        assertEquals("مرجع عربي", items[0].country)
        assertFalse(items[0].title.contains("<span"))
        assertTrue(items[0].title.contains("سيارة تعمل بمحرك كهربائي & بطارية"))
        assertTrue(items[0].url.startsWith("https://ar.wikipedia.org/wiki/"))
        assertEquals("2027-01-01", items[0].publishedAt)
    }

    @Test
    fun aggregator_isolatesFailuresDeduplicatesAndMergesRoundRobin() = runBlocking {
        val newsConnector = object : OpenSourceConnector {
            override val id = "news"
            override val displayName = "News"
            override val sourceType = "news"
            override suspend fun fetch(query: String, countries: List<String>) = listOf(
                RelatedSourceItem(title = "Shared Title", sourceType = "news", country = "مصر"),
                RelatedSourceItem(title = "News Second", sourceType = "news", country = "السعودية"),
                RelatedSourceItem(title = "News Third", sourceType = "news", country = "المغرب"),
            )
        }
        val failingConnector = object : OpenSourceConnector {
            override val id = "failing"
            override val displayName = "Failing"
            override val sourceType = "community"
            override suspend fun fetch(query: String, countries: List<String>): List<RelatedSourceItem> {
                throw RuntimeException("simulated upstream outage")
            }
        }
        val wikiConnector = object : OpenSourceConnector {
            override val id = "wiki"
            override val displayName = "Wiki"
            override val sourceType = "encyclopedia"
            override suspend fun fetch(query: String, countries: List<String>) = listOf(
                RelatedSourceItem(title = "shared   title", sourceType = "encyclopedia", country = "مرجع عربي"),
                RelatedSourceItem(title = "Wiki Context", sourceType = "encyclopedia", country = "مرجع عربي"),
            )
        }

        val aggregator = OpenSourcesAggregator(
            connectors = listOf(newsConnector, failingConnector, wikiConnector),
            maxTotal = 3,
        )
        val merged = aggregator.aggregate("EV", listOf("مصر"))

        assertEquals(3, merged.size)
        // Round 0: Shared Title (news), duplicate skipped from wiki. Round 1: News Second, Wiki Context.
        assertEquals(listOf("Shared Title", "News Second", "Wiki Context"), merged.map { it.title })

        val promptText = RelatedSourcesFetcher.formatForPrompt(merged)
        assertTrue(promptText.contains("#### أخبار مستقلة (2)"))
        assertTrue(promptText.contains("[أخبار مستقلة | مصر] Shared Title"))
        assertTrue(promptText.contains("#### مراجع معرفية (1)"))
        assertTrue(promptText.contains("[مراجع معرفية | مرجع عربي] Wiki Context"))
    }
}
