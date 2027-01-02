package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class QueryMode(val labelAr: String) {
    TOPIC("موضوع"),
    QUESTION("سؤال"),
    URL("رابط"),
    ;

    companion object {
        fun fromRaw(raw: String?): QueryMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TOPIC
    }
}

enum class SourceMode(val labelAr: String, val badgeAr: String) {
    USER_COMMENTS("نصوص وتعليقات مدخلة", "أدلة مباشرة"),
    URL_FETCHED("محتوى رابط مجلوب", "تحليل رابط"),
    YOUTUBE_COMMENTS("تعليقات YouTube مجلوبة", "تعليقات فعلية"),
    EXPLORATORY_AI("استكشاف تحليلي مفتوح", "استكشاف أولي"),
    ;

    companion object {
        fun fromRaw(raw: String?): SourceMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EXPLORATORY_AI
    }
}

enum class IntentPriority(val labelAr: String) {
    HIGH("عالية"),
    MEDIUM("متوسطة"),
    LOW("منخفضة"),
    ;

    companion object {
        fun fromRaw(raw: String?): IntentPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

@Keep
@IgnoreExtraProperties
data class AudienceIntent(
    val type: String = "",
    val description: String = "",
    val count: Int = 0,
    val priority: String = IntentPriority.MEDIUM.name,
    val recommendation: String = "",
    val evidenceQuotes: List<String> = emptyList(),
) {
    fun priorityEnum(): IntentPriority = IntentPriority.fromRaw(priority)

    fun toMap(): Map<String, Any> = mapOf(
        "type" to type.take(120),
        "description" to description.take(600),
        "count" to count.coerceAtLeast(0),
        "priority" to priorityEnum().name,
        "recommendation" to recommendation.take(600),
        "evidenceQuotes" to evidenceQuotes.take(5).map { it.take(350) },
    )
}

@Keep
@IgnoreExtraProperties
data class EmotionBreakdown(
    val emotion: String = "",
    val percentage: Int = 0,
    val note: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "emotion" to emotion.take(60),
        "percentage" to percentage.coerceIn(0, 100),
        "note" to note.take(240),
    )
}

@Keep
@IgnoreExtraProperties
data class TimestampInsight(
    val timestamp: String = "",
    val topic: String = "",
    val sampleComment: String = "",
    val count: Int = 1,
) {
    fun toMap(): Map<String, Any> = mapOf(
        "timestamp" to timestamp.take(20),
        "topic" to topic.take(200),
        "sampleComment" to sampleComment.take(300),
        "count" to count.coerceAtLeast(1),
    )
}

@Keep
@IgnoreExtraProperties
data class HighlightComment(
    val text: String = "",
    val likes: Int = 0,
    val replies: Int = 0,
    val author: String = "",
    val tag: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "text" to text.take(500),
        "likes" to likes.coerceAtLeast(0),
        "replies" to replies.coerceAtLeast(0),
        "author" to author.take(80),
        "tag" to tag.take(40),
    )
}

enum class EvidenceCategory(
    val key: String,
    val labelAr: String,
    val shortLabelAr: String,
) {
    COMMENTS("comments", "تعليقات الجمهور", "تعليقات"),
    DISCUSSIONS("community", "نقاشات مجتمعية", "نقاشات"),
    NEWS("news", "أخبار مستقلة", "أخبار"),
    ENCYCLOPEDIA("encyclopedia", "مراجع معرفية", "مراجع"),
    ;

    companion object {
        fun fromRaw(raw: String?): EvidenceCategory = when (raw?.trim()?.lowercase()) {
            "comments", "comment", "youtube_comments" -> COMMENTS
            "community", "discussions", "discussion", "forum" -> DISCUSSIONS
            "encyclopedia", "reference", "wiki", "references" -> ENCYCLOPEDIA
            "news" -> NEWS
            else -> entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEWS
        }
    }
}

data class EvidenceBreakdown(
    val commentsCount: Int,
    val discussions: List<RelatedSourceItem>,
    val news: List<RelatedSourceItem>,
    val references: List<RelatedSourceItem>,
) {
    val totalExternalCount: Int
        get() = discussions.size + news.size + references.size
}

