package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

sealed interface UrlFetchResult {
    data class Success(
        val url: String,
        val title: String,
        val excerpt: String,
    ) : UrlFetchResult

    data class Unavailable(
        val url: String,
        val reason: String,
    ) : UrlFetchResult
}

class UrlContentFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchReadableContent(rawUrl: String): UrlFetchResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val youtubeVideoId = extractYouTubeVideoId(normalized)
        if (youtubeVideoId != null) {
            return@withContext fetchYouTubeMetadata(
                originalUrl = normalized,
                videoId = youtubeVideoId,
            )
        }

        return@withContext fetchGenericPage(normalized)
    }

    private fun extractYouTubeVideoId(url: String): String? {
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

    private suspend fun fetchYouTubeMetadata(originalUrl: String, videoId: String): UrlFetchResult {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        var title = ""
        var authorName = ""
        var description = ""
        var keywords: List<String> = emptyList()

        // 1. Official public YouTube oEmbed JSON (cleanest source: no HTML/JS noise)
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
                    title = obj.optString("title").trim()
                    authorName = obj.optString("author_name").trim()
                }
            }
        } catch (_: Exception) {
            // Fall through to watch-page metadata extraction
        }

        // 2. Targeted metadata extraction ONLY (never strip raw YouTube HTML/JS into prompt!)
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
                    description = extractJsonStringField(html, "shortDescription")
                        .ifBlank { extractMetaContent(html, "property", "og:description") }
                        .ifBlank { extractMetaContent(html, "name", "description") }
                    if (authorName.isBlank()) {
                        authorName = extractJsonStringField(html, "author")
                            .ifBlank { extractMetaContent(html, "itemprop", "name") }
                    }
                    keywords = extractJsonStringArrayField(html, "keywords")
                }
            }
        } catch (_: Exception) {
            // If watch page fetch fails, oEmbed result alone can still succeed cleanly
        }

        val cleanTitle = decodeEntities(title).trim()
        val cleanAuthor = decodeEntities(authorName).trim()
        val cleanDesc = decodeEntities(description).trim().take(2500)

        val (youtubeComments, commentsNotice) = fetchYouTubeComments(videoId)

        if (cleanTitle.isBlank() && cleanDesc.isBlank() && youtubeComments.isEmpty()) {
            return UrlFetchResult.Unavailable(
                url = originalUrl,
                reason = "تعذر قراءة بيانات فيديو يوتيوب (قد يكون خاصاً أو محذوفاً أو محظوراً مؤقتاً). يمكنك لصق عنوان الفيديو ووصفه أو التعليقات مباشرةً في خانة النصوص."
            )
        }

        val excerpt = buildString {
            appendLine("المنصة: YouTube")
            if (cleanTitle.isNotBlank()) appendLine("عنوان الفيديو: $cleanTitle")
            if (youtubeComments.isNotEmpty()) {
                appendLine()
                appendLine("تعليقات جمهور حقيقية جُلبت عبر YouTube Data API v3 (${youtubeComments.size} تعليق):")
                youtubeComments.forEachIndexed { index, comment ->
                    appendLine("${index + 1}. $comment")
                }
            } else {
                appendLine("تعليقات الجمهور: لم تُسترجع. $commentsNotice")
            }
            if (cleanAuthor.isNotBlank()) appendLine("اسم القناة: $cleanAuthor")
            if (cleanDesc.isNotBlank()) {
                appendLine("وصف الفيديو:")
                appendLine(cleanDesc)
            }
            if (keywords.isNotEmpty()) {
                appendLine("الكلمات المفتاحية: ${keywords.take(15).joinToString("، ")}")
            }
            appendLine("ملاحظة منهجية: التعليقات المسترجعة هي التعليقات العامة العليا التي أتاحتها YouTube Data API وقت الطلب؛ لا تشمل بالضرورة كل الردود أو التعليقات المحذوفة/المخفية.")
        }.trim()

        return UrlFetchResult.Success(
            url = watchUrl,
            title = cleanTitle.ifBlank { "فيديو يوتيوب ($videoId)" }.take(180),
            excerpt = excerpt.take(12000),
        )
    }


    private fun fetchYouTubeComments(videoId: String): Pair<List<String>, String> {
        return try {
            val body = JSONObject().put("videoId", videoId).toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url("https://marsed-download.vercel.app/api/youtube-comments")
                .post(body)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                val raw = readLimitedUtf8(response, 512_000L)
                val json = try {
                    JSONObject(raw)
                } catch (_: Exception) {
                    return@use emptyList<String>() to "خدمة جلب التعليقات رفضت الطلب (HTTP ${response.code})."
                }
                if (!response.isSuccessful) {
                    val reason = json.optString("message").ifBlank {
                        json.optString("error").ifBlank { "تعذر جلب تعليقات YouTube." }
                    }
                    return@use emptyList<String>() to reason
                }
                val items = json.optJSONArray("comments") ?: JSONArray()
                val comments = (0 until minOf(items.length(), 100)).mapNotNull { index ->
                    val item = items.optJSONObject(index) ?: return@mapNotNull null
                    val text = item.optString("text").trim()
                    if (text.isBlank()) null else {
                        val author = item.optString("author").trim()
                        val publishedAt = item.optString("publishedAt").take(25)
                        val likes = item.optInt("likeCount", 0).coerceAtLeast(0)
                        val replies = item.optInt("replyCount", 0).coerceAtLeast(0)
                        val metadata = listOfNotNull(
                            publishedAt.takeIf { it.isNotBlank() },
                            "إعجابات: $likes",
                            "ردود: $replies",
                        ).joinToString("، ")
                        "${author.ifBlank { "مستخدم" }} ($metadata): ${text.take(500)}"
                    }
                }
                comments to if (comments.isEmpty()) "لم يعثر YouTube API على تعليقات عامة متاحة." else "تم جلب التعليقات بنجاح."
            }
        } catch (e: Exception) {
            emptyList<String>() to "تعذر الاتصال بخدمة جلب التعليقات: ${e.localizedMessage ?: "خطأ اتصال"}"
        }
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
            // Drop any unclosed trailing script/style tag caused by byte truncation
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
