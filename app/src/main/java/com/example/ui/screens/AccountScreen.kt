package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import com.example.core.signOutUser
import com.example.data.model.MarsedReport
import com.example.data.repository.MarsedReportRepository
import com.example.monitor.MonitorPreferences
import com.example.monitor.MonitoredTopic
import com.example.monitor.TopicMonitorScheduler
import com.example.ui.components.GoogleSignInButton
import com.example.ui.components.MarsedAvatarBadge
import com.example.ui.components.MarsedQuickServiceTile
import com.example.ui.components.MarsedSectionHeader
import com.example.ui.components.MarsedStatCard
import com.example.ui.theme.LocalMarsedColors
import com.example.ui.theme.ObservatoryNavy
import com.example.ui.theme.SignalTealDark
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.catch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(
    currentUser: FirebaseUser?,
    repository: MarsedReportRepository? = null,
    activeReport: MarsedReport? = null,
    chatMessagesCount: Int = 0,
    darkThemeOverride: Boolean? = null,
    onSetThemeOverride: ((Boolean?) -> Unit)? = null,
    onAuthSuccess: () -> Unit,
    onAuthMessage: (String) -> Unit,
    onOpenDiscover: () -> Unit = {},
    onOpenReport: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onOpenArchive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val semantic = LocalMarsedColors.current

    var monitorSnapshot by remember { mutableStateOf(MonitorPreferences.getSnapshot(context)) }
    var monitoredTopics by remember { mutableStateOf(MonitorPreferences.loadTopics(context)) }
    var savedReportsCount by remember(currentUser?.uid) { mutableStateOf<Int?>(null) }
    var pinnedReportsCount by remember(currentUser?.uid) { mutableStateOf<Int?>(null) }

    LaunchedEffect(currentUser?.uid, repository) {
        val uid = currentUser?.uid
        if (uid == null || repository == null) {
            savedReportsCount = null
            pinnedReportsCount = null
            return@LaunchedEffect
        }
        repository.observeReports(uid)
            .catch { /* Keep graceful fallback counts when offline/unready */ }
            .collect { reports ->
                savedReportsCount = reports.size
                pinnedReportsCount = reports.count { it.pinned }
                TopicMonitorScheduler.syncPinnedTopics(context, reports)
                monitorSnapshot = MonitorPreferences.getSnapshot(context)
                monitoredTopics = MonitorPreferences.loadTopics(context)
            }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Creative Hero Profile Workspace Card
            ProfileHeroCard(
                currentUser = currentUser,
                modifier = if (currentUser != null) {
                    Modifier.fillMaxWidth().testTag("account_profile_card")
                } else {
                    Modifier.fillMaxWidth()
                },
            )

            // 2. Live Workspace Telemetry Strip (3 equal cards)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MarsedStatCard(
                    label = "التقارير المحفوظة",
                    value = savedReportsCount?.toString() ?: "—",
                    icon = Icons.Rounded.Archive,
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = onOpenArchive,
                    modifier = Modifier.weight(1f),
                )
                MarsedStatCard(
                    label = "التقارير المثبّتة",
                    value = pinnedReportsCount?.toString() ?: monitorSnapshot.topicsCount.toString(),
                    icon = Icons.Rounded.PushPin,
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = onOpenArchive,
                    modifier = Modifier.weight(1f),
                )
                MarsedStatCard(
                    label = "قيد المراقبة",
                    value = "${monitorSnapshot.topicsCount}/3",
                    icon = Icons.Rounded.NotificationsActive,
                    accent = semantic.amber,
                    modifier = Modifier.weight(1f),
                )
            }

            // 3. Sign-in Benefits Card (when signed out)
            if (currentUser == null) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "سجّل الدخول لتفعيل جميع خدمات مرصد",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        BenefitRow(
                            icon = Icons.Rounded.CloudDone,
                            text = "حفظ ومزامنة جميع تقاريرك ومحادثاتها سحابياً عبر أجهزتك.",
                        )
                        BenefitRow(
                            icon = Icons.AutoMirrored.Rounded.CompareArrows,
                            text = "مقارنة تقريرين ورصد تحوّل الآراء والحجج والكلمات الناشئة.",
                        )
                        BenefitRow(
                            icon = Icons.Rounded.NotificationsActive,
                            text = "متابعة يومية للموضوعات المثبّتة وإرسال تنبيهات عند التغيير.",
                        )
                        Spacer(Modifier.height(2.dp))
                        GoogleSignInButton(
                            onAuthSuccess = onAuthSuccess,
                            onAuthError = onAuthMessage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_google_sign_in"),
                        )
                    }
                }
            }

            if (currentUser != null) {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("account_signed_in_details"),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("بيانات الحساب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(currentUser.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم MARSED")
                        Text(currentUser.email ?: "لا يوجد بريد إلكتروني", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (currentUser.isEmailVerified) "البريد الإلكتروني موثّق" else "حالة توثيق البريد تعتمد على مزوّد تسجيل الدخول",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 4. Organized Quick Services Hub (2x2 Grid)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MarsedSectionHeader(
                    title = "مركز خدمات مرصد",
                    subtitle = "انتقل مباشرةً إلى أي نافذة عمل",
                    icon = Icons.Rounded.AutoAwesome,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MarsedQuickServiceTile(
                        title = "استكشاف جديد",
                        subtitle = "موضوع، سؤال، أو رابط",
                        icon = Icons.Rounded.Explore,
                        accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                        onAccentContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onOpenDiscover,
                        testTag = "account_quick_discover",
                        modifier = Modifier.weight(1f),
                    )
                    MarsedQuickServiceTile(
                        title = "التقرير النشط",
                        subtitle = activeReport?.query?.take(28) ?: "لا يوجد تقرير بعد",
                        icon = Icons.Rounded.Assessment,
                        accentContainer = MaterialTheme.colorScheme.primaryContainer,
                        onAccentContainer = MaterialTheme.colorScheme.onPrimaryContainer,
                        badgeText = if (activeReport != null) "جاهز" else null,
                        onClick = onOpenReport,
                        testTag = "account_quick_report",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MarsedQuickServiceTile(
                        title = "محادثة الأدلة",
                        subtitle = if (activeReport != null) "اسأل حول التقرير النشط" else "يتطلب تقريراً نشطاً",
                        icon = Icons.Rounded.ChatBubbleOutline,
                        accentContainer = semantic.supportContainer,
                        onAccentContainer = semantic.onSupportContainer,
                        badgeText = if (chatMessagesCount > 0) "$chatMessagesCount رسالة" else null,
                        onClick = onOpenChat,
                        testTag = "account_quick_chat",
                        modifier = Modifier.weight(1f),
                    )
                    MarsedQuickServiceTile(
                        title = "الأرشيف السحابي",
                        subtitle = "استعراض ومقارنة التقارير",
                        icon = Icons.Rounded.Archive,
                        accentContainer = semantic.amberContainer,
                        onAccentContainer = semantic.onAmberContainer,
                        badgeText = savedReportsCount?.takeIf { it > 0 }?.toString(),
                        onClick = onOpenArchive,
                        testTag = "account_quick_archive",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 5. Upgraded Pinned Topic Monitor Panel (shown when signed in or local topics exist)
            if (currentUser != null || monitoredTopics.isNotEmpty()) {
                PinnedTopicMonitorCard(
                    topics = monitoredTopics,
                    onSnapshotUpdated = { updated ->
                        monitorSnapshot = updated
                        monitoredTopics = MonitorPreferences.loadTopics(context)
                    },
                    onMessage = onAuthMessage,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 6. Workspace Appearance, Connectors & Privacy Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "المظهر وتفضيلات العرض",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    if (onSetThemeOverride != null) {
                        val options = listOf(
                            Triple(null, "تلقائي", Icons.Rounded.SettingsBrightness),
                            Triple(false, "فاتح", Icons.Rounded.LightMode),
                            Triple(true, "داكن", Icons.Rounded.DarkMode),
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            options.forEachIndexed { index, (value, label, icon) ->
                                SegmentedButton(
                                    selected = darkThemeOverride == value,
                                    onClick = { onSetThemeOverride(value) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = options.size,
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    modifier = Modifier.testTag("theme_option_${index}"),
                                ) {
                                    Text(text = label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "الموصلات المفتوحة المفعّلة",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("YouTube Data API", "Google News RSS", "Hacker News", "Wikipedia").forEach { source ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = semantic.supportContainer.copy(alpha = 0.65f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(semantic.support),
                                        )
                                        Text(
                                            text = source,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = semantic.onSupportContainer,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "تُحفظ تقاريرك ومحادثاتك تحت معرّف حسابك الشخصي فقط عبر قواعد أمان سحابية، ويمكنك حذف أي تقرير في أي وقت.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 7. Primary Account Actions (when signed in)
            if (currentUser != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onOpenArchive,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("account_open_archive"),
                    ) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("فتح الأرشيف", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            signOutUser(
                                credentialManager = credentialManager,
                                scope = scope,
                                onSignOutComplete = { onAuthMessage("تم تسجيل الخروج بنجاح.") },
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("account_sign_out"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تسجيل الخروج", maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ProfileHeroCard(
    currentUser: FirebaseUser?,
    modifier: Modifier = Modifier,
) {
    val isSignedIn = currentUser != null
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ObservatoryNavy,
                        Color(0xFF143C58),
                        SignalTealDark,
                    )
                )
            ),
    ) {
        // Subtle geometric observatory radar rings
        Canvas(modifier = Modifier.matchParentSize()) {
            val origin = Offset(x = size.width * 0.14f, y = size.height * 0.28f)
            val strokeColor = Color(0xFF5EEAD4).copy(alpha = 0.11f)
            drawCircle(color = strokeColor, radius = 56.dp.toPx(), center = origin, style = Stroke(width = 1.dp.toPx()))
            drawCircle(color = strokeColor, radius = 98.dp.toPx(), center = origin, style = Stroke(width = 1.dp.toPx()))
            drawCircle(color = strokeColor, radius = 146.dp.toPx(), center = origin, style = Stroke(width = 1.dp.toPx()))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MarsedAvatarBadge(
                    displayName = currentUser?.displayName,
                    email = currentUser?.email,
                    photoUrl = currentUser?.photoUrl,
                    size = 74.dp,
                    ringColor = if (isSignedIn) Color(0xFF5EEAD4) else Color.White.copy(alpha = 0.55f),
                    showVerifiedBadge = isSignedIn,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = if (isSignedIn) {
                            Color(0xFF2DD4BF).copy(alpha = 0.2f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSignedIn) Color(0xFF5EEAD4).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.25f),
                        ),
                    ) {
                        Text(
                            text = if (isSignedIn) "متصل بالسحابة • Google" else "وضع التصفح السريع",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSignedIn) Color(0xFF99F6E4) else Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    Text(
                        text = currentUser?.displayName?.takeIf { it.isNotBlank() }
                            ?: if (isSignedIn) "مستخدم مرصد" else "مرحباً بك في مرصد",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Text(
                        text = currentUser?.email?.takeIf { it.isNotBlank() }
                            ?: "مساحة عملك الذكية لتحليل الرأي العام ومراقبة تغيّره.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun BenefitRow(
    icon: ImageVector,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinnedTopicMonitorCard(
    topics: List<MonitoredTopic>,
    onSnapshotUpdated: (com.example.monitor.MonitorSnapshot) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = LocalMarsedColors.current
    var snapshot by remember { mutableStateOf(MonitorPreferences.getSnapshot(context)) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        TopicMonitorScheduler.setMonitoringEnabled(context, enabled = true)
        snapshot = MonitorPreferences.getSnapshot(context)
        onSnapshotUpdated(snapshot)
        if (granted) {
            onMessage("تم تفعيل الفحص اليومي وإشعارات الموضوعات المثبّتة.")
        } else {
            onMessage("تم تفعيل الفحص الدوري، لكن إذن الإشعارات مرفوض.")
        }
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag("topic_monitor_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (snapshot.enabled) semantic.supportContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = if (snapshot.enabled) semantic.support else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "مراقبة الموضوعات المثبّتة",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (snapshot.enabled) semantic.supportContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = if (snapshot.enabled) "نشط" else "متوقف",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (snapshot.enabled) semantic.onSupportContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = "فحص يومي محلي عبر WorkManager (${snapshot.topicsCount}/3 مثبّتة)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = snapshot.enabled,
                    onCheckedChange = { enable ->
                        if (enable) {
                            val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED
                            if (needsPermission) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                TopicMonitorScheduler.setMonitoringEnabled(context, true)
                                snapshot = MonitorPreferences.getSnapshot(context)
                                onSnapshotUpdated(snapshot)
                                onMessage("تم تفعيل الفحص اليومي للموضوعات المثبّتة.")
                            }
                        } else {
                            TopicMonitorScheduler.setMonitoringEnabled(context, false)
                            snapshot = MonitorPreferences.getSnapshot(context)
                            onSnapshotUpdated(snapshot)
                            onMessage("تم إيقاف الفحص الدوري.")
                        }
                    },
                    modifier = Modifier.testTag("monitor_toggle_switch"),
                )
            }

            if (topics.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topics.forEach { topic ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = topic.query,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    topic.countries.take(3).forEach { country ->
                                        Text(
                                            text = country,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (topic.lastChangeSummary.isNotBlank()) {
                                    Text(
                                        text = "آخر تحوّل: ${topic.lastChangeSummary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "ثبّت أي تقرير داخل الأرشيف ليظهر هنا وتتابعه تلقائياً عند حدوث تحوّل في الموضوعات أو الحجج أو المشاعر.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (snapshot.lastCheckedAtMillis > 0L) {
                val formatted = remember(snapshot.lastCheckedAtMillis) {
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(snapshot.lastCheckedAtMillis))
                }
                Text(
                    text = "آخر فحص: $formatted • موضوعات متغيّرة: ${snapshot.lastNewItemsCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (snapshot.lastSummaryLine.isNotBlank()) {
                Text(
                    text = snapshot.lastSummaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            OutlinedButton(
                onClick = {
                    if (snapshot.topicsCount == 0) {
                        onMessage("ثبّت تقريراً واحداً على الأقل في الأرشيف لتتم متابعته.")
                    } else {
                        TopicMonitorScheduler.triggerImmediateCheck(context)
                        onMessage("تمت جدولة فحص فوري للموضوعات المثبّتة.")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("monitor_check_now_button"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("فحص التحديثات الآن")
            }
        }
    }
}