@Keep
@IgnoreExtraProperties
data class RelatedSourceItem(
    val title: String = "",
    val publisher: String = "",
    val country: String = "",
    val url: String = "",
    val publishedAt: String = "",
    val sourceType: String = EvidenceCategory.NEWS.key,
) {
    fun evidenceCategory(): EvidenceCategory = EvidenceCategory.fromRaw(sourceType)

    fun sourceTypeLabelAr(): String = evidenceCategory().labelAr

    fun toMap(): Map<String, Any> = mapOf(
        "title" to title.take(260),
        "publisher" to publisher.take(100),
        "country" to country.take(40),
        "url" to url.take(800),
        "publishedAt" to publishedAt.take(80),
        "sourceType" to sourceType.take(24),
    )
}

@Keep
@IgnoreExtraProperties
data class CountryComparison(
    val country: String = "",
    val tone: String = "",
    val localConcerns: String = "",
    val dialectNote: String = "",
    val priorities: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "country" to country.take(80),
        "tone" to tone.take(200),
        "localConcerns" to localConcerns.take(600),
        "dialectNote" to dialectNote.take(400),
        "priorities" to priorities.take(400),
    )
}

@Keep
@IgnoreExtraProperties
data class ReportChatMessage(
    val role: String = "user",
    val text: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "role" to if (role == "model") "model" else "user",
        "text" to text.take(4000),
    )
}

