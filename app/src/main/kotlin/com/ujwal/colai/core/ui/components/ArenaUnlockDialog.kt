package com.ujwal.colai.core.ui.components

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ujwal.colai.R
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.feature.ad.AdPreloader
import com.ujwal.colai.util.rememberHaptics

/**
 * Cupertino Liquid-Glass gate dialog for AI Arena.
 *
 * Prewarms the isolated ad WebView only when the user actually opens this sheet,
 * avoiding cold-start WebView overhead for users who never enter Arena Mode.
 */
@Composable
fun ArenaUnlockDialog(
    onDismissRequest: () -> Unit,
    onWatchAdToUnlock: () -> Unit,
    isDark: Boolean = true
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val isHighContrast = ColAITheme.isHighContrast

    LaunchedEffect(Unit) {
        AdPreloader.prewarm(context)
    }

    val dialogBg = ColAITheme.cardSurface(isDark)
    val borderColor = ColAITheme.cardBorderColor(isDark)
    val textColor = ColAITheme.colorScheme.onSurface
    val mutedTextColor = ColAITheme.secondaryTextColor(isDark)
    val perkBoxBg = if (isDark) Color(0xFF1C1E24) else if (isHighContrast) Color(0xFFEBE7DD) else Color(0xFFF4F1EA)

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(dialogBg)
                    .border(if (isHighContrast) 1.25.dp else 0.5.dp, borderColor, RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_service_arena),
                            contentDescription = "AI Arena",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI Arena",
                                color = textColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "2-Hour Pro Pass",
                                color = CupertinoActiveBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        IconButton(
                            onClick = {
                                haptics.selection()
                                onDismissRequest()
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = mutedTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Send prompt to multiple AI models at once and compare live responses side-by-side.",
                        color = mutedTextColor,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(perkBoxBg)
                            .border(0.5.dp, borderColor, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        ArenaPerkLine("Zero API keys needed", textColor)
                        ArenaPerkLine("No Login Required", textColor)
                        ArenaPerkLine("Send Prompt to ChatGPT, Claude, Gemini, Meta and more! ", textColor)
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = {
                            haptics.impactMedium()
                            onWatchAdToUnlock()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CupertinoActiveBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Unlock AI Arena (20s Ad)",
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaPerkLine(text: String, textColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(CupertinoActiveBlue)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = textColor.copy(alpha = 0.8f),
            fontSize = 12.5.sp
        )
    }
}
