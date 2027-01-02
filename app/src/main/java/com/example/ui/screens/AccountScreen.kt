package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import com.example.core.signOutUser
import com.example.monitor.MonitorPreferences
import com.example.monitor.TopicMonitorScheduler
import com.example.ui.components.GoogleSignInButton
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountScreen(
    currentUser: FirebaseUser?,
    onAuthSuccess: () -> Unit,
    onAuthMessage: (String) -> Unit,
    onOpenArchive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        if (currentUser == null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(88.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(14.dp),
                )
            }
            Text("مرحباً بك في مرصد", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "سجّل الدخول بحساب Google لحفظ تقاريرك والوصول إلى أرشيفك السحابي من أجهزتك.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("حساب Google", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    GoogleSignInButton(
                        onAuthSuccess = onAuthSuccess,
                        onAuthError = onAuthMessage,
                        modifier = Modifier.fillMaxWidth().testTag("account_google_sign_in"),
                    )
                }
            }
        } else {
            currentUser.photoUrl?.let { photo ->
                AsyncImage(
                    model = photo,
                    contentDescription = "صورة الحساب",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp).clip(CircleShape),
                )
            } ?: Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(96.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Text(
                currentUser.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم مرصد",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                currentUser.email.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).testTag("account_profile_card"),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("حالة الحساب", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("تم تسجيل الدخول", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text("حسابك مرتبط بخدمة الأرشيف السحابي في مرصد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            PinnedTopicMonitorCard(
                onMessage = onAuthMessage,
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
            )

            Button(
                onClick = onOpenArchive,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(min = 48.dp)
                    .testTag("account_open_archive"),
            ) {
                Icon(Icons.Rounded.Archive, contentDescription = null)
                Text("  فتح الأرشيف")
            }
            OutlinedButton(
                onClick = {
                    signOutUser(
                        credentialManager = credentialManager,
                        scope = scope,
                        onSignOutComplete = { onAuthMessage("تم تسجيل الخروج بنجاح.") },
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(min = 48.dp)
                    .testTag("account_sign_out"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Text("  تسجيل الخروج")
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PinnedTopicMonitorCard(
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(MonitorPreferences.getSnapshot(context)) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        TopicMonitorScheduler.setMonitoringEnabled(context, enabled = true)
        snapshot = MonitorPreferences.getSnapshot(context)
        if (granted) {
            onMessage("تم تفعيل الفحص اليومي وإشعارات الموضوعات المثبّتة.")
        } else {
            onMessage("تم تفعيل الفحص الدوري، لكن إذن الإشعارات مرفوض.")
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag("topic_monitor_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "مراقبة الموضوعات المثبّتة",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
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
                                onMessage("تم تفعيل الفحص اليومي للموضوعات المثبّتة.")
                            }
                        } else {
                            TopicMonitorScheduler.setMonitoringEnabled(context, false)
                            snapshot = MonitorPreferences.getSnapshot(context)
                            onMessage("تم إيقاف الفحص الدوري.")
                        }
                    },
                    modifier = Modifier.testTag("monitor_toggle_switch"),
                )
            }

            if (snapshot.lastCheckedAtMillis > 0L) {
                val formatted = remember(snapshot.lastCheckedAtMillis) {
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(snapshot.lastCheckedAtMillis))
                }
                Text(
                    text = "آخر فحص: $formatted • تحديثات جديدة: ${snapshot.lastNewItemsCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("monitor_check_now_button"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  فحص التحديثات الآن")
            }
        }
    }
}

