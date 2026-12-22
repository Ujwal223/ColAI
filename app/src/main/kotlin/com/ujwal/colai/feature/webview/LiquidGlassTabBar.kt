package com.ujwal.colai.feature.webview

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ujwal.colai.core.model.AIService
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.core.ui.components.ActionSheetAction
import com.ujwal.colai.core.ui.components.CupertinoActionSheetDialog
import com.ujwal.colai.core.ui.components.CupertinoActiveBlue
import com.ujwal.colai.core.ui.components.CupertinoAlertDialog
import com.ujwal.colai.core.ui.components.CupertinoSetPinDialog
import com.ujwal.colai.core.ui.components.LiquidGlassCircleButton
import com.ujwal.colai.core.ui.theme.ColAISprings
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.util.rememberHaptics
import kotlinx.coroutines.launch

/**
 * Floating iOS Liquid-Glass WebView top bar:
 * - Background mirrors the webpage's top canvas color without altering page elements
 * - Leading circular glass Back button and trailing circular glass Reload button
 * - Omits redundant AI provider title since providers already display branding in-page
 */
@Composable
fun CupertinoWebViewTopBar(
    canGoBack: Boolean,
    isLoading: Boolean,
    progress: Float,
    isDark: Boolean,
    activeBgColor: Color?,
    activeTextColor: Color?,
    onGoBack: () -> Unit,
    onBackToHome: () -> Unit,
    onReload: () -> Unit,
    serviceName: String = "ColAI",
    modifier: Modifier = Modifier
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }

    LaunchedEffect(isLoading) {
        if (isLoading) {
            rotation.animateTo(
                targetValue = rotation.value + 360f,
                animationSpec = tween(durationMillis = 800, easing = LinearEasing)
            )
        }
    }

    val targetBg = activeBgColor ?: (if (isDark) Color(0xFF111215) else Color(0xFFF4F1EA))
    val bgColor by rememberAnimatedAdaptiveColor(targetBg, label = "WebTopBarMirroredBg")
    val isBgDark = ThemeColorAdapter.isColorDark(bgColor)
    val iconTint = activeTextColor ?: (if (isBgDark) Color(0xFFF5F5F7) else Color(0xFF18181B))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LiquidGlassCircleButton(
                onClick = {
                    haptics.selection()
                    onBackToHome()
                },
                isDarkSurface = isBgDark,
                size = 40.dp
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            LiquidGlassCircleButton(
                onClick = {
                    haptics.selection()
                    scope.launch {
                        rotation.animateTo(
                            targetValue = rotation.value + 360f,
                            animationSpec = tween(durationMillis = 700, easing = LinearEasing)
                        )
                    }
                    onReload()
                },
                isDarkSurface = isBgDark,
                size = 40.dp
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reload",
                    tint = iconTint,
                    modifier = Modifier
                        .size(19.dp)
                        .rotate(rotation.value)
                )
            }
        }

        if (isLoading && progress in 0.01f..0.99f) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = CupertinoActiveBlue,
                trackColor = Color.Transparent
            )
        }
    }
}

/**
 * Floating iOS Liquid-Glass Session Bottom Bar:
 * - Outer backdrop mirrors the webpage's bottom background color cleanly
 * - Centered floating glass capsule containing session pills and trailing "+" action
 * - Active session renders as a high-contrast solid pill; inactive tabs sit in subtle glass wells
 * - Preserves tap-to-switch, long-press action sheet, PIN lock indicator, and Add Session flow
 */
