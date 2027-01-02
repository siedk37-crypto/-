package com.example.data.network

import com.example.BuildConfig
import com.example.data.model.HighlightComment
import com.example.data.model.TimestampInsight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

data class RawYouTubeComment(
    val author: String,
    val text: String,
    val likes: Int,
    val replies: Int,
    val publishedAt: String = "",
)

data class ProcessedCommentsBundle(
    val keptComments: List<RawYouTubeComment>,
    val highlightComments: List<HighlightComment>,
    val timestampInsights: List<TimestampInsight>,
    val fetchedCount: Int,
    val filteredSpamCount: Int,
    val formattedForPrompt: String,
    val statsLabel: String,
)

sealed interface UrlFetchResult {
    data class Success(
        val url: String,
        val title: String,
        val excerpt: String,
        val commentsBundle: ProcessedCommentsBundle? = null,
        val notice: String? = null,
    ) : UrlFetchResult

    data class Unavailable(
        val url: String,
        val reason: String,
    ) : UrlFetchResult
}

internal object CommentProcessor {
    private val TIMESTAMP_REGEX = Regex("""\b(?:(\d{1,2}):)?([0-5]?\d):([0-5]\d)\b""")
    private val URL_ONLY_REGEX = Regex("""^\s*https?://\S+\s*$""", RegexOption.IGNORE_CASE)
    private val SPAM_PHRASES = listOf(
        "subscribe to my channel",
        "check my channel",
        "free crypto",
        "whatsapp me",
        "telegram me",
        "earn $",
        "make money online",
        "اشترك في قناتي",
        "اشترك بقناتي",
        "تابعوني على",
        "للتواصل واتساب",
        "اربح المال",
        "شغل اونلاين",
    )
    private val QUESTION_STARTERS = listOf(
        "هل", "كيف", "لماذا", "متى", "اين", "أين", "كم", "بكام", "بكم",
        "ازاي", "إزاي", "ليه", "فين", "امتى", "إمتى", "مين", "ممكن",
        "what", "why", "how", "when", "where", "which", "can ", "does ",
    )

