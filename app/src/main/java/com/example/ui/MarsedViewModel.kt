package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppCheckInitState
import com.example.core.AppCheckManager
import com.example.core.AppCheckVerificationException
import com.example.core.isAppCheckRelatedError
import com.example.data.ai.MarsedAiService
import com.example.data.local.LocalReportStore
import com.example.data.model.MarsedCatalog
import com.example.data.model.MarsedReport
import com.example.data.model.QueryMode
import com.example.data.model.ReportChatMessage
import com.example.data.network.ProcessedCommentsBundle
import com.example.data.network.RelatedSourcesFetcher
import com.example.data.network.UrlContentFetcher
import com.example.data.network.UrlFetchResult
import com.example.data.repository.MarsedReportRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MarsedViewModel"

enum class MarsedTab {
    DISCOVER,
    REPORT,
    CHAT,
    ARCHIVE,
    ACCOUNT,
}

sealed interface AnalysisState {
    data object Idle : AnalysisState
    data object FetchingUrl : AnalysisState
    data object Analyzing : AnalysisState
    data class Error(
        val message: String,
        val isAppCheckError: Boolean = false,
    ) : AnalysisState
}

sealed interface ArchiveUiState {
    data object Loading : ArchiveUiState
    data class Success(val reports: List<MarsedReport>) : ArchiveUiState
    data class Error(val message: String) : ArchiveUiState
}

data class MarsedUiState(
    val activeTab: MarsedTab = MarsedTab.DISCOVER,
    val queryMode: QueryMode = QueryMode.TOPIC,
    val queryInput: String = "",
    val sourceUrlInput: String = "",
    val commentsInput: String = "",
    val selectedCountries: Set<String> = setOf("مصر", "السعودية"),
    val showCommentsExpanded: Boolean = false,
    val analysisState: AnalysisState = AnalysisState.Idle,
    val activeReport: MarsedReport? = null,
    val activeReportSavedId: String? = null,
    val activeReportLocalId: String? = null,
    val isSavingReport: Boolean = false,
    val chatMessages: List<ReportChatMessage> = emptyList(),
    val chatStreamingText: String? = null,
    val isChatLoading: Boolean = false,
    val chatError: String? = null,
    val snackbarMessage: String? = null,
    val darkThemeOverride: Boolean? = null,
    val showSignInPromptDialog: Boolean = false,
)

