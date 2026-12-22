package com.ujwal.colai.feature.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ujwal.colai.R
import com.ujwal.colai.core.database.AppDatabase
import com.ujwal.colai.core.engine.GeckoSessionPool
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.security.BiometricAuthHelper
import com.ujwal.colai.core.security.BiometricAvailability
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.core.ui.components.CupertinoActiveBlue
import com.ujwal.colai.core.ui.components.CupertinoAlertDialog
import com.ujwal.colai.core.ui.components.CupertinoFormRow
import com.ujwal.colai.core.ui.components.CupertinoFormSection
import com.ujwal.colai.core.ui.components.CupertinoNavigationBar
import com.ujwal.colai.core.ui.components.CupertinoSetPinDialog
import com.ujwal.colai.core.ui.components.CupertinoSetupRecoveryKeyDialog
import com.ujwal.colai.core.ui.components.CupertinoSwitch
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.feature.home.ServiceCardIcon
import com.ujwal.colai.util.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private sealed interface PinEditTarget {
    data object Arena : PinEditTarget
    data class ContainerSession(val session: Session) : PinEditTarget
}

/**
 * Shared Biometric Unlock toggle section used across [AppLockScreen] and [SessionLocksScreen].
 */
@Composable
internal fun BiometricUnlockFormSection(isDarkTheme: Boolean) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val storage = remember { EncryptedStorage.getInstance(context) }

    var biometricEnabled by remember { mutableStateOf(storage.isBiometricUnlockEnabled()) }
    val biometricAvailability = remember { BiometricAuthHelper.checkAvailability(context) }
    val primaryTextColor = if (isDarkTheme) Color.White else Color.Black
    val mutedColor = ColAITheme.secondaryTextColor(isDarkTheme)

    CupertinoFormSection(
        header = "BIOMETRIC AUTHENTICATION",
        isDark = isDarkTheme
    ) {
        val biometricSubtitle = when (biometricAvailability) {
            BiometricAvailability.AVAILABLE ->
                "Unlock App Lock, sessions, and AI Arena with fingerprint or face"
            BiometricAvailability.NOT_ENROLLED ->
                "No biometrics enrolled in device Settings"
            BiometricAvailability.UNAVAILABLE ->
                "Biometric hardware unavailable on this device"
        }

        CupertinoFormRow(
            prefix = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        tint = CupertinoActiveBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Biometric Unlock",
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                            color = primaryTextColor
                        )
                        Text(
                            text = biometricSubtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = mutedColor
                        )
                    }
                }
            },
            showDivider = false,
            isDark = isDarkTheme
        ) {
            CupertinoSwitch(
                checked = biometricEnabled && biometricAvailability == BiometricAvailability.AVAILABLE,
                enabled = biometricAvailability == BiometricAvailability.AVAILABLE || biometricEnabled,
                onCheckedChange = { wantEnable ->
                    if (!wantEnable) {
                        biometricEnabled = false
                        storage.setBiometricUnlockEnabled(false)
                    } else if (biometricAvailability != BiometricAvailability.AVAILABLE) {
                        Toast.makeText(context, biometricSubtitle, Toast.LENGTH_SHORT).show()
                    } else {
                        BiometricAuthHelper.authenticate(
                            context = context,
                            title = "Enable Biometric Unlock",
                            subtitle = "Confirm your biometric to unlock ColAI locks",
                            negativeButtonText = "Cancel",
                            onSuccess = {
                                biometricEnabled = true
                                storage.setBiometricUnlockEnabled(true)
                                haptics.success()
                            },
                            onError = { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            )
        }
    }
}

/**
 * Dedicated Cupertino Settings Screen for managing Biometric Unlock,
 * Master Recovery Key, AI Arena Lock, and Container Session Locks.
 */
@Composable
fun SessionLocksScreen(
    onNavigateBack: () -> Unit,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val storage = remember { EncryptedStorage.getInstance(context) }
    val db = remember { AppDatabase.getDatabase(context) }

    val servicesFlow = remember { db.serviceDao().getAllServices() }
    val sessionsFlow = remember { db.sessionDao().getAllSessions() }

    val services by servicesFlow.collectAsState(initial = emptyList())
    val sessions by sessionsFlow.collectAsState(initial = emptyList())

    var pinStateVersion by remember { mutableIntStateOf(0) }
    var hasMasterKey by remember(pinStateVersion) { mutableStateOf(storage.hasMasterRecoveryKey()) }
    var isArenaPinLocked by remember(pinStateVersion) { mutableStateOf(storage.isArenaPinLocked()) }

    var showSetupMasterKeyDialog by remember { mutableStateOf(false) }
    var pinEditTarget by remember { mutableStateOf<PinEditTarget?>(null) }
    var sessionToClearData by remember { mutableStateOf<Session?>(null) }

    val scaffoldBg = ColAITheme.screenBackground(isDarkTheme)
    val mutedColor = ColAITheme.secondaryTextColor(isDarkTheme)
    val primaryTextColor = if (isDarkTheme) Color.White else Color.Black

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = scaffoldBg,
        topBar = {
            CupertinoNavigationBar(
                title = "Session Locks",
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
            BiometricUnlockFormSection(isDarkTheme = isDarkTheme)

            // MASTER RECOVERY KEY
            CupertinoFormSection(
                header = "SECURITY RECOVERY",
                isDark = isDarkTheme
            ) {
                CupertinoFormRow(
                    prefix = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = CupertinoActiveBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Master Recovery Key",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                                    color = primaryTextColor
                                )
                                Text(
                                    text = if (hasMasterKey) "Configured (universal lock reset)" else "Not Set (tap to configure)",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = if (hasMasterKey) Color(0xFF34C759) else Color(0xFFFF9500)
                                )
                            }
                        }
                    },
                    onClick = {
                        haptics.selection()
                        showSetupMasterKeyDialog = true
                    },
                    showDivider = false,
                    isDark = isDarkTheme
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (hasMasterKey) "Change" else "Configure",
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

            // AI ARENA (WHOLE MODE LOCK)
            CupertinoFormSection(
                header = "AI ARENA",
                isDark = isDarkTheme
            ) {
                CupertinoFormRow(
                    prefix = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .shadow(elevation = 2.dp, shape = RoundedCornerShape(8.dp))
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isDarkTheme) Color(0xFF2C2C2E) else Color.White)
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_service_arena),
                                    contentDescription = "AI Arena",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(6.dp))
                                )
                            }

                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "AI Arena",
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = primaryTextColor
                                    )
                                    if (isArenaPinLocked) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "PIN Protected",
                                            tint = CupertinoActiveBlue,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (isArenaPinLocked) "Protected with PIN" else "Unlocked",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = if (isArenaPinLocked) CupertinoActiveBlue else mutedColor
                                )
                            }
                        }
                    },
                    onClick = {
                        haptics.selection()
                        pinEditTarget = PinEditTarget.Arena
                    },
                    showDivider = false,
                    isDark = isDarkTheme
                ) {
                    IconButton(
                        onClick = {
                            haptics.impactLight()
                            pinEditTarget = PinEditTarget.Arena
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isArenaPinLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (isArenaPinLocked) "Change AI Arena PIN" else "Set AI Arena PIN",
                            tint = if (isArenaPinLocked) CupertinoActiveBlue else mutedColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // PER-SESSION LOCKS & DATA CONTROLS
            services.forEach { service ->
                val serviceSessions = sessions.filter { it.serviceId == service.id }
                if (serviceSessions.isNotEmpty()) {
                    CupertinoFormSection(
                        header = "${service.name.uppercase()} SESSIONS",
                        isDark = isDarkTheme
                    ) {
                        serviceSessions.forEachIndexed { index, session ->
                            val isLocked = remember(session.id, pinStateVersion) {
                                storage.isSessionPinLocked(session.id)
                            }

                            CupertinoFormRow(
                                prefix = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .shadow(elevation = 2.dp, shape = RoundedCornerShape(8.dp))
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isDarkTheme) Color(0xFF2C2C2E) else Color.White)
                                                .padding(4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ServiceCardIcon(
                                                service = service,
                                                isDark = isDarkTheme
                                            )
                                        }

                                        Column {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = session.accountName,
                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = primaryTextColor
                                                )
                                                if (isLocked) {
                                                    Icon(
                                                        imageVector = Icons.Default.Lock,
                                                        contentDescription = "PIN Protected",
                                                        tint = CupertinoActiveBlue,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = if (isLocked) "Protected with PIN" else "Unlocked",
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                                color = if (isLocked) CupertinoActiveBlue else mutedColor
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    haptics.selection()
                                    pinEditTarget = PinEditTarget.ContainerSession(session)
                                },
                                showDivider = index < serviceSessions.size - 1,
                                isDark = isDarkTheme
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            haptics.impactMedium()
                                            sessionToClearData = session
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CleaningServices,
                                            contentDescription = "Clear Session Data",
                                            tint = mutedColor,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            haptics.impactLight()
                                            pinEditTarget = PinEditTarget.ContainerSession(session)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                            contentDescription = if (isLocked) "Change PIN" else "Set PIN",
                                            tint = if (isLocked) CupertinoActiveBlue else mutedColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(48.dp).navigationBarsPadding())
        }
    }

    if (showSetupMasterKeyDialog) {
        CupertinoSetupRecoveryKeyDialog(
            onDismissRequest = { showSetupMasterKeyDialog = false },
            onKeySaved = { key ->
                storage.setMasterRecoveryKey(key)
                hasMasterKey = true
                pinStateVersion++
                showSetupMasterKeyDialog = false
            },
            isDark = isDarkTheme
        )
    }

    pinEditTarget?.let { target ->
        val (targetName, hasExisting) = when (target) {
            PinEditTarget.Arena -> "AI Arena" to storage.isArenaPinLocked()
            is PinEditTarget.ContainerSession -> target.session.accountName to storage.isSessionPinLocked(target.session.id)
        }
        CupertinoSetPinDialog(
            sessionName = targetName,
            hasExistingPin = hasExisting,
            onDismissRequest = { pinEditTarget = null },
            onSavePin = { newPin ->
                when (target) {
                    PinEditTarget.Arena -> storage.setArenaPin(newPin)
                    is PinEditTarget.ContainerSession -> storage.setSessionPin(target.session.id, newPin)
                }
                pinStateVersion++
                pinEditTarget = null
            },
            onVerifyCurrentPin = { inputPin ->
                when (target) {
                    PinEditTarget.Arena -> storage.verifyArenaPin(inputPin)
                    is PinEditTarget.ContainerSession -> storage.verifySessionPin(target.session.id, inputPin)
                }
            },
            onVerifyRecoveryKey = { inputKey ->
                storage.verifyMasterRecoveryKey(inputKey)
            },
            isDark = isDarkTheme
        )
    }

    sessionToClearData?.let { session ->
        CupertinoAlertDialog(
            onDismissRequest = { sessionToClearData = null },
            title = "Clear Data for \"${session.accountName}\"?",
            message = "This will erase cookies, cache, and local storage for this container only. Other accounts remain untouched.",
            confirmTitle = "Clear Data",
            cancelTitle = "Cancel",
            isDestructive = true,
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    GeckoSessionPool.getInstance().clearContainerStorage(session.id)
                    storage.clearSessionState(session.id)
                }
                sessionToClearData = null
            },
            isDark = isDarkTheme
        )
    }
}
