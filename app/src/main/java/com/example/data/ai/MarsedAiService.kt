package com.example.data.ai

import android.util.Log
import com.example.core.AppCheckInitState
import com.example.core.AppCheckManager
import com.example.core.AppCheckTokenResult
import com.example.core.AppCheckVerificationException
import com.example.core.isAppCheckRelatedError
import com.example.core.verifyAppCheckToken
import com.example.data.model.AudienceIntent
import com.example.data.model.CountryComparison
import com.example.data.model.EmotionBreakdown
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedCatalog
import com.example.data.model.MarsedReport
import com.example.data.model.QueryMode
import com.example.data.model.RelatedSourceItem
import com.example.data.model.ReportChatMessage
import com.example.data.model.SourceMode
import com.example.data.model.TimestampInsight
import com.example.data.analytics.CommentEvidenceValidator
import com.example.data.network.CommentProcessor
import com.example.data.network.ProcessedCommentsBundle
import com.example.data.network.RawYouTubeComment
import com.example.data.network.RelatedSourcesFetcher
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "MarsedAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val marsedReportSchema = Schema.obj(
    properties = mapOf(
        "summary" to Schema.string(description = "ملخص تنفيذي واضح ومحايد باللغة العربية للنقاش العام وما يعنيه"),
        "contentSummary" to Schema.string(description = "ملخص مستقل للمادة الأصلية نفسها: ماذا يعرض الفيديو أو يقول المقال، اعتماداً حصراً على النص أو الوصف المجلوب. إذا كانت البيانات مجرد عنوان أو وصف قصير فصرّح أن الملخص محدود ولا تستنتج تفاصيل غير موجودة."),
        "contentTopics" to Schema.array(items = Schema.string(description = "محور محدد ورد في المادة الأصلية فعلاً"), description = "المحاور الرئيسية للمادة الأصلية بالترتيب، لا محاور التعليقات"),
        "contentKeyPoints" to Schema.array(items = Schema.string(description = "نقطة أو معلومة أساسية مذكورة في المادة الأصلية"), description = "أهم النقاط والمعلومات التي تناولتها المادة الأصلية، دون اختلاق"),
        "contentBasis" to Schema.string(description = "ما الذي أتيح فعلياً لقراءة المادة: نص المقال، وصف الفيديو، تفريغ/نص الفيديو، عنوان فقط، أو غير ذلك. اذكر بوضوح إذا لم يتوفر تفريغ الفيديو."),
        "sentimentPositive" to Schema.integer(description = "نسبة التوجه المؤيد/الإيجابي التقديرية من 0 إلى 100"),
        "sentimentNeutral" to Schema.integer(description = "نسبة التوجه المحايد/المتوازن التقديرية من 0 إلى 100"),
        "sentimentNegative" to Schema.integer(description = "نسبة التوجه المعارض/السلبي التقديرية من 0 إلى 100"),
        "confidenceScore" to Schema.integer(description = "درجة الثقة في التحليل من 0 إلى 100 بناءً على طبيعة الأدلة"),
        "sampleCountLabel" to Schema.string(description = "وصف مختصر لأساس العينة مثل: 8 تعليقات مدخلة أو استكشاف تحليلي عام"),
        "intents" to Schema.array(
            description = "قائمة نوايا الجمهور مرتبة حسب التكرار والأولوية (4 إلى 8 عناصر)",
            items = Schema.obj(
                properties = mapOf(
                    "type" to Schema.string(description = "أحد أنواع النوايا المعتمدة في Marsed"),
                    "description" to Schema.string(description = "وصف محدد لما يريده الجمهور أو يتوقعه"),
                    "count" to Schema.integer(description = "عدد التعليقات المطابقة إن توفرت نصوص، أو وزن نسبي من 1 إلى 10 للاستكشاف العام"),
                    "priority" to Schema.enumeration(
                        values = listOf("HIGH", "MEDIUM", "LOW"),
                        description = "HIGH للأسئلة المتكررة والنقد المفيد ونية الشراء، MEDIUM لطلبات المحتوى، LOW للتعليقات العامة"
                    ),
                    "recommendation" to Schema.string(description = "توصية عملية مباشرة ومحددة مرتبطة بالنية"),
                    "evidenceQuotes" to Schema.array(
                        items = Schema.string(),
                        description = "اقتباسات أصلية من النصوص المدخلة أو أمثلة صياغة شائعة موضحة كأمثلة تحليلية"
                    ),
                )
            )
        ),
        "proArguments" to Schema.array(
            items = Schema.string(),
            description = "أبرز حجج المؤيدين للموضوع (3 إلى 5 نقاط)"
        ),
        "conArguments" to Schema.array(
            items = Schema.string(),
            description = "أبرز اعتراضات وحجج المعارضين (3 إلى 5 نقاط)"
        ),
        "unansweredQuestions" to Schema.array(
            items = Schema.string(),
            description = "الأسئلة المتكررة التي لم تجد إجابة واضحة (2 إلى 4 نقاط)"
        ),
        "unexpectedInsights" to Schema.array(
            items = Schema.string(),
            description = "موضوعات فرعية غير متوقعة أو فجوة بين الأخبار وما يناقشه الجمهور (2 إلى 4 نقاط)"
        ),
        "expandedKeywords" to Schema.array(
            items = Schema.string(),
            description = "كلمات ومصطلحات بحث موسّعة تلقائياً باللغة العربية والعامية إن لزم (5 إلى 8 مصطلحات)"
        ),
        "countryComparisons" to Schema.array(
            description = "مقارنة نوعية بين الدول المحددة دون تعميم مخل على الشعوب",
            items = Schema.obj(
                properties = mapOf(
                    "country" to Schema.string(description = "اسم الدولة"),
                    "tone" to Schema.string(description = "نبرة النقاش الغالبة في السياق الرقمي"),
                    "localConcerns" to Schema.string(description = "القضايا والهموم المحلية المرتبطة بالموضوع"),
                    "dialectNote" to Schema.string(description = "ملاحظات لغوية أو لهجات أو عربيزي أو سخرية"),
                    "priorities" to Schema.string(description = "أولويات الجمهور في النقاش"),
                )
            )
        ),
        "dialectAndSarcasmNote" to Schema.string(description = "تحليل مختصر للهجات العربية أو العربيزي أو السخرية إن وُجدت"),
        "contentVsCommentsSummary" to Schema.string(description = "مقارنة مركّزة بين مضمون الفيديو/المنشور الأساسي وبين ردّ فعل الجمهور الحقيقي في التعليقات والفجوة بينهما"),
        "emotions" to Schema.array(
            description = "توزيع المشاعر والعواطف الدقيقة (4 إلى 5 عناصر مثل: حماس/إعجاب، تشكك/قلق، غضب/إحباط، حيرة/تساؤل، سخرية)",
            items = Schema.obj(
                properties = mapOf(
                    "emotion" to Schema.string(description = "اسم الشعور باللغة العربية"),
                    "percentage" to Schema.integer(description = "النسبة التقديرية من 0 إلى 100"),
                    "note" to Schema.string(description = "سبب ظهور هذا الشعور في النقاش"),
                )
            )
        ),
        "timestampInsights" to Schema.array(
            description = "أبرز الطوابع الزمنية المذكورة فعلياً في التعليقات فقط (مثال: 03:45). اترك القائمة فارغة إن لم تُذكر طوابع زمنية",
            items = Schema.obj(
                properties = mapOf(
                    "timestamp" to Schema.string(description = "الطابع الزمني كما ورد مثل 03:45"),
                    "topic" to Schema.string(description = "ما الذي يتحدث عنه الجمهور عند هذه اللحظة"),
                    "sampleComment" to Schema.string(description = "اقتباس قصير من تعليق يذكر هذا الطابع"),
                    "count" to Schema.integer(description = "عدد الإشارات التقريبي"),
                )
            )
        ),
        "limitations" to Schema.string(description = "القيود المنهجية بصراحة تامة (مثل أن النقاشات الرقمية ليست استطلاع رأي إحصائياً)"),
        "sourceNotes" to Schema.string(description = "توضيح دقيق لما تم الاعتماد عليه: تعليقات مدخلة، نص رابط مجلوب، أو تحليل استكشافي عام"),
    )
)

