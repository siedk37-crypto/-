package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import com.example.R
import com.example.core.onGoogleSignInClicked
import com.example.data.model.IntentPriority
import com.example.data.model.SourceMode
import com.example.ui.theme.LocalMarsedColors

@Composable
fun MarsedHeroBanner(
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMarsedColors.current
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_observatory)
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 168.dp)
            .clip(MaterialTheme.shapes.large)
            .background(semantic.heroBackdrop),
    ) {
        AsyncImage(
            model = R.drawable.img_hero_observatory,
            contentDescription = stringResource(R.string.cd_hero_banner),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )

        // Subtle RTL gradient scrim guaranteeing crisp Arabic headline legibility
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.35f to semantic.heroBackdrop.copy(alpha = 0.55f),
                            0.72f to semantic.heroBackdrop.copy(alpha = 0.90f),
                            1.0f to semantic.heroBackdrop.copy(alpha = 0.96f),
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = Color(0xFF2DD4BF).copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = Color(0xFF2DD4BF).copy(alpha = 0.45f),
                        shape = RoundedCornerShape(999.dp),
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.brand_wordmark),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF5EEAD4),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = "Open Opinion Intelligence",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = stringResource(R.string.brand_subtitle),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
            )

            Text(
                text = stringResource(R.string.brand_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.86f),
                modifier = Modifier.fillMaxWidth(0.92f),
            )
        }
    }
}

@Composable
fun MarsedSourceBadge(
    sourceMode: SourceMode,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMarsedColors.current
    val (bg, fg, icon) = when (sourceMode) {
        SourceMode.USER_COMMENTS -> Triple(
            semantic.supportContainer,
            semantic.onSupportContainer,
            Icons.Rounded.VerifiedUser,
        )
        SourceMode.URL_FETCHED, SourceMode.YOUTUBE_COMMENTS -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.Link,
        )
        SourceMode.EXPLORATORY_AI -> Triple(
            semantic.amberContainer,
            semantic.onAmberContainer,
            Icons.Rounded.AutoAwesome,
        )
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = sourceMode.badgeAr,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun MarsedPriorityBadge(
    priority: IntentPriority,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMarsedColors.current
    val (bg, fg) = when (priority) {
        IntentPriority.HIGH -> semantic.dissentContainer to semantic.onDissentContainer
        IntentPriority.MEDIUM -> semantic.amberContainer to semantic.onAmberContainer
        IntentPriority.LOW -> semantic.neutralContainer to semantic.neutral
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = "أولوية ${priority.labelAr}",
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun SentimentArcChart(
    positive: Int,
    neutral: Int,
    negative: Int,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMarsedColors.current
    val total = (positive + neutral + negative).coerceAtLeast(1)
    val posSweep = (positive.toFloat() / total) * 360f
    val neuSweep = (neutral.toFloat() / total) * 360f
    val negSweep = (360f - posSweep - neuSweep).coerceAtLeast(0f)

    val dominant = when {
        positive >= neutral && positive >= negative -> Triple("مؤيد", positive, semantic.support)
        negative >= neutral -> Triple("معارض", negative, semantic.dissent)
        else -> Triple("محايد", neutral, semantic.neutral)
    }

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier.size(120.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 14.dp.toPx()
                val diameter = minOf(size.width, size.height) - strokeWidth
                val topLeft = Offset(
                    x = (size.width - diameter) / 2f,
                    y = (size.height - diameter) / 2f,
                )
                val arcSize = Size(diameter, diameter)
                val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)

                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )

                var start = -90f
                if (posSweep > 0f) {
                    drawArc(
                        color = semantic.support,
                        startAngle = start,
                        sweepAngle = (posSweep - 2f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke,
                    )
                    start += posSweep
                }
                if (neuSweep > 0f) {
                    drawArc(
                        color = semantic.neutral,
                        startAngle = start,
                        sweepAngle = (neuSweep - 2f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke,
                    )
                    start += neuSweep
                }
                if (negSweep > 0f) {
                    drawArc(
                        color = semantic.dissent,
                        startAngle = start,
                        sweepAngle = (negSweep - 2f).coerceAtLeast(1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke,
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${dominant.second}%",
                    style = MaterialTheme.typography.headlineSmall,
                    color = dominant.third,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = dominant.first,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SentimentLegendRow("مؤيد / إيجابي", positive, semantic.support)
            SentimentLegendRow("محايد / متوازن", neutral, semantic.neutral)
            SentimentLegendRow("معارض / ناقد", negative, semantic.dissent)
        }
    }
}

@Composable
private fun SentimentLegendRow(
    label: String,
    percent: Int,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(color),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((percent / 100f).coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
    }
}

@Composable
fun ConfidenceMeterBar(
    score: Int,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMarsedColors.current
    val clamped = score.coerceIn(0, 100)
    val (color, label) = when {
        clamped >= 75 -> semantic.support to "درجة ثقة عالية"
        clamped >= 55 -> semantic.amber to "درجة ثقة متوسطة"
        else -> semantic.neutral to "تقدير استكشافي أولي"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = color,
            )
            Text(
                text = "$clamped / 100",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped / 100f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
    }
}

@Composable
fun GoogleSignInButton(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            if (!isLoading) {
                isLoading = true
                onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {
                        isLoading = false
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        isLoading = false
                        onAuthError(msg)
                    },
                    scope = scope,
                    onAuthCancelled = { isLoading = false },
                )
            }
        },
        enabled = !isLoading,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .heightIn(min = 50.dp)
            .testTag("google_sign_in_button"),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = "جارٍ تسجيل الدخول…", style = MaterialTheme.typography.labelLarge)
        } else {
            Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.sign_in_with_google),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
