package com.ujwal.colai

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import com.ujwal.colai.core.database.AppDatabase
import com.ujwal.colai.core.model.AIService
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.security.AppLockGuard
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.core.ui.components.ArenaUnlockDialog
import com.ujwal.colai.core.ui.components.CupertinoActivityIndicator
import com.ujwal.colai.core.ui.components.CupertinoAppLockOverlay
import com.ujwal.colai.core.ui.components.CupertinoPinLockDialog
import com.ujwal.colai.core.ui.components.CupertinoResetWithRecoveryKeyDialog
import com.ujwal.colai.core.ui.components.CupertinoShareTargetSheet
import com.ujwal.colai.core.ui.components.SharedPayload
import com.ujwal.colai.core.ui.theme.ColAISprings
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.feature.about.AboutScreen
import com.ujwal.colai.feature.arena.ArenaScreen
import com.ujwal.colai.feature.arena.ArenaViewModel
import com.ujwal.colai.feature.home.AddServiceScreen
import com.ujwal.colai.feature.home.HomeScreen
import com.ujwal.colai.feature.home.HomeViewModel
import com.ujwal.colai.feature.home.ServiceCardIcon
import com.ujwal.colai.feature.notifications.NotificationSettingsScreen
import com.ujwal.colai.feature.onboarding.OnboardingScreen
import com.ujwal.colai.feature.onboarding.OpenLinksSetupScreen
import com.ujwal.colai.feature.onboarding.OpenLinksSetupPolicy
import com.ujwal.colai.feature.widget.ServiceWidgetMediumProvider
import com.ujwal.colai.feature.widget.ServiceWidgetProvider
import com.ujwal.colai.feature.onboarding.SetupScreen
import com.ujwal.colai.feature.sessions.SessionsManagementScreen
import com.ujwal.colai.feature.settings.AppLockScreen
import com.ujwal.colai.feature.settings.SessionLocksScreen
import com.ujwal.colai.feature.settings.SettingsScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ujwal.colai.feature.webview.CupertinoOAuthPopupOverlay
import com.ujwal.colai.feature.webview.CupertinoSessionBottomBar
import com.ujwal.colai.feature.webview.CupertinoWebViewTopBar
import com.ujwal.colai.feature.webview.GeckoPromptDelegateRegistry
import com.ujwal.colai.feature.webview.GeckoViewContainer
import com.ujwal.colai.feature.webview.PendingSharedFilesBanner
import com.ujwal.colai.feature.webview.ServiceBrandColors
import com.ujwal.colai.feature.webview.ThemeColorAdapter
import com.ujwal.colai.feature.webview.WebSessionViewModel
import com.ujwal.colai.util.DeepLinkResolver
import com.ujwal.colai.util.DeepLinkTarget
import kotlinx.coroutines.delay

private data class ChoicePromptRequest(
    val title: String?,
    val labels: List<String>,
    val selectedIndices: Set<Int>,
    val isMultiple: Boolean,
    val onResult: (List<Int>?) -> Unit
)

