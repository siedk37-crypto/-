package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

private const val TAG = "AppCheckInit"

internal const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
internal const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
internal const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
internal const val PENDING_RECAPTCHA_PLACEHOLDER = "recaptcha-site-key-pending-publish"

private const val DEFAULT_TOKEN_TIMEOUT_MS = 15_000L

private val UUID_TOKEN_REGEX = Regex(
    "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b"
)
private val JWT_TOKEN_REGEX = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}")

enum class AppCheckProviderType(val label: String) {
    DEBUG("DebugAppCheckProviderFactory"),
    RECAPTCHA_ENTERPRISE("RecaptchaAppCheckProviderFactory"),
}

sealed interface AppCheckInitState {
    data object Uninitialized : AppCheckInitState

    data class Initialized(
        val provider: AppCheckProviderType,
        val isDebugBuild: Boolean,
        val suppliedDebugTokenViaIntent: Boolean,
        val hasPersistedDebugSecret: Boolean,
    ) : AppCheckInitState

    data class Failed(
        val stage: String,
        val reason: String,
        val cause: Throwable? = null,
    ) : AppCheckInitState
}

sealed interface AppCheckTokenResult {
    data class Success(
        val provider: AppCheckProviderType,
        val isDebugBuild: Boolean,
        val expireTimeMillis: Long,
        val hasPersistedDebugSecret: Boolean,
    ) : AppCheckTokenResult

    data class Failure(
        val stage: String,
        val reason: String,
        val provider: AppCheckProviderType?,
        val isDebugBuild: Boolean,
        val hasPersistedDebugSecret: Boolean,
        val cause: Throwable? = null,
    ) : AppCheckTokenResult
}

class AppCheckVerificationException(
    val stage: String,
    val diagnosticSummary: String,
    override val cause: Throwable? = null,
) : IllegalStateException(diagnosticSummary, cause)

internal fun sanitizeDiagnosticMessage(rawMessage: String?): String {
    val message = rawMessage?.trim().orEmpty()
    if (message.isEmpty()) return "بدون تفاصيل إضافية من Firebase SDK."
    return message
        .replace(JWT_TOKEN_REGEX, "[REDACTED_JWT]")
        .replace(UUID_TOKEN_REGEX, "[REDACTED_TOKEN]")
        .take(300)
}

internal fun resolveProviderDecision(
    isDebugBuild: Boolean,
    recaptchaSiteKey: String?,
): Result<AppCheckProviderType> {
    if (isDebugBuild) {
        return Result.success(AppCheckProviderType.DEBUG)
    }
    val key = recaptchaSiteKey?.trim().orEmpty()
    return if (key.isNotEmpty() && key != PENDING_RECAPTCHA_PLACEHOLDER) {
        Result.success(AppCheckProviderType.RECAPTCHA_ENTERPRISE)
    } else {
        Result.failure(
            IllegalStateException(
                "مفتاح reCAPTCHA Enterprise غير موجود أو غير مكتمل في إعدادات Release."
            )
        )
    }
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName,
    )
    if (resId == 0) return null
    val siteKey = context.getString(resId)
    return siteKey.takeIf { it.isNotBlank() && it != PENDING_RECAPTCHA_PLACEHOLDER }
}

object AppCheckManager {
    private val lock = Any()
    private val installedAppNames = mutableSetOf<String>()

    private val _initState = MutableStateFlow<AppCheckInitState>(AppCheckInitState.Uninitialized)
    val initState: StateFlow<AppCheckInitState> = _initState.asStateFlow()

    internal fun resetForTesting() {
        synchronized(lock) {
            installedAppNames.clear()
            _initState.value = AppCheckInitState.Uninitialized
        }
    }

    internal fun setInitStateForTesting(state: AppCheckInitState) {
        synchronized(lock) {
            _initState.value = state
        }
    }

