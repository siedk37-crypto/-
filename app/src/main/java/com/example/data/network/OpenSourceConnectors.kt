package com.example.data.network

import com.example.data.model.RelatedSourceItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

interface OpenSourceConnector {
    val id: String
    val displayName: String
    val sourceType: String
    suspend fun fetch(query: String, countries: List<String>): List<RelatedSourceItem>
}

private val ARABIC_CHAR_REGEX = Regex("[\\u0600-\\u06FF]")
private val HTML_TAG_REGEX = Regex("<[^>]*>")
private val MULTI_SPACE_REGEX = Regex("\\s+")

private fun buildConnectorHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(7, TimeUnit.SECONDS)
    .readTimeout(9, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

private fun OkHttpClient.getBoundedUtf8(url: okhttp3.HttpUrl, maxBytes: Long = 250_000L): String? {
    val request = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("User-Agent", "MARSED/1.0 (Open Opinion Intelligence; Android)")
        .build()
    return newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val source = response.body?.source() ?: return@use null
        source.request(maxBytes)
        val count = minOf(source.buffer.size, maxBytes)
        source.buffer.readByteArray(count).toString(Charsets.UTF_8)
    }
}

/**
 * Official keyless Hacker News Algolia Search API connector for global community discussions.
 */
class HackerNewsDiscussionConnector(
    private val maxItems: Int = 3,
    private val client: OkHttpClient = buildConnectorHttpClient(),
) : OpenSourceConnector {

    override val id: String = "hacker_news"
    override val displayName: String = "Hacker News"
    override val sourceType: String = "community"

    override suspend fun fetch(query: String, countries: List<String>): List<RelatedSourceItem> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim().take(100)
            if (cleanQuery.length < 3) return@withContext emptyList()
            try {
                val url = "https://hn.algolia.com/api/v1/search".toHttpUrl().newBuilder()
                    .addQueryParameter("query", cleanQuery)
                    .addQueryParameter("tags", "story")
                    .addQueryParameter("hitsPerPage", maxItems.coerceIn(1, 6).toString())
                    .build()
                val body = client.getBoundedUtf8(url) ?: return@withContext emptyList()
                parseResponse(body, maxItems)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    internal fun parseResponse(jsonBody: String, limit: Int = maxItems): List<RelatedSourceItem> {
        if (jsonBody.isBlank()) return emptyList()
        return try {
            val root = JSONObject(jsonBody)
            val hits = root.optJSONArray("hits") ?: return emptyList()
            val results = mutableListOf<RelatedSourceItem>()
            for (i in 0 until hits.length()) {
                if (results.size >= limit) break
                val hit = hits.optJSONObject(i) ?: continue
                val title = hit.optString("title").trim()
                if (title.isBlank()) continue
                val objectId = hit.optString("objectID").trim()
                val rawUrl = hit.optString("url").trim()
                val link = when {
                    rawUrl.startsWith("https://") || rawUrl.startsWith("http://") -> rawUrl
                    objectId.isNotBlank() -> "https://news.ycombinator.com/item?id=$objectId"
                    else -> ""
                }
                val points = hit.optInt("points", 0).coerceAtLeast(0)
                val comments = hit.optInt("num_comments", 0).coerceAtLeast(0)
                val stats = buildList {
                    add("Hacker News")
                    if (points > 0) add("$points نقطة")
                    if (comments > 0) add("$comments تعليق")
                }.joinToString(" · ")
                val date = hit.optString("created_at").take(10)

                results.add(
                    RelatedSourceItem(
                        title = title.take(260),
                        publisher = stats.take(100),
                        country = "عالمي",
                        url = link.take(800),
                        publishedAt = date.take(80),
                        sourceType = sourceType,
                    )
                )
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Official keyless Wikimedia MediaWiki Search API connector for neutral factual context.
 */
class WikimediaContextConnector(
    private val maxItems: Int = 2,
    private val client: OkHttpClient = buildConnectorHttpClient(),
) : OpenSourceConnector {

    override val id: String = "wikimedia"
    override val displayName: String = "Wikipedia"
    override val sourceType: String = "encyclopedia"

    override suspend fun fetch(query: String, countries: List<String>): List<RelatedSourceItem> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim().take(100)
            if (cleanQuery.length < 3) return@withContext emptyList()
            val isArabic = ARABIC_CHAR_REGEX.containsMatchIn(cleanQuery)
            val lang = if (isArabic) "ar" else "en"
            try {
                val url = "https://$lang.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
                    .addQueryParameter("action", "query")
                    .addQueryParameter("list", "search")
                    .addQueryParameter("format", "json")
                    .addQueryParameter("utf8", "1")
                    .addQueryParameter("srlimit", maxItems.coerceIn(1, 4).toString())
                    .addQueryParameter("srsearch", cleanQuery)
                    .build()
                val body = client.getBoundedUtf8(url) ?: return@withContext emptyList()
                parseResponse(body, isArabic, maxItems)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    internal fun parseResponse(
        jsonBody: String,
        isArabic: Boolean,
        limit: Int = maxItems,
    ): List<RelatedSourceItem> {
        if (jsonBody.isBlank()) return emptyList()
        val lang = if (isArabic) "ar" else "en"
        val publisher = if (isArabic) "ويكيبيديا العربية" else "Wikipedia"
        val regionLabel = if (isArabic) "مرجع عربي" else "مرجع عالمي"
        return try {
            val queryObj = JSONObject(jsonBody).optJSONObject("query") ?: return emptyList()
            val items = queryObj.optJSONArray("search") ?: return emptyList()
            val results = mutableListOf<RelatedSourceItem>()
            for (i in 0 until items.length()) {
                if (results.size >= limit) break
                val item = items.optJSONObject(i) ?: continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val cleanSnippet = item.optString("snippet")
                    .replace(HTML_TAG_REGEX, "")
                    .replace("&quot;", "\"")
                    .replace("&amp;", "&")
                    .replace("&#039;", "'")
                    .replace(MULTI_SPACE_REGEX, " ")
                    .trim()
                val encodedTitle = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                    .replace("+", "%20")
                val url = "https://$lang.wikipedia.org/wiki/$encodedTitle"
                val displayTitle = if (cleanSnippet.isNotBlank()) {
                    "$title — ${cleanSnippet.take(110)}"
                } else {
                    title
                }
                val date = item.optString("timestamp").take(10)

                results.add(
                    RelatedSourceItem(
                        title = displayTitle.take(260),
                        publisher = publisher,
                        country = regionLabel,
                        url = url.take(800),
                        publishedAt = date.take(80),
                        sourceType = sourceType,
                    )
                )
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Runs official open connectors in parallel with fault isolation, title deduplication,
 * and balanced round-robin merging capped at [maxTotal].
 */
class OpenSourcesAggregator(
    private val connectors: List<OpenSourceConnector>,
    private val maxTotal: Int = 12,
) {
    suspend fun aggregate(query: String, countries: List<String>): List<RelatedSourceItem> =
        coroutineScope {
            val batches = connectors.map { connector ->
                async {
                    try {
                        connector.fetch(query, countries)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()

            mergeRoundRobin(batches, maxTotal)
        }

    internal fun mergeRoundRobin(
        batches: List<List<RelatedSourceItem>>,
        limit: Int = maxTotal,
    ): List<RelatedSourceItem> {
        val merged = mutableListOf<RelatedSourceItem>()
        val seenTitles = mutableSetOf<String>()
        var round = 0
        while (merged.size < limit) {
            var addedInRound = false
            for (batch in batches) {
                if (round < batch.size) {
                    val item = batch[round]
                    val key = item.title.lowercase()
                        .replace(MULTI_SPACE_REGEX, " ")
                        .take(90)
                    if (key.isNotBlank() && seenTitles.add(key)) {
                        merged.add(item)
                        addedInRound = true
                        if (merged.size >= limit) return merged
                    } else {
                        addedInRound = true
                    }
                }
            }
            if (!addedInRound) break
            round++
        }
        return merged
    }
}
