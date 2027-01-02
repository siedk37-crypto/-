package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.example.R
import com.example.data.analytics.ArchiveFilterMode
import com.example.data.analytics.ArchiveQueryEngine
import com.example.data.analytics.ArchiveSortMode
import com.example.data.analytics.ReportComparator
import com.example.data.analytics.ReportComparisonResult
import com.example.data.model.MarsedReport
import com.example.data.local.LocalReportStore
import com.example.data.repository.MarsedReportRepository
import com.example.monitor.TopicMonitorScheduler
import com.example.ui.ArchiveUiState
import com.example.ui.ArchiveViewModel
import com.example.ui.components.GoogleSignInButton
import com.example.ui.components.MarsedSourceBadge
import com.example.ui.components.MarsedStatCard
import com.example.ui.components.ReportComparisonDialog
import com.example.ui.components.TrendsAndAlertsSection
import com.example.ui.theme.LocalMarsedColors
import com.google.firebase.auth.FirebaseUser

@Composable
fun ArchiveScreen(
    currentUser: FirebaseUser?,
    repository: MarsedReportRepository,
    localReportStore: LocalReportStore,
    onOpenLocalReport: (LocalReportStore.StoredReport) -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthMessage: (String) -> Unit,
    onOpenReport: (MarsedReport) -> Unit,
    onReportDeleted: (String) -> Unit,
    onReanalyzeReport: (MarsedReport) -> Unit = {},
    onOpenAccount: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (currentUser == null) {
        LocalArchiveScreen(
            localReportStore = localReportStore,
            onOpenReport = onOpenLocalReport,
            onAuthSuccess = onAuthSuccess,
            onAuthError = onAuthMessage,
            modifier = modifier,
        )
        return
    }

    val uid = currentUser.uid
    val archiveViewModel: ArchiveViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                ArchiveViewModel(uid = uid, repository = repository)
            }
        }
    )

    val state by archiveViewModel.archiveState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(ArchiveFilterMode.ALL) }
    var sortMode by remember { mutableStateOf(ArchiveSortMode.PINNED_THEN_NEWEST) }
    var countryFilter by remember { mutableStateOf<String?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var reportToDelete by remember { mutableStateOf<MarsedReport?>(null) }
    var compareMode by remember { mutableStateOf(false) }
    var selectedCompareIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var activeComparison by remember { mutableStateOf<ReportComparisonResult?>(null) }

    val loadedReports = (state as? ArchiveUiState.Success)?.reports.orEmpty()
    val shiftAlerts = remember(loadedReports) {
        ReportComparator.detectShiftAlerts(loadedReports)
    }
    val trendSeries = remember(loadedReports) {
        ReportComparator.buildTrendSeries(loadedReports)
    }
    val availableCountries = remember(loadedReports) {
        ArchiveQueryEngine.availableCountries(loadedReports)
    }
    val filteredReports = remember(loadedReports, searchQuery, filterMode, countryFilter, sortMode) {
        ArchiveQueryEngine.filterAndSort(
            reports = loadedReports,
            searchQuery = searchQuery,
            filterMode = filterMode,
            countryFilter = countryFilter,
            sortMode = sortMode,
        )
    }
    LaunchedEffect(state, loadedReports) {
        if (state is ArchiveUiState.Success) {
            TopicMonitorScheduler.syncPinnedTopics(context, loadedReports)
        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Archive Overview Metrics Strip (replaces duplicate profile card)
            item {
                val semantic = LocalMarsedColors.current
                val totalCount = loadedReports.size
                val pinnedCount = loadedReports.count { it.pinned }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MarsedStatCard(
                            label = "إجمالي التقارير",
                            value = totalCount.toString(),
                            icon = Icons.Rounded.Archive,
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        MarsedStatCard(
                            label = "مثبّتة",
                            value = pinnedCount.toString(),
                            icon = Icons.Rounded.PushPin,
                            accent = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        MarsedStatCard(
                            label = "تنبيهات تحوّل",
                            value = shiftAlerts.size.toString(),
                            icon = Icons.Rounded.NotificationsActive,
                            accent = if (shiftAlerts.isNotEmpty()) semantic.amber else semantic.neutral,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAccount)
                            .testTag("archive_open_account"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "إدارة حسابك ومراقبة الموضوعات المثبّتة",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "حسابي",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("ابحث داخل تقاريرك المحفوظة…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_search_input"),
                )
            }

            when (val uiState = state) {
                ArchiveUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                is ArchiveUiState.Error -> {
                    item {
                        val semantic = LocalMarsedColors.current
                        Surface(
                            color = semantic.dissentContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = semantic.onDissentContainer,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                is ArchiveUiState.Success -> {
                    if (shiftAlerts.isNotEmpty() || trendSeries.isNotEmpty()) {
                        item {
                            TrendsAndAlertsSection(
                                alerts = shiftAlerts,
                                trends = trendSeries,
                                onOpenReport = onOpenReport,
                            )
                        }
                    }

                    if (uiState.reports.size >= 2) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = compareMode,
                                    onClick = {
                                        compareMode = !compareMode
                                        if (!compareMode) selectedCompareIds = emptyList()
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    label = { Text(if (compareMode) "إلغاء المقارنة" else "مقارنة تقريرين") },
                                    modifier = Modifier.testTag("compare_mode_button"),
                                )
                                if (compareMode) {
                                    if (selectedCompareIds.size == 2) {
                                        Button(
                                            onClick = {
                                                val left = uiState.reports.firstOrNull { it.id == selectedCompareIds[0] }
                                                val right = uiState.reports.firstOrNull { it.id == selectedCompareIds[1] }
                                                if (left != null && right != null) {
                                                    activeComparison = ReportComparator.compare(left, right)
                                                }
                                            },
                                            modifier = Modifier.testTag("open_comparison_button"),
                                        ) {
                                            Text("عرض المقارنة")
                                        }
                                    } else {
                                        Text(
                                            text = "اختر تقريرين (${selectedCompareIds.size}/2)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Smart filter chips & sort controls
                    if (uiState.reports.isNotEmpty()) {
                        val countries = availableCountries
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ArchiveFilterMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = filterMode == mode,
                                            onClick = { filterMode = mode },
                                            label = { Text(mode.labelAr) },
                                            modifier = Modifier.testTag("archive_filter_${mode.name.lowercase()}"),
                                        )
                                    }
                                    Box {
                                        FilterChip(
                                            selected = sortMode != ArchiveSortMode.PINNED_THEN_NEWEST,
                                            onClick = { showSortMenu = true },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                            label = { Text(sortMode.labelAr) },
                                            modifier = Modifier.testTag("archive_sort_button"),
                                        )
                                        DropdownMenu(
                                            expanded = showSortMenu,
                                            onDismissRequest = { showSortMenu = false },
                                        ) {
                                            ArchiveSortMode.entries.forEach { mode ->
                                                DropdownMenuItem(
                                                    text = { Text(mode.labelAr) },
                                                    onClick = {
                                                        sortMode = mode
                                                        showSortMenu = false
                                                    },
                                                    modifier = Modifier.testTag("archive_sort_${mode.name.lowercase()}"),
                                                )
                                            }
                                        }
                                    }
                                }
                                if (countries.size >= 2) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        FilterChip(
                                            selected = countryFilter == null,
                                            onClick = { countryFilter = null },
                                            label = { Text("كل الدول") },
                                        )
                                        countries.forEach { country ->
                                            FilterChip(
                                                selected = countryFilter == country,
                                                onClick = {
                                                    countryFilter = if (countryFilter == country) null else country
                                                },
                                                label = { Text(country) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val filtered = filteredReports

                    if (filtered.isEmpty()) {
                        item {
                            EmptyArchiveView(
                                hasAnyReports = uiState.reports.isNotEmpty(),
                            )
                        }
                    } else {
                        items(filtered, key = { it.id.ifBlank { it.query } }) { report ->
                            val selectionIndex = selectedCompareIds.indexOf(report.id)
                            val selectionTag = when (selectionIndex) {
                                0 -> "أ"
                                1 -> "ب"
                                else -> null
                            }
                            SavedReportCard(
                                report = report,
                                selectionTag = selectionTag,
                                onClick = {
                                    if (compareMode && report.id.isNotBlank()) {
                                        selectedCompareIds = when {
                                            report.id in selectedCompareIds -> selectedCompareIds - report.id
                                            selectedCompareIds.size < 2 -> selectedCompareIds + report.id
                                            else -> listOf(selectedCompareIds[1], report.id)
                                        }
                                    } else {
                                        onOpenReport(report)
                                    }
                                },
                                onTogglePin = { archiveViewModel.togglePin(report) },
                                onReanalyzeClick = { onReanalyzeReport(report) },
                                onDeleteClick = { reportToDelete = report },
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    reportToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { reportToDelete = null },
            title = { Text(stringResource(R.string.delete_report)) },
            text = { Text("هل تريد حذف تقرير «${target.query.take(80)}» نهائياً من أرشيفك السحابي؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.id
                        reportToDelete = null
                        archiveViewModel.deleteReport(id) {
                            onReportDeleted(id)
                        }
                    },
                    modifier = Modifier.testTag("confirm_delete_report"),
                ) {
                    Text(
                        text = "حذف",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { reportToDelete = null }) {
                    Text(stringResource(R.string.cd_cancel))
                }
            },
        )
    }

    activeComparison?.let { comp ->
        ReportComparisonDialog(
            comparison = comp,
            onDismiss = { activeComparison = null },
            onOpenReport = onOpenReport,
        )
    }
}

@Composable
private fun ArchiveSignInPrompt(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_archive)
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            AsyncImage(
                model = R.drawable.img_empty_archive,
                contentDescription = stringResource(R.string.cd_empty_archive),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .aspectRatio(4f / 3f)
                    .clip(MaterialTheme.shapes.large),
            )
            Text(
                text = stringResource(R.string.archive_signin_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.archive_signin_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GoogleSignInButton(
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EmptyArchiveView(hasAnyReports: Boolean) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_archive)
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(
            model = R.drawable.img_empty_archive,
            contentDescription = stringResource(R.string.cd_empty_archive),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .aspectRatio(4f / 3f)
                .clip(MaterialTheme.shapes.large),
        )
        Text(
            text = if (hasAnyReports) "لا توجد نتائج مطابقة لبحثك" else stringResource(R.string.archive_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (!hasAnyReports) {
            Text(
                text = stringResource(R.string.archive_empty_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SavedReportCard(
    report: MarsedReport,
    selectionTag: String? = null,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onReanalyzeClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val semantic = LocalMarsedColors.current
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (selectionTag != null) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (selectionTag != null || report.pinned) 1.5.dp else 1.dp,
            color = when {
                selectionTag != null -> MaterialTheme.colorScheme.primary
                report.pinned -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("saved_report_card_${report.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (selectionTag != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "تقرير $selectionTag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    MarsedSourceBadge(sourceMode = report.sourceModeEnum())
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onReanalyzeClick,
                        modifier = Modifier.testTag("reanalyze_report_${report.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "تحديث التحليل",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onTogglePin) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = stringResource(R.string.cd_pin_report),
                            tint = if (report.pinned) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDeleteClick) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.delete_report),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Text(
                text = report.query,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = report.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${report.intents.size} نوايا  •  ثقة ${report.confidenceScore}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "مؤيد ${report.sentimentPositive}% / معارض ${report.sentimentNegative}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.neutral,
                )
            }
        }
    }
}