class MarsedViewModel(
    private val aiService: MarsedAiService = MarsedAiService(),
    private val urlFetcher: UrlContentFetcher = UrlContentFetcher(),
    private val relatedSourcesFetcher: RelatedSourcesFetcher = RelatedSourcesFetcher(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(MarsedUiState())
    val uiState: StateFlow<MarsedUiState> = _uiState.asStateFlow()

    fun selectTab(tab: MarsedTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectQueryMode(mode: QueryMode) {
        _uiState.update { it.copy(queryMode = mode, analysisState = AnalysisState.Idle) }
    }

    fun updateQueryInput(value: String) {
        _uiState.update { it.copy(queryInput = value) }
    }

    fun updateSourceUrlInput(value: String) {
        _uiState.update { it.copy(sourceUrlInput = value) }
    }

    fun updateCommentsInput(value: String) {
        _uiState.update { it.copy(commentsInput = value) }
    }

    fun toggleCommentsExpanded() {
        _uiState.update { it.copy(showCommentsExpanded = !it.showCommentsExpanded) }
    }

    fun toggleCountry(country: String) {
        _uiState.update { state ->
            val updated = state.selectedCountries.toMutableSet()
            if (updated.contains(country)) {
                if (updated.size > 1) updated.remove(country)
            } else {
                updated.add(country)
            }
            state.copy(selectedCountries = updated)
        }
    }

    fun applyQuickPrompt(prompt: MarsedCatalog.QuickPrompt) {
        _uiState.update {
            it.copy(
                queryMode = prompt.mode,
                queryInput = if (prompt.mode == QueryMode.URL) "" else prompt.query,
                sourceUrlInput = if (prompt.mode == QueryMode.URL) prompt.query else "",
                commentsInput = prompt.sampleComments,
                showCommentsExpanded = prompt.sampleComments.isNotBlank(),
                selectedCountries = prompt.countries.toSet(),
                analysisState = AnalysisState.Idle,
            )
        }
    }

    fun toggleTheme() {
        _uiState.update { state ->
            val next = when (state.darkThemeOverride) {
                null -> true
                true -> false
                false -> null
            }
            state.copy(darkThemeOverride = next)
        }
    }

    fun setThemeOverride(dark: Boolean?) {
        _uiState.update { it.copy(darkThemeOverride = dark) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun dismissSignInPrompt() {
        _uiState.update { it.copy(showSignInPromptDialog = false) }
    }

    fun openSignInPrompt() {
        _uiState.update { it.copy(showSignInPromptDialog = true) }
    }

    fun restoreLocalReport(localStore: LocalReportStore) {
        if (_uiState.value.activeReport != null) return
        viewModelScope.launch {
            val stored = runCatching {
                withContext(Dispatchers.IO) { localStore.loadLatest() }
            }.onFailure { Log.e(TAG, "Local report restore failed", it) }.getOrNull() ?: return@launch
            _uiState.update { state ->
                if (state.activeReport != null) state else state.copy(
                    activeReport = stored.report,
                    activeReportLocalId = stored.localId,
                    activeReportSavedId = stored.report.id.takeIf { it.isNotBlank() },
                    chatMessages = stored.report.chatMessages,
                )
            }
        }
    }

    fun clearAnalysisError() {
        _uiState.update { it.copy(analysisState = AnalysisState.Idle) }
    }

    fun reportAppCheckInitState(state: AppCheckInitState) {
        when (state) {
            is AppCheckInitState.Failed -> {
                val message = AppCheckManager.buildFailureMessage(
                    stage = state.stage,
                    rawReason = state.reason,
                    provider = null,
                    isDebugBuild = com.example.BuildConfig.DEBUG,
                    hasPersistedDebugSecret = false,
                )
                _uiState.update { current ->
                    if (current.analysisState is AnalysisState.Idle || current.analysisState is AnalysisState.Error) {
                        current.copy(
                            analysisState = AnalysisState.Error(
                                message = message,
                                isAppCheckError = true,
                            )
                        )
                    } else {
                        current
                    }
                }
            }
            is AppCheckInitState.Initialized -> {
                // Do not overwrite unrelated validation/network errors.
            }
            AppCheckInitState.Uninitialized -> {
                // Wait for initialization from MainActivity.onCreate.
            }
        }
    }

    fun runAnalysis() {
        val state = _uiState.value
        val mode = state.queryMode
        val mainQuery = when (mode) {
            QueryMode.URL -> state.sourceUrlInput.trim()
            else -> state.queryInput.trim()
        }

        if (mainQuery.isBlank()) {
            val hint = if (mode == QueryMode.URL) "يرجى إدخال رابط الخبر أو المحتوى أولاً." else "يرجى إدخال موضوع أو سؤال للتحليل."
            _uiState.update { it.copy(analysisState = AnalysisState.Error(hint)) }
            return
        }

        if (state.analysisState is AnalysisState.FetchingUrl || state.analysisState is AnalysisState.Analyzing) {
            return
        }

        val countries = state.selectedCountries.toList()
        val comments = state.commentsInput.trim()

        viewModelScope.launch {
            try {
                var fetchedTitle: String? = null
                var fetchedExcerpt: String? = null
                var urlNotice: String? = null
                var normalizedUrl: String? = null
                var fetchedCommentsBundle: ProcessedCommentsBundle? = null

                if (mode == QueryMode.URL) {
                    _uiState.update { it.copy(analysisState = AnalysisState.FetchingUrl) }
                    when (val result = urlFetcher.fetchReadableContent(mainQuery)) {
                        is UrlFetchResult.Success -> {
                            normalizedUrl = result.url
                            fetchedTitle = result.title
                            fetchedExcerpt = result.excerpt
                            fetchedCommentsBundle = result.commentsBundle
                            urlNotice = result.notice
                        }
                        is UrlFetchResult.Unavailable -> {
                            normalizedUrl = result.url
                            urlNotice = result.reason
                            if (comments.isBlank()) {
                                _uiState.update {
                                    it.copy(
                                        analysisState = AnalysisState.Error(
                                            message = "لم يتم إنشاء تقرير لأن MARSED لم يتمكن من قراءة مصدر البيانات. ${result.reason} أضف نص المحتوى أو التعليقات المصدرية ثم أعد المحاولة."
                                        )
                                    )
                                }
                                return@launch
                            }
                        }
                    }
                }

                _uiState.update { it.copy(analysisState = AnalysisState.Analyzing) }

                val newsQuery = (fetchedTitle ?: mainQuery).trim()
                val relatedSources = try {
                    if (mode == QueryMode.URL && fetchedTitle.isNullOrBlank()) {
                        emptyList()
                    } else {
                        relatedSourcesFetcher.filterRelevantSources(
                            query = newsQuery,
                            sources = relatedSourcesFetcher.fetchAllOpenSources(newsQuery, countries),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Independent news fetch failed non-blockingly", e)
                    emptyList()
                }

                val report = aiService.analyzeOpinion(
                    query = fetchedTitle ?: mainQuery,
                    queryMode = mode,
                    countries = countries,
                    userComments = comments,
                    fetchedUrlTitle = fetchedTitle,
                    fetchedUrlExcerpt = fetchedExcerpt,
                    urlFetchNotice = urlNotice,
                    sourceUrl = normalizedUrl,
                    fetchedCommentsBundle = fetchedCommentsBundle,
                    relatedSources = relatedSources,
                )

                _uiState.update {
                    it.copy(
                        analysisState = AnalysisState.Idle,
                        activeReport = report,
                        activeReportSavedId = null,
                        activeReportLocalId = null,
                        chatMessages = emptyList(),
                        chatStreamingText = null,
                        chatError = null,
                        activeTab = MarsedTab.REPORT,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Analysis timed out", e)
                _uiState.update {
                    it.copy(analysisState = AnalysisState.Error("انتهت مهلة التحليل. يرجى المحاولة مرة أخرى."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Opinion analysis failed", e)
                val appCheckErr = e is AppCheckVerificationException || isAppCheckRelatedError(e)
                _uiState.update {
                    it.copy(
                        analysisState = AnalysisState.Error(
                            message = e.localizedMessage ?: "تعذّر إتمام التحليل حالياً. يرجى المحاولة مرة أخرى.",
                            isAppCheckError = appCheckErr,
                        )
                    )
                }
            }
        }
    }

    fun openSavedReport(report: MarsedReport) {
        _uiState.update {
            it.copy(
                activeReport = report,
                activeReportSavedId = report.id.takeIf { id -> id.isNotBlank() },
                activeReportLocalId = null,
                chatMessages = report.chatMessages,
                chatStreamingText = null,
                chatError = null,
                activeTab = MarsedTab.REPORT,
            )
        }
    }

    fun prepareFollowUpAnalysis(report: MarsedReport) {
        val mode = report.queryModeEnum()
        val hasUrl = !report.sourceUrl.isNullOrBlank()
        _uiState.update { state ->
            state.copy(
                queryMode = if (mode == QueryMode.URL && !hasUrl) QueryMode.TOPIC else mode,
                queryInput = if (mode == QueryMode.URL && hasUrl) "" else report.query,
                sourceUrlInput = if (mode == QueryMode.URL && hasUrl) report.sourceUrl.orEmpty() else "",
                selectedCountries = report.countries.ifEmpty { listOf("مصر", "السعودية") }.toSet(),
                commentsInput = "",
                showCommentsExpanded = false,
                analysisState = AnalysisState.Idle,
                activeTab = MarsedTab.DISCOVER,
                snackbarMessage = "تم تجهيز الموضوع لإعادة التحليل ورصد أي تحوّل جديد.",
            )
        }
    }

    fun saveActiveReport(repository: MarsedReportRepository, isSignedIn: Boolean, localStore: LocalReportStore) {
        val state = _uiState.value
        val report = state.activeReport ?: run {
            _uiState.update { it.copy(snackbarMessage = "لا يوجد تقرير نشط لحفظه.") }
            return
        }
        if (state.isSavingReport || state.activeReportSavedId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingReport = true, snackbarMessage = null) }
            val toSave = report.copy(chatMessages = state.chatMessages)
            val localResult = runCatching {
                withContext(Dispatchers.IO) { localStore.save(toSave, state.activeReportLocalId) }
            }
            val localId = localResult.getOrNull()
            if (localId != null) {
                _uiState.update { it.copy(activeReportLocalId = localId, activeReport = toSave) }
            } else {
                Log.e(TAG, "Local report save failed", localResult.exceptionOrNull())
            }
            if (!isSignedIn) {
                _uiState.update {
                    it.copy(
                        isSavingReport = false,
                        snackbarMessage = if (localId != null) {
                            "تم حفظ التقرير على هذا الجهاز. سجّل الدخول لاحقاً لمزامنته مع الأرشيف السحابي."
                        } else {
                            "تعذر حفظ التقرير على الجهاز: " + (localResult.exceptionOrNull()?.localizedMessage ?: "خطأ غير معروف")
                        },
                    )
                }
                return@launch
            }
            val result = repository.saveReport(toSave, stableDocumentId = localId)
            result.fold(
                onSuccess = { docId ->
                    val cloudReport = toSave.copy(id = docId)
                    if (localId != null) {
                        runCatching { withContext(Dispatchers.IO) { localStore.save(cloudReport, localId) } }
                            .onFailure { Log.e(TAG, "Failed to update local cloud ID", it) }
                    }
                    _uiState.update {
                        it.copy(
                            isSavingReport = false,
                            activeReportSavedId = docId,
                            activeReport = cloudReport,
                            snackbarMessage = "تم حفظ التقرير في الأرشيف السحابي بنجاح.",
                        )
                    }
                },
                onFailure = { err ->
                    Log.e(TAG, "Cloud report save failed", err)
                    _uiState.update {
                        it.copy(
                            isSavingReport = false,
                            snackbarMessage = if (localId != null) {
                                "التقرير محفوظ على الجهاز، لكن تعذرت مزامنته سحابياً: " + (err.localizedMessage ?: err.javaClass.simpleName)
                            } else {
                                "فشل الحفظ: " + (err.localizedMessage ?: err.javaClass.simpleName)
                            },
                        )
                    }
                }
            )
        }
    }
    fun sendChatMessage(
        messageText: String,
        repository: MarsedReportRepository?,
        isSignedIn: Boolean,
        localStore: LocalReportStore,
    ) {
        val trimmed = messageText.trim()
        val state = _uiState.value
        val report = state.activeReport ?: return
        if (trimmed.isBlank() || state.isChatLoading) return

        val previousHistory = state.chatMessages
        val userMsg = ReportChatMessage(role = "user", text = trimmed)
        val updatedWithUser = previousHistory + userMsg

        _uiState.update {
            it.copy(
                chatMessages = updatedWithUser,
                chatStreamingText = "",
                isChatLoading = true,
                chatError = null,
            )
        }

        viewModelScope.launch {
            // Persist the user's message immediately so a process death or network failure
            // cannot silently discard the newest part of the conversation.
            val localIdBeforeReply = _uiState.value.activeReportLocalId
            runCatching {
                withContext(Dispatchers.IO) {
                    localStore.save(report.copy(chatMessages = updatedWithUser), localIdBeforeReply)
                }
            }.onSuccess { savedLocalId ->
                _uiState.update { it.copy(activeReportLocalId = savedLocalId) }
            }.onFailure { Log.e(TAG, "Failed to persist user chat message locally", it) }
            try {
                val fullReply = aiService.sendReportChatMessage(
                    report = report,
                    history = previousHistory,
                    userMessage = trimmed,
                    onStreamingDelta = { accumulated ->
                        _uiState.update { it.copy(chatStreamingText = accumulated) }
                    }
                )
                if (fullReply.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isChatLoading = false,
                            chatStreamingText = null,
                            chatError = "أعاد المساعد رداً فارغاً. حاول إعادة صياغة السؤال.",
                        )
                    }
                    return@launch
                }

                val finalMessages = updatedWithUser + ReportChatMessage(role = "model", text = fullReply)
                val localIdAfterReply = _uiState.value.activeReportLocalId
                runCatching {
                    withContext(Dispatchers.IO) {
                        localStore.save(report.copy(chatMessages = finalMessages), localIdAfterReply)
                    }
                }.onSuccess { savedLocalId ->
                    _uiState.update { it.copy(activeReportLocalId = savedLocalId) }
                }.onFailure { Log.e(TAG, "Failed to persist assistant chat reply locally", it) }
                _uiState.update {
                    it.copy(
                        chatMessages = finalMessages,
                        chatStreamingText = null,
                        isChatLoading = false,
                        activeReport = it.activeReport?.copy(chatMessages = finalMessages),
                    )
                }

                // Sync chat history back to Firestore if report is already saved and user is signed in
                val savedId = _uiState.value.activeReportSavedId
                if (isSignedIn && repository != null && !savedId.isNullOrBlank()) {
                    repository.updateChatMessages(savedId, finalMessages)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Report chat timed out", e)
                _uiState.update {
                    it.copy(
                        isChatLoading = false,
                        chatStreamingText = null,
                        chatError = "انتهت مهلة الرد. يرجى المحاولة مرة أخرى.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Report chat failed", e)
                _uiState.update {
                    it.copy(
                        isChatLoading = false,
                        chatStreamingText = null,
                        chatError = e.localizedMessage ?: "تعذّر إرسال الرسالة حالياً.",
                    )
                }
            }
        }
    }

    fun onActiveReportDeleted(reportId: String) {
        if (_uiState.value.activeReportSavedId == reportId) {
            _uiState.update {
                it.copy(
                    activeReportSavedId = null,
                    activeReport = it.activeReport?.copy(id = ""),
                )
            }
        }
    }
}

class ArchiveViewModel(
    private val uid: String,
    private val repository: MarsedReportRepository,
) : ViewModel() {

    val archiveState: StateFlow<ArchiveUiState> = repository.observeReports(uid)
        .map<List<MarsedReport>, ArchiveUiState> { list ->
            ArchiveUiState.Success(list.sortedByDescending { it.pinned })
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(ArchiveUiState.Error(rootError.message ?: "تعذّر تحميل التقارير المحفوظة."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = ArchiveUiState.Loading,
        )

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun consumeActionMessage() {
        _actionMessage.value = null
    }

    fun togglePin(report: MarsedReport) {
        if (report.id.isBlank()) return
        viewModelScope.launch {
            val result = repository.togglePin(report.id, !report.pinned)
            result.onFailure {
                _actionMessage.value = it.localizedMessage ?: "تعذّر تحديث حالة التثبيت."
            }
        }
    }

    fun deleteReport(reportId: String, onDeleted: () -> Unit) {
        if (reportId.isBlank()) return
        viewModelScope.launch {
            val result = repository.deleteReport(reportId)
            result.fold(
                onSuccess = {
                    _actionMessage.value = "تم حذف التقرير."
                    onDeleted()
                },
                onFailure = {
                    _actionMessage.value = it.localizedMessage ?: "تعذّر حذف التقرير."
                }
            )
        }
    }
}
