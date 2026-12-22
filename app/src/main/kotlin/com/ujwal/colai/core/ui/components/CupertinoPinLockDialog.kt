package com.ujwal.colai.core.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ujwal.colai.core.security.BiometricAuthHelper
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.util.rememberHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val IOS_KEYPAD_LETTERS = mapOf(
    "1" to "",
    "2" to "ABC",
    "3" to "DEF",
    "4" to "GHI",
    "5" to "JKL",
    "6" to "MNO",
    "7" to "PQRS",
    "8" to "TUV",
    "9" to "WXYZ",
    "0" to ""
)

private class PinLockController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val haptics: com.ujwal.colai.util.Haptics,
    private val biometricTitle: String,
    private val biometricSubtitle: String,
    private val onVerifyPin: (String) -> Boolean,
    private val onSuccess: () -> Unit,
    val biometricReady: Boolean
) {
    var enteredPin by mutableStateOf("")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    val shakeOffset = Animatable(0f)

    fun launchBiometricPrompt() {
        if (!biometricReady) return
        BiometricAuthHelper.authenticate(
            context = context,
            title = biometricTitle,
            subtitle = biometricSubtitle,
            negativeButtonText = "Use Passcode",
            onSuccess = {
                haptics.impactMedium()
                onSuccess()
            },
            onError = { msg -> errorMessage = msg },
            onFailed = {
                haptics.error()
                errorMessage = "Biometric not recognized. Try again or enter passcode."
            }
        )
    }

    fun pressDigit(digit: String, wrongPinMessage: String) {
        if (enteredPin.length >= 4) return
        haptics.selection()
        val next = enteredPin + digit
        enteredPin = next
        errorMessage = null
        if (next.length == 4) {
            if (onVerifyPin(next)) {
                haptics.impactMedium()
                onSuccess()
            } else {
                haptics.error()
                errorMessage = wrongPinMessage
                scope.launch {
                    shakeOffset.animateTo(20f, tween(50))
                    shakeOffset.animateTo(-20f, tween(50))
                    shakeOffset.animateTo(15f, tween(50))
                    shakeOffset.animateTo(-15f, tween(50))
                    shakeOffset.animateTo(0f, tween(50))
                    enteredPin = ""
                }
            }
        }
    }

    fun pressBackspace() {
        if (enteredPin.isNotEmpty()) {
            haptics.selection()
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }
}

@Composable
private fun rememberPinLockController(
    biometricTitle: String,
    biometricSubtitle: String,
    onVerifyPin: (String) -> Boolean,
    onSuccess: () -> Unit,
    allowBiometric: Boolean,
    autoPromptBiometric: Boolean
): PinLockController {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val storage = remember { EncryptedStorage.getInstance(context) }

    val biometricReady = remember(allowBiometric) {
        allowBiometric &&
            storage.isBiometricUnlockEnabled() &&
            BiometricAuthHelper.isBiometricAvailable(context)
    }

    val controller = remember(biometricTitle, biometricSubtitle, biometricReady) {
        PinLockController(
            context = context,
            scope = scope,
            haptics = haptics,
            biometricTitle = biometricTitle,
            biometricSubtitle = biometricSubtitle,
            onVerifyPin = onVerifyPin,
            onSuccess = onSuccess,
            biometricReady = biometricReady
        )
    }

    LaunchedEffect(biometricReady, autoPromptBiometric) {
        if (biometricReady && autoPromptBiometric) {
            controller.launchBiometricPrompt()
        }
    }

    return controller
}

/**
 * Compact Cupertino 4-digit PIN & optional Biometric authentication dialog for isolated sessions and AI Arena.
 */
@Composable
fun CupertinoPinLockDialog(
    sessionName: String,
    onDismissRequest: () -> Unit,
    onVerifyPin: (String) -> Boolean,
    onSuccess: () -> Unit,
    onForgotPin: (() -> Unit)? = null,
    allowBiometric: Boolean = true,
    isDark: Boolean = true
) {
    val haptics = rememberHaptics()
    val isHighContrast = ColAITheme.isHighContrast
    val cardBg = if (isDark) {
        if (isHighContrast) Color(0xFF0E1014) else Color(0xFF16171B)
    } else {
        if (isHighContrast) Color(0xFFFFFFFF) else Color(0xFFFAF8F3)
    }
    val cardBorder = ColAITheme.cardBorderColor(isDark)
    val textColor = if (isDark) Color.White else Color.Black
    val mutedColor = ColAITheme.secondaryTextColor(isDark)
    val keyBg = if (isDark) {
        if (isHighContrast) Color(0x38FFFFFF) else Color(0x28FFFFFF)
    } else {
        if (isHighContrast) Color(0x22000000) else Color(0x14000000)
    }

    val controller = rememberPinLockController(
        biometricTitle = "Unlock \"$sessionName\"",
        biometricSubtitle = "Authenticate with biometrics to continue",
        onVerifyPin = onVerifyPin,
        onSuccess = onSuccess,
        allowBiometric = allowBiometric,
        autoPromptBiometric = allowBiometric
    )

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .offset { IntOffset(controller.shakeOffset.value.roundToInt(), 0) }
                    .clip(RoundedCornerShape(24.dp))
                    .background(cardBg)
                    .border(
                        BorderStroke(if (isHighContrast) 1.25.dp else 0.75.dp, cardBorder),
                        RoundedCornerShape(24.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(vertical = 24.dp, horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(CupertinoActiveBlue.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Session Locked",
                            tint = CupertinoActiveBlue,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Unlock \"$sessionName\"",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = textColor,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = controller.errorMessage ?: "Enter 4-digit PIN",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = if (controller.errorMessage != null) Color(0xFFFF453A) else mutedColor,
                            textAlign = TextAlign.Center
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        repeat(4) { index ->
                            val isFilled = index < controller.enteredPin.length
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isFilled) CupertinoActiveBlue
                                        else if (isDark) Color(if (isHighContrast) 0x55FFFFFF else 0x33FFFFFF)
                                        else Color(if (isHighContrast) 0x40000000 else 0x22000000)
                                    )
                            )
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        val rows = listOf(
                            listOf("1", "2", "3"),
                            listOf("4", "5", "6"),
                            listOf("7", "8", "9"),
                            listOf("cancel", "0", "delete")
                        )

                        rows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                row.forEach { key ->
                                    when (key) {
                                        "cancel" -> {
                                            Box(
                                                modifier = Modifier
                                                    .size(62.dp)
                                                    .clickable {
                                                        haptics.selection()
                                                        onDismissRequest()
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Cancel",
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = CupertinoActiveBlue
                                                )
                                            }
                                        }
                                        "delete" -> {
                                            Box(
                                                modifier = Modifier
                                                    .size(62.dp)
                                                    .clip(CircleShape)
                                                    .clickable { controller.pressBackspace() },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "⌫",
                                                    style = MaterialTheme.typography.titleLarge.copy(
                                                        fontSize = 20.sp,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = textColor.copy(alpha = 0.8f)
                                                )
                                            }
                                        }
                                        else -> {
                                            Box(
                                                modifier = Modifier
                                                    .size(62.dp)
                                                    .clip(CircleShape)
                                                    .background(keyBg)
                                                    .clickable {
                                                        controller.pressDigit(key, "Incorrect PIN, try again")
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = key,
                                                    style = MaterialTheme.typography.headlineMedium.copy(
                                                        fontSize = 24.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = textColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (controller.biometricReady) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CupertinoActiveBlue.copy(alpha = 0.12f))
                                .clickable {
                                    haptics.selection()
                                    controller.launchBiometricPrompt()
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = CupertinoActiveBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Unlock with Biometrics",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = CupertinoActiveBlue
                            )
                        }
                    }

                    if (onForgotPin != null) {
                        TextButton(
                            onClick = {
                                haptics.selection()
                                onForgotPin()
                            }
                        ) {
                            Text(
                                text = "Forgot PIN?",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                color = CupertinoActiveBlue
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen Apple-style Passcode Lock Screen for App Lock, visually distinct from the compact
 * modal dialog used for individual sessions, featuring large circular keys with T9 letters and
 * hollow-to-filled passcode indicators.
 */
@Composable
fun CupertinoAppLockOverlay(
    onVerifyPin: (String) -> Boolean,
    onSuccess: () -> Unit,
    onForgotPin: (() -> Unit)? = null,
    suppressAutoBiometric: Boolean = false,
    isDark: Boolean = true
) {
    val haptics = rememberHaptics()
    val isHighContrast = ColAITheme.isHighContrast
    val screenBg = ColAITheme.screenBackground(isDark)
    val textColor = if (isDark) Color.White else Color.Black
    val mutedColor = ColAITheme.secondaryTextColor(isDark)

    val configuration = LocalConfiguration.current
    val keySize = if (configuration.screenWidthDp < 360) 68.dp else 78.dp
    val keySpacingH = if (configuration.screenWidthDp < 360) 18.dp else 24.dp
    val keySpacingV = if (configuration.screenHeightDp < 700) 12.dp else 18.dp

    val keyBg = if (isDark) {
        if (isHighContrast) Color(0x36FFFFFF) else Color(0x22FFFFFF)
    } else {
        if (isHighContrast) Color(0x20000000) else Color(0x12000000)
    }
    val keyBorder = if (isHighContrast) ColAITheme.cardBorderColor(isDark) else Color.Transparent

    val controller = rememberPinLockController(
        biometricTitle = "Unlock ColAI",
        biometricSubtitle = "Use your fingerprint or face to access ColAI",
        onVerifyPin = onVerifyPin,
        onSuccess = onSuccess,
        allowBiometric = true,
        autoPromptBiometric = !suppressAutoBiometric
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top: Apple-style Lock glyph, Passcode prompt & hollow-to-filled dots
            Column(
                modifier = Modifier.padding(top = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "ColAI Locked",
                    tint = textColor,
                    modifier = Modifier.size(26.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Enter Passcode",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 22.sp,
                        letterSpacing = (-0.3).sp
                    ),
                    color = textColor,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = controller.errorMessage ?: "ColAI is locked",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                    color = if (controller.errorMessage != null) Color(0xFFFF453A) else mutedColor,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    modifier = Modifier.offset { IntOffset(controller.shakeOffset.value.roundToInt(), 0) },
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { index ->
                        val isFilled = index < controller.enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .then(
                                    if (isFilled) {
                                        Modifier.background(textColor)
                                    } else {
                                        Modifier.border(
                                            width = 1.5.dp,
                                            color = textColor.copy(alpha = if (isHighContrast) 0.85f else 0.55f),
                                            shape = CircleShape
                                        )
                                    }
                                )
                        )
                    }
                }
            }

            // Center: Authentic Apple iOS Large Circular T9 Keypad
            Column(
                verticalArrangement = Arrangement.spacedBy(keySpacingV),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("biometric", "0", "delete")
                )

                rows.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(keySpacingH),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.forEach { key ->
                            when (key) {
                                "biometric" -> {
                                    if (controller.biometricReady) {
                                        Box(
                                            modifier = Modifier
                                                .size(keySize)
                                                .clip(CircleShape)
                                                .clickable {
                                                    haptics.selection()
                                                    controller.launchBiometricPrompt()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Fingerprint,
                                                contentDescription = "Unlock with Biometrics",
                                                tint = CupertinoActiveBlue,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.size(keySize))
                                    }
                                }
                                "delete" -> {
                                    Box(
                                        modifier = Modifier
                                            .size(keySize)
                                            .clip(CircleShape)
                                            .clickable(enabled = controller.enteredPin.isNotEmpty()) {
                                                controller.pressBackspace()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                            contentDescription = "Delete",
                                            tint = textColor.copy(
                                                alpha = if (controller.enteredPin.isNotEmpty()) 0.9f else 0.3f
                                            ),
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                else -> {
                                    val letters = IOS_KEYPAD_LETTERS[key].orEmpty()
                                    Box(
                                        modifier = Modifier
                                            .size(keySize)
                                            .clip(CircleShape)
                                            .background(keyBg)
                                            .then(
                                                if (keyBorder != Color.Transparent) {
                                                    Modifier.border(1.dp, keyBorder, CircleShape)
                                                } else Modifier
                                            )
                                            .clickable {
                                                controller.pressDigit(key, "Incorrect passcode, try again")
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = key,
                                                style = MaterialTheme.typography.headlineLarge.copy(
                                                    fontSize = 33.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    lineHeight = 35.sp
                                                ),
                                                color = textColor
                                            )
                                            if (letters.isNotEmpty()) {
                                                Text(
                                                    text = letters,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        letterSpacing = 1.6.sp,
                                                        lineHeight = 11.sp
                                                    ),
                                                    color = textColor.copy(
                                                        alpha = if (isHighContrast) 0.85f else 0.65f
                                                    )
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

            // Bottom: Recovery footer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (onForgotPin != null) {
                    TextButton(
                        onClick = {
                            haptics.selection()
                            onForgotPin()
                        }
                    ) {
                        Text(
                            text = "Forgot Passcode?",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = CupertinoActiveBlue
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(36.dp))
                }
            }
        }
    }
}
