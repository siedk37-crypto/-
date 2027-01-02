package com.example

import com.example.core.AppCheckProviderType
import com.example.core.AppCheckTokenResult
import com.example.data.ai.MarsedAiService
import com.example.data.export.ReportExporter
import com.example.data.model.AudienceIntent
import com.example.data.model.EmotionBreakdown
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import com.example.data.model.QueryMode
import com.example.data.model.RelatedSourceItem
import com.example.data.network.RelatedSourcesFetcher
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
class RelatedSourcesAndExportTest {

    @Test
    fun filterRelevantSources_dropsLexicalFalsePositivesForGenericArabicTitles() {
        val fetcher = RelatedSourcesFetcher()
        val unrelated = listOf(
            RelatedSourceItem(title = "خانية القبيلة الذهبية", sourceType = "encyclopedia"),
            RelatedSourceItem(title = "حد الرجم في الإسلام", sourceType = "encyclopedia"),
        )

        assertTrue(fetcher.filterRelevantSources("حد عنده الجواب", unrelated).isEmpty())

        val relevant = listOf(
            RelatedSourceItem(title = "سلوك الخيول وعلاقتها بالإنسان", sourceType = "encyclopedia"),
            RelatedSourceItem(title = "تاريخ المدن القديمة", sourceType = "encyclopedia"),
        )
        assertEquals(
            listOf("سلوك الخيول وعلاقتها بالإنسان"),
            fetcher.filterRelevantSources("سلوك الخيول", relevant).map { it.title },
        )
    }

    @Test
    fun localeForCountry_mapsSupportedMarketsAndNeverFallsBackToUs() {
        val fetcher = RelatedSourcesFetcher()
        assertEquals("EG:ar", fetcher.localeForCountry("مصر")?.ceid)
        assertEquals("SA:ar", fetcher.localeForCountry("السعودية")?.ceid)
        assertEquals("MA:ar", fetcher.localeForCountry("المغرب")?.ceid)
        assertEquals("AE:ar", fetcher.localeForCountry("الإمارات")?.ceid)
        assertEquals("JO:ar", fetcher.localeForCountry("الأردن")?.ceid)
        assertEquals("LB:ar", fetcher.localeForCountry("لبنان")?.ceid)
        assertEquals("KW:ar", fetcher.localeForCountry("الكويت")?.ceid)
        assertEquals("QA:ar", fetcher.localeForCountry("قطر")?.ceid)
        assertEquals("GB:en", fetcher.localeForCountry("GB")?.ceid)
        assertEquals("FR:fr", fetcher.localeForCountry("فرنسا")?.ceid)
        // Explicit global scope maps to global English edition
        assertEquals("US:en", fetcher.localeForCountry("عالمي")?.ceid)
        // Arab countries without verified dedicated RSS edition must NOT silently become US:en
        assertEquals(null, fetcher.localeForCountry("العراق"))
        assertEquals(null, fetcher.localeForCountry("تونس"))
        // Unknown country names must NEVER silently fall back to US:en
        assertEquals(null, fetcher.localeForCountry("غير معروف"))
        assertEquals(listOf("العراق", "غير معروف"), fetcher.unsupportedNewsCountries(listOf("مصر", "العراق", "غير معروف")))
    }