    fun isSpamOrNoise(text: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.length < 4) return true
        if (URL_ONLY_REGEX.matches(cleaned)) return true
        val hasLettersOrDigits = cleaned.any { it.isLetterOrDigit() }
        if (!hasLettersOrDigits) return true
        val lower = cleaned.lowercase()
        if (SPAM_PHRASES.any { it in lower }) return true
        return false
    }

    fun isQuestionComment(text: String): Boolean {
        val cleaned = text.trim().lowercase()
        if ('?' in cleaned || '؟' in cleaned) return true
        return QUESTION_STARTERS.any { cleaned.startsWith(it) }
    }

    fun extractTimestamps(text: String): List<String> {
        return TIMESTAMP_REGEX.findAll(text)
            .map { it.value }
            .distinct()
            .toList()
    }

    fun processComments(
        rawComments: List<RawYouTubeComment>,
        sourceLabel: String,
    ): ProcessedCommentsBundle {
        val seenNormalized = mutableSetOf<String>()
        val kept = mutableListOf<RawYouTubeComment>()
        var spamCount = 0

        for (comment in rawComments) {
            val normalizedText = comment.text
                .replace(Regex("\\s+"), " ")
                .trim()
            if (isSpamOrNoise(normalizedText)) {
                spamCount++
                continue
            }
            val fingerprint = normalizedText.lowercase().take(120)
            if (!seenNormalized.add(fingerprint)) {
                spamCount++
                continue
            }
            kept.add(comment.copy(text = normalizedText.take(600)))
        }

        val sortedByLikes = kept.sortedByDescending { it.likes }
        val topQuestions = sortedByLikes.filter { isQuestionComment(it.text) }.take(6)
        val topGeneral = sortedByLikes.filterNot { q -> topQuestions.any { it.text == q.text } }.take(6)

        val highlights = buildList {
            topQuestions.forEach {
                add(
                    HighlightComment(
                        text = it.text.take(400),
                        likes = it.likes,
                        replies = it.replies,
                        author = it.author.take(60),
                        tag = "سؤال بارز",
                    )
                )
            }
            topGeneral.forEach {
                add(
                    HighlightComment(
                        text = it.text.take(400),
                        likes = it.likes,
                        replies = it.replies,
                        author = it.author.take(60),
                        tag = "أكثر تفاعلاً",
                    )
                )
            }
        }.take(10)

        val timestampMap = linkedMapOf<String, MutableList<RawYouTubeComment>>()
        for (comment in kept) {
            extractTimestamps(comment.text).forEach { ts ->
                timestampMap.getOrPut(ts) { mutableListOf() }.add(comment)
            }
        }
        val timestampInsights = timestampMap.entries
            .sortedByDescending { it.value.size }
            .take(8)
            .map { (ts, items) ->
                val lead = items.maxByOrNull { it.likes } ?: items.first()
                TimestampInsight(
                    timestamp = ts,
                    topic = "إشارة من الجمهور عند $ts",
                    sampleComment = lead.text.take(240),
                    count = items.size,
                )
            }

        val formatted = buildString {
            sortedByLikes.take(80).forEachIndexed { idx, c ->
                val metaParts = buildList {
                    if (c.likes > 0) add("👍${c.likes}")
                    if (c.replies > 0) add("💬${c.replies}")
                    if (isQuestionComment(c.text)) add("سؤال")
                }
                val prefix = if (metaParts.isNotEmpty()) "[${metaParts.joinToString(" | ")}] " else ""
                appendLine("${idx + 1}. $prefix${c.text}")
            }
        }.trim()

        val label = if (spamCount > 0) {
            "${kept.size} تعليقاً من $sourceLabel (تمت تصفية $spamCount سبام/مكرر)"
        } else {
            "${kept.size} تعليقاً من $sourceLabel"
        }

        return ProcessedCommentsBundle(
            keptComments = kept,
            highlightComments = highlights,
            timestampInsights = timestampInsights,
            fetchedCount = kept.size,
            filteredSpamCount = spamCount,
            formattedForPrompt = formatted.take(6500),
            statsLabel = label,
        )
    }

    fun parseYouTubeCommentThreadsJson(rawJson: String): List<RawYouTubeComment> {
        val root = JSONObject(rawJson)
        val items = root.optJSONArray("items") ?: return emptyList()
        val results = mutableListOf<RawYouTubeComment>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val snippet = item.optJSONObject("snippet") ?: continue
            val topLevel = snippet.optJSONObject("topLevelComment")?.optJSONObject("snippet") ?: continue
            val text = topLevel.optString("textOriginal")
                .ifBlank { topLevel.optString("textDisplay") }
                .trim()
            if (text.isBlank()) continue
            results.add(
                RawYouTubeComment(
                    author = topLevel.optString("authorDisplayName", "").trim(),
                    text = text,
                    likes = topLevel.optInt("likeCount", 0).coerceAtLeast(0),
                    replies = snippet.optInt("totalReplyCount", 0).coerceAtLeast(0),
                    publishedAt = topLevel.optString("publishedAt", "").trim(),
                )
            )
        }
        return results
    }
}