    internal fun configureInternal(
        context: Context,
        intent: Intent?,
        isDebugBuild: Boolean,
        appNameProvider: () -> String,
        persistenceKeyProvider: () -> String,
        ensureFirebaseApp: () -> Unit,
        recaptchaKeyProvider: () -> String?,
        installProvider: (AppCheckProviderType, String?) -> Unit,
    ): AppCheckInitState = synchronized(lock) {
        try {
            ensureFirebaseApp()
        } catch (e: Exception) {
            val failed = AppCheckInitState.Failed(
                stage = "firebase_app_init",
                reason = "فشل تهيئة FirebaseApp قبل تثبيت App Check: ${sanitizeDiagnosticMessage(e.message)}",
                cause = e,
            )
            _initState.value = failed
            Log.e(TAG, "App Check failed at stage=${failed.stage}: ${failed.reason}", e)
            return@synchronized failed
        }

        val siteKey = if (isDebugBuild) null else recaptchaKeyProvider()
        val providerDecision = resolveProviderDecision(
            isDebugBuild = isDebugBuild,
            recaptchaSiteKey = siteKey,
        )
        val provider = providerDecision.getOrElse { err ->
            val failed = AppCheckInitState.Failed(
                stage = "provider_config",
                reason = sanitizeDiagnosticMessage(err.message),
                cause = err,
            )
            _initState.value = failed
            Log.e(TAG, "App Check failed at stage=${failed.stage}: ${failed.reason}", err)
            return@synchronized failed
        }

        var suppliedDebugToken = false
        var hasPersistedSecret = false

        try {
            val appName = appNameProvider()
            if (isDebugBuild) {
                val persistenceKey = persistenceKeyProvider()
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotBlank() }
                if (intentToken != null) {
                    // CRITICAL: Use synchronous commit() so the secret is persisted before
                    // DebugAppCheckProviderFactory reads it from SharedPreferences.
                    val committed = prefs.edit().putString(DEBUG_SECRET_KEY, intentToken).commit()
                    if (!committed) {
                        val failed = AppCheckInitState.Failed(
                            stage = "debug_token_persist",
                            reason = "تعذر حفظ رمز App Check التجريبي محلياً قبل تهيئة المزود.",
                        )
                        _initState.value = failed
                        Log.e(TAG, "App Check failed at stage=${failed.stage}: ${failed.reason}")
                        return@synchronized failed
                    }
                    suppliedDebugToken = true
                    hasPersistedSecret = true
                    Log.d(TAG, "App Check debug secret supplied via launch intent and committed synchronously.")
                } else {
                    hasPersistedSecret = !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
                    Log.d(
                        TAG,
                        "No debug token in launch intent; local debug secret present=$hasPersistedSecret."
                    )
                }
            }

            val alreadyInstalled = installedAppNames.contains(appName)
            if (!alreadyInstalled) {
                installProvider(provider, siteKey)
                installedAppNames.add(appName)
                Log.d(
                    TAG,
                    "Installed ${provider.label} (isDebugBuild=$isDebugBuild, " +
                        "suppliedViaIntent=$suppliedDebugToken, hasPersistedSecret=$hasPersistedSecret)."
                )
            } else {
                Log.d(
                    TAG,
                    "${provider.label} already installed for app=$appName " +
                        "(isDebugBuild=$isDebugBuild, hasPersistedSecret=$hasPersistedSecret)."
                )
            }

            val ready = AppCheckInitState.Initialized(
                provider = provider,
                isDebugBuild = isDebugBuild,
                suppliedDebugTokenViaIntent = suppliedDebugToken,
                hasPersistedDebugSecret = hasPersistedSecret,
            )
            _initState.value = ready
            ready
        } catch (e: Exception) {
            val failed = AppCheckInitState.Failed(
                stage = "provider_install",
                reason = "فشل تثبيت مزود App Check (${provider.label}): ${sanitizeDiagnosticMessage(e.message)}",
                cause = e,
            )
            _initState.value = failed
            Log.e(TAG, "App Check failed at stage=${failed.stage}: ${failed.reason}", e)
            failed
        }
    }

    internal fun buildFailureMessage(
        stage: String,
        rawReason: String?,
        provider: AppCheckProviderType?,
        isDebugBuild: Boolean,
        hasPersistedDebugSecret: Boolean,
    ): String {
        val sanitized = sanitizeDiagnosticMessage(rawReason)
        val lower = sanitized.lowercase()
        val providerLabel = provider?.label ?: "غير مهيأ"
        return when {
            stage == "firebase_app_init" || stage == "provider_config" ||
                stage == "provider_install" || stage == "debug_token_persist" ||
                stage == "uninitialized" -> {
                "فشل تهيئة Firebase App Check ($stage | $providerLabel): $sanitized"
            }
            "too many attempts" in lower || "throttle" in lower || "rate limit" in lower -> {
                "رفض Firebase App Check طلب التحقق مؤقتاً بسبب كثرة المحاولات ($providerLabel). انتظر قليلاً ثم أعد المحاولة. التفاصيل: $sanitized"
            }
            "network" in lower || "timeout" in lower || "unable to resolve host" in lower ||
                stage == "token_fetch_timeout" -> {
                "تعذر الوصول إلى خادم Firebase App Check لجلب الرمز ($providerLabel). تحقق من الاتصال بالإنترنت. التفاصيل: $sanitized"
            }
            isDebugBuild && ("invalid" in lower || "403" in lower || "attestation" in lower ||
                "app check token" in lower || "forbidden" in lower) -> {
                val secretStatus = if (hasPersistedDebugSecret) {
                    "يوجد رمز تجريبي محفوظ محلياً على الجهاز، لكنه رُفض من خادم Firebase أو لا يطابق الرمز المعتمد لهذه النسخة."
                } else {
                    "لم يتم تمرير رمز تجريبي إلى التطبيق قبل تهيئة DebugAppCheckProviderFactory، فتم رفض الطلب (403)."
                }
                "فشل التحقق من رمز Firebase App Check في نسخة Debug ($providerLabel). $secretStatus السبب: $sanitized"
            }
            else -> {
                "فشل جلب أو التحقق من رمز Firebase App Check ($providerLabel): $sanitized"
            }
        }
    }
}