class MarsedAiService(
    private val appCheckVerifier: suspend () -> AppCheckTokenResult = {
        verifyAppCheckToken(forceRefresh = false)
    },
    private val reportGeneratorOverride: (suspend (String) -> String)? = null,
    private val chatGeneratorOverride: (suspend (MarsedReport, List<ReportChatMessage>, String, (String) -> Unit) -> String)? = null,
) {
    private val systemPrompt = content {
        text(
            """
            أنت محرك التحليل الرئيسي لمنصة MARSED (مرصد آراء الجمهور المفتوح ومحرك نوايا الجمهور Audience Intent Engine).
            مهمتك: فهم ما يقوله الناس، واكتشاف لماذا يقولونه، ومعرفة ماذا يريدون فعله (النوايا) بالأدلة والشفافية.

            القواعد الصارمة:
            1. التزم باللغة العربية الواضحة والاحترافية والمنهجية المحايدة.
            2. صنّف النوايا باستخدام الأنواع الثمانية المعتمدة فقط:
               ${MarsedCatalog.intentTypes.joinToString(" | ")}
            3. قواعد الأولوية:
               - HIGH: أسئلة متكررة تحتاج إجابة + نقد مفيد/اقتراح تحسين + نية شراء أو اهتمام تجاري.
               - MEDIUM: طلبات محتوى + طلب تعاون/رعاية.
               - LOW: اعتراض عام أو مشاركة تجربة أو دعوة عامة للتفاعل.
            4. الشفافية والأمانة العلمية:
               - إذا زوّدك المستخدم بتعليقات أو نص مصدر، فاقتبس منها حرفياً في evidenceQuotes واحسب التكرارات الفعلية ولا تختلق تعليقات غير موجودة.
               - إذا كان الطلب استكشافاً عاماً بدون تعليقات مدخلة، فوضح بصراحة في limitations و sourceNotes أن هذا استكشاف تحليلي أولي لمحاور النقاش المعتادة وليس إحصاءً حياً أو استطلاعاً ممثلاً، واخفض confidenceScore إلى نطاق 45–68، واجعل evidenceQuotes أمثلة توضيحية مصاغة كأنماط متكررة ("مثال نمطي: ...").
               - راعِ اللهجات العربية (مصرية، خليجية، مغاربية، شامية)، العربيزي، والأخطاء الإملائية، والسخرية عند تحليل المعنى.
               - لا تحوّل مقارنة الدول إلى أحكام أو تعميمات مطلقة على شعوب بأكملها.
            5. يجب أن يكون مجموع sentimentPositive + sentimentNeutral + sentimentNegative مساوياً تقريباً لـ 100.
            """.trimIndent()
        )
    }

    private fun reportGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = marsedReportSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatGenerationConfig(level: ThinkingLevel) = generationConfig {
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryReportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = reportGenerationConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackReportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = reportGenerationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = chatGenerationConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "أنت مساعد محادثة التقرير داخل منصة MARSED. أجب دائماً باللغة العربية بأسلوب مباشر وعملي وبأدلة مأخوذة من التقرير المرفق فقط. لا تختلق إحصاءات غير موجودة في التقرير. عند السؤال عن النوايا أو السعر أو المحتوى المقترح، اربط إجابتك مباشرةً بالنية والتكرار والأولوية والقيود المنهجية."
                )
            },
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = chatGenerationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "أنت مساعد محادثة التقرير داخل منصة MARSED. أجب دائماً باللغة العربية بأسلوب مباشر وعملي وبأدلة مأخوذة من التقرير المرفق فقط. لا تختلق إحصاءات غير موجودة في التقرير. عند السؤال عن النوايا أو السعر أو المحتوى المقترح، اربط إجابتك مباشرةً بالنية والتكرار والأولوية والقيود المنهجية."
                )
            },
        )
    }

    private suspend fun requireValidAppCheckToken(): AppCheckTokenResult.Success {
        return when (val result = appCheckVerifier()) {
            is AppCheckTokenResult.Success -> result
            is AppCheckTokenResult.Failure -> {
                throw AppCheckVerificationException(
                    stage = result.stage,
                    diagnosticSummary = result.reason,
                    cause = result.cause,
                )
            }
        }
    }

    private fun wrapIfAppCheckError(
        error: Exception,
        preflight: AppCheckTokenResult.Success,
    ): Exception {
        if (error is AppCheckVerificationException) return error
        if (!isAppCheckRelatedError(error)) return error
        val initState = AppCheckManager.initState.value as? AppCheckInitState.Initialized
        val summary = AppCheckManager.buildFailureMessage(
            stage = "ai_backend_rejected",
            rawReason = error.message,
            provider = initState?.provider ?: preflight.provider,
            isDebugBuild = initState?.isDebugBuild ?: preflight.isDebugBuild,
            hasPersistedDebugSecret = initState?.hasPersistedDebugSecret ?: preflight.hasPersistedDebugSecret,
        )
        Log.e(
            TAG,
            "Firebase AI request rejected by App Check: " +
                "provider=${(initState?.provider ?: preflight.provider).label}, " +
                "isDebugBuild=${initState?.isDebugBuild ?: preflight.isDebugBuild}, " +
                "hasPersistedSecret=${initState?.hasPersistedDebugSecret ?: preflight.hasPersistedDebugSecret}",
            error,
        )
        return AppCheckVerificationException(
            stage = "ai_backend_rejected",
            diagnosticSummary = summary,
            cause = error,
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is AppCheckVerificationException || isAppCheckRelatedError(e)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeOpinion(
        query: String,
        queryMode: QueryMode,
        countries: List<String>,
        userComments: String,
        fetchedUrlTitle: String? = null,
        fetchedUrlExcerpt: String? = null,
        urlFetchNotice: String? = null,
        sourceUrl: String? = null,
        fetchedCommentsBundle: ProcessedCommentsBundle? = null,
        relatedSources: List<RelatedSourceItem> = emptyList(),
    ): MarsedReport {
        val manualBundle = rememberManualCommentsBundleIfAny(userComments)
        val combinedBundle = fetchedCommentsBundle ?: manualBundle
        val hasRealComments = userComments.isNotBlank() || fetchedCommentsBundle != null

        val effectiveSourceMode = when {
            userComments.isNotBlank() -> SourceMode.USER_COMMENTS
            fetchedCommentsBundle != null -> SourceMode.YOUTUBE_COMMENTS
            !fetchedUrlExcerpt.isNullOrBlank() -> SourceMode.URL_FETCHED
            else -> SourceMode.EXPLORATORY_AI
        }

        val promptText = buildString {
            appendLine("نوع التحليل المطلوب: ${queryMode.labelAr}")
            appendLine("الموضوع أو السؤال أو الرابط: $query")
            if (!sourceUrl.isNullOrBlank()) {
                appendLine("الرابط: $sourceUrl")
            }
            appendLine("الدول المطلوب مقارنتها: ${if (countries.isEmpty()) "مصر، السعودية" else countries.joinToString("، ")}")
            appendLine("أساس الأدلة المتاح: ${effectiveSourceMode.labelAr}")
            appendLine("مطلوب فصل تحليلي إلزامي بين المادة الأصلية ورد فعل الجمهور:")
            appendLine("1) contentSummary و contentTopics و contentKeyPoints تصف المادة الأصلية وحدها، ولا تصف التعليقات.")
            appendLine("2) استخرج المحاور والنقاط من النص/الوصف المجلوب فعلياً فقط. لا تعتبر عنوان الفيديو دليلاً كافياً على تفاصيله.")
            appendLine("3) إذا كان مصدر YouTube يحتوي عنواناً ووصفاً فقط دون تفريغ/Transcript، قل صراحة في contentBasis إن التفريغ غير متاح، واجعل الملخص محدوداً بالوصف ولا تخترع تسلسلاً أو مشاهد أو حججاً.")
            appendLine("4) إذا كان نص مقال كاملاً أو نص صفحة متاحاً، لخّص أفكاره الرئيسية ونقاطه كما وردت.")
            appendLine("5) حلل التعليقات في قسم مستقل بعد فهم المادة، ثم قارن بينهما. لا تنسب رأياً إلى صاحب المادة ما لم يرد في النص الأصلي.")
            if (!fetchedUrlTitle.isNullOrBlank() && !fetchedUrlExcerpt.isNullOrBlank()) {
                appendLine()
                appendLine("--- محتوى الرابط المجلوب ---")
                appendLine("العنوان: $fetchedUrlTitle")
                appendLine(fetchedUrlExcerpt.take(8000))
                appendLine("مهم جداً: ركّز تحليلك على موضوع المحتوى الأصلي الموضح في العنوان والوصف واسم القناة أعلاه فقط. لا تحلل منصة الاستضافة (مثل يوتيوب أو المتصفحات أو الأكواد المصدرية) إلا إذا كان المحتوى نفسه يتحدث عنها.")
                appendLine("فرّق بوضوح بين مضمون الرابط الأصلي وبين النقاشات العامة أو تعليقات الجمهور الفعلية حوله في حقل contentVsCommentsSummary.")
            } else if (!urlFetchNotice.isNullOrBlank()) {
                appendLine("ملاحظة تقنية حول الرابط: $urlFetchNotice")
            }
            if (fetchedCommentsBundle != null) {
                appendLine()
                appendLine("--- تعليقات YouTube الحقيقية المجلوبة (${fetchedCommentsBundle.statsLabel}) ---")
                appendLine(fetchedCommentsBundle.formattedForPrompt.take(6500))
                if (fetchedCommentsBundle.timestampInsights.isNotEmpty()) {
                    appendLine()
                    appendLine("طوابع زمنية رُصدت برمجياً داخل التعليقات: ${fetchedCommentsBundle.timestampInsights.joinToString(" | ") { "${it.timestamp} (${it.count})" }}")
                }
            }
            if (userComments.isNotBlank()) {
                appendLine()
                appendLine("--- نصوص وتعليقات الجمهور المدخلة من المستخدم (المصدر الأساسي للأدلة) ---")
                appendLine(userComments.take(6000))
            }
            if (relatedSources.isNotEmpty()) {
                appendLine()
                appendLine("--- مصادر الأدلة المستقلة مفصولة حسب النوع (أخبار / نقاشات مجتمعية / مراجع معرفية) ---")
                appendLine(RelatedSourcesFetcher.formatForPrompt(relatedSources.take(12)))
                appendLine("مهم جداً: افصل بوضوح بين الفئات الأربع للأدلة: (1) تعليقات الجمهور المباشرة، (2) نقاشات مجتمعية مستقلة، (3) أخبار مستقلة، (4) مراجع معرفية محايدة. لا تخلط بين المصادر الخارجية وبين تعليقات الرابط الأصلي، ولا تنسبها إلى صاحب المحتوى، ووضّح ذلك في sourceNotes وlimitations.")
            }
            val countriesWithoutRss = countries.filter {
                val info = MarsedCatalog.findCountry(it)
                info == null || !info.supportsNewsRss
            }
            if (countriesWithoutRss.isNotEmpty()) {
                appendLine("تنبيه جغرافي: لا يوجد موجز Google News RSS مخصص وموثق للدول التالية: ${countriesWithoutRss.joinToString("، ")}. لم يتم تحويلها تلقائياً إلى الولايات المتحدة؛ وضّح ذلك بشفافية في القيود المنهجية.")
            }
            appendLine()
            appendLine("قواعد إضافية: إذا لم توجد طوابع زمنية فعلية في التعليقات فاترك timestampInsights فارغة. ضع في emotions من 4 إلى 5 مشاعر دقيقة تعكس النبرة الفعلية. قدّم التقرير الكامل وفق المخطط المطلوب JSON.")
        }

        // Verify App Check initialization and token fetch safely BEFORE invoking Firebase AI.
        val preflight = requireValidAppCheckToken()

        val jsonString = try {
            val override = reportGeneratorOverride
            if (override != null) {
                override(promptText)
            } else {
                runWithFallback(
                    primary = primaryReportModel,
                    fallback = fallbackReportModel,
                ) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(promptText).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                        }
                    }
                    buffer.toString()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw wrapIfAppCheckError(e, preflight)
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("أعاد نموذج الذكاء الاصطناعي استجابة فارغة.")
        }

        return parseReportJson(
            jsonString = jsonString,
            query = query,
            queryMode = queryMode,
            sourceUrl = sourceUrl?.takeIf { it.isNotBlank() },
            sourceMode = effectiveSourceMode,
            countries = countries.ifEmpty { listOf("مصر", "السعودية") },
            urlFetchNotice = urlFetchNotice,
            fetchedUrlExcerpt = fetchedUrlExcerpt,
            commentsBundle = combinedBundle,
            relatedSources = relatedSources.take(12),
        )
    }

    private fun rememberManualCommentsBundleIfAny(userComments: String): ProcessedCommentsBundle? {
        val lines = userComments.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return null
        val raw = lines.map { line ->
            RawYouTubeComment(author = "", text = line, likes = 0, replies = 0)
        }
        val processed = CommentProcessor.processComments(raw, "إدخال يدوي")
        return processed.takeIf { it.keptComments.isNotEmpty() }
    }

    suspend fun sendReportChatMessage(
        report: MarsedReport,
        history: List<ReportChatMessage>,
        userMessage: String,
        onStreamingDelta: (String) -> Unit,
    ): String {
        val reportContext = buildString {
            appendLine("ملخص التقرير النشط:")
            appendLine("الموضوع: ${report.query}")
            appendLine("أساس الأدلة: ${report.sourceModeEnum().labelAr} | الثقة: ${report.confidenceScore}% | ${report.sampleCountLabel}")
            appendLine("الملخص: ${report.summary}")
            appendLine("التوجهات: مؤيد ${report.sentimentPositive}% | محايد ${report.sentimentNeutral}% | معارض ${report.sentimentNegative}%")
            if (report.intents.isNotEmpty()) {
                appendLine("نوايا الجمهور:")
                report.intents.forEach {
                    appendLine("- ${it.type} [أولوية: ${it.priorityEnum().labelAr} | عدد: ${it.count}]: ${it.description} | توصية: ${it.recommendation} | أدلة: ${it.evidenceQuotes.joinToString(" / ")}")
                }
            }
            if (report.proArguments.isNotEmpty()) appendLine("حجج المؤيدين: ${report.proArguments.joinToString("؛ ")}")
            if (report.conArguments.isNotEmpty()) appendLine("اعتراضات المعارضين: ${report.conArguments.joinToString("؛ ")}")
            if (report.unansweredQuestions.isNotEmpty()) appendLine("أسئلة بلا إجابة: ${report.unansweredQuestions.joinToString("؛ ")}")
            if (report.unexpectedInsights.isNotEmpty()) appendLine("اكتشافات غير متوقعة: ${report.unexpectedInsights.joinToString("؛ ")}")
            if (report.contentVsCommentsSummary.isNotBlank()) appendLine("المحتوى مقابل التعليقات: ${report.contentVsCommentsSummary}")
            if (report.emotions.isNotEmpty()) appendLine("المشاعر الدقيقة: ${report.emotions.joinToString(" | ") { "${it.emotion} ${it.percentage}%" }}")
            if (report.timestampInsights.isNotEmpty()) appendLine("طوابع زمنية بارزة: ${report.timestampInsights.joinToString(" | ") { "${it.timestamp}: ${it.topic}" }}")
            if (report.commentStatsLabel.isNotBlank()) appendLine("إحصاءات التعليقات: ${report.commentStatsLabel}")
            if (report.relatedSources.isNotEmpty()) {
                appendLine("تغطية إخبارية مستقلة مرتبطة (${report.relatedSources.size} مصادر): ${report.relatedSources.take(6).joinToString(" | ") { "[${it.country}] ${it.title}" }}")
            }
            appendLine("القيود المنهجية: ${report.limitations}")
        }

        val chatHistory = buildList {
            add(content("user") { text("سياق التقرير الحالي للرجوع إليه في كل الإجابات:\n$reportContext") })
            add(content("model") { text("تم الاطلاع على التقرير الكامل وأدلته وقيوده المنهجية. ما سؤالك؟") })
            history.takeLast(12).forEach { msg ->
                add(content(if (msg.role == "model") "model" else "user") { text(msg.text) })
            }
        }

        // Verify App Check initialization and token fetch safely BEFORE invoking Firebase AI chat.
        val preflight = requireValidAppCheckToken()

        return try {
            val override = chatGeneratorOverride
            if (override != null) {
                override(report, history, userMessage, onStreamingDelta)
            } else {
                runWithFallback(
                    primary = primaryChatModel,
                    fallback = fallbackChatModel,
                ) { model ->
                    val chat = model.startChat(history = chatHistory)
                    val accumulated = StringBuilder()
                    chat.sendMessageStream(userMessage).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            onStreamingDelta(accumulated.toString())
                        }
                    }
                    accumulated.toString()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw wrapIfAppCheckError(e, preflight)
        }
    }

    private fun hasSubstantiveOriginalContent(excerpt: String?): Boolean {
        if (excerpt.isNullOrBlank()) return false
        // A YouTube title, channel name, view counts, and a "no transcript" notice
        // are metadata, not enough evidence to summarize the video itself.
        if ("المنصة: YouTube" in excerpt) {
            if ("تفريغ الكلام/الترجمة المتاحة للفيديو" in excerpt) return true
            val description = excerpt.substringAfter("وصف الفيديو:", "")
                .substringBefore("حالة التفريغ:")
                .trim()
            return description.isNotBlank()
        }
        // For ordinary article/page URLs, UrlContentFetcher only returns Success
        // after extracting a substantive body or description.
        return true
    }

    private fun parseReportJson(
        jsonString: String,
        query: String,
        queryMode: QueryMode,
        sourceUrl: String?,
        sourceMode: SourceMode,
        countries: List<String>,
        urlFetchNotice: String?,
        fetchedUrlExcerpt: String? = null,
        commentsBundle: ProcessedCommentsBundle? = null,
        relatedSources: List<RelatedSourceItem> = emptyList(),
    ): MarsedReport {
        val json = JSONObject(jsonString)
        val hasOriginalContent = hasSubstantiveOriginalContent(fetchedUrlExcerpt)

        val pos = json.optInt("sentimentPositive", 34).coerceIn(0, 100)
        val neu = json.optInt("sentimentNeutral", 33).coerceIn(0, 100)
        val neg = json.optInt("sentimentNegative", 33).coerceIn(0, 100)
        val total = pos + neu + neg
        val normPos: Int
        val normNeu: Int
        val normNeg: Int
        if (total == 0) {
            normPos = 34; normNeu = 33; normNeg = 33
        } else {
            normPos = ((pos * 100f) / total).toInt().coerceIn(0, 100)
            normNeu = ((neu * 100f) / total).toInt().coerceIn(0, 100)
            normNeg = (100 - normPos - normNeu).coerceIn(0, 100)
        }

        val sourceCommentTexts = commentsBundle?.keptComments.orEmpty().map { it.text }
        val intents = json.optJSONArray("intents").toObjectList { obj ->
            val verifiedQuotes = CommentEvidenceValidator.filterVerifiedQuotes(
                candidates = obj.optJSONArray("evidenceQuotes").toStringList(5, 350),
                sourceComments = sourceCommentTexts,
            )
            val requestedPriority = IntentPriority.fromRaw(obj.optString("priority"))
            // A high-priority intent must have at least one quote verified against a collected comment.
            val verifiedPriority = if (verifiedQuotes.isEmpty()) IntentPriority.LOW else requestedPriority
            AudienceIntent(
                type = obj.optString("type", "سؤال يحتاج إجابة").take(120),
                description = obj.optString("description").take(600),
                count = minOf(
                    obj.optInt("count", 1).coerceAtLeast(0),
                    CommentEvidenceValidator.countMatchingComments(verifiedQuotes, sourceCommentTexts),
                ),
                priority = verifiedPriority.name,
                recommendation = obj.optString("recommendation").take(600),
                evidenceQuotes = verifiedQuotes,
            )
        }.take(16)

        val comparisons = json.optJSONArray("countryComparisons").toObjectList { obj ->
            CountryComparison(
                country = obj.optString("country").take(80),
                tone = obj.optString("tone").take(200),
                localConcerns = obj.optString("localConcerns").take(600),
                dialectNote = obj.optString("dialectNote").take(400),
                priorities = obj.optString("priorities").take(400),
            )
        }.take(10)

        val emotions = json.optJSONArray("emotions").toObjectList { obj ->
            EmotionBreakdown(
                emotion = obj.optString("emotion").take(60),
                percentage = obj.optInt("percentage", 0).coerceIn(0, 100),
                note = obj.optString("note").take(240),
            )
        }.filter { it.emotion.isNotBlank() }.take(6)

        val aiTimestamps = json.optJSONArray("timestampInsights").toObjectList { obj ->
            TimestampInsight(
                timestamp = obj.optString("timestamp").take(20),
                topic = obj.optString("topic").take(200),
                sampleComment = obj.optString("sampleComment").take(300),
                count = obj.optInt("count", 1).coerceAtLeast(1),
            )
        }.filter { it.timestamp.isNotBlank() }.take(8)

        val mergedTimestamps = if (commentsBundle != null && commentsBundle.timestampInsights.isNotEmpty()) {
            val aiByTs = aiTimestamps.associateBy { it.timestamp.trim() }
            commentsBundle.timestampInsights.map { real ->
                val enrichedTopic = aiByTs[real.timestamp.trim()]?.topic?.takeIf { it.isNotBlank() }
                real.copy(topic = enrichedTopic ?: real.topic)
            }
        } else {
            aiTimestamps
        }

        val rawLimitations = json.optString("limitations").take(1800)
        val combinedLimitations = if (!urlFetchNotice.isNullOrBlank()) {
            "$urlFetchNotice\n$rawLimitations".trim().take(2000)
        } else {
            rawLimitations.take(2000)
        }

        return MarsedReport(
            query = query.take(500),
            queryMode = queryMode.name,
            sourceUrl = sourceUrl?.take(1000),
            sourceMode = sourceMode.name,
            countries = countries.take(10),
            summary = json.optString("summary").ifBlank { "لم يتوفر ملخص نصي كافٍ." }.take(4000),
            contentSummary = if (!hasOriginalContent) "" else json.optString("contentSummary").take(4000),
            contentTopics = if (!hasOriginalContent) emptyList() else json.optJSONArray("contentTopics").toStringList(12, 240),
            contentKeyPoints = if (!hasOriginalContent) emptyList() else json.optJSONArray("contentKeyPoints").toStringList(12, 400),
            contentBasis = when {
                fetchedUrlExcerpt.isNullOrBlank() -> "لم يتم جلب نص أو وصف موثوق للمادة الأصلية؛ لم يُنشأ ملخص للمحتوى."
                "تفريغ الكلام/الترجمة المتاحة للفيديو" in fetchedUrlExcerpt -> "تم جلب بيانات الفيديو مع مسار ترجمة/تفريغ عام قابل للقراءة."
                "حالة التفريغ: لم يتوفر" in fetchedUrlExcerpt -> "تم جلب العنوان والوصف المتاحين فقط؛ لم يتوفر تفريغ فيديو عام قابل للقراءة."
                else -> "تم جلب نص الصفحة/المقال المتاح آلياً؛ قد لا يشمل أجزاء ديناميكية أو محتوى محمياً."
            },
            sentimentPositive = normPos,
            sentimentNeutral = normNeu,
            sentimentNegative = normNeg,
            confidenceScore = json.optInt("confidenceScore", 60).coerceIn(0, 100),
            sampleCountLabel = json.optString("sampleCountLabel", sourceMode.labelAr).take(120),
            intents = intents,
            proArguments = json.optJSONArray("proArguments").toStringList(20, 400),
            conArguments = json.optJSONArray("conArguments").toStringList(20, 400),
            unansweredQuestions = json.optJSONArray("unansweredQuestions").toStringList(20, 400),
            unexpectedInsights = json.optJSONArray("unexpectedInsights").toStringList(20, 400),
            expandedKeywords = json.optJSONArray("expandedKeywords").toStringList(30, 80),
            countryComparisons = comparisons,
            dialectAndSarcasmNote = json.optString("dialectAndSarcasmNote").take(1500),
            limitations = combinedLimitations.ifBlank {
                "النقاشات المنشورة على الإنترنت ليست بديلاً عن استطلاعات الرأي الممثلة إحصائياً."
            },
            sourceNotes = json.optString("sourceNotes", sourceMode.labelAr).take(2000),
            contentVsCommentsSummary = if (hasOriginalContent) json.optString("contentVsCommentsSummary").take(1500) else "",
            emotions = emotions,
            timestampInsights = mergedTimestamps,
            highlightComments = commentsBundle?.highlightComments.orEmpty().take(10),
            fetchedCommentsCount = commentsBundle?.fetchedCount ?: 0,
            filteredSpamCount = commentsBundle?.filteredSpamCount ?: 0,
            commentStatsLabel = commentsBundle?.statsLabel.orEmpty().take(160),
            relatedSources = relatedSources.take(12),
        )
    }

    private fun JSONArray?.toStringList(maxItems: Int, maxLen: Int): List<String> {
        if (this == null) return emptyList()
        return (0 until minOf(length(), maxItems))
            .mapNotNull { optString(it).takeIf { s -> s.isNotBlank() }?.take(maxLen) }
    }

    private fun <T> JSONArray?.toObjectList(mapper: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optJSONObject(it)?.let(mapper) }
    }
}
