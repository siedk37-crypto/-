package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppCheckInitState
import com.example.core.AppCheckManager
import com.example.core.AppCheckProviderType
import com.example.core.AppCheckTokenResult
import com.example.core.AppCheckVerificationException
import com.example.core.DEBUG_SECRET_KEY
import com.example.core.DEBUG_STORE_PREFIX
import com.example.core.DEBUG_TOKEN_EXTRA
import com.example.core.PENDING_RECAPTCHA_PLACEHOLDER
import com.example.core.isAppCheckRelatedError
import com.example.core.resolveProviderDecision
import com.example.core.sanitizeDiagnosticMessage
import com.example.core.saveDebugAppCheckTokenInternal
import com.example.core.verifyAppCheckToken
import com.example.data.ai.MarsedAiService
import com.example.data.model.MarsedReport
import com.example.data.model.QueryMode
import com.example.ui.AnalysisState
import com.example.ui.MarsedViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppCheckAndAiFlowTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppCheckManager.resetForTesting()
        context.getSharedPreferences(
            "${DEBUG_STORE_PREFIX}test_persistence_key",
            Context.MODE_PRIVATE,
        ).edit().clear().commit()
    }

    @Test
    fun `debug build always selects DebugAppCheckProviderFactory`() {
        val result = resolveProviderDecision(isDebugBuild = true, recaptchaSiteKey = null)
        assertTrue(result.isSuccess)
        assertEquals(AppCheckProviderType.DEBUG, result.getOrNull())
    }

    @Test
    fun `release build selects RecaptchaAppCheckProviderFactory when key is valid`() {
        val result = resolveProviderDecision(
            isDebugBuild = false,
            recaptchaSiteKey = "6Le_valid_test_site_key",
        )
        assertTrue(result.isSuccess)
        assertEquals(AppCheckProviderType.RECAPTCHA_ENTERPRISE, result.getOrNull())
    }

    @Test
    fun `release build fails explicitly when recaptcha key is missing or placeholder`() {
        assertTrue(resolveProviderDecision(isDebugBuild = false, recaptchaSiteKey = null).isFailure)
        assertTrue(resolveProviderDecision(isDebugBuild = false, recaptchaSiteKey = "   ").isFailure)
        assertTrue(
            resolveProviderDecision(
                isDebugBuild = false,
                recaptchaSiteKey = PENDING_RECAPTCHA_PLACEHOLDER,
            ).isFailure
        )
    }

    @Test
    fun `debug token from intent is committed synchronously without exposing secret in state`() {
        val fakeSecret = "12345678-1234-1234-1234-1234567890ab"
        val intent = Intent().putExtra(DEBUG_TOKEN_EXTRA, fakeSecret)
        val installed = mutableListOf<AppCheckProviderType>()

        val state = AppCheckManager.configureInternal(
            context = context,
            intent = intent,
            isDebugBuild = true,
            appNameProvider = { "[DEFAULT]" },
            persistenceKeyProvider = { "test_persistence_key" },
            ensureFirebaseApp = {},
            recaptchaKeyProvider = { null },
            installProvider = { provider, _ -> installed.add(provider) },
        )

        assertTrue(state is AppCheckInitState.Initialized)
        val initialized = state as AppCheckInitState.Initialized
        assertEquals(AppCheckProviderType.DEBUG, initialized.provider)
        assertTrue(initialized.suppliedDebugTokenViaIntent)
        assertTrue(initialized.hasPersistedDebugSecret)
        assertFalse(initialized.toString().contains(fakeSecret))
        assertEquals(listOf(AppCheckProviderType.DEBUG), installed)

        val stored = context.getSharedPreferences(
            "${DEBUG_STORE_PREFIX}test_persistence_key",
            Context.MODE_PRIVATE,
        ).getString(DEBUG_SECRET_KEY, null)
        assertEquals(fakeSecret, stored)
    }

    @Test
    fun `debug build detects existing persisted secret boolean without intent extra`() {
        val existingSecret = "abcdefab-1234-5678-90ab-abcdefabcdef"
        context.getSharedPreferences(
            "${DEBUG_STORE_PREFIX}test_persistence_key",
            Context.MODE_PRIVATE,
        ).edit().putString(DEBUG_SECRET_KEY, existingSecret).commit()

        val state = AppCheckManager.configureInternal(
            context = context,
            intent = null,
            isDebugBuild = true,
            appNameProvider = { "[DEFAULT]" },
            persistenceKeyProvider = { "test_persistence_key" },
            ensureFirebaseApp = {},
            recaptchaKeyProvider = { null },
            installProvider = { _, _ -> },
        )

        val initialized = state as AppCheckInitState.Initialized
        assertFalse(initialized.suppliedDebugTokenViaIntent)
        assertTrue(initialized.hasPersistedDebugSecret)
        assertFalse(initialized.toString().contains(existingSecret))
    }

    @Test
    fun `repeated configure calls install provider factory only once per app`() {
        val installCount = AtomicInteger(0)

        repeat(2) {
            AppCheckManager.configureInternal(
                context = context,
                intent = null,
                isDebugBuild = true,
                appNameProvider = { "[DEFAULT]" },
                persistenceKeyProvider = { "test_persistence_key" },
                ensureFirebaseApp = {},
                recaptchaKeyProvider = { null },
                installProvider = { _, _ -> installCount.incrementAndGet() },
            )
        }

        assertEquals(1, installCount.get())
    }

    @Test
    fun `initialization error is surfaced explicitly and not swallowed`() {
        val state = AppCheckManager.configureInternal(
            context = context,
            intent = null,
            isDebugBuild = true,
            appNameProvider = { "[DEFAULT]" },
            persistenceKeyProvider = { "test_persistence_key" },
            ensureFirebaseApp = {},
            recaptchaKeyProvider = { null },
            installProvider = { _, _ ->
                throw IllegalStateException("Simulated App Check provider failure")
            },
        )

        assertTrue(state is AppCheckInitState.Failed)
        val failed = state as AppCheckInitState.Failed
        assertEquals("provider_install", failed.stage)
        assertTrue(failed.reason.contains("Simulated App Check provider failure"))
        assertNotNull(failed.cause)
    }

    @Test
    fun `sanitizeDiagnosticMessage redacts UUID tokens and JWT strings`() {
        val uuid = "8f14e45f-eaab-4c4b-9e6d-1234567890ab"
        val jwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.signaturevalue123"
        val raw = "Invalid token $uuid and header $jwt during attestation"

        val sanitized = sanitizeDiagnosticMessage(raw)

        assertFalse(sanitized.contains(uuid))
        assertFalse(sanitized.contains(jwt))
        assertTrue(sanitized.contains("[REDACTED_TOKEN]"))
        assertTrue(sanitized.contains("[REDACTED_JWT]"))
        assertTrue(sanitized.contains("Invalid token"))
    }

    @Test
    fun `verifyAppCheckToken returns failure when manager is uninitialized or failed`() = runTest {
        AppCheckManager.setInitStateForTesting(AppCheckInitState.Uninitialized)
        val uninit = verifyAppCheckToken()
        assertTrue(uninit is AppCheckTokenResult.Failure)
        assertEquals("uninitialized", (uninit as AppCheckTokenResult.Failure).stage)

        AppCheckManager.setInitStateForTesting(
            AppCheckInitState.Failed(
                stage = "provider_config",
                reason = "Missing release key",
            )
        )
        val failed = verifyAppCheckToken()
        assertTrue(failed is AppCheckTokenResult.Failure)
        assertEquals("provider_config", (failed as AppCheckTokenResult.Failure).stage)
    }

    @Test
    fun `analyzeOpinion does not call AI when App Check preflight fails`() = runTest {
        val aiCalls = AtomicInteger(0)
        val service = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Failure(
                    stage = "token_fetch",
                    reason = "فشل التحقق من رمز Firebase App Check في نسخة Debug.",
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = {
                aiCalls.incrementAndGet()
                "{}"
            },
        )

        val thrown = runCatching {
            service.analyzeOpinion(
                query = "الذكاء الاصطناعي في التعليم",
                queryMode = QueryMode.TOPIC,
                countries = listOf("مصر"),
                userComments = "",
            )
        }.exceptionOrNull()

        assertTrue(thrown is AppCheckVerificationException)
        assertEquals(0, aiCalls.get())
    }

    @Test
    fun `analyzeOpinion runs AI only after App Check preflight succeeds`() = runTest {
        val order = mutableListOf<String>()
        val service = MarsedAiService(
            appCheckVerifier = {
                order.add("appcheck")
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = {
                order.add("ai")
                """
                {
                  "summary": "ملخص اختباري متكامل",
                  "sentimentPositive": 50,
                  "sentimentNeutral": 30,
                  "sentimentNegative": 20,
                  "confidenceScore": 62,
                  "sampleCountLabel": "استكشاف تحليلي عام",
                  "intents": [],
                  "proArguments": ["ميزة"],
                  "conArguments": ["تحدٍ"],
                  "unansweredQuestions": [],
                  "unexpectedInsights": [],
                  "expandedKeywords": ["التعليم"],
                  "countryComparisons": [],
                  "dialectAndSarcasmNote": "",
                  "limitations": "اختبار وحدة",
                  "sourceNotes": "استكشاف عام"
                }
                """.trimIndent()
            },
        )

        val report = service.analyzeOpinion(
            query = "التعليم الرقمي",
            queryMode = QueryMode.TOPIC,
            countries = listOf("مصر"),
            userComments = "",
        )

        assertEquals(listOf("appcheck", "ai"), order)
        assertEquals("ملخص اختباري متكامل", report.summary)
        assertEquals(50, report.sentimentPositive)
    }

    @Test
    fun `analyzeOpinion wraps upstream App Check invalid token error and redacts secrets`() = runTest {
        val leakedUuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val service = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            reportGeneratorOverride = {
                throw IllegalStateException("Firebase App Check token is invalid: $leakedUuid")
            },
        )

        val thrown = runCatching {
            service.analyzeOpinion(
                query = "اختبار",
                queryMode = QueryMode.TOPIC,
                countries = listOf("السعودية"),
                userComments = "",
            )
        }.exceptionOrNull()

        assertTrue(thrown is AppCheckVerificationException)
        assertTrue(isAppCheckRelatedError(thrown!!))
        assertEquals("ai_backend_rejected", (thrown as AppCheckVerificationException).stage)
        assertFalse(thrown.message.orEmpty().contains(leakedUuid))
        assertNotNull(thrown.cause)
    }

    @Test
    fun `sendReportChatMessage gates chat behind App Check preflight`() = runTest {
        val chatCalls = AtomicInteger(0)
        val report = MarsedReport(query = "اختبار المحادثة", summary = "ملخص")

        val blockedService = MarsedAiService(
            appCheckVerifier = {
                AppCheckTokenResult.Failure(
                    stage = "token_fetch",
                    reason = "تعذر التحقق",
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    hasPersistedDebugSecret = false,
                )
            },
            chatGeneratorOverride = { _, _, _, _ ->
                chatCalls.incrementAndGet()
                "رد"
            },
        )
        val err = runCatching {
            blockedService.sendReportChatMessage(report, emptyList(), "مرحباً") {}
        }.exceptionOrNull()
        assertTrue(err is AppCheckVerificationException)
        assertEquals(0, chatCalls.get())

        val okOrder = mutableListOf<String>()
        val okService = MarsedAiService(
            appCheckVerifier = {
                okOrder.add("appcheck")
                AppCheckTokenResult.Success(
                    provider = AppCheckProviderType.DEBUG,
                    isDebugBuild = true,
                    expireTimeMillis = System.currentTimeMillis() + 3_600_000L,
                    hasPersistedDebugSecret = true,
                )
            },
            chatGeneratorOverride = { _, _, _, onDelta ->
                okOrder.add("chat")
                onDelta("تم")
                "تم التحليل"
            },
        )
        val reply = okService.sendReportChatMessage(report, emptyList(), "ما الملخص؟") {}
        assertEquals(listOf("appcheck", "chat"), okOrder)
        assertEquals("تم التحليل", reply)
    }

    @Test
    fun `viewModel surfaces startup App Check init failure in analysisState`() {
        val viewModel = MarsedViewModel(
            aiService = MarsedAiService(
                appCheckVerifier = {
                    AppCheckTokenResult.Failure(
                        stage = "provider_install",
                        reason = "فشل التثبيت",
                        provider = AppCheckProviderType.DEBUG,
                        isDebugBuild = true,
                        hasPersistedDebugSecret = false,
                    )
                }
            )
        )

        viewModel.reportAppCheckInitState(
            AppCheckInitState.Failed(
                stage = "provider_install",
                reason = "Provider installation rejected",
            )
        )

        val state = viewModel.uiState.value.analysisState
        assertTrue(state is AnalysisState.Error)
        assertTrue((state as AnalysisState.Error).isAppCheckError)
        assertTrue(state.message.contains("provider_install"))
    }

    @Test
    fun `saveDebugAppCheckTokenInternal saves synchronously in debug and rejects invalid inputs`() {
        val secret = "99999999-8888-7777-6666-555555555555"

        assertTrue(
            saveDebugAppCheckTokenInternal(
                context = context,
                rawToken = "   ",
                isDebugBuild = true,
                persistenceKeyProvider = { "test_persistence_key" },
            ).isFailure
        )
        assertTrue(
            saveDebugAppCheckTokenInternal(
                context = context,
                rawToken = "bad token with space",
                isDebugBuild = true,
                persistenceKeyProvider = { "test_persistence_key" },
            ).isFailure
        )
        assertTrue(
            saveDebugAppCheckTokenInternal(
                context = context,
                rawToken = secret,
                isDebugBuild = false,
                persistenceKeyProvider = { "test_persistence_key" },
            ).isFailure
        )

        val ok = saveDebugAppCheckTokenInternal(
            context = context,
            rawToken = "  $secret  ",
            isDebugBuild = true,
            persistenceKeyProvider = { "test_persistence_key" },
        )
        assertTrue(ok.isSuccess)
        val stored = context.getSharedPreferences(
            "${DEBUG_STORE_PREFIX}test_persistence_key",
            Context.MODE_PRIVATE,
        ).getString(DEBUG_SECRET_KEY, null)
        assertEquals(secret, stored)
    }
}