@Composable
fun CupertinoSessionBottomBar(
    service: AIService?,
    activeSession: Session?,
    sessions: List<Session>,
    isDark: Boolean,
    activeBgColor: Color?,
    activePrimaryColor: Color?,
    activeTextColor: Color?,
    onSelectSession: (Session) -> Unit,
    onAddSession: (String) -> Unit,
    onDeleteSession: (Session) -> Unit,
    onClearSessionData: ((Session) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val storage = remember { EncryptedStorage.getInstance(context) }

    var showAddDialog by remember { mutableStateOf(false) }
    var sessionForActions by remember { mutableStateOf<Session?>(null) }
    var sessionForPin by remember { mutableStateOf<Session?>(null) }
    var sessionToClearData by remember { mutableStateOf<Session?>(null) }
    var newAccountNameInput by remember { mutableStateOf("") }

    val targetBarBg = activeBgColor ?: (if (isDark) Color(0xFF111215) else Color(0xFFF4F1EA))
    val barBg by rememberAnimatedAdaptiveColor(targetBarBg, label = "WebBottomBarMirroredBg")
    val isBarDark = ThemeColorAdapter.isColorDark(barBg)
    val isHighContrast = ColAITheme.isHighContrast

    val capsuleBg = if (isBarDark) {
        if (isHighContrast) Color(0xFF121318) else Color(0xDF18191D)
    } else {
        if (isHighContrast) Color(0xFFFFFFFF) else Color(0xEAF7F5EF)
    }

    val capsuleBorder = if (isBarDark) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isHighContrast) 0.55f else 0.36f),
                Color.White.copy(alpha = if (isHighContrast) 0.25f else 0.10f),
                Color.White.copy(alpha = if (isHighContrast) 0.38f else 0.18f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                if (isHighContrast) Color(0x55000000) else Color.White.copy(alpha = 0.92f),
                if (isHighContrast) Color(0x45000000) else Color.Black.copy(alpha = 0.12f)
            )
        )
    }

    val capsuleSizeSpec = remember {
        spring<IntSize>(
            dampingRatio = ColAISprings.Fluid.dampingRatio,
            stiffness = ColAISprings.Fluid.stiffness
        )
    }
    val pillColorSpec = remember {
        spring<Color>(
            dampingRatio = ColAISprings.Snappy.dampingRatio,
            stiffness = ColAISprings.Snappy.stiffness
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(barBg)
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .animateContentSize(animationSpec = capsuleSizeSpec)
                .shadow(
                    elevation = if (isBarDark) 16.dp else 10.dp,
                    shape = CircleShape,
                    spotColor = Color.Black.copy(alpha = if (isBarDark) 0.45f else 0.16f),
                    ambientColor = Color.Black.copy(alpha = 0.20f)
                )
                .clip(CircleShape)
                .background(capsuleBg)
                .border(
                    width = if (isHighContrast) 1.25.dp else 0.85.dp,
                    brush = capsuleBorder,
                    shape = CircleShape
                )
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sessions.forEach { session ->
                    val isActive = session.id == activeSession?.id
                    val isLocked = remember(session.id, sessionForPin) {
                        storage.isSessionPinLocked(session.id)
                    }

                    val targetPillBg = when {
                        isActive && isBarDark -> Color(0xFFF6F6F8)
                        isActive -> Color(0xFF1C1D22)
                        isBarDark -> if (isHighContrast) Color(0x2EFFFFFF) else Color(0x1CFFFFFF)
                        else -> if (isHighContrast) Color(0x1A000000) else Color(0x0E000000)
                    }
                    val pillBorder = when {
                        isActive -> null
                        isBarDark -> Color.White.copy(alpha = if (isHighContrast) 0.36f else 0.16f)
                        else -> Color.Black.copy(alpha = if (isHighContrast) 0.35f else 0.12f)
                    }
                    val targetPillContentColor = when {
                        isActive && isBarDark -> Color(0xFF141519)
                        isActive -> Color.White
                        isBarDark -> Color(0xFFE5E5EA)
                        else -> Color(0xFF18181B)
                    }
                    val pillBg by animateColorAsState(
                        targetValue = targetPillBg,
                        animationSpec = pillColorSpec,
                        label = "SessionPillBg"
                    )
                    val pillContentColor by animateColorAsState(
                        targetValue = targetPillContentColor,
                        animationSpec = pillColorSpec,
                        label = "SessionPillContent"
                    )

                    Box(
                        modifier = Modifier
                            .animateContentSize(animationSpec = capsuleSizeSpec)
                            .clip(CircleShape)
                            .then(
                                if (pillBorder != null) {
                                    Modifier.border(width = 0.75.dp, color = pillBorder, shape = CircleShape)
                                } else Modifier
                            )
                            .background(pillBg)
                            .pointerInput(session.id) {
                                detectTapGestures(
                                    onTap = {
                                        haptics.selection()
                                        onSelectSession(session)
                                    },
                                    onLongPress = {
                                        haptics.impactMedium()
                                        sessionForActions = session
                                    }
                                )
                            }
                            .padding(
                                horizontal = if (isActive) 15.dp else 13.dp,
                                vertical = 9.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isLocked) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "PIN Locked",
                                    tint = pillContentColor.copy(alpha = if (isActive) 0.9f else 0.75f),
                                    modifier = Modifier.size(13.dp)
                                )
                            } else if (isActive) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = pillContentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = session.accountName,
                                style = TextStyle(
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = pillContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Trailing Add Session circular button inside the capsule
            val addBg = if (isBarDark) {
                if (isHighContrast) Color(0x32FFFFFF) else Color(0x22FFFFFF)
            } else {
                if (isHighContrast) Color(0x1E000000) else Color(0x10000000)
            }
            val addBorder = if (isBarDark) {
                Color.White.copy(alpha = if (isHighContrast) 0.42f else 0.22f)
            } else {
                Color.Black.copy(alpha = if (isHighContrast) 0.35f else 0.14f)
            }
            val addTint = if (isBarDark) Color(0xFFF5F5F7) else Color(0xFF18181B)

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(addBg)
                    .border(0.75.dp, addBorder, CircleShape)
                    .clickable {
                        haptics.impactLight()
                        newAccountNameInput = ""
                        showAddDialog = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Session",
                    tint = addTint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }

    // Add Session Cupertino AlertDialog
    if (showAddDialog) {
        CupertinoAlertDialog(
            onDismissRequest = {
                showAddDialog = false
                newAccountNameInput = ""
            },
            title = "New Account Session",
            confirmTitle = "Create",
            cancelTitle = "Cancel",
            onConfirm = {
                val trimmed = newAccountNameInput.trim()
                if (trimmed.isNotBlank()) {
                    onAddSession(trimmed)
                    showAddDialog = false
                    newAccountNameInput = ""
                }
            },
            isDark = isDark,
            content = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isDark) Color(0xFF1C1C1E) else Color(0xFFE5E5EA))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (newAccountNameInput.isEmpty()) {
                        Text(
                            text = "Account Name (e.g. Work, Personal)",
                            style = TextStyle(fontSize = 13.sp, color = Color(0xFF8E8E93))
                        )
                    }
                    BasicTextField(
                        value = newAccountNameInput,
                        onValueChange = { newAccountNameInput = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = if (isDark) Color.White else Color.Black,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        cursorBrush = SolidColor(CupertinoActiveBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        )
    }

    // Session Long-Press Cupertino Action Sheet
    sessionForActions?.let { session ->
        val isLocked = storage.isSessionPinLocked(session.id)
        val actions = buildList {
            add(
                ActionSheetAction(
                    title = if (isLocked) "Manage / Remove PIN Lock" else "Add PIN Lock",
                    onClick = {
                        sessionForActions = null
                        sessionForPin = session
                    }
                )
            )
            add(
                ActionSheetAction(
                    title = "Clear Cookies & Storage",
                    isDestructive = true,
                    onClick = {
                        sessionForActions = null
                        sessionToClearData = session
                    }
                )
            )
            if (sessions.size > 1) {
                add(
                    ActionSheetAction(
                        title = "Delete Account Session",
                        isDestructive = true,
                        onClick = {
                            sessionForActions = null
                            onDeleteSession(session)
                        }
                    )
                )
            }
        }

        CupertinoActionSheetDialog(
            onDismissRequest = { sessionForActions = null },
            title = "Account: ${session.accountName}",
            message = "Manage security lock, storage isolation, and account state",
            actions = actions,
            isDark = isDark
        )
    }

    // Clear Session Data Confirmation Alert
    sessionToClearData?.let { session ->
        CupertinoAlertDialog(
            onDismissRequest = { sessionToClearData = null },
            title = "Clear Account Data?",
            message = "This will wipe all cookies, cached files, and local storage for \"${session.accountName}\". Other accounts will remain completely untouched.",
            confirmTitle = "Clear Data",
            cancelTitle = "Cancel",
            isDestructive = true,
            onConfirm = {
                onClearSessionData?.invoke(session)
                sessionToClearData = null
            },
            isDark = isDark
        )
    }

    // Set/Change PIN Dialog
    sessionForPin?.let { targetSession ->
        CupertinoSetPinDialog(
            sessionName = targetSession.accountName,
            hasExistingPin = storage.isSessionPinLocked(targetSession.id),
            onDismissRequest = { sessionForPin = null },
            onSavePin = { pin ->
                if (pin != null) {
                    storage.setSessionPin(targetSession.id, pin)
                } else {
                    storage.removeSessionPin(targetSession.id)
                }
                sessionForPin = null
            },
            onVerifyCurrentPin = { pin -> storage.verifySessionPin(targetSession.id, pin) },
            onVerifyRecoveryKey = { key -> storage.verifyMasterRecoveryKey(key) },
            isDark = isDark
        )
    }
}
