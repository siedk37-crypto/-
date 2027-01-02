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
    val chatMessages: List<ReportChatMessage> = emptyList(),
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun queryModeEnum(): QueryMode = QueryMode.fromRaw(queryMode)
    fun sourceModeEnum(): SourceMode = SourceMode.fromRaw(sourceMode)

    fun toShareableText(): String = buildString {
        appendLine("تقرير MARSED لتحليل الرأي العام ونوايا الجمهور")
        appendLine("الموضوع: $query")
        appendLine("مصدر الأدلة: ${sourceModeEnum().labelAr}")
        appendLine("درجة الثقة: $confidenceScore% | $sampleCountLabel")
        appendLine()
        appendLine("الملخص التنفيذي:")
        appendLine(summary)
        appendLine()
        appendLine("توزيع التوجهات: مؤيد $sentimentPositive% | محايد $sentimentNeutral% | معارض $sentimentNegative%")
        if (intents.isNotEmpty()) {
            appendLine()
            appendLine("أبرز نوايا الجمهور:")
            intents.forEachIndexed { idx, intent ->
                appendLine("${idx + 1}. ${intent.type} (أولوية: ${intent.priorityEnum().labelAr} | التكرار: ${intent.count})")
                appendLine("   ${intent.description}")
                appendLine("   توصية: ${intent.recommendation}")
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
        if (limitations.isNotBlank()) {
            appendLine()
            appendLine("القيود المنهجية:")
            appendLine(limitations)
        }
    }
}

object MarsedCatalog {
    val availableCountries = listOf(
        "مصر",
        "السعودية",
        "المغرب",
        "الإمارات",
        "الأردن",
        "عالمي",
    )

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
                الصوت في الفيديو واطي شوية، لو حسنتوا المايك هيبقى ممتاز
                اعمل فيديو مقارنة بينه وبين المنافس في نفس الفئة السعرية
                أنا جربته شهرين والبطارية فعلاً ممتازة بس الكاميرا بالليل ضعيفة
                الرابط فين للشراء الرسمي؟
                عايزين نتعاون معاك لإعلان عن إكسسوارات الموبايل
                مش موافق إن ده أفضل اختيار، الشاشة أقل من المتوقع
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
        "إيه الفجوة بين المؤيدين والمعارضين؟",
        "اقترح خطة محتوى عملية من النوايا",
        "إزاي أرد على النقد المفيد؟",
    )
}
