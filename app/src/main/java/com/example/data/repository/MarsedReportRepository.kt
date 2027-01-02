package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.MarsedReport
import com.example.data.model.ReportChatMessage
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MarsedReportRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(createFirestore(context.applicationContext))

    companion object {
        private fun createFirestore(context: Context): FirebaseFirestore {
            val app = FirebaseApp.getApps(context).firstOrNull {
                it.name == FirebaseApp.DEFAULT_APP_NAME
            } ?: FirebaseApp.initializeApp(context)
                ?: throw IllegalStateException(
                    "FirebaseApp الافتراضي غير مهيأ. تحقق من إعداد Google Services " +
                        "ومطابقة applicationId مع ملف Firebase Android."
                )

            return FirebaseFirestore.getInstance(
                app,
                context.getString(R.string.firestore_database_id)
            )
        }
    }

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("يرجى تسجيل الدخول بحساب Google أولاً للوصول إلى الأرشيف.")

    fun observeReports(uid: String): Flow<List<MarsedReport>> = flow {
        if (uid.isBlank() || auth.currentUser?.uid != uid) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/reports"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("reports")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MarsedReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveReport(report: MarsedReport, stableDocumentId: String? = null): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports"
        return try {
            val uid = requireUserId()
            val query = report.query.trim().take(500)
            require(query.isNotEmpty()) { "نص البحث فارغ ولا يمكن حفظ التقرير." }
            val summary = report.summary.trim().ifBlank { "ملخص غير متاح" }.take(4000)

            val safeDocumentId = stableDocumentId?.takeIf { it.isNotBlank() }?.also {
                require(it.matches(Regex("[a-fA-F0-9-]{36}"))) {
                    "معرّف التقرير المحلي غير صالح للمزامنة الآمنة."
                }
            }
            val docRef = db.collection("users")
                .document(uid)
                .collection("reports")
                .document(safeDocumentId ?: db.collection("users").document(uid).collection("reports").document().id)
            docPath = docRef.path

            val rawPayload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "query" to query,
                "queryMode" to report.queryModeEnum().name,
                "sourceUrl" to report.sourceUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(1000),
                "sourceMode" to report.sourceModeEnum().name,
                "countries" to report.countries.take(10).map { it.take(80) },
                "summary" to summary,
                "contentSummary" to report.contentSummary.take(4000),
                "contentTopics" to report.contentTopics.take(12).map { it.take(240) },
                "contentKeyPoints" to report.contentKeyPoints.take(12).map { it.take(400) },
                "contentBasis" to report.contentBasis.take(1200),
                "sentimentPositive" to report.sentimentPositive.coerceIn(0, 100),
                "sentimentNeutral" to report.sentimentNeutral.coerceIn(0, 100),
                "sentimentNegative" to report.sentimentNegative.coerceIn(0, 100),
                "confidenceScore" to report.confidenceScore.coerceIn(0, 100),
                "sampleCountLabel" to report.sampleCountLabel.take(120),
                "intents" to report.intents.take(16).map { it.toMap() },
                "proArguments" to report.proArguments.take(20).map { it.take(400) },
                "conArguments" to report.conArguments.take(20).map { it.take(400) },
                "unansweredQuestions" to report.unansweredQuestions.take(20).map { it.take(400) },
                "unexpectedInsights" to report.unexpectedInsights.take(20).map { it.take(400) },
                "expandedKeywords" to report.expandedKeywords.take(30).map { it.take(80) },
                "countryComparisons" to report.countryComparisons.take(10).map { it.toMap() },
                "dialectAndSarcasmNote" to report.dialectAndSarcasmNote.take(1500),
                "limitations" to report.limitations.take(2000),
                "sourceNotes" to report.sourceNotes.take(2000),
                "contentVsCommentsSummary" to report.contentVsCommentsSummary.take(1500),
                "emotions" to report.emotions.take(6).map { it.toMap() },
                "timestampInsights" to report.timestampInsights.take(8).map { it.toMap() },
                "highlightComments" to report.highlightComments.take(10).map { it.toMap() },
                "fetchedCommentsCount" to report.fetchedCommentsCount.coerceAtLeast(0),
                "filteredSpamCount" to report.filteredSpamCount.coerceAtLeast(0),
                "commentStatsLabel" to report.commentStatsLabel.take(160),
                "relatedSources" to report.relatedSources.take(12).map { it.toMap() },
                "chatMessages" to report.chatMessages.take(40).map { it.toMap() },
                "pinned" to report.pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            // Omit null optional keys so Firestore rules (!('sourceUrl' in data) || ...) pass cleanly
            val cleanPayload = rawPayload.filterValues { it != null }

            docRef.set(cleanPayload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChatMessages(reportId: String, messages: List<ReportChatMessage>): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reportId.isNotBlank()) { "معرّف التقرير غير صالح." }
            val docRef = db.collection("users").document(uid).collection("reports").document(reportId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "chatMessages" to messages.takeLast(40).map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun togglePin(reportId: String, pinned: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reportId.isNotBlank()) { "معرّف التقرير غير صالح." }
            val docRef = db.collection("users").document(uid).collection("reports").document(reportId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReport(reportId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reportId.isNotBlank()) { "معرّف التقرير غير صالح." }
            val docRef = db.collection("users").document(uid).collection("reports").document(reportId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
