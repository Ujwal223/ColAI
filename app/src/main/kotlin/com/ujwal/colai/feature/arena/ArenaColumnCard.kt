package com.ujwal.colai.feature.arena

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.ui.components.CupertinoActiveBlue
import com.ujwal.colai.core.ui.components.CupertinoActivityIndicator
import com.ujwal.colai.core.ui.theme.AmberWarning
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.core.ui.theme.CrimsonError
import com.ujwal.colai.core.ui.theme.EmeraldSuccess
import com.ujwal.colai.feature.home.ServiceIcon
import com.ujwal.colai.util.rememberHaptics
import kotlinx.coroutines.delay

@Immutable
internal data class ArenaPalette(
    val canvasBg: Color,
    val columnBg: Color,
    val columnBorder: Color,
    val divider: Color,
    val primaryText: Color,
    val mutedText: Color,
    val ambientGlow: Color,
    val orbRingBg: Color,
    val orbRingBorder: Color,
    val userBubbleBg: Color,
    val userBubbleBorder: Color,
    val userBubbleText: Color,
    val assistantBubbleBg: Color,
    val assistantBubbleBorder: Color,
    val typingDotColor: Color,
    val bentoStart: Color,
    val bentoEnd: Color,
    val bentoBorder: Color,
    val composerBg: Color,
    val composerBorder: Color,
    val composerPlusBg: Color,
    val sendBg: Color,
    val sendIcon: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val pillBg: Color,
    val pillSelectedBg: Color
)

@Composable
internal fun rememberArenaPalette(isDark: Boolean): ArenaPalette {
    val isHighContrast = ColAITheme.isHighContrast
    return remember(isDark, isHighContrast) {
        if (isDark) {
            ArenaPalette(
                canvasBg = if (isHighContrast) Color.Black else Color(0xFF111215),
                columnBg = if (isHighContrast) Color(0xFF0A0A0D) else Color(0xFF16171B),
                columnBorder = if (isHighContrast) Color(0x55FFFFFF) else Color(0x1CFFFFFF),
                divider = if (isHighContrast) Color(0x38FFFFFF) else Color(0x14FFFFFF),
                primaryText = Color(0xFFF5F5F7),
                mutedText = if (isHighContrast) Color(0xFFC7C7CC) else Color(0xFF9899A2),
                ambientGlow = Color(0xFF2D3140),
                orbRingBg = Color(0xFF1E2027),
                orbRingBorder = Color(0x2EFFFFFF),
                userBubbleBg = if (isHighContrast) Color(0xFF242834) else Color(0xFF2B2E38),
                userBubbleBorder = Color(0x26FFFFFF),
                userBubbleText = Color(0xFFF5F5F7),
                assistantBubbleBg = if (isHighContrast) Color(0xFF15171D) else Color(0xFF1E2027),
                assistantBubbleBorder = if (isHighContrast) Color(0x45FFFFFF) else Color(0x1DFFFFFF),
                typingDotColor = Color(0xFFE5E5EA),
                bentoStart = Color(0xFF2B2D35),
                bentoEnd = Color(0xFF191A1F),
                bentoBorder = if (isHighContrast) Color(0x48FFFFFF) else Color(0x24FFFFFF),
                composerBg = if (isHighContrast) Color(0xFF16171D) else Color(0xFF1C1E24),
                composerBorder = if (isHighContrast) Color(0x55FFFFFF) else Color(0x22FFFFFF),
                composerPlusBg = Color(0xFF292B34),
                sendBg = Color(0xFFF4F1EA),
                sendIcon = Color(0xFF141519),
                chipBg = Color(0xFF23252E),
                chipBorder = Color(0x24FFFFFF),
                pillBg = Color(0xFF1C1D23),
                pillSelectedBg = Color(0xFF282B36)
            )
        } else {
            ArenaPalette(
                canvasBg = if (isHighContrast) Color.White else Color(0xFFF4F1EA),
                columnBg = if (isHighContrast) Color.White else Color(0xFFF8F6F0),
                columnBorder = if (isHighContrast) Color(0x45000000) else Color(0x14000000),
                divider = if (isHighContrast) Color(0x2A000000) else Color(0x0E000000),
                primaryText = Color(0xFF18181B),
                mutedText = if (isHighContrast) Color(0xFF3A3A3C) else Color(0xFF6E6D68),
                ambientGlow = Color(0xFFE0DACB),
                orbRingBg = Color.White,
                orbRingBorder = Color(0x14000000),
                userBubbleBg = Color(0xFF22242C),
                userBubbleBorder = Color.Transparent,
                userBubbleText = Color.White,
                assistantBubbleBg = Color.White,
                assistantBubbleBorder = if (isHighContrast) Color(0x38000000) else Color(0x10000000),
                typingDotColor = Color(0xFF22242C),
                bentoStart = Color.White,
                bentoEnd = Color(0xFFEFEDE6),
                bentoBorder = if (isHighContrast) Color(0x38000000) else Color(0x14000000),
                composerBg = Color.White,
                composerBorder = if (isHighContrast) Color(0x45000000) else Color(0x14000000),
                composerPlusBg = Color(0xFFF1EEE6),
                sendBg = Color(0xFF22242C),
                sendIcon = Color.White,
                chipBg = Color(0xFFF0EDE5),
                chipBorder = Color(0x16000000),
                pillBg = Color(0xFFEAE6DC),
                pillSelectedBg = Color.White
            )
        }
    }
}

