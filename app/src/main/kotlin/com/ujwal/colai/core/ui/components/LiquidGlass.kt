package com.ujwal.colai.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ujwal.colai.core.ui.theme.ColAISprings
import com.ujwal.colai.core.ui.theme.ColAITheme
import com.ujwal.colai.core.ui.theme.SquircleShape

/**
 * Applies authentic iOS surface visual treatment:
 * - Crisp squircle/superellipse clipping
 * - iOS elevation drop shadows
 * - Directional hairline specular highlight border
 * - Top-edge subtle refraction sheen
 * - 100% razor-sharp rasterization with ZERO content-blurring shaders
 *
 * @param shape Corner or boundary shape (defaults to 16.dp Squircle)
 * @param blurRadius Kept for backward compatibility, unused to prevent blurring UI contents
 * @param backgroundColor Override background surface tint
 * @param borderWidth Thickness of the hairline reflection edge (default 0.75.dp)
 * @param elevation Drop shadow elevation
 * @param specularBorder Custom specular refraction brush
 */
fun Modifier.liquidGlass(
    shape: Shape = SquircleShape(16.dp),
    blurRadius: Dp = 0.dp,
    backgroundColor: Color? = null,
    borderWidth: Dp = 0.75.dp,
    elevation: Dp = 0.dp,
    specularBorder: Brush? = null,
    showInternalHighlight: Boolean = true
): Modifier = this.then(
    Modifier
        .then(
            if (elevation > 0.dp) {
                Modifier.shadow(
                    elevation = elevation,
                    shape = shape,
                    clip = false
                )
            } else Modifier
        )
        .graphicsLayer {
            this.shape = shape
            this.clip = true
        }
        .drawBehind {
            if (showInternalHighlight) {
                val highlightBrush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.08f),
                    0.35f to Color.White.copy(alpha = 0.01f),
                    1.0f to Color.Transparent,
                    startY = 0f,
                    endY = size.height
                )
                drawRect(brush = highlightBrush)
            }
        }
)

/**
 * High-level Composable container providing authentic iOS surface aesthetics.
 * Renders all inner content (text, icons, images) 100% sharp and fully visible.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LiquidGlassBox(
    modifier: Modifier = Modifier,
    shape: Shape = SquircleShape(16.dp),
    blurRadius: Dp = 0.dp,
    backgroundColor: Color = ColAITheme.glassColors.surface,
    borderWidth: Dp = 0.75.dp,
    elevation: Dp = 0.dp,
    specularBrush: Brush = ColAITheme.glassColors.specularBorderBrush,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .then(
                if (elevation > 0.dp) {
                    Modifier.shadow(
                        elevation = elevation,
                        shape = shape,
                        clip = false
                    )
                } else Modifier
            )
            .clip(shape)
            .background(color = backgroundColor, shape = shape)
            .border(
                width = borderWidth,
                brush = specularBrush,
                shape = shape
            )
            .drawBehind {
                val highlightBrush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.08f),
                    0.35f to Color.White.copy(alpha = 0.01f),
                    1.0f to Color.Transparent,
                    startY = 0f,
                    endY = size.height
                )
                drawRect(brush = highlightBrush)
            }
            .then(
                when {
                    onClick != null && onLongClick != null -> {
                        Modifier.combinedClickable(
                            interactionSource = interactionSource,
                            indication = ripple(bounded = true, color = Color.White),
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                    }
                    onClick != null -> {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = ripple(bounded = true, color = Color.White),
                            onClick = onClick
                        )
                    }
                    else -> Modifier
                }
            ),
        content = content
    )
}

/**
 * Floating iOS Liquid-Glass circular icon button matching the top bar aesthetic:
 * translucent frosted well, directional specular rim, subtle drop shadow, and crisp foreground contrast.
 */
@Composable
fun LiquidGlassCircleButton(
    onClick: () -> Unit,
    isDarkSurface: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    isHighlighted: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val isHighContrast = ColAITheme.isHighContrast
    val currentOnClick by rememberUpdatedState(onClick)
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1.0f,
        animationSpec = ColAISprings.Snappy,
        label = "CircleGlassButtonScale"
    )

    val fillColor = when {
        isHighlighted -> Color(0xFF007AFF).copy(alpha = if (isDarkSurface) 0.24f else 0.14f)
        isDarkSurface -> if (isHighContrast) Color(0xFF1A1C22) else Color(0x28FFFFFF)
        else -> if (isHighContrast) Color(0xFFFFFFFF) else Color(0xD9FFFFFF)
    }

    val borderBrush = when {
        isHighlighted -> Brush.verticalGradient(
            listOf(Color(0xFF007AFF).copy(alpha = 0.65f), Color(0xFF007AFF).copy(alpha = 0.25f))
        )
        isDarkSurface -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isHighContrast) 0.55f else 0.34f),
                Color.White.copy(alpha = if (isHighContrast) 0.28f else 0.10f)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                if (isHighContrast) Color(0x55000000) else Color.White.copy(alpha = 0.90f),
                if (isHighContrast) Color(0x45000000) else Color.Black.copy(alpha = 0.12f)
            )
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (!isDarkSurface) {
                    Modifier.shadow(
                        elevation = 4.dp,
                        shape = CircleShape,
                        spotColor = Color.Black.copy(alpha = 0.14f),
                        ambientColor = Color.Black.copy(alpha = 0.08f)
                    )
                } else Modifier
            )
            .clip(CircleShape)
            .background(fillColor)
            .border(
                width = if (isHighContrast) 1.25.dp else 0.75.dp,
                brush = borderBrush,
                shape = CircleShape
            )
            .pointerInput(currentOnClick) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPressed = false
                        }
                    },
                    onTap = { currentOnClick() }
                )
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Creates a directional refraction border brush for iOS surfaces.
 *
 * @param startColor Top-left refraction entry color
 * @param endColor Bottom-right refraction exit color
 */
fun createSpecularGlintBrush(
    startColor: Color = Color(0x38FFFFFF),
    endColor: Color = Color(0x14FFFFFF)
): Brush = Brush.linearGradient(
    colors = listOf(startColor, endColor),
    start = Offset.Zero,
    end = Offset.Infinite
)
