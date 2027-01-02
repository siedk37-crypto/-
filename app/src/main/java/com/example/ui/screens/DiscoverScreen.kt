package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.BuildConfig
import com.example.R
import com.example.data.model.MarsedCatalog
import com.example.data.model.QueryMode
import com.example.ui.AnalysisState
import com.example.ui.MarsedUiState
import com.example.ui.components.MarsedHeroBanner
import com.example.ui.components.MarsedSectionHeader
import com.example.ui.components.MarsedStepBadge
import com.example.ui.theme.LocalMarsedColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(
    state: MarsedUiState,
    onSelectMode: (QueryMode) -> Unit,
    onQueryChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onCommentsChange: (String) -> Unit,
    onToggleComments: () -> Unit,
    onToggleCountry: (String) -> Unit,
    onApplyQuickPrompt: (MarsedCatalog.QuickPrompt) -> Unit,
    onAnalyzeClick: () -> Unit,
    onDismissError: () -> Unit,
    onSaveDebugToken: ((String) -> Result<Unit>)? = null,
    onRestartApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isBusy = state.analysisState is AnalysisState.FetchingUrl || state.analysisState is AnalysisState.Analyzing
    val semantic = LocalMarsedColors.current
    var showDebugTokenDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                MarsedHeroBanner()
            }

            // Main Open Search & Intent Composer
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        MarsedStepBadge(
                            number = "1",
                            title = "اختر نوع الاستكشاف وأدخل سؤالك",
                            subtitle = "موضوع عام، سؤال طبيعي، أو رابط مباشر",
                        )

                        // Mode selector: موضوع / سؤال / رابط
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            QueryMode.entries.forEachIndexed { index, mode ->
                                val icon = when (mode) {
                                    QueryMode.TOPIC -> Icons.Rounded.Forum
                                    QueryMode.QUESTION -> Icons.AutoMirrored.Rounded.HelpOutline
                                    QueryMode.URL -> Icons.Rounded.Link
                                }
                                SegmentedButton(
                                    selected = state.queryMode == mode,
                                    onClick = { onSelectMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = QueryMode.entries.size,
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    modifier = Modifier.testTag("mode_tab_${mode.name.lowercase()}"),
                                ) {
                                    Text(
                                        text = mode.labelAr,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }

                        // Dynamic input field
                        if (state.queryMode == QueryMode.URL) {
                            OutlinedTextField(
                                value = state.sourceUrlInput,
                                onValueChange = onUrlChange,
                                label = { Text("رابط الخبر أو المقال أو المنشور") },
                                placeholder = { Text(stringResource(R.string.input_url_hint)) },
                                singleLine = true,
                                trailingIcon = {
                                    if (state.sourceUrlInput.isNotEmpty()) {
                                        IconButton(onClick = { onUrlChange("") }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Clear,
                                                contentDescription = stringResource(R.string.cd_clear_input),
                                            )
                                        }
                                    }
                                },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("url_input"),
                            )
                            Text(
                                text = "تحليل مستهدف: يقرأ محتوى الرابط إن كان متاحاً، ثم يجلب سياقاً مستقلاً من الأخبار والنقاشات والمراجع ذات الصلة عند توفرها. لا يعني ذلك جمع تعليقات الرابط تلقائياً.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val hintRes = if (state.queryMode == QueryMode.QUESTION) {
                                R.string.input_question_hint
                            } else {
                                R.string.input_topic_hint
                            }
                            Text(
                                text = "بحث استكشافي: يبحث عن سياق ونقاشات ومصادر مفتوحة مرتبطة بالموضوع، مع مراعاة الدول المحددة. النتائج الخارجية ليست بديلاً عن عينة تعليقات مباشرة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = state.queryInput,
                                onValueChange = onQueryChange,
                                label = {
                                    Text(
                                        if (state.queryMode == QueryMode.QUESTION) "اطرح سؤالك بلغة طبيعية"
                                        else "اكتب أي موضوع لاستكشاف آراء الجمهور"
                                    )
                                },
                                placeholder = { Text(stringResource(hintRes)) },
                                minLines = 2,
                                maxLines = 4,
                                trailingIcon = {
                                    if (state.queryInput.isNotEmpty()) {
                                        IconButton(onClick = { onQueryChange("") }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Clear,
                                                contentDescription = stringResource(R.string.cd_clear_input),
                                            )
                                        }
                                    }
                                },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("query_input"),
                            )
                        }

                        // Expandable real comments / source text input
                        MarsedStepBadge(
                            number = "2",
                            title = "أضف نصوصاً أو تعليقات (اختياري)",
                            subtitle = "يرفع دقة محرك النوايا ويستخرج اقتباسات مباشرة",
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onToggleComments)
                                .testTag("toggle_comments_section"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Comment,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = if (state.commentsInput.isBlank()) {
                                            stringResource(R.string.input_comments_label)
                                        } else {
                                            "تم إضافة نصوص مصدرية (${state.commentsInput.lines().count { it.isNotBlank() }} أسطر)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Icon(
                                    imageVector = if (state.showCommentsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = stringResource(R.string.cd_expand_section),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        AnimatedVisibility(visible = state.showCommentsExpanded) {
                            OutlinedTextField(
                                value = state.commentsInput,
                                onValueChange = onCommentsChange,
                                placeholder = { Text(stringResource(R.string.input_comments_hint)) },
                                minLines = 4,
                                maxLines = 8,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("comments_input"),
                            )
                        }

                        // Country comparison chips (structured registry with official ISO codes)
                        var showAllCountries by remember { mutableStateOf(false) }
                        val displayedCountries = remember(showAllCountries, state.selectedCountries) {
                            if (showAllCountries) {
                                MarsedCatalog.countriesRegistry
                            } else {
                                MarsedCatalog.countriesRegistry.filter {
                                    it.featured || state.selectedCountries.contains(it.nameAr)
                                }
                            }
                        }
                        val countriesWithoutRss = remember(state.selectedCountries) {
                            state.selectedCountries.mapNotNull { selected ->
                                val info = MarsedCatalog.findCountry(selected)
                                if (info == null || !info.supportsNewsRss) selected else null
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                MarsedStepBadge(
                                    number = "3",
                                    title = "${stringResource(R.string.countries_section_label)} (${MarsedCatalog.countriesRegistry.size})",
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { showAllCountries = !showAllCountries },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("toggle_all_countries_button"),
                                ) {
                                    Text(
                                        text = if (showAllCountries) "إخفاء القائمة" else "عرض الكل",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                displayedCountries.forEach { countryEntry ->
                                    val selected = state.selectedCountries.contains(countryEntry.nameAr)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onToggleCountry(countryEntry.nameAr) },
                                        label = {
                                            Text(
                                                text = if (countryEntry.isoCode == "GLOBAL") {
                                                    countryEntry.nameAr
                                                } else {
                                                    "${countryEntry.nameAr} · ${countryEntry.isoCode}"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        ),
                                        modifier = Modifier.testTag("country_chip_${countryEntry.isoCode.lowercase()}"),
                                    )
                                }
                            }
                            if (countriesWithoutRss.isNotEmpty()) {
                                Text(
                                    text = "ملاحظة: لا يتوفر موجز Google News RSS موثق لـ (${countriesWithoutRss.joinToString("، ")})؛ لن يتم تحويلها تلقائياً إلى الولايات المتحدة.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("unsupported_news_country_note"),
                                )
                            }
                        }

                        // Active official source connectors summary
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("official_connectors_row"),
                        ) {
                            listOf("YouTube API", "Google News RSS", "Hacker News API", "Wikipedia API").forEach { name ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }

                        // Error banner
                        if (state.analysisState is AnalysisState.Error) {
                            Surface(
                                color = semantic.dissentContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = state.analysisState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.onDissentContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = onDismissError) {
                                            Text("حسناً", color = semantic.onDissentContainer)
                                        }
                                    }
                                    if (
                                        BuildConfig.DEBUG &&
                                        state.analysisState.isAppCheckError &&
                                        onSaveDebugToken != null
                                    ) {
                                        TextButton(
                                            onClick = { showDebugTokenDialog = true },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("configure_debug_token_button"),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.debug_token_action),
                                                color = semantic.onDissentContainer,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Analysis Progress Indicator
                        AnimatedVisibility(visible = isBusy) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp),
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    text = if (state.analysisState is AnalysisState.FetchingUrl) {
                                        stringResource(R.string.fetching_url_status)
                                    } else {
                                        stringResource(R.string.analyzing_status)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        // Primary CTA Button
                        Button(
                            onClick = onAnalyzeClick,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("analyze_button"),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(text = "جارٍ التحليل…", style = MaterialTheme.typography.titleSmall)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.analyze_button),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }
                    }
                }
            }

            // Quick Discovery Scenarios
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MarsedSectionHeader(
                        title = stringResource(R.string.quick_prompts_title),
                        subtitle = "اضغط لملء الاستعلام وتجربة التحليل فوراً",
                        icon = Icons.Rounded.TravelExplore,
                    )

                    MarsedCatalog.quickPrompts.forEachIndexed { idx, prompt ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isBusy) { onApplyQuickPrompt(prompt) }
                                .testTag("quick_prompt_$idx"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(
                                            color = if (prompt.sampleComments.isNotBlank()) {
                                                semantic.supportContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (prompt.sampleComments.isNotBlank()) {
                                            Icons.AutoMirrored.Rounded.Comment
                                        } else {
                                            Icons.Rounded.TravelExplore
                                        },
                                        contentDescription = null,
                                        tint = if (prompt.sampleComments.isNotBlank()) {
                                            semantic.onSupportContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = prompt.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (prompt.sampleComments.isNotBlank()) {
                                                semantic.supportContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                        ) {
                                            Text(
                                                text = if (prompt.sampleComments.isNotBlank()) "تعليقات" else prompt.mode.labelAr,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (prompt.sampleComments.isNotBlank()) {
                                                    semantic.onSupportContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                },
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = prompt.query,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Core 3 Pillars Strip explaining Marsed's differentiation
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "ما الذي يميّز Marsed؟",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PillarItem(
                                title = "محرك النوايا",
                                desc = "8 نوايا وتوصيات بالأولوية",
                                icon = Icons.Rounded.Psychology,
                                modifier = Modifier.weight(1f),
                            )
                            PillarItem(
                                title = "كشف المعارضة",
                                desc = "حجج الطرفين والأسئلة المعلّقة",
                                icon = Icons.Rounded.Balance,
                                modifier = Modifier.weight(1f),
                            )
                            PillarItem(
                                title = "شفافية الأدلة",
                                desc = "بطاقة ثقة وقيود صريحة",
                                icon = Icons.Rounded.VerifiedUser,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (BuildConfig.DEBUG && showDebugTokenDialog && onSaveDebugToken != null) {
        var tokenInput by remember { mutableStateOf("") }
        var inputError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = {
                tokenInput = ""
                inputError = null
                showDebugTokenDialog = false
            },
            title = { Text(stringResource(R.string.debug_token_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.debug_token_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = {
                            tokenInput = it
                            inputError = null
                        },
                        label = { Text(stringResource(R.string.debug_token_input_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        isError = inputError != null,
                        supportingText = inputError?.let { msg -> { Text(msg) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("debug_token_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val saveResult = onSaveDebugToken(tokenInput)
                        saveResult.fold(
                            onSuccess = {
                                tokenInput = ""
                                inputError = null
                                showDebugTokenDialog = false
                                onRestartApp?.invoke()
                            },
                            onFailure = { err ->
                                inputError = err.message ?: "تعذر حفظ الرمز محلياً."
                            },
                        )
                    },
                    modifier = Modifier.testTag("save_debug_token_button"),
                ) {
                    Text(stringResource(R.string.debug_token_save_restart))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        tokenInput = ""
                        inputError = null
                        showDebugTokenDialog = false
                    },
                ) {
                    Text(stringResource(R.string.cd_cancel))
                }
            },
        )
    }
}

@Composable
private fun PillarItem(
    title: String,
    desc: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