private data class ArenaStarterPrompt(
    val leadText: String,
    val accentText: String,
    val prompt: String,
    val icon: ImageVector,
    val tint: Color
)

private val DEFAULT_STARTERS = listOf(
    ArenaStarterPrompt(
        leadText = "Explain",
        accentText = "a concept",
        prompt = "Explain quantum computing in simple terms with a real-world analogy.",
        icon = Icons.Default.AutoAwesome,
        tint = Color(0xFF6366F1)
    ),
    ArenaStarterPrompt(
        leadText = "Write &",
        accentText = "debug code",
        prompt = "Help me design and write clean, idiomatic code for a task.",
        icon = Icons.Default.Code,
        tint = Color(0xFF10B981)
    ),
    ArenaStarterPrompt(
        leadText = "Draft &",
        accentText = "polish text",
        prompt = "Help me write a clear, concise message or summary.",
        icon = Icons.Default.EditNote,
        tint = Color(0xFFF59E0B)
    ),
    ArenaStarterPrompt(
        leadText = "Brainstorm",
        accentText = "fresh ideas",
        prompt = "Brainstorm 5 creative, practical ideas for my next project.",
        icon = Icons.Default.Lightbulb,
        tint = Color(0xFF3B82F6)
    )
)

private val USER_BUBBLE_SHAPE = RoundedCornerShape(
    topStart = 20.dp,
    topEnd = 20.dp,
    bottomStart = 20.dp,
    bottomEnd = 6.dp
)

private val ASSISTANT_BUBBLE_SHAPE = RoundedCornerShape(
    topStart = 20.dp,
    topEnd = 20.dp,
    bottomEnd = 20.dp,
    bottomStart = 6.dp
)

/**
 * Single AI provider column in Arena Mode.
 */
