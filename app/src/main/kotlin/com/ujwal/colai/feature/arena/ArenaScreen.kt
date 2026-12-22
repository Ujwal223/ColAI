package com.ujwal.colai.feature.arena

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ujwal.colai.R
import com.ujwal.colai.core.ui.components.CupertinoActiveBlue
import com.ujwal.colai.core.ui.components.CupertinoActivityIndicator
import com.ujwal.colai.core.ui.components.LiquidGlassCircleButton
import com.ujwal.colai.core.ui.theme.CrimsonError
import com.ujwal.colai.core.ui.theme.EmeraldSuccess
import com.ujwal.colai.feature.home.ServiceIcon
import com.ujwal.colai.feature.webview.CupertinoOAuthPopupOverlay
import com.ujwal.colai.feature.webview.GeckoViewContainer
import com.ujwal.colai.util.rememberHaptics
import kotlinx.coroutines.launch
import kotlin.math.max

internal fun formatLoadingModelsMessage(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> "${names[0]} is still loading"
    2 -> "${names[0]} & ${names[1]} are still loading"
    else -> "${names.dropLast(1).joinToString(", ")} & ${names.last()} are still loading"
}

internal fun formatArenaPassRemaining(remainingMs: Long): String? {
    if (remainingMs <= 0L) return null
    val totalMinutes = ((remainingMs + 59_999L) / 60_000L).coerceIn(1L, 120L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours == 0L -> "${minutes}m left"
        minutes == 0L -> "${hours}h left"
        else -> "${hours}h ${minutes}m left"
    }
}

/**
 * Multi-AI Broadcast & Comparison Arena modeled after AI Fiesta:
 * - Collapsible left drawer for "+ New Chat" & recent threads
 * - Side-by-side columns on tablets/split view, swipeable pager + status chips on phones
 * - Unified bottom prompt composer with Send and Stop All
 */