class UrlContentFetcher(
    private val youtubeApiKey: String = BuildConfig.YOUTUBE_API_KEY,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {

    suspend fun fetchReadableContent(rawUrl: String): UrlFetchResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val youtubeVideoId = extractYouTubeVideoId(normalized)
        if (youtubeVideoId != null) {
            return@withContext fetchYouTubeVideoAndComments(
                originalUrl = normalized,
                videoId = youtubeVideoId,
            )
        }

        return@withContext fetchGenericPage(normalized)
    }

    internal fun extractYouTubeVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""(?:https?://)?(?:www\.|m\.)?youtu\.be/([a-zA-Z0-9_-]{11})(?:[?&#/]|$)""", RegexOption.IGNORE_CASE),
            Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/watch\?[^#\s]*\bv=([a-zA-Z0-9_-]{11})(?:[&#]|$)""", RegexOption.IGNORE_CASE),
            Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/(?:shorts|live|embed)/([a-zA-Z0-9_-]{11})(?:[?&#/]|$)""", RegexOption.IGNORE_CASE),
        )
        for (regex in patterns) {
            val match = regex.find(url)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    private fun fetchYouTubeVideoAndComments(originalUrl: String, videoId: String): UrlFetchResult {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        var title = ""
        var authorName = ""
        var description = ""
        var keywords: List<String> = emptyList()
        var videoStatsLine = ""
        var commentsBundle: ProcessedCommentsBundle? = null
        var notice: String? = null

        val effectiveApiKey = youtubeApiKey.trim()
            .takeIf { it.isNotEmpty() && it != "YOUTUBE_API_KEY_NOT_SET" }
            .orEmpty()
        if (effectiveApiKey.isNotEmpty()) {
            // 1A. Official YouTube Data API v3: video snippet + statistics
            try {
                val videoUrl = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                    .addQueryParameter("part", "snippet,statistics")
                    .addQueryParameter("id", videoId)
                    .addQueryParameter("key", effectiveApiKey)
                    .build()
                val req = Request.Builder().url(videoUrl).build()
                client.newCall(req).execute().use { response ->
                    if (response.isSuccessful) {
                        val json = JSONObject(readLimitedUtf8(response, 150_000L))
                        val item = json.optJSONArray("items")?.optJSONObject(0)
                        val snippet = item?.optJSONObject("snippet")
                        val stats = item?.optJSONObject("statistics")
                        if (snippet != null) {
                            title = snippet.optString("title").trim()
                            authorName = snippet.optString("channelTitle").trim()
                            description = snippet.optString("description").trim()
                            val tags = snippet.optJSONArray("tags")
                            if (tags != null) {
                                keywords = (0 until minOf(tags.length(), 15))
                                    .mapNotNull { tags.optString(it).takeIf { s -> s.isNotBlank() } }
                            }
                        }
                        if (stats != null) {
                            val views = stats.optString("viewCount")
                            val likes = stats.optString("likeCount")
                            val totalComments = stats.optString("commentCount")
                            val parts = buildList {
                                if (views.isNotBlank()) add("المشاهدات: $views")
                                if (likes.isNotBlank()) add("الإعجابات: $likes")
                                if (totalComments.isNotBlank()) add("إجمالي التعليقات المعلنة: $totalComments")
                            }
                            if (parts.isNotEmpty()) {
                                videoStatsLine = parts.joinToString(" | ")
                            }
                        }
                    } else {
                        notice = "تعذر جلب تفاصيل الفيديو من YouTube Data API (HTTP ${response.code}). تم استخدام البيانات العامة المتاحة."
                    }
                }
            } catch (e: Exception) {
                notice = "تعذر الاتصال بـ YouTube Data API (${e.localizedMessage ?: "خطأ شبكة"})."
            }

            // 1B. Official YouTube Data API v3: top public commentThreads (up to 100 real comments)
            try {
                val commentsUrl = "https://www.googleapis.com/youtube/v3/commentThreads".toHttpUrl().newBuilder()
                    .addQueryParameter("part", "snippet")
                    .addQueryParameter("videoId", videoId)
                    .addQueryParameter("order", "relevance")
                    .addQueryParameter("maxResults", "100")
                    .addQueryParameter("textFormat", "plainText")
                    .addQueryParameter("key", effectiveApiKey)
                    .build()
                val req = Request.Builder().url(commentsUrl).build()
                client.newCall(req).execute().use { response ->
                    if (response.isSuccessful) {
                        val rawJson = readLimitedUtf8(response, 800_000L)
                        val rawList = CommentProcessor.parseYouTubeCommentThreadsJson(rawJson)
                        if (rawList.isNotEmpty()) {
                            val bundle = CommentProcessor.processComments(rawList, "YouTube Data API")
                            if (bundle.keptComments.isNotEmpty()) {
                                commentsBundle = bundle
                            }
                        } else {
                            notice = "لا توجد تعليقات عامة متاحة على هذا الفيديو حالياً."
                        }
                    } else {
                        val body = readLimitedUtf8(response, 10_000L)
                        val disabled = "commentsDisabled" in body
                        notice = if (disabled) {
                            "التعليقات معطّلة على هذا الفيديو في YouTube."
                        } else {
                            "تعذر سحب تعليقات YouTube عبر API (HTTP ${response.code}). تحقق من صلاحية YOUTUBE_API_KEY وحصة الاستخدام."
                        }
                    }
                }
            } catch (e: Exception) {
                if (notice.isNullOrBlank()) {
                    notice = "تعذر سحب تعليقات YouTube (${e.localizedMessage ?: "خطأ شبكة"})."
                }
            }
        } else {
            notice = "تم جلب بيانات الفيديو العامة فقط لأن مفتاح YOUTUBE_API_KEY غير مضبوط في Secrets. لإجراء سحب تلقائي للتعليقات الحقيقية (مثل BeyondComments)، أضف YOUTUBE_API_KEY أو الصق التعليقات يدوياً أدناه."
        }

        // 2. Fallback metadata via public oEmbed + targeted HTML meta tags if API didn't return title/description
        if (title.isBlank() || authorName.isBlank()) {
            try {
                val oembedUrl = "https://www.youtube.com/oembed?url=$watchUrl&format=json"
                val request = Request.Builder()
                    .url(oembedUrl)
                    .header("Accept", "application/json")
                    .header("Accept-Language", "ar,en;q=0.9")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val rawJson = readLimitedUtf8(response, 32_000L)
                        val obj = JSONObject(rawJson)
                        if (title.isBlank()) title = obj.optString("title").trim()
                        if (authorName.isBlank()) authorName = obj.optString("author_name").trim()
                    }
                }
            } catch (_: Exception) {
                // Continue to watch-page metadata extraction
            }
        }

        if (title.isBlank() || description.isBlank()) {
            try {
                val request = Request.Builder()
                    .url(watchUrl)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                    )
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "ar,en;q=0.9")
                    .header("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+667")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val html = readLimitedUtf8(response, 900_000L)
                        if (title.isBlank()) {
                            title = extractMetaContent(html, "property", "og:title")
                                .ifBlank { extractMetaContent(html, "name", "title") }
                        }
                        if (description.isBlank()) {
                            description = extractJsonStringField(html, "shortDescription")
                                .ifBlank { extractMetaContent(html, "property", "og:description") }
                                .ifBlank { extractMetaContent(html, "name", "description") }
                        }
                        if (authorName.isBlank()) {
                            authorName = extractJsonStringField(html, "author")
                                .ifBlank { extractMetaContent(html, "itemprop", "name") }
                        }
                        if (keywords.isEmpty()) {
                            keywords = extractJsonStringArrayField(html, "keywords")
                        }
                    }
                }
            } catch (_: Exception) {
                // oEmbed / API metadata alone may still succeed
            }
        }

        // Public caption tracks provide a stronger content basis than title/description alone.
        val transcript = fetchYouTubeTranscript(videoId)

        val cleanTitle = decodeEntities(title).trim()
        val cleanAuthor = decodeEntities(authorName).trim()
        val cleanDesc = decodeEntities(description).trim().take(2500)

        if (cleanTitle.isBlank() && cleanDesc.isBlank() && commentsBundle == null) {
            return UrlFetchResult.Unavailable(
                url = originalUrl,
                reason = "تعذر قراءة بيانات فيديو يوتيوب (قد يكون خاصاً أو محذوفاً أو محظوراً مؤقتاً). يمكنك لصق عنوان الفيديو ووصفه أو التعليقات مباشرةً في خانة النصوص."
            )
        }

        val excerpt = buildString {
            appendLine("المنصة: YouTube")
            if (cleanTitle.isNotBlank()) appendLine("عنوان الفيديو: $cleanTitle")
            if (cleanAuthor.isNotBlank()) appendLine("اسم القناة: $cleanAuthor")
            if (videoStatsLine.isNotBlank()) appendLine("إحصاءات الفيديو: $videoStatsLine")
            if (cleanDesc.isNotBlank()) {
                appendLine("وصف الفيديو:")
                appendLine(cleanDesc)
            }
            if (transcript.isNotBlank()) {
                appendLine("تفريغ الكلام/الترجمة المتاحة للفيديو (مصدر مباشر للمحتوى):")
                appendLine(transcript.take(6500))
            } else {
                appendLine("حالة التفريغ: لم يتوفر مسار ترجمة/تفريغ عام قابل للقراءة؛ بيانات المحتوى تقتصر على العنوان والوصف المتاحين.")
            }
            if (keywords.isNotEmpty()) {
                appendLine("الكلمات المفتاحية: ${keywords.take(15).joinToString("، ")}")
            }
            if (commentsBundle != null) {
                appendLine("حالة التعليقات: ${commentsBundle.statsLabel}")
            } else if (!notice.isNullOrBlank()) {
                appendLine("ملاحظة مصدرية: $notice")
            }
        }.trim()

        return UrlFetchResult.Success(
            url = watchUrl,
            title = cleanTitle.ifBlank { "فيديو يوتيوب ($videoId)" }.take(180),
            excerpt = excerpt.take(9000),
            commentsBundle = commentsBundle,
            notice = if (commentsBundle == null) notice else null,
        )
    }

    private fun fetchGenericPage(normalized: String): UrlFetchResult {
        return try {
            val request = Request.Builder()
                .url(normalized)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "ar,en;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return UrlFetchResult.Unavailable(
                        url = normalized,
                        reason = "تعذّر جلب الصفحة (HTTP ${response.code}). قد يمنع الموقع القراءة الآلية."
                    )
                }

                val html = readLimitedUtf8(response, 300_000L)
                val title = extractMetaContent(html, "property", "og:title")
                    .ifBlank { extractTagContent(html, "title") }
                    .ifBlank { normalized }
                val metaDesc = extractMetaContent(html, "property", "og:description")
                    .ifBlank { extractMetaContent(html, "name", "description") }

                val mainHtml = extractPrimaryBlock(html, "article")
                    .ifBlank { extractPrimaryBlock(html, "main") }
                    .ifBlank { extractPrimaryBlock(html, "body") }
                    .ifBlank { html }

                val bodyText = stripHtmlToText(mainHtml).take(3500)

                if (looksLikeBoilerplateOrCode(bodyText) && metaDesc.isBlank()) {
                    return UrlFetchResult.Unavailable(
                        url = normalized,
                        reason = "الصفحة تعتمد على JavaScript أو تحتوي على حماية تمنع قراءة النص الأصلي. يرجى لصق نص الخبر أو التعليقات مباشرةً."
                    )
                }

                val combined = buildString {
                    if (metaDesc.isNotBlank()) {
                        appendLine("الوصف: $metaDesc")
                    }
                    if (bodyText.isNotBlank() && !looksLikeBoilerplateOrCode(bodyText)) {
                        append(bodyText)
                    }
                }.trim()

                if (combined.length < 40) {
                    UrlFetchResult.Unavailable(
                        url = normalized,
                        reason = "المحتوى النصي المتاح قليل جداً (قد تعتمد الصفحة على JavaScript). يمكنك لصق التعليقات أو نص الخبر مباشرةً."
                    )
                } else {
                    UrlFetchResult.Success(
                        url = normalized,
                        title = title.take(180),
                        excerpt = combined.take(4500),
                    )
                }
            }
        } catch (e: Exception) {
            UrlFetchResult.Unavailable(
                url = normalized,
                reason = "تعذر الوصول للرابط (${e.localizedMessage ?: "خطأ في الاتصال"}). يمكنك لصق نص الخبر أو التعليقات مباشرةً."
            )
        }
    }

    private fun fetchYouTubeTranscript(videoId: String): String {
        return try {
            val watchUrl = "https://www.youtube.com/watch?v=$videoId"
            val request = Request.Builder()
                .url(watchUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36")
                .header("Accept-Language", "ar,en;q=0.9")
                .header("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+667")
                .build()
            val html = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return ""
                readLimitedUtf8(response, 900_000L)
            }
            val matcher = Pattern.compile("\\\"captionTracks\\\"\\s*:\\s*(\\[.*?\\])", Pattern.DOTALL).matcher(html)
            if (!matcher.find()) return ""
            val tracks = JSONArray(matcher.group(1).orEmpty())
            if (tracks.length() == 0) return ""
            val candidates = (0 until tracks.length()).mapNotNull { tracks.optJSONObject(it) }
            val selected = candidates.firstOrNull { it.optString("languageCode").equals("ar", true) }
                ?: candidates.firstOrNull { it.optString("languageCode").startsWith("en", true) }
                ?: candidates.firstOrNull()
                ?: return ""
            val baseUrl = selected.optString("baseUrl").takeIf { it.startsWith("https://") } ?: return ""
            val captionRequest = Request.Builder()
                .url(baseUrl)
                .header("Accept", "text/xml,application/xml,*/*")
                .build()
            client.newCall(captionRequest).execute().use { response ->
                if (!response.isSuccessful) return ""
                parseCaptionXml(readLimitedUtf8(response, 900_000L))
            }
        } catch (_: Exception) {
            ""
        }
    }

    internal fun parseCaptionXml(xml: String): String {
        if (xml.isBlank()) return ""
        val textPattern = Pattern.compile("<(?:text|p)\\b[^>]*>(.*?)</(?:text|p)>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
        val matcher = textPattern.matcher(xml)
        val parts = mutableListOf<String>()
        while (matcher.find() && parts.size < 500) {
            val line = decodeEntities(matcher.group(1).orEmpty())
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (line.isNotBlank()) parts.add(line)
        }
        return parts.joinToString(" ").take(12_000)
    }

    private fun readLimitedUtf8(response: okhttp3.Response, maxBytes: Long): String {
        val bodyBytes = response.body?.source()?.let { source ->
            source.request(maxBytes)
            source.buffer.readByteArray(minOf(source.buffer.size, maxBytes))
        } ?: ByteArray(0)
        return bodyBytes.toString(Charsets.UTF_8)
    }

    private fun extractJsonStringField(html: String, fieldName: String): String {
        val pattern = Pattern.compile("\"$fieldName\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val matcher = pattern.matcher(html)
        if (!matcher.find()) return ""
        val rawEscaped = matcher.group(1).orEmpty()
        return try {
            JSONObject("{\"v\":\"$rawEscaped\"}").optString("v").trim()
        } catch (_: Exception) {
            rawEscaped
                .replace("\\n", "\n")
                .replace("\\\"", "\"")
                .replace("\\/", "/")
                .trim()
        }
    }

    private fun extractJsonStringArrayField(html: String, fieldName: String): List<String> {
        val pattern = Pattern.compile("\"$fieldName\"\\s*:\\s*(\\[[^\\]]{0,2000}\\])")
        val matcher = pattern.matcher(html)
        if (!matcher.find()) return emptyList()
        return try {
            val arr = JSONArray(matcher.group(1))
            (0 until minOf(arr.length(), 15))
                .mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractTagContent(html: String, tag: String): String {
        val pattern = Pattern.compile("<$tag[^>]*>(.*?)</$tag>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
        val matcher = pattern.matcher(html)
        return if (matcher.find()) decodeEntities(matcher.group(1).orEmpty()).trim() else ""
    }

    private fun extractMetaContent(html: String, attrName: String, attrValue: String): String {
        val escapedVal = Pattern.quote(attrValue)
        val patterns = listOf(
            Pattern.compile(
                "<meta[^>]*$attrName=[\"']$escapedVal[\"'][^>]*content=[\"'](.*?)[\"'][^>]*>",
                Pattern.CASE_INSENSITIVE or Pattern.DOTALL
            ),
            Pattern.compile(
                "<meta[^>]*content=[\"'](.*?)[\"'][^>]*$attrName=[\"']$escapedVal[\"'][^>]*>",
                Pattern.CASE_INSENSITIVE or Pattern.DOTALL
            ),
        )
        for (p in patterns) {
            val m = p.matcher(html)
            if (m.find()) {
                val value = decodeEntities(m.group(1).orEmpty()).trim()
                if (value.isNotBlank()) return value
            }
        }
        return ""
    }

    private fun extractPrimaryBlock(html: String, tag: String): String {
        val pattern = Pattern.compile("<$tag\\b[^>]*>(.*?)</$tag>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
        val matcher = pattern.matcher(html)
        return if (matcher.find()) matcher.group(1).orEmpty() else ""
    }

    private fun stripHtmlToText(html: String): String {
        return html
            .replace(Regex("(?is)<!--.*?-->"), " ")
            .replace(Regex("(?is)<head\\b.*?</head>"), " ")
            .replace(Regex("(?is)<script\\b.*?</script>"), " ")
            .replace(Regex("(?is)<style\\b.*?</style>"), " ")
            .replace(Regex("(?is)<noscript\\b.*?</noscript>"), " ")
            .replace(Regex("(?is)<svg\\b.*?</svg>"), " ")
            .replace(Regex("(?is)<nav\\b.*?</nav>"), " ")
            .replace(Regex("(?is)<footer\\b.*?</footer>"), " ")
            .replace(Regex("(?is)<script\\b.*$"), " ")
            .replace(Regex("(?is)<style\\b.*$"), " ")
            .replace(Regex("(?is)<[^>]+>"), " ")
            .let { decodeEntities(it) }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun looksLikeBoilerplateOrCode(text: String): Boolean {
        if (text.isBlank()) return true
        val lower = text.lowercase()
        val botSignals = listOf(
            "enable javascript",
            "please turn on javascript",
            "just a moment...",
            "checking your browser",
            "cf-browser-verification",
            "ytcfg.set",
        )
        if (botSignals.any { it in lower }) return true
        val codeChars = text.count { it == '{' || it == '}' || it == ';' }
        return text.length > 100 && (codeChars.toFloat() / text.length) > 0.04f
    }

    private fun decodeEntities(input: String): String = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace(Regex("&#x([0-9a-fA-F]+);")) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: ""
        }
        .replace(Regex("&#(\\d+);")) { match ->
            match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
        }
}