fun configureAppCheck(context: Context, intent: Intent?): AppCheckInitState {
    return AppCheckManager.configureInternal(
        context = context,
        intent = intent,
        isDebugBuild = BuildConfig.DEBUG,
        appNameProvider = { FirebaseApp.getInstance().name },
        persistenceKeyProvider = { FirebaseApp.getInstance().persistenceKey },
        ensureFirebaseApp = {
            // Firebase may contain named secondary apps; their presence does not mean
            // that the default app used by Auth and Firestore has been initialized.
            val defaultApp = FirebaseApp.getApps(context).firstOrNull {
                it.name == FirebaseApp.DEFAULT_APP_NAME
            }
            if (defaultApp == null) {
                val initialized = FirebaseApp.initializeApp(context)
                    ?: throw IllegalStateException(
                        "تعذر إنشاء FirebaseApp الافتراضي. تحقق من تضمين app/google-services.json " +
                            "ومطابقة applicationId مع إعداد Android في Firebase Console."
                    )
                check(initialized.name == FirebaseApp.DEFAULT_APP_NAME) {
                    "Firebase لم ينشئ التطبيق الافتراضي المطلوب لـ Auth وFirestore."
                }
            }
            // Fail at the initialization boundary, before any Firebase-dependent UI starts.
            FirebaseApp.getInstance(FirebaseApp.DEFAULT_APP_NAME)
        },
        recaptchaKeyProvider = { resolveRecaptchaSiteKey(context) },
        installProvider = { provider, siteKey ->
            val appCheck = FirebaseAppCheck.getInstance()
            when (provider) {
                AppCheckProviderType.DEBUG -> {
                    appCheck.installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                }
                AppCheckProviderType.RECAPTCHA_ENTERPRISE -> {
                    val requiredKey = requireNotNull(siteKey) {
                        "reCAPTCHA Enterprise site key is required for release builds."
                    }
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(requiredKey)
                    )
                }
            }
        },
    )
}

