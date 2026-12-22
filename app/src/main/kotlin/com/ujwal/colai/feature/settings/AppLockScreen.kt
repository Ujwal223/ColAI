package com.ujwal.colai.feature.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.core.ui.components.ActionSheetAction
import com.ujwal.colai.core.ui.components.CupertinoActionSheetDialog
import com.ujwal.colai.core.ui.components.CupertinoActiveBlue
import com.ujwal.colai.core.ui.components.CupertinoFormRow
import com.ujwal.colai.core.ui.components.CupertinoFormSection
import com.ujwal.colai.core.ui.components.CupertinoNavigationBar
import com.ujwal.colai.core.ui.components.CupertinoSetPinDialog
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.util.rememberHaptics

/**
 * Dedicated Cupertino Settings screen for configuring whole-app lock,
 * auto-lock timeout, and biometric unlock.
 */
@Composable
fun AppLockScreen(
    onNavigateBack: () -> Unit,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val storage = remember { EncryptedStorage.getInstance(context) }

    var pinStateVersion by remember { mutableIntStateOf(0) }
    var isAppLockEnabled by remember(pinStateVersion) { mutableStateOf(storage.isAppLockEnabled()) }
    var appLockTimeoutMs by remember(pinStateVersion) { mutableStateOf(storage.getAppLockTimeoutMs()) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showTimeoutSheet by remember { mutableStateOf(false) }

    val scaffoldBg = ColAITheme.screenBackground(isDarkTheme)
    val mutedColor = ColAITheme.secondaryTextColor(isDarkTheme)
    val primaryTextColor = if (isDarkTheme) Color.White else Color.Black

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = scaffoldBg,
        topBar = {
            CupertinoNavigationBar(
                title = "App Lock",
                leading = {
                    IconButton(
                        onClick = {
                            haptics.selection()
                            onNavigateBack()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = primaryTextColor
                        )
                    }
                },
                textColor = primaryTextColor
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            CupertinoFormSection(
                header = "APP LOCK",
                footer = "Require authentication when launching ColAI or returning from the background.",
                isDark = isDarkTheme
            ) {
                CupertinoFormRow(
                    prefix = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhonelinkLock,
                                contentDescription = null,
                                tint = CupertinoActiveBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "App Lock",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                                    color = primaryTextColor
                                )
                                Text(
                                    text = if (isAppLockEnabled) "Protected with PIN" else "Off (tap to configure)",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = if (isAppLockEnabled) CupertinoActiveBlue else mutedColor
                                )
                            }
                        }
                    },
                    onClick = {
                        haptics.selection()
                        showPinDialog = true
                    },
                    showDivider = isAppLockEnabled,
                    isDark = isDarkTheme
                ) {
                    Icon(
                        imageVector = if (isAppLockEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (isAppLockEnabled) "Change App Lock PIN" else "Set App Lock PIN",
                        tint = if (isAppLockEnabled) CupertinoActiveBlue else mutedColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (isAppLockEnabled) {
                    CupertinoFormRow(
                        prefix = {
                            Text(
                                text = "Auto-Lock Delay",
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                                color = primaryTextColor
                            )
                        },
                        onClick = {
                            haptics.selection()
                            showTimeoutSheet = true
                        },
                        showDivider = false,
                        isDark = isDarkTheme
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = formatTimeoutLabel(appLockTimeoutMs),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                color = CupertinoActiveBlue
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = mutedColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            BiometricUnlockFormSection(isDarkTheme = isDarkTheme)

            Spacer(modifier = Modifier.height(48.dp).navigationBarsPadding())
        }
    }

    if (showTimeoutSheet) {
        val options = listOf(
            EncryptedStorage.APP_LOCK_TIMEOUT_IMMEDIATE_MS to "Immediately",
            EncryptedStorage.APP_LOCK_TIMEOUT_1M_MS to "After 1 minute",
            EncryptedStorage.APP_LOCK_TIMEOUT_5M_MS to "After 5 minutes"
        )
        CupertinoActionSheetDialog(
            onDismissRequest = { showTimeoutSheet = false },
            title = "Auto-Lock Delay",
            message = "Choose how soon App Lock engages after leaving ColAI",
            actions = options.map { (timeoutMs, label) ->
                ActionSheetAction(
                    title = label,
                    isDefault = appLockTimeoutMs == timeoutMs,
                    onClick = {
                        storage.setAppLockTimeoutMs(timeoutMs)
                        appLockTimeoutMs = timeoutMs
                        pinStateVersion++
                    }
                )
            },
            isDark = isDarkTheme
        )
    }

    if (showPinDialog) {
        CupertinoSetPinDialog(
            sessionName = "ColAI App Lock",
            hasExistingPin = storage.isAppLockEnabled(),
            onDismissRequest = { showPinDialog = false },
            onSavePin = { newPin ->
                storage.setAppLockPin(newPin)
                pinStateVersion++
                showPinDialog = false
            },
            onVerifyCurrentPin = { inputPin -> storage.verifyAppLockPin(inputPin) },
            onVerifyRecoveryKey = { inputKey -> storage.verifyMasterRecoveryKey(inputKey) },
            isDark = isDarkTheme
        )
    }
}

private fun formatTimeoutLabel(timeoutMs: Long): String {
    return when {
        timeoutMs <= 0L -> "Immediately"
        timeoutMs == EncryptedStorage.APP_LOCK_TIMEOUT_1M_MS -> "After 1 min"
        timeoutMs == EncryptedStorage.APP_LOCK_TIMEOUT_5M_MS -> "After 5 min"
        else -> "${timeoutMs / 60_000L} min"
    }
}