@Keep
@IgnoreExtraProperties
data class MarsedReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val query: String = "",
    val queryMode: String = QueryMode.TOPIC.name,
    val sourceUrl: String? = null,
    val sourceMode: String = SourceMode.EXPLORATORY_AI.name,
    val countries: List<String> = emptyList(),
    val summary: String = "",
    val contentSummary: String = "",
    val contentTopics: List<String> = emptyList(),
    val contentKeyPoints: List<String> = emptyList(),
    val contentBasis: String = "",
    val sentimentPositive: Int = 34,
    val sentimentNeutral: Int = 33,
    val sentimentNegative: Int = 33,
    val confidenceScore: Int = 60,
    val sampleCountLabel: String = "",
    val intents: List<AudienceIntent> = emptyList(),
    val proArguments: List<String> = emptyList(),
    val conArguments: List<String> = emptyList(),
    val unansweredQuestions: List<String> = emptyList(),
    val unexpectedInsights: List<String> = emptyList(),
    val expandedKeywords: List<String> = emptyList(),
    val countryComparisons: List<CountryComparison> = emptyList(),
    val dialectAndSarcasmNote: String = "",
    val limitations: String = "",
    val sourceNotes: String = "",
    val contentVsCommentsSummary: String = "",
    val emotions: List<EmotionBreakdown> = emptyList(),
    val timestampInsights: List<TimestampInsight> = emptyList(),
    val highlightComments: List<HighlightComment> = emptyList(),
    val fetchedCommentsCount: Int = 0,
    val filteredSpamCount: Int = 0,
    val commentStatsLabel: String = "",
    val relatedSources: List<RelatedSourceItem> = emptyList(),
    val chatMessages: List<ReportChatMessage> = emptyList(),
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun queryModeEnum(): QueryMode = QueryMode.fromRaw(queryMode)
    fun sourceModeEnum(): SourceMode = SourceMode.fromRaw(sourceMode)

    fun evidenceBreakdown(): EvidenceBreakdown {
        val grouped = relatedSources.groupBy { it.evidenceCategory() }
        // Highlight comments are selected examples, not a complete sample count.
        // Never present their number as the number of comments collected.
        val directComments = fetchedCommentsCount.coerceAtLeast(0)
        return EvidenceBreakdown(
            commentsCount = directComments,
            discussions = grouped[EvidenceCategory.DISCUSSIONS].orEmpty(),
            news = grouped[EvidenceCategory.NEWS].orEmpty(),
            references = grouped[EvidenceCategory.ENCYCLOPEDIA].orEmpty(),
        )
    }

    fun toShareableText(): String = buildString {
        appendLine("تقرير MARSED لتحليل الرأي العام ونوايا الجمهور")
        appendLine("الموضوع: $query")
        appendLine("مصدر الأدلة: ${sourceModeEnum().labelAr}")
        appendLine("تقدير النموذج للثقة (غير معاير إحصائياً): $confidenceScore% | $sampleCountLabel")
        if (commentStatsLabel.isNotBlank()) {
            appendLine("إحصاءات التعليقات: $commentStatsLabel")
        }
        appendLine()
        appendLine("الملخص التنفيذي:")
        appendLine(summary)
        if (contentBasis.isNotBlank() || contentSummary.isNotBlank() || contentTopics.isNotEmpty() || contentKeyPoints.isNotEmpty()) {
            appendLine()
            appendLine("أولاً: تحليل المادة الأصلية")
            if (contentBasis.isNotBlank()) appendLine("أساس قراءة المادة: $contentBasis")
            if (contentSummary.isNotBlank()) {
                appendLine("ملخص المادة:")
                appendLine(contentSummary)
            }
            if (contentTopics.isNotEmpty()) {
                appendLine("المحاور الرئيسية:")
                contentTopics.forEach { appendLine("- $it") }
            }
            if (contentKeyPoints.isNotEmpty()) {
                appendLine("أهم النقاط:")
                contentKeyPoints.forEach { appendLine("- $it") }
            }
        }
        if (contentVsCommentsSummary.isNotBlank()) {
            appendLine()
            appendLine("مضمون المحتوى مقابل تعليقات الجمهور:")
            appendLine(contentVsCommentsSummary)
        }
        appendLine()
        appendLine("توزيع التوجهات (تقدير النموذج، وليس عدّاً مباشراً لكل تعليق): مؤيد $sentimentPositive% | محايد $sentimentNeutral% | معارض $sentimentNegative%")
        if (emotions.isNotEmpty()) {
            appendLine("توزيع المشاعر: ${emotions.joinToString(" | ") { "${it.emotion} ${it.percentage}%" }}")
        }
        if (intents.isNotEmpty()) {
            appendLine()
            appendLine("أبرز نوايا الجمهور:")
            intents.forEachIndexed { idx, intent ->
                appendLine("${idx + 1}. ${intent.type} (أولوية: ${intent.priorityEnum().labelAr} | التكرار: ${intent.count})")
                appendLine("   ${intent.description}")
                appendLine("   توصية: ${intent.recommendation}")
            }
        }
        if (timestampInsights.isNotEmpty()) {
            appendLine()
            appendLine("أبرز الطوابع الزمنية المذكورة:")
            timestampInsights.forEach { ts ->
                appendLine("- [${ts.timestamp}] ${ts.topic} (${ts.count} إشارات)")
            }
        }
        if (proArguments.isNotEmpty()) {
            appendLine()
            appendLine("حجج المؤيدين:")
            proArguments.forEach { appendLine("- $it") }
        }
        if (conArguments.isNotEmpty()) {
            appendLine()
            appendLine("اعتراضات المعارضين:")
            conArguments.forEach { appendLine("- $it") }
        }
        if (unansweredQuestions.isNotEmpty()) {
            appendLine()
            appendLine("الأسئلة المتكررة:")
            unansweredQuestions.forEach { appendLine("- $it") }
        }
        val breakdown = evidenceBreakdown()
        if (breakdown.totalExternalCount > 0) {
            appendLine()
            appendLine("مصادر الأدلة المستقلة (مفصولة عن تعليقات الجمهور):")
            listOf(
                EvidenceCategory.NEWS to breakdown.news,
                EvidenceCategory.DISCUSSIONS to breakdown.discussions,
                EvidenceCategory.ENCYCLOPEDIA to breakdown.references,
            ).forEach { (category, items) ->
                if (items.isNotEmpty()) {
                    appendLine("[${category.labelAr} — ${items.size}]")
                    items.forEach { src ->
                        val meta = listOf(src.country, src.publisher).filter { it.isNotBlank() }.joinToString(" | ")
                        appendLine("- ${src.title}${if (meta.isNotBlank()) " ($meta)" else ""}")
                        if (src.url.isNotBlank()) appendLine("  ${src.url}")
                    }
                }
            }
        }
        if (limitations.isNotBlank()) {
            appendLine()
            appendLine("القيود المنهجية:")
            appendLine(limitations)
        }
    }
}

