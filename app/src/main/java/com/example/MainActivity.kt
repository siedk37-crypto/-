package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AppCheckInitState
import com.example.core.attemptAutoSignIn
import com.example.core.configureAppCheck
import com.example.core.restartAppForAppCheck
import com.example.core.saveDebugAppCheckToken
import com.example.data.repository.MarsedReportRepository
import com.example.data.local.LocalReportStore
import com.example.ui.MarsedTab
import com.example.ui.MarsedUiState
import com.example.ui.MarsedViewModel
import com.example.ui.components.GoogleSignInButton
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.ArchiveScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.ReportChatScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.theme.LocalMarsedColors
import com.example.ui.theme.MarsedTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Persist fatal exceptions and show any previous crash in a native Android dialog
        // before Compose/ViewModel startup, so the diagnostic screen itself cannot crash first.
        val crashFile = File(filesDir, "marsed-startup-crash.txt")
        val previousCrash = runCatching { crashFile.takeIf { it.exists() }?.readText() }.getOrNull()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                crashFile.writeText(
                    "MARSED startup crash\nThread: ${thread.name}\n" +
                        error.stackTraceToString().take(24000)
                )
            }
            previousHandler?.uncaughtException(thread, error)
        }

        if (!previousCrash.isNullOrBlank()) {
            android.app.AlertDialog.Builder(this)
                .setTitle("سجل تعطل MARSED السابق")
                .setMessage(previousCrash.take(12000))
                .setCancelable(false)
                .setPositiveButton("إغلاق") { dialog, _ ->
                    runCatching { crashFile.delete() }
                    dialog.dismiss()
                    recreate()
                }
                .show()
            return
        }

        // STEP 1: Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase ops
        val appCheckInitState = configureAppCheck(this, intent)

        // Never enter Compose/ViewModels when the default Firebase app is unavailable:
        // Auth and Firestore are accessed during composition and would otherwise crash.
        if (appCheckInitState is AppCheckInitState.Failed &&
            appCheckInitState.stage == "firebase_app_init"
        ) {
            android.app.AlertDialog.Builder(this)
                .setTitle("تعذر تهيئة Firebase")
                .setMessage(appCheckInitState.reason)
                .setCancelable(false)
                .setPositiveButton("إغلاق") { _, _ -> finish() }
                .show()
            return
        }

        enableEdgeToEdge()

        setContent {
            val marsedViewModel: MarsedViewModel = viewModel()
            val uiState by marsedViewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = uiState.darkThemeOverride ?: systemDark

            LaunchedEffect(appCheckInitState) {
                marsedViewModel.reportAppCheckInitState(appCheckInitState)
            }

            MarsedTheme(darkTheme = effectiveDark) {
                MarsedAppShell(
                    viewModel = marsedViewModel,
                    uiState = uiState,
                    isDarkTheme = effectiveDark,
                )
            }
        }
    }
}

