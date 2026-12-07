package tv.boosty.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow

/**
 * TV pill button used across the app. Focus fills the pill with the accent
 * colour and lifts it a hair; the tween is short enough for low-end hardware.
 */
@Composable
fun BoostyGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = BoostyComposeColors.DefaultAccent,
    radius: Dp = 999.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    fontWeight: FontWeight = FontWeight.Medium,
    enabled: Boolean = true,
    compact: Boolean = false,
    textSize: TextUnit = if (compact) 9.sp else 13.sp,
    textColor: Color = Color.White,
    surfaceAlpha: Float = 0.06f,
    minimumHeight: Dp = if (compact) 0.dp else 36.dp,
    contentAlignment: Alignment = Alignment.Center
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(if (radius >= 100.dp) 999.dp else radius)

    val backgroundColor = when {
        !enabled -> Color.White.copy(alpha = 0.03f)
        pressed -> accent.copy(alpha = 0.22f)
        focused -> BystiColors.SurfaceElevated
        else -> Color.White.copy(alpha = surfaceAlpha.coerceIn(0.03f, 0.20f))
    }
    val borderColor = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        focused -> BystiColors.TextPrimary
        else -> Color.White.copy(alpha = 0.12f)
    }
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 120),
        label = "boostyButtonFocusScale"
    )

    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(backgroundColor, shape)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = borderColor,
                shape = shape
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .defaultMinSize(minHeight = minimumHeight)
            .padding(if (compact) PaddingValues(0.dp) else contentPadding),
        contentAlignment = contentAlignment
    ) {
        Text(
            text = text,
            color = if (enabled) textColor else BystiColors.TextDisabled,
            fontSize = textSize,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Shared card surface for catalog / subscriptions / history tiles. */
@Composable
fun BoostyGlassCard(
    modifier: Modifier = Modifier,
    accent: Color = BoostyComposeColors.DefaultAccent,
    radius: Dp = 16.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(radius)
    val backgroundColor = if (focused) BystiColors.SurfaceElevated else BystiColors.Surface
    val borderColor = if (focused) {
        BystiColors.TextPrimary
    } else {
        Color.White.copy(alpha = 0.08f)
    }

    val surface = Modifier
        .onFocusChanged { focused = it.isFocused }
        .clip(shape)
        .background(backgroundColor, shape)
        .border(
            width = if (focused) 2.dp else 1.dp,
            color = borderColor,
            shape = shape
        )

    val interactive = if (onClick != null) {
        surface.clickable(
            enabled = enabled,
            role = Role.Button,
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = onClick
        )
    } else {
        surface
    }

    Box(modifier.then(interactive)) {
        content()
    }
}