    @Test
    fun parseRssItems_stripsPublisherAppliesLimitAndRejectsXxe() {
        val fetcher = RelatedSourcesFetcher()
        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <item>
                  <title>انتشار السيارات الكهربائية يتسارع - اليوم السابع</title>
                  <link>https://example.com/ev-1</link>
                  <pubDate>Mon, 01 Jan 2027 10:00:00 GMT</pubDate>
                  <source>اليوم السابع</source>
                </item>
                <item>
                  <title>أسعار الشحن المنزلي الجديدة - الاقتصادية</title>
                  <link>https://example.com/ev-2</link>
                  <pubDate>Tue, 02 Jan 2027 11:00:00 GMT</pubDate>
                </item>
                <item>
                  <title>خبر ثالث يجب تجاهله بسبب الحد</title>
                  <link>https://example.com/ev-3</link>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val items = fetcher.parseRssItems(rssXml, "مصر", limit = 2)
        assertEquals(2, items.size)
        assertEquals("انتشار السيارات الكهربائية يتسارع", items[0].title)
        assertEquals("اليوم السابع", items[0].publisher)
        assertEquals("مصر", items[0].country)
        assertEquals("أسعار الشحن المنزلي الجديدة", items[1].title)
        assertEquals("الاقتصادية", items[1].publisher)

        // XXE payload with DOCTYPE must be safely rejected (returns empty list)
        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <rss version="2.0"><channel><item><title>&xxe;</title></item></channel></rss>
        """.trimIndent()
        assertTrue(fetcher.parseRssItems(xxeXml, "مصر", limit = 3).isEmpty())
    }

    @Test
    fun formatForPrompt_formatsCountryPublisherAndTitle() {
        val formatted = RelatedSourcesFetcher.formatForPrompt(
            listOf(
                RelatedSourceItem(
                    title = "تحليل السوق المصري",
                    publisher = "الأهرام",
                    country = "مصر",
                    url = "https://example.com/a",
                    publishedAt = "Mon, 01 Jan 2027 10:00:00 GMT",
                )
            )
        )
        assertTrue(formatted.contains("#### أخبار مستقلة (1)"))
        assertTrue(formatted.contains("1. [أخبار مستقلة | مصر | الأهرام | Mon, 01 Jan 2027 10:00] تحليل السوق المصري"))
    }

    @Test
    fun csvExporter_writesUtf8BomEscapesFieldsAndIncludesSections() {
        assertEquals("\"مرحبا \"\"عالم\"\" سطر\"", ReportExporter.escapeCsvField("مرحبا \"عالم\"\nسطر"))

        val report = MarsedReport(
            query = "السيارات الكهربائية",
            sourceMode = "USER_COMMENTS",
            summary = "ملخص مع \"اقتباس\"",
            sentimentPositive = 50,
            sentimentNeutral = 30,
            sentimentNegative = 20,
            confidenceScore = 78,
            sampleCountLabel = "10 تعليقات",
            intents = listOf(
                AudienceIntent(
                    type = "سؤال يحتاج إجابة",
                    description = "كم تكلفة الشحن؟",
                    count = 4,
                    priority = IntentPriority.HIGH.name,
                    recommendation = "أضف جدول أسعار",
                    evidenceQuotes = listOf("بكام الشحن؟"),
                )
            ),
            emotions = listOf(EmotionBreakdown("تشكك", 40, "بسبب السعر")),
            relatedSources = listOf(
                RelatedSourceItem(
                    title = "تغطية مستقلة",
                    publisher = "الشرق",
                    country = "السعودية",
                    url = "https://example.com/news",
                    publishedAt = "2027-01-01",
                )
            ),
            limitations = "ليست عينة إحصائية ممثلة.",
        )

        val csv = ReportExporter.buildCsvContent(report)
        assertTrue(csv.startsWith("\uFEFFsection,label,priority_or_tag"))
        assertTrue(csv.contains("\"emotion\",\"تشكك\",\"\",\"40%\""))
        assertTrue(csv.contains("\"intent\",\"سؤال يحتاج إجابة\",\"عالية\",\"4\""))
        assertTrue(csv.contains("\"evidence_news\",\"تغطية مستقلة\",\"أخبار مستقلة | السعودية\""))
        assertTrue(csv.contains("\"limitations\""))
        assertTrue(csv.contains("\"\"اقتباس\"\""))
    }

    @Test
    fun aiService_separatesUrlCommentsFromRelatedSourcesAndPreservesSources() = runBlocking {
        var capturedPrompt = ""
        val fakeJson = """
            {
              "summary": "ملخص تحليلي",
              "sentimentPositive": 40,
              "sentimentNeutral": 35,
              "sentimentNegative": 25,
              "confidenceScore": 70,
              "sampleCountLabel": "تعليق مدخل + تغطية مستقلة",
              "intents": [],
              "proArguments": ["حجة مؤيدة"],
              "conArguments": ["حجة معارضة"],
              "unansweredQuestions": [],
              "unexpectedInsights": [],
              "expandedKeywords": [],
              "countryComparisons": [],
              "dialectAndSarcasmNote": "",
              "contentVsCommentsSummary": "فرق واضح",
              "emotions": [{"emotion": "حماس", "percentage": 45, "note": "تجربة إيجابية"}],
              "timestampInsights": [],
              "limitations": "قيود منهجية",
              "sourceNotes": "مفصولة بوضوح"
            }
        """.trimIndent()

        val aiService = MarsedAiService(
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
                fakeJson
            },
        )

        val independentSources = listOf(
            RelatedSourceItem(
                title = "تقرير مستقل عن البنية التحتية",
                publisher = "الجزيرة نت",
                country = "عالمي",
                url = "https://example.com/indep",
                publishedAt = "2027-01-02",
            )
        )

        val report = aiService.analyzeOpinion(
            query = "السيارات الكهربائية",
            queryMode = QueryMode.URL,
            countries = listOf("مصر"),
            userComments = "هل توجد محطات شحن في الإسكندرية؟",
            fetchedUrlTitle = "مراجعة سيارة كهربائية",
            fetchedUrlExcerpt = "وصف الفيديو التجريبي",
            sourceUrl = "https://youtu.be/test1234567",
            relatedSources = independentSources,
        )

        assertTrue(capturedPrompt.contains("--- نصوص وتعليقات الجمهور المدخلة من المستخدم"))
        assertTrue(capturedPrompt.contains("--- مصادر الأدلة المستقلة مفصولة حسب النوع"))
        assertTrue(capturedPrompt.contains("افصل بوضوح بين الفئات الأربع للأدلة"))
        assertEquals(1, report.relatedSources.size)
        assertEquals("تقرير مستقل عن البنية التحتية", report.relatedSources[0].title)
        assertTrue(report.toShareableText().contains("مصادر الأدلة المستقلة (مفصولة عن تعليقات الجمهور):"))
        assertTrue(report.toShareableText().contains("https://example.com/indep"))
        assertFalse(report.toShareableText().isBlank())
    }
    @Test
    fun evidenceBreakdown_neverTreatsHighlightedExamplesAsCollectedSampleCount() {
        val report = MarsedReport(
            fetchedCommentsCount = 0,
            highlightComments = listOf(
                com.example.data.model.HighlightComment(text = "مثال أول"),
                com.example.data.model.HighlightComment(text = "مثال ثان"),
            ),
            relatedSources = listOf(
                RelatedSourceItem(
                    title = "خبر مستقل",
                    sourceType = "news",
                    url = "https://example.com/news",
                )
            ),
        )

        val breakdown = report.evidenceBreakdown()
        assertEquals(0, breakdown.commentsCount)
        assertEquals(1, breakdown.news.size)
        assertEquals(1, breakdown.totalExternalCount)
    }

    @Test
    fun evidenceBreakdown_usesOnlyExplicitFetchedCommentCount() {
        val report = MarsedReport(
            fetchedCommentsCount = 17,
            highlightComments = listOf(
                com.example.data.model.HighlightComment(text = "مثال"),
            ),
        )

        assertEquals(17, report.evidenceBreakdown().commentsCount)
    }

    @Test
    fun aiService_buildsSeparateOriginalContentAnalysisAndExportsIt() = runBlocking {
        var capturedPrompt = ""
        val fakeJson = """
            {
              "summary": "ملخص تفاعل الجمهور",
              "contentSummary": "المادة تشرح أسباب ارتفاع تكلفة الشحن وتعرض حلولاً عملية.",
              "contentTopics": ["أسباب ارتفاع التكلفة", "الحلول المقترحة"],
              "contentKeyPoints": ["تكلفة الطاقة تؤثر في السعر", "تحسين الكفاءة يقلل التكلفة"],
              "contentBasis": "تمت قراءة نص المقال المتاح؛ لم يُستخدم تفريغ فيديو.",
              "sentimentPositive": 30,
              "sentimentNeutral": 40,
              "sentimentNegative": 30,
              "confidenceScore": 72,
              "sampleCountLabel": "نص مقال + تعليقان",
              "intents": [],
              "proArguments": [],
              "conArguments": [],
              "unansweredQuestions": [],
              "unexpectedInsights": [],
              "expandedKeywords": [],
              "countryComparisons": [],
              "dialectAndSarcasmNote": "",
              "contentVsCommentsSummary": "الجمهور ركز على السعر أكثر من الحلول.",
              "emotions": [],
              "timestampInsights": [],
              "limitations": "العينة محدودة.",
              "sourceNotes": "نص مقال وتعليقات مدخلة."
            }
        """.trimIndent()
        val aiService = MarsedAiService(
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
                fakeJson
            },
        )
        val report = aiService.analyzeOpinion(
            query = "تكلفة الشحن",
            queryMode = QueryMode.URL,
            countries = listOf("مصر"),
            userComments = "السعر مرتفع جداً",
            fetchedUrlTitle = "شرح تكلفة الشحن",
            fetchedUrlExcerpt = "نص المقال يشرح أسباب ارتفاع تكلفة الشحن ويعرض حلولاً عملية.",
            sourceUrl = "https://example.com/article",
        )

        assertTrue(capturedPrompt.contains("contentSummary"))
        assertTrue(capturedPrompt.contains("لا تعتبر عنوان الفيديو دليلاً كافياً"))
        assertEquals("المادة تشرح أسباب ارتفاع تكلفة الشحن وتعرض حلولاً عملية.", report.contentSummary)
        assertEquals(2, report.contentTopics.size)
        assertEquals(2, report.contentKeyPoints.size)
        assertEquals("تم جلب نص الصفحة/المقال المتاح آلياً؛ قد لا يشمل أجزاء ديناميكية أو محتوى محمياً.", report.contentBasis)
        assertTrue(report.toShareableText().contains("أولاً: تحليل المادة الأصلية"))
        assertTrue(ReportExporter.buildCsvContent(report).contains("content_summary"))
        assertTrue(ReportExporter.buildPdfBlocks(report).any { it.text == "أولاً: تحليل المادة الأصلية" })
    }

    @Test
    fun aiService_doesNotCreateOriginalContentSummaryWithoutFetchedSourceText() = runBlocking {
        val fakeJson = """
            {
              "summary": "تحليل عام",
              "contentSummary": "تفاصيل مزعومة لا تستند إلى مصدر.",
              "contentTopics": ["محور مختلق"],
              "contentKeyPoints": ["نقطة مختلقة"],
              "sentimentPositive": 34,
              "sentimentNeutral": 33,
              "sentimentNegative": 33,
              "confidenceScore": 50,
              "sampleCountLabel": "استكشاف عام",
              "intents": [],
              "proArguments": [],
              "conArguments": [],
              "unansweredQuestions": [],
              "unexpectedInsights": [],
              "expandedKeywords": [],
              "countryComparisons": [],
              "dialectAndSarcasmNote": "",
              "contentVsCommentsSummary": "",
              "emotions": [],
              "timestampInsights": [],
              "limitations": "لا يوجد نص للمادة.",
              "sourceNotes": "استكشاف عام."
            }
        """.trimIndent()
        val aiService = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = { fakeJson },
        )
        val report = aiService.analyzeOpinion(
            query = "موضوع عام",
            queryMode = QueryMode.URL,
            countries = listOf("مصر"),
            userComments = "تعليق واحد",
            fetchedUrlTitle = "عنوان فقط",
            fetchedUrlExcerpt = null,
        )
        assertTrue(report.contentSummary.isBlank())
        assertTrue(report.contentTopics.isEmpty())
        assertTrue(report.contentKeyPoints.isEmpty())
        assertTrue(report.contentBasis.contains("لم يتم جلب نص"))
    }


    @Test
    fun aiService_doesNotInventOriginalVideoContentFromTitleAndCommentsOnly() = runBlocking {
        val fakeJson = """
            {
              "summary": "تفاعل الجمهور مع الفكرة",
              "contentSummary": "تفاصيل عن حصان لا تظهر في المصدر.",
              "contentTopics": ["سلوك الحصان"],
              "contentKeyPoints": ["نقطة غير موثقة"],
              "contentVsCommentsSummary": "مقارنة غير مدعومة",
              "sentimentPositive": 40,
              "sentimentNeutral": 40,
              "sentimentNegative": 20,
              "confidenceScore": 65,
              "sampleCountLabel": "31 تعليقاً",
              "intents": [],
              "proArguments": [],
              "conArguments": [],
              "unansweredQuestions": [],
              "unexpectedInsights": [],
              "expandedKeywords": [],
              "countryComparisons": [],
              "dialectAndSarcasmNote": "",
              "emotions": [],
              "timestampInsights": [],
              "limitations": "لا يوجد تفريغ للفيديو.",
              "sourceNotes": "عنوان وتعليقات فقط."
            }
        """.trimIndent()
        val aiService = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = { fakeJson },
        )

        val report = aiService.analyzeOpinion(
            query = "حد عنده الجواب",
            queryMode = QueryMode.URL,
            countries = listOf("مصر"),
            userComments = "الحصان لا يهرب بسبب الاعتياد.",
            fetchedUrlTitle = "حد عنده الجواب",
            fetchedUrlExcerpt = """
                المنصة: YouTube
                عنوان الفيديو: حد عنده الجواب
                اسم القناة: شاي وقهوة
                حالة التفريغ: لم يتوفر مسار ترجمة/تفريغ عام قابل للقراءة.
            """.trimIndent(),
            sourceUrl = "https://youtu.be/test1234567",
        )

        assertTrue(report.contentSummary.isBlank())
        assertTrue(report.contentTopics.isEmpty())
        assertTrue(report.contentKeyPoints.isEmpty())
        assertTrue(report.contentVsCommentsSummary.isBlank())
        assertTrue(report.summary.contains("تفاعل الجمهور"))
    }

}