data class MarsedCountry(
    val nameAr: String,
    val isoCode: String,
    val languageCode: String,
    val regionGroup: String,
    val newsHl: String? = null,
    val newsGl: String? = null,
    val newsCeid: String? = null,
    val featured: Boolean = false,
) {
    val supportsNewsRss: Boolean
        get() = !newsHl.isNullOrBlank() && !newsGl.isNullOrBlank() && !newsCeid.isNullOrBlank()
}

object MarsedCatalog {
    /**
     * Structured registry with official ISO 3166-1 alpha-2 codes and explicit Google News RSS
     * edition mappings. Countries without verified RSS editions intentionally leave news* null
     * so MARSED never silently redirects unsupported countries to the United States feed.
     */
    val countriesRegistry: List<MarsedCountry> = listOf(
        // Featured core Arab markets (verified Arabic News RSS editions)
        MarsedCountry("مصر", "EG", "ar", "العالم العربي", newsHl = "ar", newsGl = "EG", newsCeid = "EG:ar", featured = true),
        MarsedCountry("السعودية", "SA", "ar", "الخليج", newsHl = "ar", newsGl = "SA", newsCeid = "SA:ar", featured = true),
        MarsedCountry("المغرب", "MA", "ar", "المغرب العربي", newsHl = "ar", newsGl = "MA", newsCeid = "MA:ar", featured = true),
        MarsedCountry("الإمارات", "AE", "ar", "الخليج", newsHl = "ar", newsGl = "AE", newsCeid = "AE:ar", featured = true),
        MarsedCountry("الأردن", "JO", "ar", "بلاد الشام", newsHl = "ar", newsGl = "JO", newsCeid = "JO:ar", featured = true),
        // Additional Arab markets with verified Arabic News RSS editions
        MarsedCountry("لبنان", "LB", "ar", "بلاد الشام", newsHl = "ar", newsGl = "LB", newsCeid = "LB:ar"),
        MarsedCountry("الكويت", "KW", "ar", "الخليج", newsHl = "ar", newsGl = "KW", newsCeid = "KW:ar"),
        MarsedCountry("قطر", "QA", "ar", "الخليج", newsHl = "ar", newsGl = "QA", newsCeid = "QA:ar"),
        // Additional Arab markets tracked via context/ISO code without silent US RSS fallback
        MarsedCountry("البحرين", "BH", "ar", "الخليج"),
        MarsedCountry("عُمان", "OM", "ar", "الخليج"),
        MarsedCountry("العراق", "IQ", "ar", "العالم العربي"),
        MarsedCountry("تونس", "TN", "ar", "المغرب العربي"),
        MarsedCountry("الجزائر", "DZ", "ar", "المغرب العربي"),
        MarsedCountry("فلسطين", "PS", "ar", "بلاد الشام"),
        MarsedCountry("السودان", "SD", "ar", "العالم العربي"),
        MarsedCountry("ليبيا", "LY", "ar", "المغرب العربي"),
        MarsedCountry("اليمن", "YE", "ar", "العالم العربي"),
        // Major international markets with verified native News RSS editions
        MarsedCountry("الولايات المتحدة", "US", "en", "دولي", newsHl = "en-US", newsGl = "US", newsCeid = "US:en"),
        MarsedCountry("المملكة المتحدة", "GB", "en", "دولي", newsHl = "en-GB", newsGl = "GB", newsCeid = "GB:en"),
        MarsedCountry("فرنسا", "FR", "fr", "دولي", newsHl = "fr", newsGl = "FR", newsCeid = "FR:fr"),
        MarsedCountry("ألمانيا", "DE", "de", "دولي", newsHl = "de", newsGl = "DE", newsCeid = "DE:de"),
        MarsedCountry("تركيا", "TR", "tr", "دولي", newsHl = "tr", newsGl = "TR", newsCeid = "TR:tr"),
        MarsedCountry("كندا", "CA", "en", "دولي", newsHl = "en-CA", newsGl = "CA", newsCeid = "CA:en"),
        // Explicit global English scope (only used when user explicitly selects "عالمي")
        MarsedCountry("عالمي", "GLOBAL", "en", "دولي", newsHl = "en-US", newsGl = "US", newsCeid = "US:en", featured = true),
    )

