package com.example.data.network

import com.example.data.model.RelatedSourceItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class RelatedSourcesLocale(
    val countryLabel: String,
    val hl: String,
    val gl: String,
    val ceid: String,
)

class RelatedSourcesFetcher(
    private val maxPerCountry: Int = 3,
    private val maxTotal: Int = 12,
) : OpenSourceConnector {
    override val id: String = "google_news_rss"
    override val displayName: String = "Google News"
    override val sourceType: String = "news"

    override suspend fun fetch(query: String, countries: List<String>): List<RelatedSourceItem> =
        fetchIndependentNews(query, countries)

    private val aggregator by lazy {
        OpenSourcesAggregator(
            connectors = listOf(
                this,
                HackerNewsDiscussionConnector(maxItems = 3),
                WikimediaContextConnector(maxItems = 2),
            ),
            maxTotal = maxTotal,
        )
    }

    suspend fun fetchAllOpenSources(
        query: String,
        countries: List<String>,
    ): List<RelatedSourceItem> = aggregator.aggregate(query, countries)
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    internal fun localeForCountry(country: String): RelatedSourcesLocale = when (country.trim()) {
        "مصر" -> RelatedSourcesLocale("مصر", hl = "ar", gl = "EG", ceid = "EG:ar")
        "السعودية" -> RelatedSourcesLocale("السعودية", hl = "ar", gl = "SA", ceid = "SA:ar")
        "المغرب" -> RelatedSourcesLocale("المغرب", hl = "ar", gl = "MA", ceid = "MA:ar")
        "الإمارات" -> RelatedSourcesLocale("الإمارات", hl = "ar", gl = "AE", ceid = "AE:ar")
        "الأردن" -> RelatedSourcesLocale("الأردن", hl = "ar", gl = "JO", ceid = "JO:ar")
        else -> RelatedSourcesLocale("عالمي", hl = "en-US", gl = "US", ceid = "US:en")
    }

    suspend fun fetchIndependentNews(
        query: String,
        countries: List<String>,
    ): List<RelatedSourceItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().take(120)
        if (cleanQuery.length < 3) return@withContext emptyList()

        val targetCountries = countries.ifEmpty { listOf("مصر", "السعودية") }.take(4)
        val collected = mutableListOf<RelatedSourceItem>()
        val seenTitles = mutableSetOf<String>()

        for (country in targetCountries) {
            if (collected.size >= maxTotal) break
            val locale = localeForCountry(country)
            try {
                val url = "https://news.google.com/rss/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", cleanQuery)
                    .addQueryParameter("hl", locale.hl)
                    .addQueryParameter("gl", locale.gl)
                    .addQueryParameter("ceid", locale.ceid)
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/rss+xml, application/xml, text/xml")
                    .header("User-Agent", "Mozilla/5.0 (compatible; MarsedBot/1.0)")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val bodyBytes = response.body?.source()?.let { source ->
                        source.request(250_000L)
                        source.buffer.readByteArray(minOf(source.buffer.size, 250_000L))
                    } ?: return@use
                    val xml = bodyBytes.toString(Charsets.UTF_8)
                    val items = parseRssItems(xml, locale.countryLabel, maxPerCountry)
                    for (item in items) {
                        val key = item.title.lowercase().replace(Regex("\\s+"), " ").take(90)
                        if (seenTitles.add(key)) {
                            collected.add(item)
                            if (collected.size >= maxTotal) break
                        }
                    }
                }
            } catch (_: Exception) {
                // Skip failing country feed without aborting analysis or other country feeds.
            }
        }

        collected
    }

    internal fun parseRssItems(
        xml: String,
        countryLabel: String,
        limit: Int,
    ): List<RelatedSourceItem> {
        if (xml.isBlank()) return emptyList()
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { isXIncludeAware = false }
                runCatching { isExpandEntityReferences = false }
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(xml)))
            val nodes = doc.getElementsByTagName("item")
            val results = mutableListOf<RelatedSourceItem>()
            for (i in 0 until nodes.length) {
                if (results.size >= limit) break
                val element = nodes.item(i) as? Element ?: continue
                val rawTitle = childText(element, "title")
                val link = childText(element, "link")
                val pubDate = childText(element, "pubDate")
                val sourceTag = childText(element, "source")

                if (rawTitle.isBlank()) continue
                val cleanedTitle: String
                val publisher: String
                if (sourceTag.isNotBlank()) {
                    publisher = sourceTag
                    val suffix = " - $sourceTag"
                    cleanedTitle = if (rawTitle.endsWith(suffix)) {
                        rawTitle.removeSuffix(suffix).trim()
                    } else {
                        rawTitle
                    }
                } else if (" - " in rawTitle) {
                    cleanedTitle = rawTitle.substringBeforeLast(" - ").trim()
                    publisher = rawTitle.substringAfterLast(" - ").trim()
                } else {
                    cleanedTitle = rawTitle
                    publisher = ""
                }

                results.add(
                    RelatedSourceItem(
                        title = cleanedTitle.take(260),
                        publisher = publisher.take(100),
                        country = countryLabel.take(40),
                        url = link.take(800),
                        publishedAt = pubDate.take(80),
                    )
                )
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun childText(element: Element, tagName: String): String {
        val list = element.getElementsByTagName(tagName)
        if (list.length == 0) return ""
        return list.item(0)?.textContent?.trim().orEmpty()
    }

    companion object {
        fun formatForPrompt(sources: List<RelatedSourceItem>): String {
            if (sources.isEmpty()) return ""
            return buildString {
                sources.forEachIndexed { idx, src ->
                    val meta = buildList {
                        add(src.sourceTypeLabelAr())
                        if (src.country.isNotBlank()) add(src.country)
                        if (src.publisher.isNotBlank()) add(src.publisher)
                        if (src.publishedAt.isNotBlank()) add(src.publishedAt.take(22))
                    }.joinToString(" | ")
                    appendLine("${idx + 1}. [$meta] ${src.title}")
                }
            }.trim()
        }
    }
}
