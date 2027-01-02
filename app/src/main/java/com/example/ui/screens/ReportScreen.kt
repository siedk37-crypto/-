package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LinearProgressIndicator
import com.example.R
import com.example.data.export.ReportExporter
import com.example.data.model.AudienceIntent
import com.example.data.model.CountryComparison
import com.example.data.model.EmotionBreakdown
import com.example.data.model.EvidenceCategory
import com.example.data.model.HighlightComment
import com.example.data.model.IntentPriority
import com.example.data.model.MarsedReport
import com.example.data.model.RelatedSourceItem
import com.example.data.model.TimestampInsight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.ui.components.ActionPlaybookDialog
import com.example.ui.components.ConfidenceMeterBar
import com.example.ui.components.MarsedPriorityBadge
import com.example.ui.components.MarsedSourceBadge
import com.example.ui.components.SentimentArcChart
import com.example.ui.theme.LocalMarsedColors

private enum class ReportSection(val labelAr: String, val icon: ImageVector) {
    CONTENT("المادة الأصلية", Icons.Rounded.Description),
    OVERVIEW("ملخص وتوجهات", Icons.Rounded.Psychology),
    INTENTS("نوايا الجمهور", Icons.Rounded.Lightbulb),
    ARGUMENTS("الآراء والحجج", Icons.AutoMirrored.Rounded.CompareArrows),
    COUNTRIES("مقارنة الدول", Icons.Rounded.Public),
    EVIDENCE("بطاقة الأدلة", Icons.Rounded.CheckCircleOutline),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportScreen(
    report: MarsedReport?,
    isSaved: Boolean,
    isSaving: Boolean,
    onSaveClick: () -> Unit,
    onOpenChat: () -> Unit,
    onReanalyzeClick: () -> Unit = {},
    onGoToDiscover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    if (report == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.widthIn(max = 380.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.empty_report_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.empty_report_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onGoToDiscover,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .heightIn(min = 48.dp)
                        .testTag("empty_report_discover_button"),
                ) {
                    Text(stringResource(R.string.go_to_discover))
                }
            }
        }
        return
    }

    val coroutineScope = rememberCoroutineScope()
    var selectedSection by remember(report.query) { mutableStateOf(ReportSection.OVERVIEW) }
    var intentPriorityFilter by remember(report.query) { mutableStateOf<IntentPriority?>(null) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showPlaybookDialog by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<ByteArray?>(null) }
    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val bytes = pendingDownload
        pendingDownload = null
        if (uri != null && bytes != null) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("تعذر فتح ملف التنزيل للكتابة.") }
                .onSuccess { Toast.makeText(context, "تم تنزيل الملف بنجاح.", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "تعذر حفظ الملف: " + it.localizedMessage, Toast.LENGTH_LONG).show() }
        }
    }

    val sortedIntents = remember(report.intents, intentPriorityFilter) {
        report.intents
            .filter { intentPriorityFilter == null || it.priorityEnum() == intentPriorityFilter }
            .sortedWith(
                compareBy<AudienceIntent> {
                    when (it.priorityEnum()) {
                        IntentPriority.HIGH -> 0
                        IntentPriority.MEDIUM -> 1
                        IntentPriority.LOW -> 2
                    }
                }.thenByDescending { it.count }
            )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Report Header Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(MaterialTheme.colorScheme.secondary),
                    )
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MarsedSourceBadge(sourceMode = report.sourceModeEnum())
                            Text(
                                text = "ثقة ${report.confidenceScore}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Text(
                            text = report.query,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        Text(
                            text = "${report.queryModeEnum().labelAr}  •  ${report.sampleCountLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        val evBreakdown = remember(report) { report.evidenceBreakdown() }
                        if (evBreakdown.commentsCount > 0 || report.intents.isNotEmpty() || evBreakdown.totalExternalCount > 0) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (report.fetchedCommentsCount > 0) {
                                    TelemetryPill("تعليقات الجمهور", "${report.fetchedCommentsCount}")
                                }
                                if (report.filteredSpamCount > 0) {
                                    TelemetryPill("سبام مُصفّى", "${report.filteredSpamCount}")
                                }
                                if (report.intents.isNotEmpty()) {
                                    TelemetryPill("نوايا مرصودة", "${report.intents.size}")
                                }
                                if (report.timestampInsights.isNotEmpty()) {
                                    TelemetryPill("طوابع زمنية", "${report.timestampInsights.size}")
                                }
                                if (evBreakdown.news.isNotEmpty()) {
                                    TelemetryPill("أخبار مستقلة", "${evBreakdown.news.size}")
                                }
                                if (evBreakdown.discussions.isNotEmpty()) {
                                    TelemetryPill("نقاشات مجتمعية", "${evBreakdown.discussions.size}")
                                }
                                if (evBreakdown.references.isNotEmpty()) {
                                    TelemetryPill("مراجع معرفية", "${evBreakdown.references.size}")
                                }
                            }
                        }

                        // Quick actions: Save / Chat / Share
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onSaveClick,
                                enabled = !isSaving && !isSaved,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("save_report_button"),
                            ) {
                                when {
                                    isSaving -> CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                    )
                                    isSaved -> {
                                        Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("محفوظ")
                                    }
                                    else -> {
                                        Icon(Icons.Rounded.BookmarkBorder, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("حفظ")
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenChat,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("open_report_chat_button"),
                            ) {
                                Icon(Icons.Rounded.ChatBubbleOutline, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("اسأل التقرير")
                            }

                            Box {
                                OutlinedButton(
                                    onClick = { if (!isExporting) showExportMenu = true },
                                    enabled = !isExporting,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("share_report_button"),
                                ) {
                                    if (isExporting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = stringResource(R.string.share_report),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showExportMenu,
                                    onDismissRequest = { showExportMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("مشاركة نصية") },
                                        leadingIcon = { Icon(Icons.Rounded.Description, null) },
                                        onClick = {
                                            showExportMenu = false
                                            runCatching {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, report.toShareableText())
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(shareIntent, context.getString(R.string.share_report))
                                                )
                                            }.onFailure {
                                                Toast.makeText(context, "تعذّر فتح قائمة المشاركة.", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.testTag("export_menu_text"),
                                    )
                                    DropdownMenuItem(
                                        text = { Text("تصدير PDF") },
                                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                                        onClick = {
                                            showExportMenu = false
                                            isExporting = true
                                            coroutineScope.launch {
                                                runCatching {
                                                    val pdfFile = withContext(Dispatchers.IO) {
                                                        ReportExporter.exportPdfFile(context, report)
                                                    }
                                                    ReportExporter.shareFile(
                                                        context = context,
                                                        file = pdfFile,
                                                        mimeType = "application/pdf",
                                                        chooserTitle = "مشاركة تقرير PDF",
                                                    )
                                                }.onFailure {
                                                    Toast.makeText(context, "تعذّر تصدير ملف PDF.", Toast.LENGTH_SHORT).show()
                                                }
                                                isExporting = false
                                            }
                                        },
                                        modifier = Modifier.testTag("export_menu_pdf"),
                                    )
                                    DropdownMenuItem(
                                        text = { Text("تنزيل التقرير كنص TXT") },
                                        leadingIcon = { Icon(Icons.Rounded.Description, null) },
                                        onClick = {
                                            showExportMenu = false
                                            pendingDownload = report.toShareableText().toByteArray(Charsets.UTF_8)
                                            downloadLauncher.launch("MARSED_report.txt")
                                        },
                                        modifier = Modifier.testTag("download_menu_txt"),
                                    )
                                    DropdownMenuItem(
                                        text = { Text("تنزيل التقرير PDF") },
                                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                                        onClick = {
                                            showExportMenu = false
                                            isExporting = true
                                            coroutineScope.launch {
                                                runCatching {
                                                    val file = withContext(Dispatchers.IO) { ReportExporter.exportPdfFile(context, report) }
                                                    pendingDownload = withContext(Dispatchers.IO) { file.readBytes() }
                                                    downloadLauncher.launch("MARSED_report.pdf")
                                                }.onFailure {
                                                    Toast.makeText(context, "تعذر تجهيز ملف PDF: " + it.localizedMessage, Toast.LENGTH_LONG).show()
                                                }
                                                isExporting = false
                                            }
                                        },
                                        modifier = Modifier.testTag("download_menu_pdf"),
                                    )
                                    DropdownMenuItem(
                                        text = { Text("تصدير CSV (Excel)") },
                                        leadingIcon = { Icon(Icons.Rounded.TableChart, null) },
                                        onClick = {
                                            showExportMenu = false
                                            isExporting = true
                                            coroutineScope.launch {
                                                runCatching {
                                                    val csvFile = withContext(Dispatchers.IO) {
                                                        ReportExporter.exportCsvFile(context, report)
                                                    }
                                                    pendingDownload = csvFile.readBytes()
                                                    downloadLauncher.launch("MARSED_report.csv")
                                                }.onFailure {
                                                    Toast.makeText(context, "تعذّر تصدير ملف CSV.", Toast.LENGTH_SHORT).show()
                                                }
                                                isExporting = false
                                            }
                                        },
                                        modifier = Modifier.testTag("export_menu_csv"),
                                    )
                                }
                            }
                        }

                        // Secondary smart actions: Action Playbook & Refresh Analysis
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { showPlaybookDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("open_playbook_button"),
                            ) {
                                Icon(Icons.Rounded.AssignmentTurnedIn, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("خطة الاستجابة")
                            }
                            OutlinedButton(
                                onClick = onReanalyzeClick,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("reanalyze_active_report_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("تحديث التحليل")
                            }
                        }
                    }
                }
            }

            // Section selector pills
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReportSection.entries.forEach { section ->
                        val selected = selectedSection == section
                        FilterChip(
                            selected = selected,
                            onClick = { selectedSection = section },
                            leadingIcon = {
                                Icon(
                                    imageVector = section.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = section.labelAr,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.testTag("report_section_${section.name.lowercase()}"),
                        )
                    }
                }
            }

            // Active Section Body
            when (selectedSection) {
                ReportSection.CONTENT -> {
                    if (report.contentSummary.isNotBlank()) {
                        item {
                            SectionCard(
                                title = "المادة الأصلية: ماذا تقول؟",
                                icon = Icons.Rounded.Description,
                            ) {
                                Text(
                                    text = report.contentSummary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    if (report.contentTopics.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "المحاور الرئيسية",
                                icon = Icons.Rounded.Psychology,
                            ) {
                                report.contentTopics.forEachIndexed { index, topic ->
                                    BulletCallout(text = "${index + 1}. $topic", accent = LocalMarsedColors.current.amber)
                                }
                            }
                        }
                    }
                    if (report.contentKeyPoints.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "أهم النقاط والمعلومات",
                                icon = Icons.Rounded.Lightbulb,
                            ) {
                                report.contentKeyPoints.forEach { point ->
                                    BulletCallout(text = point, accent = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }
                    if (report.contentBasis.isNotBlank()) {
                        item {
                            SectionCard(
                                title = "حدود قراءة المادة",
                                icon = Icons.Rounded.Info,
                            ) {
                                Text(
                                    text = report.contentBasis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (report.contentSummary.isBlank() && report.contentTopics.isEmpty() && report.contentKeyPoints.isEmpty()) {
                        item {
                            SectionCard(
                                title = "لم تتوفر مادة كافية للتحليل",
                                icon = Icons.Rounded.WarningAmber,
                            ) {
                                Text(
                                    text = report.contentBasis.ifBlank { "لم يتوفر نص أو وصف كافٍ للمادة الأصلية. لذلك لا يمكن تقديم ملخص موثوق لمحتواها." },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                ReportSection.OVERVIEW -> {
                    item {
                        SectionCard(
                            title = "الملخص التنفيذي",
                            icon = Icons.Rounded.Psychology,
                        ) {
                            Text(
                                text = report.summary,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    item {
                        SectionCard(
                            title = "توزيع توجهات النقاش",
                            icon = Icons.Rounded.CheckCircleOutline,
                        ) {
                            SentimentArcChart(
                                positive = report.sentimentPositive,
                                neutral = report.sentimentNeutral,
                                negative = report.sentimentNegative,
                            )
                        }
                    }

                    if (report.contentVsCommentsSummary.isNotBlank()) {
                        item {
                            SectionCard(
                                title = "مضمون المحتوى مقابل تعليقات الجمهور",
                                icon = Icons.AutoMirrored.Rounded.CompareArrows,
                                iconTint = MaterialTheme.colorScheme.secondary,
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = report.contentVsCommentsSummary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (report.emotions.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "توزيع المشاعر الدقيقة",
                                icon = Icons.Rounded.Mood,
                            ) {
                                report.emotions.forEach { item ->
                                    EmotionMeterRow(item)
                                }
                            }
                        }
                    }

                    if (report.timestampInsights.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "لحظات وطوابع زمنية بارزة",
                                icon = Icons.Rounded.Schedule,
                            ) {
                                report.timestampInsights.forEach { ts ->
                                    TimestampInsightRow(ts)
                                }
                            }
                        }
                    }

                    if (report.unexpectedInsights.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "اكتشافات لم تطرحها في سؤالك",
                                icon = Icons.Rounded.Lightbulb,
                            ) {
                                report.unexpectedInsights.forEach { insight ->
                                    BulletCallout(
                                        text = insight,
                                        accent = LocalMarsedColors.current.amber,
                                    )
                                }
                            }
                        }
                    }

                    if (report.relatedSources.isNotEmpty()) {
                        item {
                            RelatedSourcesSection(
                                sources = report.relatedSources,
                                onOpenUrl = { url ->
                                    if (url.startsWith("https://") || url.startsWith("http://")) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }.onFailure {
                                            Toast.makeText(context, "تعذّر فتح الرابط.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            )
                        }
                    }

                    if (report.expandedKeywords.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "الكلمات والمصطلحات الموسّعة تلقائياً",
                                icon = Icons.Rounded.TravelExplore,
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    report.expandedKeywords.forEach { kw ->
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        ) {
                                            Text(
                                                text = "# $kw",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ReportSection.INTENTS -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "نوايا الجمهور (Audience Intent Engine)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = intentPriorityFilter == null,
                                    onClick = { intentPriorityFilter = null },
                                    label = { Text("الكل (${report.intents.size})") },
                                )
                                IntentPriority.entries.forEach { prio ->
                                    val count = report.intents.count { it.priorityEnum() == prio }
                                    FilterChip(
                                        selected = intentPriorityFilter == prio,
                                        onClick = { intentPriorityFilter = prio },
                                        label = { Text("${prio.labelAr} ($count)") },
                                    )
                                }
                            }
                        }
                    }

                    if (sortedIntents.isEmpty()) {
                        item {
                            Text(
                                text = "لا توجد نوايا مطابقة لمرشّح الأولوية المحدد.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp),
                            )
                        }
                    } else {
                        itemsIndexed(sortedIntents) { index, intent ->
                            IntentCard(intent = intent, rank = index + 1)
                        }
                    }
                }

                ReportSection.ARGUMENTS -> {
                    item {
                        val semantic = LocalMarsedColors.current
                        SectionCard(
                            title = "المؤيدون وحججهم",
                            icon = Icons.Rounded.ThumbUp,
                            iconTint = semantic.support,
                        ) {
                            report.proArguments.forEach { arg ->
                                BulletCallout(text = arg, accent = semantic.support)
                            }
                        }
                    }

                    item {
                        val semantic = LocalMarsedColors.current
                        SectionCard(
                            title = "المعارضون واعتراضاتهم",
                            icon = Icons.Rounded.ThumbDown,
                            iconTint = semantic.dissent,
                        ) {
                            report.conArguments.forEach { arg ->
                                BulletCallout(text = arg, accent = semantic.dissent)
                            }
                        }
                    }

                    if (report.unansweredQuestions.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "أسئلة متكررة لم تجد إجابة",
                                icon = Icons.Rounded.QuestionAnswer,
                                iconTint = MaterialTheme.colorScheme.secondary,
                            ) {
                                report.unansweredQuestions.forEach { q ->
                                    BulletCallout(text = q, accent = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }

                    if (report.highlightComments.isNotEmpty()) {
                        item {
                            SectionCard(
                                title = "أبرز التعليقات والأسئلة الفعلية",
                                icon = Icons.Rounded.FormatQuote,
                                iconTint = MaterialTheme.colorScheme.secondary,
                            ) {
                                report.highlightComments.forEach { comment ->
                                    HighlightCommentItem(comment)
                                }
                            }
                        }
                    }
                }

                ReportSection.COUNTRIES -> {
                    if (report.countryComparisons.isEmpty()) {
                        item {
                            Text(
                                text = "لم تتوفر مقارنات دول لهذا التقرير.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        itemsIndexed(report.countryComparisons) { _, comparison ->
                            CountryComparisonCard(comparison = comparison)
                        }
                    }

                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "تُعرض الفروق كاتجاهات محتملة في النقاش الرقمي فقط، ولا ينبغي تعميمها كأحكام مطلقة على مجتمعات أو شعوب بأكملها.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                ReportSection.EVIDENCE -> {
                    item {
                        SectionCard(
                            title = "بطاقة موثوقية الأدلة",
                            icon = Icons.Rounded.Info,
                        ) {
                            ConfidenceMeterBar(score = report.confidenceScore)
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            EvidenceRow("مصدر الأدلة", report.sourceModeEnum().labelAr)
                            EvidenceRow("أساس العينة", report.sampleCountLabel)
                            if (report.commentStatsLabel.isNotBlank()) {
                                EvidenceRow("إحصاءات التعليقات وتصفية السبام", report.commentStatsLabel)
                            }
                            if (!report.sourceUrl.isNullOrBlank()) {
                                EvidenceRow("الرابط المصدر", report.sourceUrl)
                            }
                            EvidenceRow("ملاحظات المصادر", report.sourceNotes)
                        }
                    }

                    if (report.relatedSources.isNotEmpty()) {
                        item {
                            RelatedSourcesSection(
                                sources = report.relatedSources,
                                onOpenUrl = { url ->
                                    if (url.startsWith("https://") || url.startsWith("http://")) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }.onFailure {
                                            Toast.makeText(context, "تعذّر فتح الرابط.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            )
                        }
                    }

                    if (report.dialectAndSarcasmNote.isNotBlank()) {
                        item {
                            SectionCard(
                                title = "تحليل اللهجات والسخرية والعربيزي",
                                icon = Icons.Rounded.Psychology,
                            ) {
                                Text(
                                    text = report.dialectAndSarcasmNote,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    item {
                        val semantic = LocalMarsedColors.current
                        Surface(
                            color = semantic.amberContainer,
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, semantic.amber.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = semantic.onAmberContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "القيود المنهجية وحدود الاستنتاج",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = semantic.onAmberContainer,
                                    )
                                }
                                Text(
                                    text = report.limitations,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = semantic.onAmberContainer,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showPlaybookDialog) {
        ActionPlaybookDialog(
            report = report,
            onDismiss = { showPlaybookDialog = false },
        )
    }
}

@Composable
private fun IntentCard(
    intent: AudienceIntent,
    rank: Int,
) {
    var expanded by remember { mutableStateOf(rank == 1) }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .testTag("intent_card_$rank"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$rank",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = intent.type,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                MarsedPriorityBadge(priority = intent.priorityEnum())
            }

            Text(
                text = intent.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Actionable recommendation box
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "التوصية العملية: ${intent.recommendation}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "التكرار / الوزن: ${intent.count}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (intent.evidenceQuotes.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (expanded) "إخفاء الأدلة" else "عرض الأدلة (${intent.evidenceQuotes.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(R.string.cd_expand_section),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded && intent.evidenceQuotes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    intent.evidenceQuotes.forEach { quote ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FormatQuote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = quote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryComparisonCard(comparison: CountryComparison) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = comparison.country,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            EvidenceRow("نبرة النقاش", comparison.tone)
            EvidenceRow("القضايا المحلية", comparison.localConcerns)
            EvidenceRow("اللهجة والسياق اللغوي", comparison.dialectNote)
            EvidenceRow("أولويات الجمهور", comparison.priorities)
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    iconTint: Color = MaterialTheme.colorScheme.secondary,
    content: @Composable () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun BulletCallout(
    text: String,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(7.dp)
                .background(accent, RoundedCornerShape(999.dp)),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun EvidenceRow(
    label: String,
    value: String,
) {
    if (value.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TelemetryPill(
    label: String,
    value: String,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmotionMeterRow(item: EmotionBreakdown) {
    val pct = item.percentage.coerceIn(0, 100)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.emotion,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold,
            )
        }
        LinearProgressIndicator(
            progress = { pct / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        if (item.note.isNotBlank()) {
            Text(
                text = item.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TimestampInsightRow(item: TimestampInsight) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = item.timestamp,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${item.topic} (${item.count})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (item.sampleComment.isNotBlank()) {
                    Text(
                        text = item.sampleComment,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HighlightCommentItem(comment: HighlightComment) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = comment.tag.ifBlank { "تعليق بارز" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (comment.likes > 0) {
                        Text(
                            text = "👍 ${comment.likes}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (comment.replies > 0) {
                        Text(
                            text = "💬 ${comment.replies}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (comment.author.isNotBlank()) {
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RelatedSourcesSection(
    sources: List<RelatedSourceItem>,
    onOpenUrl: (String) -> Unit,
) {
    val grouped = remember(sources) { sources.groupBy { it.evidenceCategory() } }
    val availableCategories = remember(grouped) {
        listOf(
            EvidenceCategory.NEWS,
            EvidenceCategory.DISCUSSIONS,
            EvidenceCategory.ENCYCLOPEDIA,
        ).filter { !grouped[it].isNullOrEmpty() }
    }
    var selectedCategory by remember(sources) { mutableStateOf<EvidenceCategory?>(null) }
    val visibleCategories = remember(selectedCategory, availableCategories) {
        if (selectedCategory == null) availableCategories else listOf(selectedCategory!!)
    }

    SectionCard(
        title = "مصادر الأدلة المستقلة (مفصولة عن التعليقات)",
        icon = Icons.Rounded.Public,
        iconTint = MaterialTheme.colorScheme.secondary,
    ) {
        Text(
            text = "تُفصل الأخبار المستقلة والنقاشات المجتمعية والمراجع المعرفية عن تعليقات الجمهور المباشرة لضمان دقة التحليل.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (availableCategories.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("الكل (${sources.size})") },
                    modifier = Modifier.testTag("evidence_filter_all"),
                )
                availableCategories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text("${cat.shortLabelAr} (${grouped[cat].orEmpty().size})") },
                        modifier = Modifier.testTag("evidence_filter_${cat.key}"),
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var runningIdx = 0
            visibleCategories.forEach { category ->
                val items = grouped[category].orEmpty()
                if (items.isNotEmpty()) {
                    Text(
                        text = "${category.labelAr} (${items.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEach { source ->
                            val itemTagIdx = runningIdx++
                            val canOpen = source.url.startsWith("https://") || source.url.startsWith("http://")
                            val badgeColors = when (source.evidenceCategory()) {
                                EvidenceCategory.DISCUSSIONS -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                EvidenceCategory.ENCYCLOPEDIA -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .then(
                                        if (canOpen) Modifier.clickable { onOpenUrl(source.url) } else Modifier
                                    )
                                    .testTag("related_source_item_$itemTagIdx"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Text(
                                            text = source.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (canOpen) {
                                            Spacer(Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = "فتح المصدر",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Surface(
                                            color = badgeColors.first,
                                            shape = RoundedCornerShape(999.dp),
                                        ) {
                                            Text(
                                                text = category.shortLabelAr,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = badgeColors.second,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                        if (source.country.isNotBlank()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                shape = RoundedCornerShape(999.dp),
                                            ) {
                                                Text(
                                                    text = source.country,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        if (source.publisher.isNotBlank()) {
                                            Text(
                                                text = source.publisher,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (source.publishedAt.isNotBlank()) {
                                            Text(
                                                text = "• ${source.publishedAt.take(22)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
