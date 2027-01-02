package com.example

import com.example.core.AppCheckProviderType
import com.example.core.AppCheckTokenResult
import com.example.data.ai.MarsedAiService
import com.example.data.model.QueryMode
import com.example.data.model.SourceMode
import com.example.data.network.CommentProcessor
import com.example.data.network.RawYouTubeComment
import com.example.data.network.UrlContentFetcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommentAndReportTest {

    @Test
    fun `extractYouTubeVideoId handles watch shorts and youtu_be links`() {
        val fetcher = UrlContentFetcher(youtubeApiKey = "")
        assertEquals("fNcqwgIhTHs", fetcher.extractYouTubeVideoId("https://youtu.be/fNcqwgIhTHs?si=3Xd13e_lNS3VSPib"))
        assertEquals("fNcqwgIhTHs", fetcher.extractYouTubeVideoId("https://www.youtube.com/watch?v=fNcqwgIhTHs&t=45"))
        assertEquals("fNcqwgIhTHs", fetcher.extractYouTubeVideoId("https://youtube.com/shorts/fNcqwgIhTHs"))
        assertEquals(null, fetcher.extractYouTubeVideoId("https://example.com/news/123"))
    }

    @Test
    fun `isSpamOrNoise filters promo noise URL-only and empty strings`() {
        assertTrue(CommentProcessor.isSpamOrNoise(""))
        assertTrue(CommentProcessor.isSpamOrNoise("🔥🔥🔥"))
        assertTrue(CommentProcessor.isSpamOrNoise("https://spam-link.example"))
        assertTrue(CommentProcessor.isSpamOrNoise("Subscribe to my channel for giveaways"))
        assertTrue(CommentProcessor.isSpamOrNoise("اشترك في قناتي لربح المال"))
        assertFalse(CommentProcessor.isSpamOrNoise("بكام السعر في مصر وهل الصوت جيد؟"))
        assertFalse(CommentProcessor.isSpamOrNoise("Great breakdown around 04:15"))
    }

    @Test
    fun `isQuestionComment detects Arabic colloquial and English questions`() {
        assertTrue(CommentProcessor.isQuestionComment("بكام السعر في السعودية؟"))
        assertTrue(CommentProcessor.isQuestionComment("إزاي أفعّل الميزة دي"))
        assertTrue(CommentProcessor.isQuestionComment("ليه الصوت واطي عند 02:15"))
        assertTrue(CommentProcessor.isQuestionComment("How does the battery hold up?"))
        assertFalse(CommentProcessor.isQuestionComment("فيديو ممتاز وشرح واضح جداً"))
    }

    @Test
    fun `parseYouTubeCommentThreadsJson and processComments extract telemetry timestamps and questions`() {
        val json = """
            {
              "items": [
                {
                  "snippet": {
                    "totalReplyCount": 4,
                    "topLevelComment": {
                      "snippet": {
                        "authorDisplayName": "أحمد",
                        "textOriginal": "بكام السعر في مصر عند 03:45 وهل يوجد ضمان؟",
                        "likeCount": 42,
                        "publishedAt": "2027-01-01T10:00:00Z"
                      }
                    }
                  }
                },
                {
                  "snippet": {
                    "totalReplyCount": 1,
                    "topLevelComment": {
                      "snippet": {
                        "authorDisplayName": "سارة",
                        "textOriginal": "الشرح عند 03:45 كان أهم نقطة في الفيديو",
                        "likeCount": 15
                      }
                    }
                  }
                },
                {
                  "snippet": {
                    "totalReplyCount": 0,
                    "topLevelComment": {
                      "snippet": {
                        "authorDisplayName": "Bot",
                        "textOriginal": "Subscribe to my channel",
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
                        "authorDisplayName": "مكرر",
                        "textOriginal": "الشرح عند 03:45 كان أهم نقطة في الفيديو",
                        "likeCount": 1
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = CommentProcessor.parseYouTubeCommentThreadsJson(json)
        assertEquals(4, parsed.size)

        val bundle = CommentProcessor.processComments(parsed, "YouTube Data API")
        assertEquals(2, bundle.fetchedCount)
        assertEquals(2, bundle.filteredSpamCount)
        assertEquals(1, bundle.timestampInsights.size)
        assertEquals("03:45", bundle.timestampInsights.first().timestamp)
        assertEquals(2, bundle.timestampInsights.first().count)
        assertEquals("سؤال بارز", bundle.highlightComments.first().tag)
        assertEquals(42, bundle.highlightComments.first().likes)
        assertTrue(bundle.statsLabel.contains("تمت تصفية 2"))
        assertTrue(bundle.formattedForPrompt.contains("👍42"))
    }

    @Test
    fun `analyzeOpinion integrates fetched YouTube comments emotions contentVsComments and real timestamps`() = runTest {
        val bundle = CommentProcessor.processComments(
            rawComments = listOf(
                RawYouTubeComment("علي", "بكام السعر عند 02:10؟", likes = 25, replies = 3),
                RawYouTubeComment("منى", "الصوت ممتاز لكن 02:10 يحتاج توضيح", likes = 10, replies = 1),
                RawYouTubeComment("Spam", "اشترك في قناتي", likes = 0, replies = 0),
            ),
            sourceLabel = "YouTube Data API",
        )
        var capturedPrompt = ""
        val service = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = { prompt ->
                capturedPrompt = prompt
                """
                {
                  "summary": "ملخص تحليل تعليقات حقيقية",
                  "sentimentPositive": 45,
                  "sentimentNeutral": 35,
                  "sentimentNegative": 20,
                  "confidenceScore": 78,
                  "sampleCountLabel": "2 تعليقات حقيقية",
                  "contentVsCommentsSummary": "ركز الفيديو على المواصفات بينما ركز الجمهور على السعر.",
                  "emotions": [
                    { "emotion": "تساؤل", "percentage": 55, "note": "أسئلة عن السعر" },
                    { "emotion": "حماس", "percentage": 30, "note": "إشادة بالصوت" }
                  ],
                  "timestampInsights": [
                    { "timestamp": "02:10", "topic": "نقاش السعر والتفاصيل", "sampleComment": "بكام السعر", "count": 9 }
                  ],
                  "intents": [],
                  "proArguments": ["صوت جيد"],
                  "conArguments": ["السعر غير واضح"],
                  "unansweredQuestions": ["بكام السعر؟"],
                  "unexpectedInsights": [],
                  "expandedKeywords": ["السعر"],
                  "countryComparisons": [],
                  "dialectAndSarcasmNote": "لهجة مصرية واضحة",
                  "limitations": "عينة محدودة",
                  "sourceNotes": "YouTube Data API"
                }
                """.trimIndent()
            },
        )

        val report = service.analyzeOpinion(
            query = "مراجعة هاتف",
            queryMode = QueryMode.URL,
            countries = listOf("مصر"),
            userComments = "",
            fetchedUrlTitle = "مراجعة هاتف",
            fetchedUrlExcerpt = "وصف الفيديو",
            sourceUrl = "https://www.youtube.com/watch?v=fNcqwgIhTHs",
            fetchedCommentsBundle = bundle,
        )

        assertTrue(capturedPrompt.contains("02:10"))
        assertTrue(capturedPrompt.contains("👍25"))
        assertEquals(SourceMode.YOUTUBE_COMMENTS, report.sourceModeEnum())
        assertEquals(2, report.fetchedCommentsCount)
        assertEquals(1, report.filteredSpamCount)
        assertEquals(2, report.emotions.size)
        assertEquals("تساؤل", report.emotions.first().emotion)
        assertEquals("ركز الفيديو على المواصفات بينما ركز الجمهور على السعر.", report.contentVsCommentsSummary)
        // Real count from CommentProcessor (2) must override hallucinated AI count (9), while keeping enriched AI topic
        assertEquals("02:10", report.timestampInsights.first().timestamp)
        assertEquals(2, report.timestampInsights.first().count)
        assertEquals("نقاش السعر والتفاصيل", report.timestampInsights.first().topic)

        val shared = report.toShareableText()
        assertTrue(shared.contains("مضمون المحتوى مقابل تعليقات الجمهور"))
        assertTrue(shared.contains("تساؤل 55%"))
        assertTrue(shared.contains("[02:10]"))
    }
}