@Composable
fun ArenaScreen(
    viewModel: ArenaViewModel,
    onNavigateBack: () -> Unit,
    onOpenAddService: () -> Unit = {},
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val isLiveViewEnabled = remember {
        com.ujwal.colai.core.security.EncryptedStorage.getInstance(context).isArenaLiveViewEnabled()
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600

    LaunchedEffect(Unit) {
        viewModel.initializeArena()
    }

    LaunchedEffect(uiState.livePreviewServiceId, isLiveViewEnabled) {
        if (!isLiveViewEnabled && uiState.livePreviewServiceId != null) {
            viewModel.openLivePreview(null)
        } else if (uiState.livePreviewServiceId == null) {
            viewModel.restoreBackingDisplays()
        }
    }

    BackHandler(enabled = (isLiveViewEnabled && uiState.livePreviewServiceId != null) || drawerState.isOpen) {
        when {
            isLiveViewEnabled && uiState.livePreviewServiceId != null -> viewModel.openLivePreview(null)
            drawerState.isOpen -> scope.launch { drawerState.close() }
        }
    }

    val palette = rememberArenaPalette(isDarkTheme)
    val bgColor = palette.canvasBg
    val surfaceColor = palette.composerBg
    val textColor = palette.primaryText
    val loadingModelNames = uiState.columns
        .filter { it.isEnabled && !it.hasCompletedInitialLoad && it.status == ArenaColumnStatus.LOADING_PAGE }
        .map { it.service.name }
    val handleStarterPrompt: (String) -> Unit = { starter ->
        if (loadingModelNames.isNotEmpty()) {
            viewModel.updatePromptDraft(starter)
            Toast.makeText(context, formatLoadingModelsMessage(loadingModelNames), Toast.LENGTH_SHORT).show()
        } else {
            haptics.impactMedium()
            viewModel.broadcastPrompt(starter)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ArenaDrawerContent(
                uiState = uiState,
                isDark = isDarkTheme,
                onNewChat = {
                    haptics.impactLight()
                    viewModel.startNewArenaChat()
                    scope.launch { drawerState.close() }
                },
                onSelectThread = { id ->
                    haptics.selection()
                    viewModel.selectThread(id)
                    scope.launch { drawerState.close() }
                },
                onDeleteThread = { id ->
                    haptics.impactLight()
                    viewModel.deleteThread(id)
                }
            )
        }
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = bgColor,
            topBar = {
                ArenaTopBar(
                    uiState = uiState,
                    isDark = isDarkTheme,
                    isWideScreen = isWideScreen,
                    onBack = onNavigateBack,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onToggleSplit = viewModel::toggleSplitMode,
                    onOpenModels = { viewModel.setModelPickerVisible(true) }
                )
            },
            bottomBar = {
                ArenaComposerBar(
                    draft = uiState.promptDraft,
                    isStreaming = uiState.isAnyStreaming,
                    enabledCount = uiState.columns.count { it.isEnabled },
                    loadingModelNames = loadingModelNames,
                    chatLimitWarning = uiState.chatLimitWarning,
                    isDark = isDarkTheme,
                    onDraftChange = viewModel::updatePromptDraft,
                    onNewChat = {
                        haptics.impactLight()
                        viewModel.startNewArenaChat()
                    },
                    onOpenAccounts = onNavigateBack,
                    onSend = {
                        haptics.impactMedium()
                        viewModel.broadcastPrompt()
                    },
                    onStop = {
                        haptics.impactMedium()
                        viewModel.stopAll()
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val columns = uiState.columns
                if (uiState.isInitializing && columns.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CupertinoActivityIndicator(
                            radius = 14.dp,
                            color = if (isDarkTheme) Color.White else Color.Black
                        )
                    }
                } else if (columns.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_service_arena),
                            contentDescription = "AI Arena",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No AI Providers Yet",
                            color = textColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Load the built-in AI providers or add a custom AI service to start broadcasting in Arena.",
                            color = Color(0xFF8E8E93),
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = {
                                haptics.impactMedium()
                                viewModel.seedDefaultProviders()
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load Default AI Providers", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                haptics.selection()
                                onOpenAddService()
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDarkTheme) Color(0xFF1F2128) else Color(0xFFE5E5EA)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Add Custom AI Service", color = textColor, fontWeight = FontWeight.Medium)
                        }
                    }
                } else if (isWideScreen) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        columns.forEach { col ->
                            ArenaColumnCard(
                                column = col,
                                isDark = isDarkTheme,
                                isLiveViewEnabled = isLiveViewEnabled,
                                onToggleEnabled = { viewModel.toggleColumnEnabled(col.service.id) },
                                onSelectSession = { sess -> viewModel.switchColumnSession(col.service.id, sess) },
                                onOpenLiveView = { if (isLiveViewEnabled) viewModel.openLivePreview(col.service.id) },
                                onRefresh = { viewModel.refreshColumn(col.service.id) },
                                onTriggerAction = { action -> viewModel.triggerColumnAction(col.service.id, action) },
                                onStarterPrompt = handleStarterPrompt,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else if (uiState.isSplitModePreferred) {
                    val splitColWidth = if (columns.size <= 1) {
                        (configuration.screenWidthDp.dp - 16.dp).coerceAtLeast(200.dp)
                    } else {
                        ((configuration.screenWidthDp.dp - 24.dp) / 2f).coerceAtLeast(165.dp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        columns.forEach { col ->
                            ArenaColumnCard(
                                column = col,
                                isDark = isDarkTheme,
                                isLiveViewEnabled = isLiveViewEnabled,
                                onToggleEnabled = { viewModel.toggleColumnEnabled(col.service.id) },
                                onSelectSession = { sess -> viewModel.switchColumnSession(col.service.id, sess) },
                                onOpenLiveView = { if (isLiveViewEnabled) viewModel.openLivePreview(col.service.id) },
                                onRefresh = { viewModel.refreshColumn(col.service.id) },
                                onTriggerAction = { action -> viewModel.triggerColumnAction(col.service.id, action) },
                                onStarterPrompt = handleStarterPrompt,
                                modifier = Modifier
                                    .width(splitColWidth)
                                    .fillMaxHeight()
                            )
                        }
                    }
                } else {
                    PhoneArenaPagerLayout(
                        columns = columns,
                        focusedIndex = uiState.focusedColumnIndex,
                        isDark = isDarkTheme,
                        isLiveViewEnabled = isLiveViewEnabled,
                        onFocusChanged = viewModel::setFocusedColumn,
                        onToggleEnabled = viewModel::toggleColumnEnabled,
                        onSelectSession = viewModel::switchColumnSession,
                        onOpenLiveView = { svcId -> if (isLiveViewEnabled) viewModel.openLivePreview(svcId) },
                        onRefresh = viewModel::refreshColumn,
                        onTriggerAction = viewModel::triggerColumnAction,
                        onStarterPrompt = handleStarterPrompt
                    )
                }
            }
        }
    }

    if (uiState.isModelPickerVisible) {
        ArenaModelPickerDialog(
            uiState = uiState,
            isDark = isDarkTheme,
            surfaceColor = surfaceColor,
            textColor = textColor,
            onToggleService = viewModel::toggleModelInArena,
            onDismiss = { viewModel.setModelPickerVisible(false) }
        )
    }

    val liveColumn = if (isLiveViewEnabled) {
        uiState.livePreviewServiceId?.let { id ->
            uiState.columns.firstOrNull { it.service.id == id }
        }
    } else {
        null
    }
    if (liveColumn != null) {
        LiveGeckoOverlayDialog(
            column = liveColumn,
            popupSession = uiState.livePopupGeckoSession,
            isDark = isDarkTheme,
            onDismissPopup = viewModel::dismissLivePopup,
            onClose = {
                viewModel.openLivePreview(null)
                viewModel.verifyColumnReady(liveColumn.service.id)
            }
        )
    }
}

@Composable
private fun PhoneArenaPagerLayout(
    columns: List<ArenaColumnState>,
    focusedIndex: Int,
    isDark: Boolean,
    isLiveViewEnabled: Boolean,
    onFocusChanged: (Int) -> Unit,
    onToggleEnabled: (String) -> Unit,
    onSelectSession: (String, com.ujwal.colai.core.model.Session) -> Unit,
    onOpenLiveView: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onTriggerAction: (String, ArenaAction) -> Unit,
    onStarterPrompt: (String) -> Unit
) {
    val palette = rememberArenaPalette(isDark)
    val pagerState = rememberPagerState(
        initialPage = focusedIndex.coerceIn(0, (columns.size - 1).coerceAtLeast(0)),
        pageCount = { columns.size }
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        onFocusChanged(pagerState.currentPage)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Horizontal model selector pills with live status dot
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            columns.forEachIndexed { index, col ->
                val selected = pagerState.currentPage == index
                val pillBg = if (selected) palette.pillSelectedBg else palette.pillBg
                val border = if (selected) palette.columnBorder else Color.Transparent

                Row(
                    modifier = Modifier
                        .then(
                            if (selected && !isDark) {
                                Modifier.shadow(1.5.dp, CircleShape, clip = false)
                            } else {
                                Modifier
                            }
                        )
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(0.75.dp, border, CircleShape)
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ServiceIcon(service = col.service, size = 18.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = col.service.name,
                        color = if (selected) palette.primaryText else palette.mutedText,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val dotColor = when (col.status) {
                        ArenaColumnStatus.STREAMING, ArenaColumnStatus.DISPATCHING -> CupertinoActiveBlue
                        ArenaColumnStatus.DONE, ArenaColumnStatus.IDLE -> if (col.isEnabled) EmeraldSuccess else Color(0xFF636366)
                        ArenaColumnStatus.NEEDS_LOGIN -> Color(0xFFF59E0B)
                        ArenaColumnStatus.ERROR -> CrimsonError
                        ArenaColumnStatus.LOADING_PAGE -> Color(0xFF8E8E93)
                    }
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            pageSpacing = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { pageIndex ->
            val col = columns[pageIndex]
            ArenaColumnCard(
                column = col,
                isDark = isDark,
                isLiveViewEnabled = isLiveViewEnabled,
                onToggleEnabled = { onToggleEnabled(col.service.id) },
                onSelectSession = { sess -> onSelectSession(col.service.id, sess) },
                onOpenLiveView = { onOpenLiveView(col.service.id) },
                onRefresh = { onRefresh(col.service.id) },
                onTriggerAction = { action -> onTriggerAction(col.service.id, action) },
                onStarterPrompt = onStarterPrompt
            )
        }
    }
}

@Composable
private fun ArenaTopBar(
    uiState: ArenaUiState,
    isDark: Boolean,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onOpenDrawer: () -> Unit,
    onToggleSplit: () -> Unit,
    onOpenModels: () -> Unit
) {
    val palette = rememberArenaPalette(isDark)
    val textColor = palette.primaryText
    val mutedColor = palette.mutedText

    var nowMs by remember(uiState.passExpiresAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(uiState.passExpiresAtMs) {
        while (uiState.passExpiresAtMs > nowMs) {
            kotlinx.coroutines.delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val remainingMs = max(0L, uiState.passExpiresAtMs - nowMs)
    val enabledCount = uiState.columns.count { it.isEnabled }
    val passSummary = formatArenaPassRemaining(remainingMs)
    val subtitle = buildString {
        append("$enabledCount active")
        if (passSummary != null) {
            append(" • ")
            append(passSummary)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiquidGlassCircleButton(
            onClick = onBack,
            isDarkSurface = isDark,
            size = 40.dp
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = textColor,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "AI Arena",
                color = textColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = if (passSummary != null) CupertinoActiveBlue else mutedColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isWideScreen) {
                LiquidGlassCircleButton(
                    onClick = onToggleSplit,
                    isDarkSurface = isDark,
                    size = 38.dp,
                    isHighlighted = uiState.isSplitModePreferred
                ) {
                    Icon(
                        imageVector = Icons.Default.ViewColumn,
                        contentDescription = "Toggle split view",
                        tint = if (uiState.isSplitModePreferred) CupertinoActiveBlue else textColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LiquidGlassCircleButton(
                onClick = onOpenModels,
                isDarkSurface = isDark,
                size = 38.dp
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Select models",
                    tint = textColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            LiquidGlassCircleButton(
                onClick = onOpenDrawer,
                isDarkSurface = isDark,
                size = 38.dp
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Arena History",
                    tint = textColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ArenaComposerBar(
    draft: String,
    isStreaming: Boolean,
    enabledCount: Int,
    loadingModelNames: List<String>,
    chatLimitWarning: String?,
    isDark: Boolean,
    onDraftChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenAccounts: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val context = LocalContext.current
    val palette = rememberArenaPalette(isDark)
    val isHighContrast = com.ujwal.colai.core.ui.theme.ColAITheme.isHighContrast
    val mutedColor = palette.mutedText
    val textColor = palette.primaryText

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!chatLimitWarning.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = if (isDark) 0.16f else 0.12f))
                    .border(0.75.dp, Color(0xFFF59E0B).copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = chatLimitWarning,
                    color = if (isDark) Color(0xFFFDE68A) else Color(0xFF92400E),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(CupertinoActiveBlue)
                            .clickable(onClick = onNewChat)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Start New Chat",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.composerPlusBg)
                            .clickable(onClick = onOpenAccounts)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "New Account",
                            color = textColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        val pillShape = RoundedCornerShape(28.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!isDark) {
                        Modifier.shadow(3.dp, pillShape, clip = false)
                    } else {
                        Modifier
                    }
                )
                .clip(pillShape)
                .background(palette.composerBg)
                .border(
                    width = if (isHighContrast) 1.25.dp else 0.75.dp,
                    color = palette.composerBorder,
                    shape = pillShape
                )
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.composerPlusBg)
                    .clickable(onClick = onNewChat),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Arena chat",
                    tint = textColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = if (enabledCount > 0) {
                            "Ask $enabledCount AIs..."
                        } else {
                            "Enable a model above..."
                        },
                        color = mutedColor,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    textStyle = TextStyle(
                        color = textColor,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    ),
                    maxLines = 4,
                    cursorBrush = SolidColor(CupertinoActiveBlue),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            val isLoadingModels = loadingModelNames.isNotEmpty()
            val canSend = draft.isNotBlank() && enabledCount > 0 && chatLimitWarning == null && !isLoadingModels
            val actionBg = when {
                isStreaming -> CrimsonError
                isLoadingModels || canSend -> palette.sendBg
                else -> palette.composerPlusBg
            }
            val actionIconTint = when {
                isStreaming -> Color.White
                isLoadingModels || canSend -> palette.sendIcon
                else -> mutedColor
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(actionBg)
                    .clickable(enabled = isStreaming || isLoadingModels || canSend) {
                        when {
                            isStreaming -> onStop()
                            isLoadingModels -> {
                                Toast.makeText(
                                    context,
                                    formatLoadingModelsMessage(loadingModelNames),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            else -> onSend()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    isStreaming -> Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop all",
                        tint = actionIconTint,
                        modifier = Modifier.size(16.dp)
                    )
                    isLoadingModels -> CircularProgressIndicator(
                        color = actionIconTint,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Send to Arena",
                        tint = actionIconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArenaDrawerContent(
    uiState: ArenaUiState,
    isDark: Boolean,
    onNewChat: () -> Unit,
    onSelectThread: (String) -> Unit,
    onDeleteThread: (String) -> Unit
) {
    val palette = rememberArenaPalette(isDark)
    val bg = palette.canvasBg
    val textColor = palette.primaryText

    ModalDrawerSheet(
        drawerContainerColor = bg,
        modifier = Modifier.width(270.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(16.dp)
        ) {
            Text(
                text = "AI Arena",
                color = textColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onNewChat,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("New Chat", color = Color.White, fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Chats",
                color = palette.mutedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(uiState.threads, key = { it.id }) { thread ->
                    val isSelected = thread.id == uiState.activeThreadId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) CupertinoActiveBlue.copy(alpha = 0.16f)
                                else Color.Transparent
                            )
                            .clickable { onSelectThread(thread.id) }
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = thread.title,
                            color = if (isSelected) CupertinoActiveBlue else textColor,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 6.dp)
                        )
                        IconButton(
                            onClick = { onDeleteThread(thread.id) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete chat",
                                tint = palette.mutedText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaModelPickerDialog(
    uiState: ArenaUiState,
    isDark: Boolean,
    surfaceColor: Color,
    textColor: Color,
    onToggleService: (com.ujwal.colai.core.model.AIService) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = rememberArenaPalette(isDark)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(surfaceColor)
                .border(0.75.dp, palette.columnBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Text(
                text = "Arena Models (${uiState.columns.size}/${ArenaViewModel.MAX_ARENA_COLUMNS})",
                color = textColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Choose up to ${ArenaViewModel.MAX_ARENA_COLUMNS} AI providers to broadcast simultaneously.",
                color = palette.mutedText,
                fontSize = 12.5.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            uiState.allServices.forEach { service ->
                val active = uiState.columns.any { it.service.id == service.id }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleService(service) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ServiceIcon(service = service, size = 30.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = service.name,
                        color = textColor,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (active) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = CupertinoActiveBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Done", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun LiveGeckoOverlayDialog(
    column: ArenaColumnState,
    popupSession: org.mozilla.geckoview.GeckoSession?,
    isDark: Boolean,
    onDismissPopup: () -> Unit,
    onClose: () -> Unit
) {
    val bg = if (isDark) Color(0xFF0A0A0D) else Color(0xFFFFFFFF)
    val textColor = if (isDark) Color.White else Color.Black

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ServiceIcon(service = column.service, size = 26.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${column.service.name} — Live View",
                    color = textColor,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Button(
                    onClick = onClose,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Done", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CupertinoActiveBlue.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = if (column.status == ArenaColumnStatus.NEEDS_LOGIN) {
                        "Sign-in is disabled in AI Arena to protect your accounts. Complete verification if shown, then tap Done."
                    } else {
                        "Guest Mode: Sign-in is disabled in AI Arena to protect your personal accounts."
                    },
                    color = CupertinoActiveBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            HorizontalDivider(color = if (isDark) Color(0xFF26272E) else Color(0xFFE5E5EA))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                GeckoViewContainer(
                    session = popupSession ?: column.geckoSession,
                    coverUntilFirstPaint = popupSession != null,
                    modifier = Modifier.fillMaxSize()
                )
                if (popupSession != null) {
                    CupertinoOAuthPopupOverlay(
                        isDark = isDark,
                        onDismissRequest = onDismissPopup,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        }
    }
}