@Composable
fun ArenaColumnCard(
    column: ArenaColumnState,
    isDark: Boolean,
    isLiveViewEnabled: Boolean = false,
    onToggleEnabled: () -> Unit,
    onSelectSession: (Session) -> Unit,
    onOpenLiveView: () -> Unit,
    onRefresh: () -> Unit,
    onTriggerAction: (ArenaAction) -> Unit = {},
    onStarterPrompt: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = rememberHaptics()
    val listState = rememberLazyListState()
    val palette = rememberArenaPalette(isDark)
    val isHighContrast = ColAITheme.isHighContrast

    // Auto-scroll to latest token while streaming
    LaunchedEffect(column.messages.size, column.messages.lastOrNull()?.content?.length) {
        if (column.messages.isNotEmpty()) {
            listState.scrollToItem(column.messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.columnBg)
            .border(
                width = if (isHighContrast) 1.25.dp else 0.75.dp,
                color = palette.columnBorder,
                shape = RoundedCornerShape(24.dp)
            )
            .alpha(if (column.isEnabled) 1f else 0.52f)
    ) {
        ArenaColumnHeader(
            column = column,
            palette = palette,
            isDark = isDark,
            isLiveViewEnabled = isLiveViewEnabled,
            onOpenLiveView = {
                haptics.selection()
                onOpenLiveView()
            },
            onToggleEnabled = {
                haptics.selection()
                onToggleEnabled()
            }
        )

        HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

        if (column.status == ArenaColumnStatus.NEEDS_LOGIN || column.status == ArenaColumnStatus.ERROR) {
            ArenaStatusBanner(
                column = column,
                palette = palette,
                isLiveViewEnabled = isLiveViewEnabled,
                onRefresh = onRefresh,
                onOpenLiveView = onOpenLiveView
            )
        }

        if (column.messages.isEmpty()) {
            ArenaEmptyColumnContent(
                column = column,
                palette = palette,
                isDark = isDark,
                onRefresh = onRefresh,
                onStarterPrompt = { starter ->
                    haptics.selection()
                    onStarterPrompt(starter)
                },
                modifier = Modifier.weight(1f)
            )
        } else {
            val lastAssistantId = column.messages.lastOrNull { it.role == ArenaMessageRole.ASSISTANT }?.id
            val canTriggerActions = column.isEnabled &&
                column.status != ArenaColumnStatus.STREAMING &&
                column.status != ArenaColumnStatus.DISPATCHING

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(column.messages, key = { it.id }) { msg ->
                    when (msg.role) {
                        ArenaMessageRole.USER -> UserPromptBubble(
                            text = msg.content,
                            palette = palette,
                            isDark = isDark
                        )
                        ArenaMessageRole.ASSISTANT -> AssistantResponseBubble(
                            column = column,
                            message = msg,
                            isLatestAssistant = msg.id == lastAssistantId,
                            canTriggerActions = canTriggerActions,
                            onTriggerAction = onTriggerAction,
                            palette = palette,
                            isDark = isDark
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaColumnHeader(
    column: ArenaColumnState,
    palette: ArenaPalette,
    isDark: Boolean,
    isLiveViewEnabled: Boolean,
    onOpenLiveView: () -> Unit,
    onToggleEnabled: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.orbRingBg)
                .border(0.75.dp, palette.orbRingBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            ServiceIcon(service = column.service, size = 22.dp)
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = column.service.name,
                color = palette.primaryText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (column.isEnabled) {
                    StatusDot(status = column.status)
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF636366))
                    )
                }
                Spacer(modifier = Modifier.width(5.dp))
                val sentCount = column.messages.count { it.role == ArenaMessageRole.USER }
                val maxMsgs = ArenaViewModel.getProviderLimit(column.service.id).maxMessages
                val countPart = if (sentCount > 0) " · $sentCount/$maxMsgs" else ""
                val stateText = if (column.isEnabled) "${statusLabel(column.status)}$countPart" else "Paused"
                Text(
                    text = stateText,
                    color = palette.mutedText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isLiveViewEnabled) {
            IconButton(
                onClick = onOpenLiveView,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "Open live web view",
                    tint = palette.mutedText,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Switch(
            checked = column.isEnabled,
            onCheckedChange = { onToggleEnabled() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = if (isDark) CupertinoActiveBlue else Color(0xFF22242C),
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = if (isDark) Color(0xFF343640) else Color(0xFFD5D1C8)
            ),
            modifier = Modifier.scale(0.72f)
        )
    }
}

@Composable
private fun ArenaStatusBanner(
    column: ArenaColumnState,
    palette: ArenaPalette,
    isLiveViewEnabled: Boolean,
    onRefresh: () -> Unit,
    onOpenLiveView: () -> Unit
) {
    val isLogin = column.status == ArenaColumnStatus.NEEDS_LOGIN
    val accent = if (isLogin) AmberWarning else CrimsonError

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = column.errorMessage ?: if (isLogin) "Sign in required" else "Connection error",
            color = accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onRefresh, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reload",
                    tint = palette.primaryText,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (isLiveViewEnabled) {
                Button(
                    onClick = onOpenLiveView,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text("Live View", fontSize = 11.sp, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ArenaEmptyColumnContent(
    column: ArenaColumnState,
    palette: ArenaPalette,
    isDark: Boolean,
    onRefresh: () -> Unit,
    onStarterPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        // Subtle radial glow behind the top hero emblem
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.ambientGlow.copy(alpha = if (isDark) 0.55f else 0.45f),
                            Color.Transparent
                        )
                    )
                )
        )

        if (column.status == ArenaColumnStatus.NEEDS_LOGIN) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(AmberWarning.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = column.errorMessage ?: "Verification required",
                    color = palette.primaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Sign-in is disabled in AI Arena to protect your accounts. Reload to start a fresh guest session.",
                    color = palette.mutedText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue)
                ) {
                    Text("Reload Session", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(palette.orbRingBg)
                        .border(1.dp, palette.orbRingBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    ServiceIcon(service = column.service, size = 36.dp)
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Normal,
                                color = palette.mutedText
                            )
                        ) {
                            append("Ask ${column.service.name}")
                        }
                    },
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = if (column.isEnabled) "How can I help you?" else "${column.service.name} is paused",
                    color = palette.primaryText,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                if (column.status == ArenaColumnStatus.LOADING_PAGE) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.chipBg)
                            .border(0.75.dp, palette.chipBorder, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CupertinoActivityIndicator(
                            radius = 8.dp,
                            color = palette.primaryText
                        )
                        Text(
                            text = "Connecting...",
                            color = palette.mutedText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (!column.isEnabled) {
                    Text(
                        text = "Toggle the switch above to include ${column.service.name} in your next broadcast.",
                        color = palette.mutedText,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Things you can try",
                            color = palette.mutedText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
                        )
                        for (rowIndex in DEFAULT_STARTERS.indices step 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val first = DEFAULT_STARTERS[rowIndex]
                                BentoStarterCard(
                                    starter = first,
                                    palette = palette,
                                    onClick = { onStarterPrompt(first.prompt) },
                                    modifier = Modifier.weight(1f)
                                )
                                val second = DEFAULT_STARTERS.getOrNull(rowIndex + 1)
                                if (second != null) {
                                    BentoStarterCard(
                                        starter = second,
                                        palette = palette,
                                        onClick = { onStarterPrompt(second.prompt) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoStarterCard(
    starter: ArenaStarterPrompt,
    palette: ArenaPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(palette.bentoStart, palette.bentoEnd)))
            .border(0.75.dp, palette.bentoBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(starter.tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = starter.icon,
                contentDescription = null,
                tint = starter.tint,
                modifier = Modifier.size(14.dp)
            )
        }

        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = palette.primaryText)) {
                    append(starter.leadText)
                    append("\n")
                }
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.Normal,
                        color = palette.primaryText.copy(alpha = 0.88f)
                    )
                ) {
                    append(starter.accentText)
                }
            },
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UserPromptBubble(
    text: String,
    palette: ArenaPalette,
    isDark: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Box(
            modifier = Modifier
                .padding(start = 36.dp)
                .widthIn(max = 320.dp)
                .then(
                    if (!isDark) {
                        Modifier.shadow(1.5.dp, USER_BUBBLE_SHAPE, clip = false)
                    } else {
                        Modifier
                    }
                )
                .clip(USER_BUBBLE_SHAPE)
                .background(palette.userBubbleBg)
                .then(
                    if (palette.userBubbleBorder != Color.Transparent) {
                        Modifier.border(0.75.dp, palette.userBubbleBorder, USER_BUBBLE_SHAPE)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 15.dp, vertical = 10.dp)
        ) {
            Text(
                text = text,
                color = palette.userBubbleText,
                fontSize = 14.5.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantResponseBubble(
    column: ArenaColumnState,
    message: ArenaMessage,
    isLatestAssistant: Boolean,
    canTriggerActions: Boolean,
    onTriggerAction: (ArenaAction) -> Unit,
    palette: ArenaPalette,
    isDark: Boolean
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var copiedRecently by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1400L)
            copiedRecently = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        if (message.content.isBlank() && message.isStreaming) {
            TypingDotsBubble(palette = palette, isDark = isDark)
        } else if (message.content.isNotBlank()) {
            Box(
                modifier = Modifier
                    .padding(end = 16.dp)
                    .fillMaxWidth()
                    .then(
                        if (!isDark) {
                            Modifier.shadow(1.5.dp, ASSISTANT_BUBBLE_SHAPE, clip = false)
                        } else {
                            Modifier
                        }
                    )
                    .clip(ASSISTANT_BUBBLE_SHAPE)
                    .background(palette.assistantBubbleBg)
                    .border(0.75.dp, palette.assistantBubbleBorder, ASSISTANT_BUBBLE_SHAPE)
                    .padding(horizontal = 15.dp, vertical = 12.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ArenaMarkdownText(markdown = message.content, isDark = isDark)

                    if (message.isStreaming) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(CupertinoActiveBlue)
                            )
                            Text(
                                text = "Streaming",
                                color = CupertinoActiveBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            if (isLatestAssistant && !message.isStreaming && message.actions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    message.actions.forEach { action ->
                        BridgedActionChip(
                            action = action,
                            enabled = canTriggerActions,
                            isDark = isDark,
                            onClick = {
                                haptics.selection()
                                onTriggerAction(action)
                            }
                        )
                    }
                }
            }

            if (!message.isStreaming) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ActionMiniChip(
                        icon = if (copiedRecently) Icons.Default.Check else Icons.Default.ContentCopy,
                        label = if (copiedRecently) "Copied" else "Copy",
                        palette = palette,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("ColAI Arena", message.content))
                            copiedRecently = true
                        }
                    )
                }
            }
        }

        if (!message.isStreaming && message.content.isBlank() && column.status == ArenaColumnStatus.ERROR) {
            Text(
                text = column.errorMessage ?: "No response received.",
                color = palette.mutedText,
                fontSize = 12.5.sp
            )
        }
    }
}

@Composable
private fun TypingDotsBubble(
    palette: ArenaPalette,
    isDark: Boolean
) {
    val transition = rememberInfiniteTransition(label = "ArenaTypingDots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "TypingDotPhase"
    )

    Row(
        modifier = Modifier
            .then(
                if (!isDark) {
                    Modifier.shadow(1.5.dp, ASSISTANT_BUBBLE_SHAPE, clip = false)
                } else {
                    Modifier
                }
            )
            .clip(ASSISTANT_BUBBLE_SHAPE)
            .background(palette.assistantBubbleBg)
            .border(0.75.dp, palette.assistantBubbleBorder, ASSISTANT_BUBBLE_SHAPE)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in 0..2) {
            val distance = kotlin.math.abs(phase - index).coerceAtMost(1f)
            val dotAlpha = 0.28f + 0.72f * (1f - distance)
            val dotScale = 0.85f + 0.25f * (1f - distance)
            Box(
                modifier = Modifier
                    .size(6.5.dp)
                    .scale(dotScale)
                    .clip(CircleShape)
                    .background(palette.typingDotColor.copy(alpha = dotAlpha))
            )
        }
    }
}

@Composable
private fun BridgedActionChip(
    action: ArenaAction,
    enabled: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val chipBg = if (isDark) Color(0xFF1A2333) else Color.White
    val chipBorder = CupertinoActiveBlue.copy(alpha = if (enabled) 0.45f else 0.18f)
    val labelColor = if (isDark) Color(0xFFD6E6FF) else Color(0xFF0A4DA6)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(chipBg)
            .border(0.75.dp, chipBorder, RoundedCornerShape(12.dp))
            .alpha(if (enabled) 1f else 0.48f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = action.label,
            color = labelColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = CupertinoActiveBlue,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun ActionMiniChip(
    icon: ImageVector,
    label: String,
    palette: ArenaPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.chipBg)
            .border(0.5.dp, palette.chipBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.mutedText,
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, color = palette.mutedText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StatusDot(status: ArenaColumnStatus) {
    val color = when (status) {
        ArenaColumnStatus.IDLE, ArenaColumnStatus.DONE -> EmeraldSuccess
        ArenaColumnStatus.LOADING_PAGE, ArenaColumnStatus.DISPATCHING, ArenaColumnStatus.STREAMING -> CupertinoActiveBlue
        ArenaColumnStatus.NEEDS_LOGIN -> AmberWarning
        ArenaColumnStatus.ERROR -> CrimsonError
    }
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color)
    )
}

private fun statusLabel(status: ArenaColumnStatus): String = when (status) {
    ArenaColumnStatus.IDLE -> "Ready"
    ArenaColumnStatus.LOADING_PAGE -> "Loading"
    ArenaColumnStatus.DISPATCHING -> "Sending"
    ArenaColumnStatus.STREAMING -> "Streaming"
    ArenaColumnStatus.DONE -> "Done"
    ArenaColumnStatus.NEEDS_LOGIN -> "Limit reached"
    ArenaColumnStatus.ERROR -> "Error"
}