private data class NavDestination(
    val tab: MarsedTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val marsedDestinations = listOf(
    NavDestination(
        tab = MarsedTab.DISCOVER,
        labelRes = R.string.nav_discover,
        selectedIcon = Icons.Rounded.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_discover",
    ),
    NavDestination(
        tab = MarsedTab.REPORT,
        labelRes = R.string.nav_report,
        selectedIcon = Icons.Rounded.Assessment,
        unselectedIcon = Icons.Outlined.Assessment,
        testTag = "nav_report",
    ),
    NavDestination(
        tab = MarsedTab.CHAT,
        labelRes = R.string.nav_chat,
        selectedIcon = Icons.Rounded.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_chat",
    ),
    NavDestination(
        tab = MarsedTab.ARCHIVE,
        labelRes = R.string.nav_archive,
        selectedIcon = Icons.Rounded.Bookmarks,
        unselectedIcon = Icons.Outlined.Bookmarks,
        testTag = "nav_archive",
    ),
    NavDestination(
        tab = MarsedTab.ACCOUNT,
        labelRes = R.string.nav_account,
        selectedIcon = Icons.Rounded.Person,
        unselectedIcon = Icons.Outlined.PersonOutline,
        testTag = "nav_account",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarsedAppShell(
    viewModel: MarsedViewModel,
    uiState: MarsedUiState,
    isDarkTheme: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val repository = remember(context) { MarsedReportRepository(context) }
    val localReportStore = remember(context) { LocalReportStore(context.applicationContext) }

    LaunchedEffect(localReportStore) {
        viewModel.restoreLocalReport(localReportStore)
    }
    val semantic = LocalMarsedColors.current

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    // Silent background auto-sign-in attempt on startup
    LaunchedEffect(Unit) {
        // Credential Manager availability varies by Android/device configuration.
        // Sign-in is optional; it must never terminate the main app at startup.
        runCatching {
            val credentialManager = CredentialManager.create(context)
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope,
            )
        }.onFailure { error ->
            android.util.Log.e("MARSED_STARTUP", "Automatic sign-in initialization failed", error)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    BackHandler(enabled = uiState.activeTab != MarsedTab.DISCOVER) {
        viewModel.selectTab(MarsedTab.DISCOVER)
    }

    val topTitle = when (uiState.activeTab) {
        MarsedTab.DISCOVER -> "MARSED"
        MarsedTab.REPORT -> "تقرير الرأي العام"
        MarsedTab.CHAT -> stringResource(R.string.chat_title)
        MarsedTab.ARCHIVE -> stringResource(R.string.archive_title)
        MarsedTab.ACCOUNT -> stringResource(R.string.account_title)
    }
    val topSubtitle = when (uiState.activeTab) {
        MarsedTab.DISCOVER -> "مرصد آراء الجمهور المفتوح"
        MarsedTab.REPORT -> uiState.activeReport?.query?.take(38) ?: "ابدأ استكشافاً لعرض الأدلة"
        MarsedTab.CHAT -> if (uiState.activeReport != null) "إجابات موثقة من التقرير النشط" else "بانتظار اختيار تقرير"
        MarsedTab.ARCHIVE -> "تقاريرك ومقارنات التحوّل السحابية"
        MarsedTab.ACCOUNT -> if (currentUser != null) "مساحة العمل والإعدادات" else "وضع التصفح السريع"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 840.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = topTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = topSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = viewModel::toggleTheme,
                                modifier = Modifier.testTag("toggle_theme_button"),
                            ) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = stringResource(R.string.cd_toggle_theme),
                                )
                            }
                            if (uiState.activeTab != MarsedTab.ACCOUNT) {
                                IconButton(
                                    onClick = { viewModel.selectTab(MarsedTab.ACCOUNT) },
                                    modifier = Modifier.testTag("topbar_account_button"),
                                ) {
                                    Box {
                                        val photo = currentUser?.photoUrl
                                        if (photo != null) {
                                            AsyncImage(
                                                model = photo,
                                                contentDescription = stringResource(R.string.account_title),
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape),
                                            )
                                        } else {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (currentUser != null) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                },
                                                modifier = Modifier.size(28.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    if (currentUser != null) {
                                                        Text(
                                                            text = (currentUser?.displayName?.firstOrNull()
                                                                ?: currentUser?.email?.firstOrNull()
                                                                ?: 'M').uppercaseChar().toString(),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Person,
                                                            contentDescription = stringResource(R.string.account_title),
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (currentUser != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .align(Alignment.BottomStart)
                                                    .clip(CircleShape)
                                                    .background(semantic.support),
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                        ) {
                            marsedDestinations.forEach { dest ->
                                val selected = uiState.activeTab == dest.tab
                                val showDot = when (dest.tab) {
                                    MarsedTab.REPORT -> uiState.activeReport != null && !selected
                                    MarsedTab.CHAT -> uiState.chatMessages.isNotEmpty() && !selected
                                    MarsedTab.ACCOUNT -> currentUser != null && !selected
                                    else -> false
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (showDot) {
                                                    Badge(
                                                        containerColor = if (dest.tab == MarsedTab.ACCOUNT) {
                                                            semantic.support
                                                        } else {
                                                            MaterialTheme.colorScheme.secondary
                                                        },
                                                    )
                                                }
                                            },
                                        ) {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes),
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                    modifier = Modifier.testTag(dest.testTag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        marsedDestinations.forEach { dest ->
                            val selected = uiState.activeTab == dest.tab
                            val showDot = when (dest.tab) {
                                MarsedTab.REPORT -> uiState.activeReport != null && !selected
                                MarsedTab.CHAT -> uiState.chatMessages.isNotEmpty() && !selected
                                MarsedTab.ACCOUNT -> currentUser != null && !selected
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (showDot) {
                                                Badge(
                                                    containerColor = if (dest.tab == MarsedTab.ACCOUNT) {
                                                        semantic.support
                                                    } else {
                                                        MaterialTheme.colorScheme.secondary
                                                    },
                                                )
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = uiState.activeTab,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(180)) + scaleIn(
                                initialScale = 0.985f,
                                animationSpec = tween(180),
                            )) togetherWith fadeOut(animationSpec = tween(120))
                        },
                        label = "marsed_tab_transition",
                    ) { tab ->
                        when (tab) {
                            MarsedTab.DISCOVER -> DiscoverScreen(
                                state = uiState,
                                onSelectMode = viewModel::selectQueryMode,
                                onQueryChange = viewModel::updateQueryInput,
                                onUrlChange = viewModel::updateSourceUrlInput,
                                onCommentsChange = viewModel::updateCommentsInput,
                                onToggleComments = viewModel::toggleCommentsExpanded,
                                onToggleCountry = viewModel::toggleCountry,
                                onApplyQuickPrompt = viewModel::applyQuickPrompt,
                                onAnalyzeClick = viewModel::runAnalysis,
                                onDismissError = viewModel::clearAnalysisError,
                                onSaveDebugToken = { raw -> saveDebugAppCheckToken(context, raw) },
                                onRestartApp = { restartAppForAppCheck(context) },
                            )

                            MarsedTab.REPORT -> ReportScreen(
                                report = uiState.activeReport,
                                isSaved = uiState.activeReportSavedId != null || (uiState.activeReportLocalId != null && currentUser == null),
                                isSaving = uiState.isSavingReport,
                                onSaveClick = {
                                    viewModel.saveActiveReport(
                                        repository = repository,
                                        isSignedIn = currentUser != null,
                                        localStore = localReportStore,
                                    )
                                },
                                onOpenChat = { viewModel.selectTab(MarsedTab.CHAT) },
                                onReanalyzeClick = {
                                    uiState.activeReport?.let(viewModel::prepareFollowUpAnalysis)
                                },
                                onGoToDiscover = { viewModel.selectTab(MarsedTab.DISCOVER) },
                            )

                            MarsedTab.CHAT -> ReportChatScreen(
                                report = uiState.activeReport,
                                messages = uiState.chatMessages,
                                streamingText = uiState.chatStreamingText,
                                isLoading = uiState.isChatLoading,
                                errorMessage = uiState.chatError,
                                onSendMessage = { text ->
                                    viewModel.sendChatMessage(
                                        messageText = text,
                                        repository = repository,
                                        isSignedIn = currentUser != null,
                                        localStore = localReportStore,
                                    )
                                },
                                onCopiedToast = {
                                    viewModel.showMessage(context.getString(R.string.message_copied))
                                },
                                onOpenReport = { viewModel.selectTab(MarsedTab.REPORT) },
                                onGoToDiscover = { viewModel.selectTab(MarsedTab.DISCOVER) },
                            )

                            MarsedTab.ACCOUNT -> AccountScreen(
                                currentUser = currentUser,
                                repository = repository,
                                activeReport = uiState.activeReport,
                                chatMessagesCount = uiState.chatMessages.size,
                                darkThemeOverride = uiState.darkThemeOverride,
                                onSetThemeOverride = viewModel::setThemeOverride,
                                onAuthSuccess = {
                                currentUser = Firebase.auth.currentUser
                                if (currentUser != null && uiState.activeReportLocalId != null && uiState.activeReportSavedId == null) {
                                    viewModel.saveActiveReport(repository, true, localReportStore)
                                }
                            },
                                onAuthMessage = viewModel::showMessage,
                                onOpenDiscover = { viewModel.selectTab(MarsedTab.DISCOVER) },
                                onOpenReport = {
                                    viewModel.selectTab(
                                        if (uiState.activeReport != null) MarsedTab.REPORT else MarsedTab.DISCOVER
                                    )
                                },
                                onOpenChat = {
                                    viewModel.selectTab(
                                        if (uiState.activeReport != null) MarsedTab.CHAT else MarsedTab.DISCOVER
                                    )
                                },
                                onOpenArchive = { viewModel.selectTab(MarsedTab.ARCHIVE) },
                            )

                            MarsedTab.ARCHIVE -> key(currentUser?.uid ?: "signed_out") {
                                ArchiveScreen(
                                    currentUser = currentUser,
                                    repository = repository,
                                    onAuthSuccess = {
                                        currentUser = Firebase.auth.currentUser
                                        // A report may have been generated before the user opened
                                        // the archive. Save that active report after authentication.
                                        if (currentUser != null && uiState.activeReport != null) {
                                            viewModel.saveActiveReport(
                                                repository = repository,
                                                isSignedIn = true,
                                                localStore = localReportStore,
                                            )
                                        }
                                    },
                                    onAuthMessage = viewModel::showMessage,
                                    onOpenReport = viewModel::openSavedReport,
                                    onReportDeleted = viewModel::onActiveReportDeleted,
                                    onReanalyzeReport = viewModel::prepareFollowUpAnalysis,
                                    onOpenAccount = { viewModel.selectTab(MarsedTab.ACCOUNT) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showSignInPromptDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSignInPrompt,
            title = { Text(stringResource(R.string.archive_signin_title)) },
            text = { Text("لحفظ التقرير ومزامنته مع حسابك، يرجى تسجيل الدخول بحساب Google.") },
            confirmButton = {
                GoogleSignInButton(
                    onAuthSuccess = {
                        currentUser = Firebase.auth.currentUser
                        viewModel.dismissSignInPrompt()
                        viewModel.saveActiveReport(
                            repository = repository,
                            isSignedIn = true,
                            localStore = localReportStore,
                        )
                    },
                    onAuthError = { msg ->
                        viewModel.dismissSignInPrompt()
                        viewModel.showMessage(msg)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSignInPrompt) {
                    Text(stringResource(R.string.cd_cancel))
                }
            },
        )
    }
}