suspend fun verifyAppCheckToken(
    forceRefresh: Boolean = false,
    timeoutMs: Long = DEFAULT_TOKEN_TIMEOUT_MS,
): AppCheckTokenResult {
    return when (val currentInit = AppCheckManager.initState.value) {
        is AppCheckInitState.Uninitialized -> {
            val reason = AppCheckManager.buildFailureMessage(
                stage = "uninitialized",
                rawReason = "لم تتم تهيئة Firebase App Check قبل إرسال الطلب.",
                provider = null,
                isDebugBuild = BuildConfig.DEBUG,
                hasPersistedDebugSecret = false,
            )
            Log.e(TAG, "App Check token preflight blocked: state=Uninitialized")
            AppCheckTokenResult.Failure(
                stage = "uninitialized",
                reason = reason,
                provider = null,
                isDebugBuild = BuildConfig.DEBUG,
                hasPersistedDebugSecret = false,
            )
        }
        is AppCheckInitState.Failed -> {
            val reason = AppCheckManager.buildFailureMessage(
                stage = currentInit.stage,
                rawReason = currentInit.reason,
                provider = null,
                isDebugBuild = BuildConfig.DEBUG,
                hasPersistedDebugSecret = false,
            )
            Log.e(TAG, "App Check token preflight blocked: init failed stage=${currentInit.stage}")
            AppCheckTokenResult.Failure(
                stage = currentInit.stage,
                reason = reason,
                provider = null,
                isDebugBuild = BuildConfig.DEBUG,
                hasPersistedDebugSecret = false,
                cause = currentInit.cause,
            )
        }
        is AppCheckInitState.Initialized -> {
            try {
                val tokenResult = withTimeout(timeoutMs) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await()
                }
                val expiresInSec = ((tokenResult.expireTimeMillis - System.currentTimeMillis()) / 1000L)
                    .coerceAtLeast(0L)
                // NEVER log or return the token string. Only log safe metadata.
                Log.d(
                    TAG,
                    "App Check token preflight succeeded: provider=${currentInit.provider.label}, " +
                        "isDebugBuild=${currentInit.isDebugBuild}, " +
                        "hasPersistedSecret=${currentInit.hasPersistedDebugSecret}, " +
                        "forceRefresh=$forceRefresh, expiresInSec=$expiresInSec."
                )
                AppCheckTokenResult.Success(
                    provider = currentInit.provider,
                    isDebugBuild = currentInit.isDebugBuild,
                    expireTimeMillis = tokenResult.expireTimeMillis,
                    hasPersistedDebugSecret = currentInit.hasPersistedDebugSecret,
                )
            } catch (e: TimeoutCancellationException) {
                val reason = AppCheckManager.buildFailureMessage(
                    stage = "token_fetch_timeout",
                    rawReason = "انتهت مهلة جلب رمز التحقق بعد ${timeoutMs}ms.",
                    provider = currentInit.provider,
                    isDebugBuild = currentInit.isDebugBuild,
                    hasPersistedDebugSecret = currentInit.hasPersistedDebugSecret,
                )
                Log.e(
                    TAG,
                    "App Check token preflight timed out: provider=${currentInit.provider.label}, " +
                        "isDebugBuild=${currentInit.isDebugBuild}, " +
                        "hasPersistedSecret=${currentInit.hasPersistedDebugSecret}",
                    e,
                )
                AppCheckTokenResult.Failure(
                    stage = "token_fetch_timeout",
                    reason = reason,
                    provider = currentInit.provider,
                    isDebugBuild = currentInit.isDebugBuild,
                    hasPersistedDebugSecret = currentInit.hasPersistedDebugSecret,
                    cause = e,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = AppCheckManager.buildFailureMessage(
                    stage = "token_fetch",
                    rawReason = e.message,
                    provider = currentInit.provider,
                    isDebugBuild = currentInit.isDebugBuild,
                    hasPersistedDebugSecret = currentInit.hasPersistedDebugSecret,
                )
                Log.e(
                    TAG,
                    "App Check token preflight failed: provider=${currentInit.provider.label}, " +
                        "isDebugBuild=${currentInit.isDebugBuild}, " +
                        "hasPersistedSecret=${currentInit.hasPersistedDebugSecret}, " +
                        "errorType=${e.javaClass.simpleName}, " +
                        "message=${sanitizeDiagnosticMessage(e.message)}",
                    e,
                )
                AppCheckTokenResult.Failure(
                    stage = "token_fetch",
                    reason = reason,
                    provider = currentInit.provider,
                    isDebugBuild = currentInit.isDebugBuild,
                    hasPersistedDebugSecret = currentInit.hasPersistedDebugSecret,
                    cause = e,
                )
            }
        }
    }
}

fun isAppCheckRelatedError(error: Throwable): Boolean {
    return generateSequence(error) { it.cause }
        .any { cause ->
            val msg = cause.message.orEmpty().lowercase()
            "app check" in msg || "appcheck" in msg || "attestation" in msg
        }
}

internal fun saveDebugAppCheckTokenInternal(
    context: Context,
    rawToken: String,
    isDebugBuild: Boolean,
    persistenceKeyProvider: () -> String,
): Result<Unit> {
    if (!isDebugBuild) {
        return Result.failure(
            IllegalStateException("لا يُسمح بحفظ رمز App Check التجريبي في نسخة Release.")
        )
    }
    val cleaned = rawToken.trim()
    if (cleaned.isEmpty()) {
        return Result.failure(
            IllegalArgumentException("يرجى إدخال رمز Debug App Check أولاً.")
        )
    }
    if (cleaned.any { it.isWhitespace() }) {
        return Result.failure(
            IllegalArgumentException("يجب ألا يحتوي الرمز على مسافات أو أسطر إضافية.")
        )
    }
    return try {
        val persistenceKey = persistenceKeyProvider()
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE,
        )
        // CRITICAL: Synchronous commit() guarantees persistence before restarting process.
        val committed = prefs.edit().putString(DEBUG_SECRET_KEY, cleaned).commit()
        if (!committed) {
            Result.failure(IllegalStateException("تعذر حفظ الرمز محلياً على الجهاز."))
        } else {
            Log.d(TAG, "Debug App Check secret saved locally via debug-only input (value redacted).")
            Result.success(Unit)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to persist debug App Check secret: ${sanitizeDiagnosticMessage(e.message)}", e)
        Result.failure(
            IllegalStateException("تعذر حفظ الرمز محلياً: ${sanitizeDiagnosticMessage(e.message)}")
        )
    }
}

fun saveDebugAppCheckToken(context: Context, rawToken: String): Result<Unit> {
    return saveDebugAppCheckTokenInternal(
        context = context,
        rawToken = rawToken,
        isDebugBuild = BuildConfig.DEBUG,
        persistenceKeyProvider = {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            FirebaseApp.getInstance().persistenceKey
        },
    )
}

fun restartAppForAppCheck(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(launchIntent)
    android.os.Process.killProcess(android.os.Process.myPid())
}
