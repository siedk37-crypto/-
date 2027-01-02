package com.example

import com.example.core.AppCheckProviderType
import com.example.core.AppCheckTokenResult
import com.example.data.ai.MarsedAiService
import com.example.data.model.AudienceIntent
import com.example.data.model.CountryComparison
import com.example.data.model.EmotionBreakdown
import com.example.data.model.EvidenceCategory
import com.example.data.model.HighlightComment
import com.example.data.model.MarsedReport
import com.example.data.model.QueryMode
import com.example.data.model.RelatedSourceItem
import com.example.data.model.ReportChatMessage
import com.example.data.model.SourceMode
import com.example.data.model.TimestampInsight
import com.example.data.network.UrlContentFetcher
import com.example.data.network.UrlFetchResult
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end automated simulation of the full YouTube field flow:
 * Real YouTube URL -> API video + comments fetch -> spam/duplicate filtering ->
 * AI report synthesis (with separated evidence categories) -> Firestore map serialization ->
 * simulated app close & reopen -> full report restoration check.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class YouTubeEndToEndFlowTest {

    private fun buildSimulatedYouTubeClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val url = chain.request().url.toString()
            val bodyJson = when {
                "youtube/v3/videos" in url -> """
                    {
                      "items": [
                        {
                          "snippet": {
                            "title": "مراجعة شاملة لسيارة كهربائية في مصر",
                            "channelTitle": "تجربة عربية",
                            "description": "اختبار مدى القيادة والشحن السريع في القاهرة.",
                            "tags": ["سيارات كهربائية", "مصر", "شحن"]
                          },
                          "statistics": {
                            "viewCount": "125000",
                            "likeCount": "6400",
                            "commentCount": "312"
                          }
                        }
                      ]
                    }
                """.trimIndent()
                "youtube/v3/commentThreads" in url -> """
                    {
                      "items": [
                        {
                          "snippet": {
                            "totalReplyCount": 5,
                            "topLevelComment": {
                              "snippet": {
                                "authorDisplayName": "أحمد محمود",
                                "textOriginal": "بكام السعر الرسمي في مصر وهل الشحن المنزلي مكلف عند 04:20؟",
                                "likeCount": 88,
                                "publishedAt": "2027-01-01T14:00:00Z"
                              }
                            }
                          }
                        },
                        {
                          "snippet": {
                            "totalReplyCount": 2,
                            "topLevelComment": {
                              "snippet": {
                                "authorDisplayName": "نورا علي",
                                "textOriginal": "نقطة العزل الصوتي عند 04:20 مهمة جداً في السفر الطويل",
                                "likeCount": 34,
                                "publishedAt": "2027-01-01T15:30:00Z"
                              }
                            }
                          }
                        },
                        {
                          "snippet": {
                            "totalReplyCount": 0,
                            "topLevelComment": {
                              "snippet": {
                                "authorDisplayName": "Spammer",
                                "textOriginal": "اشترك في قناتي لربح المال الآن",
                                "likeCount": 0
                              }
                            }
                          }
                        },
                        {
                          "snippet": {
                            "totalReplyCount": 0,
                            "topLevelComment": {
                              "snippet": {
                                "authorDisplayName": "Duplicate",
                                "textOriginal": "نقطة العزل الصوتي عند 04:20 مهمة جداً في السفر الطويل",
                                "likeCount": 1
                              }
                            }
                          }
                        }
                      ]
                    }
                """.trimIndent()
                else -> "{}"
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(bodyJson.toResponseBody("application/json".toMediaType()))
                .build()
        }
        .build()

    @Suppress("UNCHECKED_CAST")
    private fun roundTripFirestoreDocument(report: MarsedReport, docId: String): MarsedReport {
        // Mirror exact MarsedReportRepository.saveReport() serialization & deserialization.
        val payload = mapOf(
            "userId" to report.userId,
            "query" to report.query,
            "queryMode" to report.queryModeEnum().name,
            "sourceUrl" to report.sourceUrl,
            "sourceMode" to report.sourceModeEnum().name,
            "countries" to report.countries.toList(),
            "summary" to report.summary,
            "contentSummary" to report.contentSummary,
            "contentTopics" to report.contentTopics.toList(),
            "contentKeyPoints" to report.contentKeyPoints.toList(),
            "contentBasis" to report.contentBasis,
            "sentimentPositive" to report.sentimentPositive,
            "sentimentNeutral" to report.sentimentNeutral,
            "sentimentNegative" to report.sentimentNegative,
            "confidenceScore" to report.confidenceScore,
            "sampleCountLabel" to report.sampleCountLabel,
            "intents" to report.intents.map { it.toMap() },
            "proArguments" to report.proArguments.toList(),
            "conArguments" to report.conArguments.toList(),
            "unansweredQuestions" to report.unansweredQuestions.toList(),
            "unexpectedInsights" to report.unexpectedInsights.toList(),
            "expandedKeywords" to report.expandedKeywords.toList(),
            "countryComparisons" to report.countryComparisons.map { it.toMap() },
            "dialectAndSarcasmNote" to report.dialectAndSarcasmNote,
            "limitations" to report.limitations,
            "sourceNotes" to report.sourceNotes,
            "contentVsCommentsSummary" to report.contentVsCommentsSummary,
            "emotions" to report.emotions.map { it.toMap() },
            "timestampInsights" to report.timestampInsights.map { it.toMap() },
            "highlightComments" to report.highlightComments.map { it.toMap() },
            "fetchedCommentsCount" to report.fetchedCommentsCount,
            "filteredSpamCount" to report.filteredSpamCount,
            "commentStatsLabel" to report.commentStatsLabel,
            "relatedSources" to report.relatedSources.map { it.toMap() },
            "chatMessages" to report.chatMessages.map { it.toMap() },
            "pinned" to report.pinned,
        )

        return MarsedReport(
            id = docId,
            userId = payload["userId"] as String,
            query = payload["query"] as String,
            queryMode = payload["queryMode"] as String,
            sourceUrl = payload["sourceUrl"] as? String,
            sourceMode = payload["sourceMode"] as String,
            countries = payload["countries"] as List<String>,
            summary = payload["summary"] as String,
            contentSummary = payload["contentSummary"] as String,
            contentTopics = payload["contentTopics"] as List<String>,
            contentKeyPoints = payload["contentKeyPoints"] as List<String>,
            contentBasis = payload["contentBasis"] as String,
            sentimentPositive = payload["sentimentPositive"] as Int,
            sentimentNeutral = payload["sentimentNeutral"] as Int,
            sentimentNegative = payload["sentimentNegative"] as Int,
            confidenceScore = payload["confidenceScore"] as Int,
            sampleCountLabel = payload["sampleCountLabel"] as String,
            intents = (payload["intents"] as List<Map<String, Any>>).map { m ->
                AudienceIntent(
                    type = m["type"] as String,
                    description = m["description"] as String,
                    count = m["count"] as Int,
                    priority = m["priority"] as String,
                    recommendation = m["recommendation"] as String,
                    evidenceQuotes = m["evidenceQuotes"] as List<String>,
                )
            },
            proArguments = payload["proArguments"] as List<String>,
            conArguments = payload["conArguments"] as List<String>,
            unansweredQuestions = payload["unansweredQuestions"] as List<String>,
            unexpectedInsights = payload["unexpectedInsights"] as List<String>,
            expandedKeywords = payload["expandedKeywords"] as List<String>,
            countryComparisons = (payload["countryComparisons"] as List<Map<String, Any>>).map { m ->
                CountryComparison(
                    country = m["country"] as String,
                    tone = m["tone"] as String,
                    localConcerns = m["localConcerns"] as String,
                    dialectNote = m["dialectNote"] as String,
                    priorities = m["priorities"] as String,
                )
            },
            dialectAndSarcasmNote = payload["dialectAndSarcasmNote"] as String,
            limitations = payload["limitations"] as String,
            sourceNotes = payload["sourceNotes"] as String,
            contentVsCommentsSummary = payload["contentVsCommentsSummary"] as String,
            emotions = (payload["emotions"] as List<Map<String, Any>>).map { m ->
                EmotionBreakdown(
                    emotion = m["emotion"] as String,
                    percentage = m["percentage"] as Int,
                    note = m["note"] as String,
                )
            },
            timestampInsights = (payload["timestampInsights"] as List<Map<String, Any>>).map { m ->
                TimestampInsight(
                    timestamp = m["timestamp"] as String,
                    topic = m["topic"] as String,
                    sampleComment = m["sampleComment"] as String,
                    count = m["count"] as Int,
                )
            },
            highlightComments = (payload["highlightComments"] as List<Map<String, Any>>).map { m ->
                HighlightComment(
                    text = m["text"] as String,
                    likes = m["likes"] as Int,
                    replies = m["replies"] as Int,
                    author = m["author"] as String,
                    tag = m["tag"] as String,
                )
            },
            fetchedCommentsCount = payload["fetchedCommentsCount"] as Int,
            filteredSpamCount = payload["filteredSpamCount"] as Int,
            commentStatsLabel = payload["commentStatsLabel"] as String,
            relatedSources = (payload["relatedSources"] as List<Map<String, Any>>).map { m ->
                RelatedSourceItem(
                    title = m["title"] as String,
                    publisher = m["publisher"] as String,
                    country = m["country"] as String,
                    url = m["url"] as String,
                    publishedAt = m["publishedAt"] as String,
                    sourceType = m["sourceType"] as String,
                )
            },
            chatMessages = (payload["chatMessages"] as List<Map<String, Any>>).map { m ->
                ReportChatMessage(
                    role = m["role"] as String,
                    text = m["text"] as String,
                )
            },
            pinned = payload["pinned"] as Boolean,
        )
    }

    @Test
    fun fullYouTubeFlow_fetchAnalyzeSaveAndRestoreAfterReopen() = runTest {
        // 1. Fetch YouTube video & comments using injected test client
        val fetcher = UrlContentFetcher(
            youtubeApiKey = "test-placeholder-not-real",
            client = buildSimulatedYouTubeClient(),
        )
        val fetchResult = fetcher.fetchReadableContent("https://youtu.be/fNcqwgIhTHs?si=demo")
        assertTrue(fetchResult is UrlFetchResult.Success)
        val success = fetchResult as UrlFetchResult.Success
        assertEquals("https://www.youtube.com/watch?v=fNcqwgIhTHs", success.url)
        assertEquals("مراجعة شاملة لسيارة كهربائية في مصر", success.title)
        val bundle = success.commentsBundle!!
        assertEquals(2, bundle.fetchedCount)
        assertEquals(2, bundle.filteredSpamCount) // 1 spam + 1 duplicate filtered
        assertEquals("04:20", bundle.timestampInsights.first().timestamp)
        assertEquals(2, bundle.timestampInsights.first().count)

        // 2. Analyze with separated open evidence sources
        val externalSources = listOf(
            RelatedSourceItem("توسع محطات الشحن في القاهرة", "الأهرام", "مصر", "https://example.com/news", "2027-01-01", "news"),
            RelatedSourceItem("EV charging cost thread", "Hacker News", "عالمي", "https://news.ycombinator.com/item?id=9", "2027-01-01", "community"),
            RelatedSourceItem("مركبة كهربائية", "ويكيبيديا العربية", "مرجع عربي", "https://ar.wikipedia.org/wiki/مركبة_كهربائية", "2027-01-01", "encyclopedia"),
        )
        val aiService = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = {
                """
                {
                  "summary": "تحليل تعليقات YouTube الفعلية مع فصل الأخبار والمراجع.",
                  "contentSummary": "الفيديو يختبر مدى السيارة الكهربائية وسرعة الشحن في القاهرة.",
                  "contentTopics": ["مدى القيادة", "الشحن السريع"],
                  "contentKeyPoints": ["اختبار عملي في القاهرة", "مقارنة كفاءة الشحن"],
                  "contentBasis": "عنوان ووصف الفيديو وتفريغ ترجمة عامة متاح.",
                  "sentimentPositive": 50,
                  "sentimentNeutral": 30,
                  "sentimentNegative": 20,
                  "confidenceScore": 82,
                  "sampleCountLabel": "2 تعليقات YouTube حقيقية",
                  "contentVsCommentsSummary": "الفيديو ركّز على المدى بينما ركز الجمهور على السعر والعزل عند 04:20.",
                  "emotions": [
                    { "emotion": "تساؤل", "percentage": 55, "note": "أسئلة عن السعر" },
                    { "emotion": "اهتمام", "percentage": 45, "note": "تجربة السفر" }
                  ],
                  "timestampInsights": [
                    { "timestamp": "04:20", "topic": "السعر والعزل الصوتي", "sampleComment": "بكام السعر", "count": 99 }
                  ],
                  "intents": [
                    {
                      "type": "سؤال يحتاج إجابة",
                      "description": "الجمهور يسأل عن السعر الرسمي وتكلفة الشحن.",
                      "count": 1,
                      "priority": "HIGH",
                      "recommendation": "توضيح الأسعار في وصف الفيديو.",
                      "evidenceQuotes": ["بكام السعر الرسمي في مصر وهل الشحن المنزلي مكلف عند 04:20؟"]
                    }
                  ],
                  "proArguments": ["اهتمام بتجربة السفر"],
                  "conArguments": ["قلق من تكلفة الشحن"],
                  "unansweredQuestions": ["بكام السعر الرسمي في مصر؟"],
                  "unexpectedInsights": ["العزل الصوتي أهم من التوقعات"],
                  "expandedKeywords": ["الشحن المنزلي", "العزل الصوتي"],
                  "countryComparisons": [],
                  "dialectAndSarcasmNote": "لهجة مصرية واضحة",
                  "limitations": "عينة محدوده",
                  "sourceNotes": "YouTube Data API v3"
                }
                """.trimIndent()
            },
        )

        val generated = aiService.analyzeOpinion(
            query = success.title,
            queryMode = QueryMode.URL,
            countries = listOf("مصر", "السعودية"),
            userComments = "",
            fetchedUrlTitle = success.title,
            fetchedUrlExcerpt = success.excerpt,
            sourceUrl = success.url,
            fetchedCommentsBundle = bundle,
            relatedSources = externalSources,
        ).copy(
            userId = "uid_field_test",
            pinned = true,
            chatMessages = listOf(
                ReportChatMessage("user", "ما أبرز سؤال؟"),
                ReportChatMessage("model", "السعر الرسمي وتكلفة الشحن المنزلي."),
            ),
        )

        assertEquals(SourceMode.YOUTUBE_COMMENTS, generated.sourceModeEnum())
        val breakdown = generated.evidenceBreakdown()
        assertEquals(2, breakdown.commentsCount)
        assertEquals(1, breakdown.news.size)
        assertEquals(1, breakdown.discussions.size)
        assertEquals(1, breakdown.references.size)

        // 3. Simulate save -> app close -> reopen -> restore from persisted archive
        val restored = roundTripFirestoreDocument(generated, docId = "yt_report_001")
        assertEquals("yt_report_001", restored.id)
        assertEquals(SourceMode.YOUTUBE_COMMENTS, restored.sourceModeEnum())
        assertEquals("https://www.youtube.com/watch?v=fNcqwgIhTHs", restored.sourceUrl)
        assertEquals("الفيديو يختبر مدى السيارة الكهربائية وسرعة الشحن في القاهرة.", restored.contentSummary)
        assertEquals(listOf("مدى القيادة", "الشحن السريع"), restored.contentTopics)
        assertEquals(2, restored.contentKeyPoints.size)
        assertEquals(2, restored.fetchedCommentsCount)
        assertEquals(2, restored.filteredSpamCount)
        assertEquals(listOf("مصر", "السعودية"), restored.countries)
        assertEquals("04:20", restored.timestampInsights.first().timestamp)
        assertEquals(2, restored.timestampInsights.first().count)
        assertEquals("السعر والعزل الصوتي", restored.timestampInsights.first().topic)
        assertEquals(3, restored.relatedSources.size)
        assertEquals(EvidenceCategory.NEWS, restored.relatedSources[0].evidenceCategory())
        assertEquals(EvidenceCategory.DISCUSSIONS, restored.relatedSources[1].evidenceCategory())
        assertEquals(EvidenceCategory.ENCYCLOPEDIA, restored.relatedSources[2].evidenceCategory())
        assertEquals(2, restored.chatMessages.size)
        assertTrue(restored.pinned)
    }
    @Test
    fun parseCaptionXml_extractsReadableTranscriptAndDecodesEntities() {
        val xml = """<?xml version="1.0"?><transcript>
            <text start="0" dur="2">أهلاً بكم في التجربة</text>
            <text start="2" dur="3">نقارن بين المدى &amp; تكلفة الشحن</text>
        </transcript>"""
        val parsed = UrlContentFetcher(youtubeApiKey = "").parseCaptionXml(xml)
        assertEquals("أهلاً بكم في التجربة نقارن بين المدى & تكلفة الشحن", parsed)
    }

}
