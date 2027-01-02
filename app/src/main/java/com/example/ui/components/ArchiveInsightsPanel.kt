package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedButton
import com.example.data.analytics.ReportComparator
import com.example.data.analytics.ReportComparisonResult
import com.example.data.analytics.SentimentShiftAlert
import com.example.data.analytics.ShiftSeverity
import com.example.data.analytics.TopicTrendSeries
import com.example.data.model.MarsedReport
import com.example.ui.theme.LocalMarsedColors

@Composable
fun TrendsAndAlertsSection(
    alerts: List<SentimentShiftAlert>,
    trends: List<TopicTrendSeries>,
    onOpenReport: (MarsedReport) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (alerts.isEmpty() && trends.isEmpty()) return
    val semantic = LocalMarsedColors.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (alerts.isNotEmpty()) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, semantic.amber.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shift_alerts_card"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = semantic.amber,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "تنبيهات تغيّر النبرة والمتابعة",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    alerts.forEachIndexed { idx, alert ->
                        val bg = if (alert.severity == ShiftSeverity.CRITICAL) {
                            semantic.dissentContainer
                        } else {
                            semantic.amberContainer
                        }
                        val fg = if (alert.severity == ShiftSeverity.CRITICAL) {
                            semantic.onDissentContainer
                        } else {
                            semantic.onAmberContainer
                        }
                        Surface(
                            color = bg,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onOpenReport(alert.targetReport) }
                                .testTag("shift_alert_item_$idx"),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = alert.topic,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = alert.messageAr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = fg,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (trends.isNotEmpty()) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("historical_trends_card"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "التطور التاريخي للنبرة",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    trends.take(3).forEach { series ->
                        TrendSeriesRow(
                            series = series,
                            onOpenLatest = { onOpenReport(series.points.last()) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendSeriesRow(
    series: TopicTrendSeries,
    onOpenLatest: () -> Unit,
) {
    val semantic = LocalMarsedColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenLatest),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = series.displayTopic,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${series.points.size} تقارير",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SentimentTrendCanvas(
                positiveValues = series.points.map { it.sentimentPositive },
                negativeValues = series.points.map { it.sentimentNegative },
                supportColor = semantic.support,
                dissentColor = semantic.dissent,
                gridColor = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "مؤيد: ${ReportComparator.formatSigned(series.latestPositiveDelta)}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.support,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "معارض: ${ReportComparator.formatSigned(series.latestNegativeDelta)}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.dissent,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (series.emergingKeywords.isNotEmpty() || series.newArgumentsCount > 0) {
                val meta = buildList {
                    if (series.emergingKeywords.isNotEmpty()) {
                        add("محاور جديدة: ${series.emergingKeywords.take(3).joinToString("، ")}")
                    }
                    if (series.newArgumentsCount > 0) {
                        add("${series.newArgumentsCount} حجج جديدة")
                    }
                }.joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SentimentTrendCanvas(
    positiveValues: List<Int>,
    negativeValues: List<Int>,
    supportColor: Color,
    dissentColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = 8f
        val usableH = (h - pad * 2).coerceAtLeast(1f)
        val usableW = (w - pad * 2).coerceAtLeast(1f)

        // Subtle baseline & midpoint grid
        listOf(0f, 0.5f, 1f).forEach { frac ->
            val y = pad + usableH * frac
            drawLine(
                color = gridColor.copy(alpha = 0.45f),
                start = Offset(pad, y),
                end = Offset(w - pad, y),
                strokeWidth = 1f,
            )
        }

        fun drawSeries(values: List<Int>, color: Color) {
            if (values.isEmpty()) return
            val path = Path()
            val denom = (values.size - 1).coerceAtLeast(1)
            values.forEachIndexed { idx, v ->
                val x = pad + usableW * (idx.toFloat() / denom.toFloat())
                val clamped = v.coerceIn(0, 100) / 100f
                val y = pad + usableH * (1f - clamped)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                drawCircle(color = color, radius = 5f, center = Offset(x, y))
            }
            if (values.size > 1) {
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        drawSeries(positiveValues, supportColor)
        drawSeries(negativeValues, dissentColor)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportComparisonDialog(
    comparison: ReportComparisonResult,
    onDismiss: () -> Unit,
    onOpenReport: (MarsedReport) -> Unit,
) {
    val semantic = LocalMarsedColors.current
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null) },
        title = { Text("مقارنة تقريرين جنباً إلى جنب") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = comparison.summaryLineAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                // Side-by-side labels
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReportLabelPill("أ", comparison.left.query, Modifier.weight(1f))
                    ReportLabelPill("ب", comparison.right.query, Modifier.weight(1f))
                }

                // Visual dual stacked sentiment comparison bars
                ComparisonSentimentBar(
                    label = "أ",
                    positive = comparison.left.sentimentPositive,
                    neutral = comparison.left.sentimentNeutral,
                    negative = comparison.left.sentimentNegative,
                )
                ComparisonSentimentBar(
                    label = "ب",
                    positive = comparison.right.sentimentPositive,
                    neutral = comparison.right.sentimentNeutral,
                    negative = comparison.right.sentimentNegative,
                )

                HorizontalDivider()

                DeltaMetricRow("المؤيد", comparison.left.sentimentPositive, comparison.right.sentimentPositive, comparison.positiveDelta, semantic.support)
                DeltaMetricRow("المحايد", comparison.left.sentimentNeutral, comparison.right.sentimentNeutral, comparison.neutralDelta, semantic.neutral)
                DeltaMetricRow("المعارض", comparison.left.sentimentNegative, comparison.right.sentimentNegative, comparison.negativeDelta, semantic.dissent)
                DeltaMetricRow("درجة الثقة", comparison.left.confidenceScore, comparison.right.confidenceScore, comparison.confidenceDelta, MaterialTheme.colorScheme.secondary)

                if (comparison.sharedIntentTypes.isNotEmpty()) {
                    Text(
                        text = "نوايا مشتركة (${comparison.sharedIntentTypes.size})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        comparison.sharedIntentTypes.forEach { intent ->
                            ChipTag(intent, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }

                if (comparison.leftOnlyIntents.isNotEmpty() || comparison.rightOnlyIntents.isNotEmpty()) {
                    Text(
                        text = "نوايا متميزة في كل تقرير",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        comparison.leftOnlyIntents.forEach {
                            ChipTag("أ: $it", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                        }
                        comparison.rightOnlyIntents.forEach {
                            ChipTag("ب: $it", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                if (comparison.sharedCountries.isNotEmpty()) {
                    Text(
                        text = "الدول المشتركة: ${comparison.sharedCountries.joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (comparison.sharedKeywords.isNotEmpty()) {
                    Text(
                        text = "كلمات مشتركة: ${comparison.sharedKeywords.take(8).joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (comparison.addedKeywords.isNotEmpty()) {
                    Text(
                        text = "موضوعات ظهرت في ب: ${comparison.addedKeywords.take(6).joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                if (comparison.removedKeywords.isNotEmpty()) {
                    Text(
                        text = "موضوعات تراجعت عن أ: ${comparison.removedKeywords.take(6).joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (comparison.addedConArguments.isNotEmpty() || comparison.addedProArguments.isNotEmpty()) {
                    Text(
                        text = "تغيّر الحجج — مؤيدة جديدة: ${comparison.addedProArguments.size} | اعتراضات جديدة: ${comparison.addedConArguments.size}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    comparison.addedConArguments.take(2).forEach { arg ->
                        Text(
                            text = "• اعتراض جديد: $arg",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.dissent,
                        )
                    }
                    comparison.addedProArguments.take(2).forEach { arg ->
                        Text(
                            text = "• حجة مؤيدة جديدة: $arg",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.support,
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, ReportComparator.toShareableText(comparison))
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "مشاركة مقارنة التقارير"))
                        }.onFailure {
                            Toast.makeText(context, "تعذّر فتح قائمة المشاركة.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("comparison_share_button"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("مشاركة ملخص المقارنة")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onOpenReport(comparison.right)
                },
                modifier = Modifier.testTag("comparison_open_right_button"),
            ) {
                Text("فتح التقرير ب")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق")
            }
        },
    )
}

@Composable
private fun ComparisonSentimentBar(
    label: String,
    positive: Int,
    neutral: Int,
    negative: Int,
) {
    val semantic = LocalMarsedColors.current
    val total = (positive + neutral + negative).coerceAtLeast(1).toFloat()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.secondary,
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (positive > 0) {
                Box(
                    modifier = Modifier
                        .weight((positive / total).coerceAtLeast(0.02f))
                        .height(10.dp)
                        .background(semantic.support),
                )
            }
            if (neutral > 0) {
                Box(
                    modifier = Modifier
                        .weight((neutral / total).coerceAtLeast(0.02f))
                        .height(10.dp)
                        .background(semantic.neutral),
                )
            }
            if (negative > 0) {
                Box(
                    modifier = Modifier
                        .weight((negative / total).coerceAtLeast(0.02f))
                        .height(10.dp)
                        .background(semantic.dissent),
                )
            }
        }
        Text(
            text = "$positive/$neutral/$negative",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReportLabelPill(tag: String, title: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "التقرير $tag",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DeltaMetricRow(
    label: String,
    leftVal: Int,
    rightVal: Int,
    delta: Int,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "أ: $leftVal%  |  ب: $rightVal%",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .padding(start = 8.dp)
                .background(accent.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = "${ReportComparator.formatSigned(delta)}%",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ChipTag(text: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
