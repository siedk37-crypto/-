package com.example.data.network

import com.example.data.model.EvidenceCategory
import com.example.data.model.MarsedCatalog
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
    val isoCode: String,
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

    internal fun localeForCountry(country: String): RelatedSourcesLocale? {
        val entry = MarsedCatalog.findCountry(country) ?: return null
        if (!entry.supportsNewsRss) return null
        return RelatedSourcesLocale(
            countryLabel = entry.nameAr,
            isoCode = entry.isoCode,
            hl = entry.newsHl!!,
            gl = entry.newsGl!!,
            ceid = entry.newsCeid!!,
        )
    }

    fun unsupportedNewsCountries(countries: List<String>): List<String> =
        countries.map { it.trim() }
            .filter { it.isNotEmpty() && localeForCountry(it) == null }
            .distinct()

    /**
     * Keep external references only when their titles contain at least one meaningful
     * topic term from the user's query. Search engines often return lexical false positives
     * for short Arabic titles (for example, "حد عنده الجواب"); those must not be
     * presented as independent evidence merely because an upstream search returned them.
     */
    fun filterRelevantSources(
        query: String,
        sources: List<RelatedSourceItem>,
    ): List<RelatedSourceItem> {
        val queryTerms = meaningfulTerms(query)
        if (queryTerms.isEmpty()) return emptyList()
        return sources.filter { source ->
            meaningfulTerms(source.title).any { it in queryTerms }
        }
    }

    private fun meaningfulTerms(value: String): Set<String> {
        val stopWords = setOf(
            "حد", "عنده", "عند", "هل", "ما", "ماذا", "كيف", "لماذا", "من", "في", "على",
            "عن", "الى", "إلى", "مع", "هذا", "هذه", "ذلك", "تلك", "هو", "هي", "كان",
            "كانت", "الفيديو", "فيديو", "المقطع", "المحتوى", "قناة", "يوتيوب", "youtube",
            "the", "and", "for", "with", "from", "about"
        )
        val normalized = value.lowercase()
            .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
        return Regex("[\\p{L}\\p{N}]{3,}")
            .findAll(normalized)
            .map { it.value.removePrefix("ال") }
            .filter { it.length >= 3 && it !in stopWords }
            .toSet()
    }

    suspend fun fetchIndependentNews(
        query: String,
        countries: List<String>,
    ): List<RelatedSourceItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().take(120)
        if (cleanQuery.length < 3) return@withContext emptyList()

        val targetCountries = countries.ifEmpty { listOf("مصر", "السعودية") }.take(6)
        val collected = mutableListOf<RelatedSourceItem>()
        val seenTitles = mutableSetOf<String>()

        for (country in targetCountries) {
            if (collected.size >= maxTotal) break
            // Never silently redirect unsupported countries to US:en.
            val locale = localeForCountry(country) ?: continue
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
            val grouped = sources.groupBy { it.evidenceCategory() }
            val orderedCategories = listOf(
                EvidenceCategory.NEWS,
                EvidenceCategory.DISCUSSIONS,
                EvidenceCategory.ENCYCLOPEDIA,
            )
            return buildString {
                orderedCategories.forEach { category ->
                    val items = grouped[category].orEmpty()
                    if (items.isNotEmpty()) {
                        appendLine("#### ${category.labelAr} (${items.size})")
                        items.forEachIndexed { idx, src ->
                            val meta = buildList {
                                add(category.labelAr)
                                if (src.country.isNotBlank()) add(src.country)
                                if (src.publisher.isNotBlank()) add(src.publisher)
                                if (src.publishedAt.isNotBlank()) add(src.publishedAt.take(22))
                            }.joinToString(" | ")
                            appendLine("${idx + 1}. [$meta] ${src.title}")
                        }
                    }
                }
            }.trim()
        }
    }
}