@Composable
private fun ChoicePromptDialog(
    request: ChoicePromptRequest,
    isDark: Boolean,
    onSelect: (List<Int>) -> Unit,
    onDismiss: () -> Unit
) {
    var multiSelection by remember(request) { mutableStateOf(request.selectedIndices) }
    val listState = rememberLazyListState()

    LaunchedEffect(request) {
        val firstSelected = request.selectedIndices.minOrNull()
        if (firstSelected != null && firstSelected > 2) {
            listState.scrollToItem((firstSelected - 1).coerceAtLeast(0))
        }
    }

    val containerColor = if (isDark) Color(0xFF1C1C1E) else Color.White
    val primaryTextColor = if (isDark) Color.White else Color(0xFF111827)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E7EB)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = containerColor,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 16.dp)) {
                Text(
                    text = request.title?.takeIf { it.isNotBlank() } ?: "Select option",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryTextColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = dividerColor)

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    itemsIndexed(request.labels) { index, label ->
                        val isSelected = if (request.isMultiple) {
                            index in multiSelection
                        } else {
                            index in request.selectedIndices
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (request.isMultiple) {
                                        multiSelection = if (index in multiSelection) {
                                            multiSelection - index
                                        } else {
                                            multiSelection + index
                                        }
                                    } else {
                                        onSelect(listOf(index))
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            if (request.isMultiple) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        multiSelection = if (checked) {
                                            multiSelection + index
                                        } else {
                                            multiSelection - index
                                        }
                                    }
                                )
                            } else {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelect(listOf(index)) }
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = primaryTextColor,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = dividerColor)
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    if (request.isMultiple) {
                        TextButton(onClick = { onSelect(multiSelection.sorted()) }) {
                            Text("Done")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen navigation destinations within ColAI.
 */
sealed interface AppScreen {
    data object Onboarding : AppScreen
    data object OpenLinksSetup : AppScreen
    data object Setup : AppScreen
    data object Home : AppScreen
    data object AddService : AppScreen
    data object Settings : AppScreen
    data object AppLock : AppScreen
    data object SessionLocks : AppScreen
    data object SessionsManagement : AppScreen
    data object NotificationSettings : AppScreen
    data object About : AppScreen
    data object AdsterraAd : AppScreen
    data object Arena : AppScreen
    data class Web(val serviceId: String, val sessionId: String?) : AppScreen
}

private fun screenDepth(screen: AppScreen): Int = when (screen) {
    AppScreen.Onboarding, AppScreen.Setup -> 0
    AppScreen.OpenLinksSetup -> 1
    AppScreen.Home -> 1
    AppScreen.AddService, AppScreen.Settings, AppScreen.Arena, is AppScreen.Web -> 2
    AppScreen.AppLock,
    AppScreen.SessionLocks,
    AppScreen.SessionsManagement,
    AppScreen.NotificationSettings,
    AppScreen.About -> 3
    AppScreen.AdsterraAd -> 4
}

class MainActivity : FragmentActivity() {

    private val homeViewModel: HomeViewModel by viewModels { HomeViewModel.Factory(application) }
    private val webSessionViewModel: WebSessionViewModel by viewModels()
    private val arenaViewModel: ArenaViewModel by viewModels { ArenaViewModel.Factory(application) }

    private var pendingDeepLink by mutableStateOf<DeepLinkTarget?>(null)
    private var pendingSharePayload by mutableStateOf<SharedPayload?>(null)
    private var pendingChoicePrompt by mutableStateOf<ChoicePromptRequest?>(null)
    private var isAppLocked by mutableStateOf(false)
    private var lastBackgroundedAtMs: Long = 0L

    // Activity Result Launchers for GeckoView file attachment & permissions
    private var pendingFilePickerCallback: ((List<Uri>) -> Unit)? = null
    private val multipleFilesPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }
        pendingFilePickerCallback?.invoke(uris)
        pendingFilePickerCallback = null
    }

    private val singleFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
        }
        pendingFilePickerCallback?.invoke(if (uri != null) listOf(uri) else emptyList())
        pendingFilePickerCallback = null
    }

    private var pendingPermissionCallback: ((Boolean) -> Unit)? = null
    private val multiplePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results: Map<String, Boolean> ->
        val allGranted = results.values.all { it }
        pendingPermissionCallback?.invoke(allGranted)
        pendingPermissionCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Register GeckoView prompt & permission handlers to Activity Result Launchers
        GeckoPromptDelegateRegistry.register(
            filePicker = { mimeTypes, isMultiple, onResult ->
                pendingFilePickerCallback = onResult
                try {
                    val types = if (mimeTypes.isEmpty()) arrayOf("*/*") else mimeTypes
                    AppLockGuard.suppressNextStop()
                    if (isMultiple) {
                        multipleFilesPickerLauncher.launch(types)
                    } else {
                        singleFilePickerLauncher.launch(types)
                    }
                } catch (e: Exception) {
                    AppLockGuard.clear()
                    Log.e("MainActivity", "Failed to launch file picker", e)
                    onResult(emptyList())
                }
            },
            permissionRequester = { permissions, onResult ->
                pendingPermissionCallback = onResult
                try {
                    AppLockGuard.suppressNextStop()
                    multiplePermissionsLauncher.launch(permissions)
                } catch (e: Exception) {
                    AppLockGuard.clear()
                    Log.e("MainActivity", "Failed to launch permission requester", e)
                    onResult(false)
                }
            },
            choicePrompt = { title, labels, selectedIndices, isMultiple, onResult ->
                runOnUiThread {
                    // Dismiss any superseded prompt so its pending GeckoResult never leaks.
                    pendingChoicePrompt?.let { stale ->
                        runCatching { stale.onResult(null) }
                    }
                    pendingChoicePrompt = ChoicePromptRequest(
                        title = title,
                        labels = labels,
                        selectedIndices = selectedIndices,
                        isMultiple = isMultiple,
                        onResult = onResult
                    )
                }
            }
        )

        handleIncomingIntent(intent)

        val storage = EncryptedStorage.getInstance(applicationContext)
        isAppLocked = if (savedInstanceState != null) {
            savedInstanceState.getBoolean(STATE_APP_LOCKED, storage.isAppLockEnabled()) && storage.isAppLockEnabled()
        } else {
            storage.isAppLockEnabled()
        }
        val initialScreen = when {
            !storage.isOnboardingCompleted() -> AppScreen.Onboarding
            OpenLinksSetupPolicy.shouldShowPrompt(applicationContext, storage) -> AppScreen.OpenLinksSetup
            else -> AppScreen.Home
        }

        val database = AppDatabase.getDatabase(applicationContext)

        setContent {
            val systemDark = isSystemInDarkTheme()
            var currentThemeMode by remember { mutableStateOf(storage.getThemeMode()) }
            var currentContrastLevel by remember { mutableStateOf(storage.getContrastLevel()) }

            val isDark = when (currentThemeMode) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }

            var currentScreen by remember { mutableStateOf<AppScreen>(initialScreen) }
            var onboardingFinishesToSetup by remember { mutableStateOf(!storage.isOnboardingCompleted()) }
            val webUiState by webSessionViewModel.uiState.collectAsState()

            // Determine exact visual brightness under top and bottom bars across in-app theme & mirrored web backgrounds
            val fallbackWebSurface = ServiceBrandColors.getBrandSurfaceColor(
                webUiState.currentService?.id ?: "",
                isDark
            )
            val webTopBg = webUiState.topBackgroundColor ?: webUiState.activeThemeColor ?: fallbackWebSurface
            val webBottomBg = webUiState.bottomBackgroundColor ?: webUiState.activeThemeColor ?: fallbackWebSurface

            val statusBarIsDarkBg = if (currentScreen is AppScreen.Web && webUiState.popupGeckoSession == null) {
                ThemeColorAdapter.isColorDark(webTopBg)
            } else {
                isDark
            }
            val navBarIsDarkBg = if (currentScreen is AppScreen.Web && webUiState.popupGeckoSession == null) {
                ThemeColorAdapter.isColorDark(webBottomBg)
            } else {
                isDark
            }

            // Sync window bars using ColAI's active theme or mirrored web background rather than OS dark mode.
            DisposableEffect(statusBarIsDarkBg, navBarIsDarkBg) {
                enableEdgeToEdge(
                    statusBarStyle = if (statusBarIsDarkBg) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (navBarIsDarkBg) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }

            ColAITheme(
                darkTheme = isDark,
                lightStatusBarIcons = !statusBarIsDarkBg,
                contrastLevel = currentContrastLevel
            ) {
                var adReturnScreen by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
                var adUnlockTarget by remember { mutableStateOf("support") }
                var showArenaUnlockDialog by remember { mutableStateOf(false) }
                var arenaUnlocked by remember { mutableStateOf(storage.isArenaUnlocked()) }
                var pendingArenaUnlock by remember { mutableStateOf(false) }
                var showArenaResetWithRecovery by remember { mutableStateOf(false) }
                var showAppLockResetWithRecovery by remember { mutableStateOf(false) }
                var pendingSessionToUnlock by remember { mutableStateOf<Pair<AIService, Session?>?>(null) }
                var sessionToResetWithRecovery by remember { mutableStateOf<Pair<String, String>?>(null) }

                val allSessions by remember { database.sessionDao().getAllSessions() }.collectAsState(initial = emptyList())
                val homeUiState by homeViewModel.uiState.collectAsState()
                val allServices = homeUiState.services

                LaunchedEffect(pendingDeepLink, isAppLocked, currentScreen) {
                    if (isAppLocked) return@LaunchedEffect
                    if (currentScreen == AppScreen.OpenLinksSetup) return@LaunchedEffect
                    val target = pendingDeepLink ?: return@LaunchedEffect
                    when (target) {
                        is DeepLinkTarget.Home -> {
                            currentScreen = AppScreen.Home
                        }
                        is DeepLinkTarget.OpenService -> {
                            storage.setOnboardingCompleted(true)
                            val serviceId = target.serviceId
                            storage.setActiveServiceId(serviceId)

                            val targetService = database.serviceDao().getServiceByIdSync(serviceId)
                                ?: allServices.find { it.id == serviceId }
                            val targetSessionId = target.sessionId
                                ?: (if (serviceId == storage.getWidgetServiceId()) storage.getWidgetSessionId() else null)
                                ?: targetService?.widgetSessionId
                                ?: database.sessionDao().getDefaultSessionForService(serviceId)?.id
                                ?: database.sessionDao().getSessionsForServiceList(serviceId).firstOrNull()?.id

                            if (targetSessionId != null) {
                                storage.setActiveSessionId(targetSessionId)
                            }

                            if (targetSessionId != null && storage.isSessionPinLocked(targetSessionId)) {
                                if (targetService != null) {
                                    val session = database.sessionDao().getSessionByIdSync(targetSessionId)
                                    pendingSessionToUnlock = Pair(targetService, session)
                                }
                            } else {
                                webSessionViewModel.initialize(
                                    serviceId = serviceId,
                                    sessionId = targetSessionId,
                                    targetUrl = target.targetUrl,
                                    initialAction = target.initialAction
                                )
                                currentScreen = AppScreen.Web(serviceId, targetSessionId)
                            }
                        }
                        is DeepLinkTarget.Voice -> {
                            storage.setOnboardingCompleted(true)
                            val serviceId = target.serviceId ?: storage.getWidgetServiceId()
                            if (serviceId == "home" || serviceId.isNullOrBlank()) {
                                currentScreen = AppScreen.Home
                            } else {
                                storage.setActiveServiceId(serviceId)

                                val targetService = database.serviceDao().getServiceByIdSync(serviceId)
                                    ?: allServices.find { it.id == serviceId }
                                val targetSessionId = target.sessionId
                                    ?: (if (serviceId == storage.getWidgetServiceId()) storage.getWidgetSessionId() else null)
                                    ?: targetService?.widgetSessionId
                                    ?: database.sessionDao().getDefaultSessionForService(serviceId)?.id
                                    ?: database.sessionDao().getSessionsForServiceList(serviceId).firstOrNull()?.id

                                if (targetSessionId != null) {
                                    storage.setActiveSessionId(targetSessionId)
                                }

                                if (targetSessionId != null && storage.isSessionPinLocked(targetSessionId)) {
                                    if (targetService != null) {
                                        val session = database.sessionDao().getSessionByIdSync(targetSessionId)
                                        pendingSessionToUnlock = Pair(targetService, session)
                                    }
                                } else {
                                    webSessionViewModel.initialize(
                                        serviceId = serviceId,
                                        sessionId = targetSessionId,
                                        initialAction = "mic"
                                    )
                                    currentScreen = AppScreen.Web(serviceId, targetSessionId)
                                }
                            }
                        }
                        is DeepLinkTarget.Search -> {
                            if (!target.query.isNullOrBlank()) {
                                homeViewModel.onSearchQueryChanged(target.query)
                            }
                            currentScreen = AppScreen.Home
                        }
                    }
                    pendingDeepLink = null
                }

                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = {
                        val isPush = screenDepth(targetState) >= screenDepth(initialState)
                        val involvesWeb = initialState is AppScreen.Web || targetState is AppScreen.Web
                        if (isPush) {
                            // Slide in cleanly without alpha-fading SurfaceView-backed GeckoView
                            val enter = if (targetState is AppScreen.Web) {
                                slideInHorizontally(animationSpec = ColAISprings.FluidIntOffset) { it }
                            } else {
                                slideInHorizontally(animationSpec = ColAISprings.FluidIntOffset) { it } +
                                    fadeIn(animationSpec = ColAISprings.Fluid)
                            }
                            val exit = slideOutHorizontally(animationSpec = ColAISprings.FluidIntOffset) { -it / 4 } +
                                fadeOut(animationSpec = ColAISprings.Fluid)
                            (enter togetherWith exit).apply { targetContentZIndex = 1f }
                        } else {
                            val enter = slideInHorizontally(animationSpec = ColAISprings.FluidIntOffset) { -it / 4 } +
                                fadeIn(animationSpec = ColAISprings.Fluid)
                            val exit = if (involvesWeb) {
                                slideOutHorizontally(animationSpec = ColAISprings.FluidIntOffset) { it }
                            } else {
                                slideOutHorizontally(animationSpec = ColAISprings.FluidIntOffset) { it } +
                                    fadeOut(animationSpec = ColAISprings.Fluid)
                            }
                            (enter togetherWith exit).apply { targetContentZIndex = -1f }
                        }
                    },
                    label = "ScreenTransition"
                ) { screen ->
                    when (screen) {
                        is AppScreen.Onboarding -> {
                            OnboardingScreen(
                                onFinish = {
                                    currentScreen = if (onboardingFinishesToSetup) {
                                        AppScreen.Setup
                                    } else {
                                        AppScreen.Home
                                    }
                                }
                            )
                        }

                        is AppScreen.OpenLinksSetup -> {
                            BackHandler { currentScreen = AppScreen.Home }
                            OpenLinksSetupScreen(
                                isDarkTheme = isDark,
                                onFinish = {
                                    storage.setOpenLinksPromptSeen(true)
                                    currentScreen = AppScreen.Home
                                }
                            )
                        }

                        is AppScreen.Setup -> {
                            SetupScreen(
                                onSetupComplete = {
                                    homeViewModel.refresh()
                                    currentScreen = AppScreen.Home
                                }
                            )
                        }

                        is AppScreen.Home -> {
                            HomeScreen(
                                viewModel = homeViewModel,
                                onLaunchService = { service, session ->
                                    val targetSessionId = session?.id ?: service.widgetSessionId
                                    if (targetSessionId != null && storage.isSessionPinLocked(targetSessionId)) {
                                        pendingSessionToUnlock = Pair(service, session)
                                    } else {
                                        webSessionViewModel.initialize(
                                            serviceId = service.id,
                                            sessionId = session?.id
                                        )
                                        currentScreen = AppScreen.Web(service.id, session?.id)
                                    }
                                },
                                onOpenManageSessions = {
                                    currentScreen = AppScreen.SessionsManagement
                                },
                                onOpenAddService = {
                                    currentScreen = AppScreen.AddService
                                },
                                onOpenSettings = {
                                    currentScreen = AppScreen.Settings
                                },
                                onOpenArena = {
                                    if (storage.isArenaPinLocked()) {
                                        pendingArenaUnlock = true
                                    } else {
                                        val unlocked = storage.isArenaUnlocked()
                                        arenaUnlocked = unlocked
                                        if (unlocked) {
                                            currentScreen = AppScreen.Arena
                                        } else {
                                            showArenaUnlockDialog = true
                                        }
                                    }
                                },
                                isArenaUnlocked = arenaUnlocked,
                                onWatchAd = {
                                    adUnlockTarget = "support"
                                    adReturnScreen = AppScreen.Home
                                    currentScreen = AppScreen.AdsterraAd
                                },
                                onToggleTheme = {
                                    val effectiveDark = when (currentThemeMode) {
                                        "dark" -> true
                                        "light" -> false
                                        else -> systemDark
                                    }
                                    val next = if (effectiveDark) "light" else "dark"
                                    currentThemeMode = next
                                    storage.setThemeMode(next)
                                    ServiceWidgetProvider.updateAll(this@MainActivity)
                                    ServiceWidgetMediumProvider.updateAll(this@MainActivity)
                                },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.AddService -> {
                            BackHandler { currentScreen = AppScreen.Home }
                            AddServiceScreen(
                                onNavigateBack = { currentScreen = AppScreen.Home },
                                onServiceCreated = { createdService ->
                                    homeViewModel.refresh()
                                    webSessionViewModel.initialize(
                                        serviceId = createdService.id,
                                        sessionId = createdService.widgetSessionId
                                    )
                                    currentScreen = AppScreen.Web(
                                        serviceId = createdService.id,
                                        sessionId = createdService.widgetSessionId
                                    )
                                },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.Settings -> {
                            BackHandler { currentScreen = AppScreen.Home }
                            SettingsScreen(
                                onNavigateBack = { currentScreen = AppScreen.Home },
                                onOpenSessionsManagement = {
                                    currentScreen = AppScreen.SessionsManagement
                                },
                                onOpenAppLock = {
                                    currentScreen = AppScreen.AppLock
                                },
                                onOpenSessionLocks = {
                                    currentScreen = AppScreen.SessionLocks
                                },
                                onOpenNotificationsSettings = {
                                    currentScreen = AppScreen.NotificationSettings
                                },
                                onOpenAbout = {
                                    currentScreen = AppScreen.About
                                },
                                onWatchAd = {
                                    adUnlockTarget = "support"
                                    adReturnScreen = AppScreen.Settings
                                    currentScreen = AppScreen.AdsterraAd
                                },
                                onThemeChanged = { newMode ->
                                    currentThemeMode = newMode
                                    ServiceWidgetProvider.updateAll(this@MainActivity)
                                    ServiceWidgetMediumProvider.updateAll(this@MainActivity)
                                },
                                onContrastChanged = { newContrast ->
                                    currentContrastLevel = newContrast
                                },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.AppLock -> {
                            BackHandler { currentScreen = AppScreen.Settings }
                            AppLockScreen(
                                onNavigateBack = { currentScreen = AppScreen.Settings },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.SessionLocks -> {
                            BackHandler { currentScreen = AppScreen.Settings }
                            SessionLocksScreen(
                                onNavigateBack = { currentScreen = AppScreen.Settings },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.SessionsManagement -> {
                            BackHandler { currentScreen = AppScreen.Settings }
                            SessionsManagementScreen(
                                onNavigateBack = { currentScreen = AppScreen.Settings },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.NotificationSettings -> {
                            BackHandler { currentScreen = AppScreen.Settings }
                            NotificationSettingsScreen(
                                onNavigateBack = { currentScreen = AppScreen.Settings },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.About -> {
                            BackHandler { currentScreen = AppScreen.Settings }
                            AboutScreen(
                                onNavigateBack = { currentScreen = AppScreen.Settings },
                                onStartOnboarding = {
                                    onboardingFinishesToSetup = false
                                    currentScreen = AppScreen.Onboarding
                                },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.AdsterraAd -> {
                            BackHandler { currentScreen = adReturnScreen }
                            com.ujwal.colai.feature.ad.AdsterraAdScreen(
                                sessionType = if (adUnlockTarget == "arena") "arena" else "voluntary",
                                isDarkTheme = isDark,
                                onRewardClaimed = {
                                    if (adUnlockTarget == "arena") {
                                        storage.grantArenaPass()
                                        arenaUnlocked = true
                                        currentScreen = AppScreen.Arena
                                    } else {
                                        com.ujwal.colai.core.support.SupportStateManager.setSupported(true)
                                        currentScreen = adReturnScreen
                                    }
                                },
                                onCancel = { currentScreen = adReturnScreen }
                            )
                        }

                        is AppScreen.Arena -> {
                            BackHandler { currentScreen = AppScreen.Home }
                            ArenaScreen(
                                viewModel = arenaViewModel,
                                onNavigateBack = { currentScreen = AppScreen.Home },
                                onOpenAddService = { currentScreen = AppScreen.AddService },
                                isDarkTheme = isDark
                            )
                        }

                        is AppScreen.Web -> {
                            BackHandler {
                                if (webSessionViewModel.uiState.value.canGoBack) {
                                    webSessionViewModel.goBack()
                                } else {
                                    currentScreen = AppScreen.Home
                                }
                            }

                            Scaffold(
                                modifier = Modifier.fillMaxSize(),
                                containerColor = webBottomBg,
                                topBar = {
                                    if (webUiState.popupGeckoSession == null) {
                                        CupertinoWebViewTopBar(
                                            canGoBack = webUiState.canGoBack,
                                            isLoading = webUiState.isLoading,
                                            progress = webUiState.progress,
                                            isDark = isDark,
                                            activeBgColor = webTopBg,
                                            activeTextColor = null,
                                            serviceName = webUiState.currentService?.name ?: "ColAI",
                                            onGoBack = webSessionViewModel::goBack,
                                            onBackToHome = { currentScreen = AppScreen.Home },
                                            onReload = {
                                                if (webUiState.isLoading) webSessionViewModel.stop()
                                                else webSessionViewModel.reload()
                                            }
                                        )
                                    }
                                },
                                bottomBar = {
                                    if (webUiState.popupGeckoSession == null) {
                                        val brandAccent = webUiState.currentService?.let {
                                            com.ujwal.colai.feature.webview.ServiceBrandColors.getBrandColor(it.id)
                                        }
                                        CupertinoSessionBottomBar(
                                            service = webUiState.currentService,
                                            activeSession = webUiState.currentSession,
                                            sessions = webUiState.availableSessions,
                                            isDark = isDark,
                                            activeBgColor = webBottomBg,
                                            activePrimaryColor = brandAccent,
                                            activeTextColor = null,
                                            onSelectSession = { session ->
                                                if (storage.isSessionPinLocked(session.id) && session.id != webUiState.currentSession?.id) {
                                                    webUiState.currentService?.let { currentSvc ->
                                                        pendingSessionToUnlock = Pair(currentSvc, session)
                                                    }
                                                } else {
                                                    webSessionViewModel.switchSession(session)
                                                }
                                            },
                                            onAddSession = { name ->
                                                webSessionViewModel.createSession(name)
                                            },
                                            onDeleteSession = { session ->
                                                webSessionViewModel.deleteSession(session)
                                            },
                                            onClearSessionData = { session ->
                                                webSessionViewModel.clearSessionData(session)
                                            }
                                        )
                                    }
                                }
                            ) { innerPadding ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding)
                                        .consumeWindowInsets(innerPadding)
                                        .imePadding()
                                ) {
                                    val activeDisplaySession = webUiState.popupGeckoSession ?: webUiState.geckoSession
                                    val activeSessionId = webUiState.currentSession?.id
                                    var hasTransitionSettled by remember(activeSessionId) { mutableStateOf(false) }
                                    var safetyTimeoutElapsed by remember(activeSessionId) { mutableStateOf(false) }

                                    LaunchedEffect(activeSessionId) {
                                        hasTransitionSettled = false
                                        safetyTimeoutElapsed = false
                                        delay(220)
                                        hasTransitionSettled = true
                                        delay(480)
                                        safetyTimeoutElapsed = true
                                    }

                                    GeckoViewContainer(
                                        session = activeDisplaySession,
                                        coverColor = webTopBg,
                                        coverUntilFirstPaint = true,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    val showWebVeil = webUiState.popupGeckoSession == null &&
                                        (!hasTransitionSettled || (!webUiState.isFirstPaintReady && !safetyTimeoutElapsed))
                                    val isLightCover = (webTopBg.red * 0.299f + webTopBg.green * 0.587f + webTopBg.blue * 0.114f) > 0.55f
                                    val indicatorColor = if (isLightCover) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)

                                    AnimatedVisibility(
                                        visible = showWebVeil,
                                        enter = EnterTransition.None,
                                        exit = fadeOut(animationSpec = tween(durationMillis = 240))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(webTopBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                webUiState.currentService?.let { svc ->
                                                    Box(
                                                        modifier = Modifier
                                                            .size(64.dp)
                                                            .clip(RoundedCornerShape(18.dp))
                                                            .background(
                                                                if (isLightCover) Color.Black.copy(alpha = 0.05f)
                                                                else Color.White.copy(alpha = 0.08f)
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        ServiceCardIcon(
                                                            service = svc,
                                                            isDark = !isLightCover,
                                                            modifier = Modifier.size(36.dp)
                                                        )
                                                    }
                                                }
                                                CupertinoActivityIndicator(
                                                    radius = 11.dp,
                                                    color = indicatorColor.copy(alpha = 0.72f)
                                                )
                                            }
                                        }
                                    }

                                    if (webUiState.popupGeckoSession != null) {
                                        CupertinoOAuthPopupOverlay(
                                            isDark = isDark,
                                            onDismissRequest = {
                                                webSessionViewModel.dismissOAuthPopup(reloadParent = false)
                                            },
                                            modifier = Modifier.align(Alignment.TopCenter)
                                        )
                                    }

                                    if (webUiState.hasPendingSharedFiles) {
                                        PendingSharedFilesBanner(
                                            count = webUiState.pendingSharedFileCount,
                                            isDark = isDark,
                                            onDismiss = { webSessionViewModel.clearPendingSharedFiles() },
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // AI Arena 2h Pass Gate Dialog
                if (showArenaUnlockDialog) {
                    ArenaUnlockDialog(
                        onDismissRequest = { showArenaUnlockDialog = false },
                        onWatchAdToUnlock = {
                            showArenaUnlockDialog = false
                            adUnlockTarget = "arena"
                            adReturnScreen = AppScreen.Home
                            currentScreen = AppScreen.AdsterraAd
                        },
                        isDark = isDark
                    )
                }

                // AI Arena Lock Dialog (protects Arena as a whole)
                if (pendingArenaUnlock) {
                    CupertinoPinLockDialog(
                        sessionName = "AI Arena",
                        onDismissRequest = { pendingArenaUnlock = false },
                        onVerifyPin = { pin -> storage.verifyArenaPin(pin) },
                        onForgotPin = if (storage.hasMasterRecoveryKey()) {
                            { showArenaResetWithRecovery = true }
                        } else null,
                        onSuccess = {
                            pendingArenaUnlock = false
                            val unlocked = storage.isArenaUnlocked()
                            arenaUnlocked = unlocked
                            if (unlocked) {
                                currentScreen = AppScreen.Arena
                            } else {
                                showArenaUnlockDialog = true
                            }
                        },
                        isDark = isDark
                    )
                }

                if (showArenaResetWithRecovery) {
                    CupertinoResetWithRecoveryKeyDialog(
                        sessionName = "AI Arena",
                        onDismissRequest = { showArenaResetWithRecovery = false },
                        onVerifyRecoveryKey = { key -> storage.verifyMasterRecoveryKey(key) },
                        onRecoverySuccess = {
                            storage.removeArenaPin()
                            showArenaResetWithRecovery = false
                            pendingArenaUnlock = false
                            val unlocked = storage.isArenaUnlocked()
                            arenaUnlocked = unlocked
                            if (unlocked) {
                                currentScreen = AppScreen.Arena
                            } else {
                                showArenaUnlockDialog = true
                            }
                        },
                        isDark = isDark
                    )
                }

                // PIN Unlock Dialog
                pendingSessionToUnlock?.let { (service, session) ->
                    val targetSession = session ?: webUiState.availableSessions.find { it.isDefault } ?: webUiState.availableSessions.firstOrNull()
                    val sName = targetSession?.accountName ?: service.name
                    val sId = targetSession?.id ?: service.widgetSessionId
                    if (sId != null) {
                        CupertinoPinLockDialog(
                            sessionName = sName,
                            onDismissRequest = { pendingSessionToUnlock = null },
                            onVerifyPin = { pin -> storage.verifySessionPin(sId, pin) },
                            onForgotPin = if (storage.hasMasterRecoveryKey()) {
                                { sessionToResetWithRecovery = Pair(sId, sName) }
                            } else null,
                            onSuccess = {
                                pendingSessionToUnlock = null
                                if (currentScreen is AppScreen.Web && targetSession != null) {
                                    webSessionViewModel.switchSession(targetSession)
                                } else {
                                    webSessionViewModel.initialize(
                                        serviceId = service.id,
                                        sessionId = sId
                                    )
                                    currentScreen = AppScreen.Web(service.id, sId)
                                }
                            },
                            isDark = isDark
                        )
                    } else {
                        pendingSessionToUnlock = null
                    }
                }

                // Master Recovery Key Reset Dialog (Forgot PIN)
                sessionToResetWithRecovery?.let { (sId, sName) ->
                    CupertinoResetWithRecoveryKeyDialog(
                        sessionName = sName,
                        onDismissRequest = { sessionToResetWithRecovery = null },
                        onVerifyRecoveryKey = { key -> storage.verifyMasterRecoveryKey(key) },
                        onRecoverySuccess = {
                            storage.removeSessionPin(sId)
                            sessionToResetWithRecovery = null
                            pendingSessionToUnlock = null
                        },
                        isDark = isDark
                    )
                }

                // Incoming Share Intent Chooser Sheet (waits until App Lock is unlocked)
                if (!isAppLocked) {
                    pendingSharePayload?.let { payload ->
                        CupertinoShareTargetSheet(
                            payload = payload,
                            services = allServices,
                            sessions = allSessions,
                            onDismissRequest = { pendingSharePayload = null },
                            onTargetSelected = { selectedService, selectedSession ->
                                storage.setOnboardingCompleted(true)
                                storage.setActiveServiceId(selectedService.id)
                                storage.setActiveSessionId(selectedSession.id)
                                webSessionViewModel.initialize(
                                    serviceId = selectedService.id,
                                    sessionId = selectedSession.id,
                                    sharedText = payload.text,
                                    sharedFiles = payload.uris
                                )
                                currentScreen = AppScreen.Web(selectedService.id, selectedSession.id)
                                pendingSharePayload = null
                            },
                            isDark = isDark
                        )
                    }
                }

                pendingChoicePrompt?.let { request ->
                    ChoicePromptDialog(
                        request = request,
                        isDark = isDark,
                        onSelect = { selected ->
                            pendingChoicePrompt = null
                            request.onResult(selected)
                        },
                        onDismiss = {
                            pendingChoicePrompt = null
                            request.onResult(null)
                        }
                    )
                }

                // Full-screen opaque App Lock Gate
                if (isAppLocked) {
                    BackHandler(enabled = true) {
                        moveTaskToBack(true)
                    }
                    CupertinoAppLockOverlay(
                        onVerifyPin = { pin -> storage.verifyAppLockPin(pin) },
                        onSuccess = { isAppLocked = false },
                        onForgotPin = if (storage.hasMasterRecoveryKey()) {
                            { showAppLockResetWithRecovery = true }
                        } else null,
                        suppressAutoBiometric = showAppLockResetWithRecovery,
                        isDark = isDark
                    )

                    if (showAppLockResetWithRecovery) {
                        CupertinoResetWithRecoveryKeyDialog(
                            sessionName = "ColAI App Lock",
                            onDismissRequest = { showAppLockResetWithRecovery = false },
                            onVerifyRecoveryKey = { key -> storage.verifyMasterRecoveryKey(key) },
                            onRecoverySuccess = {
                                storage.removeAppLockPin()
                                showAppLockResetWithRecovery = false
                                isAppLocked = false
                            },
                            isDark = isDark
                        )
                    }
                }

            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_APP_LOCKED, isAppLocked)
    }

    override fun onStart() {
        super.onStart()
        AppLockGuard.clear()
        val storage = EncryptedStorage.getInstance(applicationContext)
        if (storage.isAppLockEnabled() && lastBackgroundedAtMs > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - lastBackgroundedAtMs
            if (elapsed >= storage.getAppLockTimeoutMs()) {
                isAppLocked = true
            }
        }
        lastBackgroundedAtMs = 0L
    }

    override fun onStop() {
        super.onStop()
        val storage = EncryptedStorage.getInstance(applicationContext)
        if (!isChangingConfigurations && !AppLockGuard.consumeSuppression() && storage.isAppLockEnabled()) {
            lastBackgroundedAtMs = SystemClock.elapsedRealtime()
        }
    }

    companion object {
        private const val STATE_APP_LOCKED = "colai_state_app_locked"
    }

    override fun onPause() {
        super.onPause()
        com.ujwal.colai.core.support.SupportStateManager.onAppPaused()
    }

    override fun onResume() {
        super.onResume()
        org.mozilla.geckoview.WebAuthnTokenManager.setHostActivity(this)
        com.ujwal.colai.core.support.SupportStateManager.onAppResumed()
    }

    override fun onDestroy() {
        org.mozilla.geckoview.WebAuthnTokenManager.clearHostActivity(this)
        super.onDestroy()
        pendingChoicePrompt?.let { stale ->
            runCatching { stale.onResult(null) }
        }
        pendingChoicePrompt = null
        GeckoPromptDelegateRegistry.unregister()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            val uris = when (intent.action) {
                Intent.ACTION_SEND -> {
                    val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    if (uri != null) listOf(uri) else emptyList()
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    val list: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                    }
                    list ?: emptyList()
                }
                else -> emptyList()
            }

            val safeUris = copyIncomingUrisToCache(uris)
            if (safeUris.isNotEmpty()) {
                try {
                    val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    val firstUri = safeUris.first()
                    val contentUri = if (firstUri.scheme == "file") {
                        val file = File(firstUri.path ?: "")
                        FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                    } else firstUri

                    val clip = android.content.ClipData.newUri(contentResolver, "Shared Image", contentUri)
                    grantUriPermission(packageName, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipboard?.setPrimaryClip(clip)
                } catch (e: Exception) {
                    Log.w("MainActivity", "Could not copy shared image to clipboard", e)
                }
            }
            if (!text.isNullOrBlank() || safeUris.isNotEmpty()) {
                pendingSharePayload = SharedPayload(text = text, uris = safeUris)
                return
            }
        }

        val target = DeepLinkResolver.resolveIntent(intent)
        if (target != null) {
            pendingDeepLink = target
        }
    }

    private fun copyIncomingUrisToCache(uris: List<Uri>): List<Uri> {
        if (uris.isEmpty()) return emptyList()
        val safeUris = mutableListOf<Uri>()
        val shareDir = File(cacheDir, "shared").apply { mkdirs() }

        uris.forEachIndexed { index, uri ->
            try {
                if (uri.scheme == "file") {
                    val file = File(uri.path ?: "")
                    val appDataDir = applicationInfo.dataDir
                    // Block internal app directory access from external file URIs
                    if (file.canonicalPath.startsWith(appDataDir)) {
                        Log.w("MainActivity", "Blocked attempt to access app private storage: ${file.canonicalPath}")
                        return@forEachIndexed
                    }
                    if (file.exists() && file.canRead()) {
                        safeUris.add(uri)
                        return@forEachIndexed
                    }
                }

                var fileName = "shared_${System.currentTimeMillis()}_$index.jpg"
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val colIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (colIndex != -1 && cursor.moveToFirst()) {
                        val name = cursor.getString(colIndex)
                        if (!name.isNullOrBlank()) fileName = name
                    }
                }

                val sanitizedName = File(fileName).name.replace("[/\\\\?%*:|\"<>]".toRegex(), "_").trim('.')
                val safeName = sanitizedName.ifBlank { "shared_${System.currentTimeMillis()}_$index.jpg" }
                val destFile = File(shareDir, "${System.currentTimeMillis()}_$safeName")
                contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                if (destFile.exists() && destFile.length() > 0) {
                    safeUris.add(Uri.fromFile(destFile))
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to cache incoming share URI: $uri", e)
            }
        }
        return safeUris
    }
}
