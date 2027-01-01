package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchReadableContent(rawUrl: String): UrlFetchResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }

        try {
            val request = Request.Builder()
                .url(normalized)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.8")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UrlFetchResult.Unavailable(
                        url = normalized,
                        reason = "تعذّر جلب الصفحة (HTTP ${response.code}). قد يمنع الموقع القراءة الآلية."
                    )
                }

                val bodyBytes = response.body?.source()?.let { source ->
                    source.request(120_000L)
                    source.buffer.readByteArray(minOf(source.buffer.size, 120_000L))
                } ?: ByteArray(0)

                val html = bodyBytes.toString(Charsets.UTF_8)
                val title = extractTagContent(html, "title").ifBlank { normalized }
                val metaDesc = extractMetaDescription(html)
                val bodyText = stripHtmlToText(html).take(4000)

                val combined = buildString {
                    if (metaDesc.isNotBlank()) {
                        appendLine("الوصف: $metaDesc")
                    }
                    if (bodyText.isNotBlank()) {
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

    private fun extractTagContent(html: String, tag: String): String {
        val pattern = Pattern.compile("<$tag[^>]*>(.*?)</$tag>", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
        val matcher = pattern.matcher(html)
        return if (matcher.find()) decodeEntities(matcher.group(1).orEmpty()).trim() else ""
    }

    private fun extractMetaDescription(html: String): String {
        val patterns = listOf(
            Pattern.compile(
                "<meta[^>]*name=[\"']description[\"'][^>]*content=[\"'](.*?)[\"'][^>]*>",
                Pattern.CASE_INSENSITIVE or Pattern.DOTALL
            ),
            Pattern.compile(
                "<meta[^>]*property=[\"']og:description[\"'][^>]*content=[\"'](.*?)[\"'][^>]*>",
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

    private fun stripHtmlToText(html: String): String {
        return html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<noscript.*?</noscript>"), " ")
            .replace(Regex("(?is)<svg.*?</svg>"), " ")
            .replace(Regex("(?is)<[^>]+>"), " ")
            .let { decodeEntities(it) }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeEntities(input: String): String = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
}