    val availableCountries: List<String> = countriesRegistry.map { it.nameAr }

    val featuredCountries: List<MarsedCountry> = countriesRegistry.filter { it.featured }

    fun findCountry(nameOrIso: String): MarsedCountry? {
        val cleaned = nameOrIso.trim()
        if (cleaned.isEmpty()) return null
        return countriesRegistry.firstOrNull {
            it.nameAr.equals(cleaned, ignoreCase = true) ||
                it.isoCode.equals(cleaned, ignoreCase = true)
        }
    }

    val intentTypes = listOf(
        "طلب محتوى",
        "سؤال يحتاج إجابة",
        "نقد مفيد / اقتراح تحسين",
        "نية شراء أو اهتمام تجاري",
        "طلب تعاون / رعاية",
        "اعتراض أو رفض",
        "مشاركة تجربة شخصية",
        "دعوة للتفاعل",
    )

    data class QuickPrompt(
        val title: String,
        val mode: QueryMode,
        val query: String,
        val countries: List<String>,
        val sampleComments: String = "",
    )

    val quickPrompts = listOf(
        QuickPrompt(
            title = "السيارات الكهربائية",
            mode = QueryMode.QUESTION,
            query = "لماذا يعترض بعض الناس على السيارات الكهربائية في العالم العربي؟",
            countries = listOf("مصر", "السعودية", "المغرب"),
        ),
        QuickPrompt(
            title = "التعليم في مصر",
            mode = QueryMode.QUESTION,
            query = "ماذا يقول الناس عن تطوير التعليم في مصر؟",
            countries = listOf("مصر"),
        ),
        QuickPrompt(
            title = "تعليقات مراجعة منتج",
            mode = QueryMode.TOPIC,
            query = "تحليل نوايا الجمهور حول مراجعة هاتف ذكي اقتصادي",
            countries = listOf("مصر", "السعودية"),
            sampleComments = """
                بكام السعر في مصر وهل فيه خصم؟
                الصوت في الفيديو واطي شوية عند 02:15، لو حسنتوا المايك هيبقى ممتاز
                اعمل فيديو مقارنة بينه وبين المنافس في نفس الفئة السعرية
                أنا جربته شهرين والبطارية فعلاً ممتازة بس الكاميرا بالليل ضعيفة
                الرابط فين للشراء الرسمي؟
                عايزين نتعاون معاك لإعلان عن إكسسوارات الموبايل
                مش موافق إن ده أفضل اختيار، الشاشة أقل من المتوقع عند 06:40
                مين جرب الشحن السريع مع الاستخدام اليومي؟
            """.trimIndent(),
        ),
        QuickPrompt(
            title = "نظرة الشباب للذكاء الاصطناعي",
            mode = QueryMode.TOPIC,
            query = "كيف تتغير نظرة الشباب للذكاء الاصطناعي في سوق العمل؟",
            countries = listOf("مصر", "السعودية", "الإمارات", "المغرب"),
        ),
    )

    val quickChatPrompts = listOf(
        "إيه أكتر نية ظهرت في التعليقات؟",
        "فيه ناس بتسأل عن السعر؟",
        "إيه الفرق بين مضمون الفيديو والتعليقات؟",
        "اقترح خطة محتوى عملية من النوايا",
        "إزاي أرد على النقد المفيد؟",
    )
}
