package tv.boosty.app

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shared spacing / geometry for the whole app. */
/**
 * Discrete card presets (width, typography and padding move together).
 * Inspired by the reference player: a card never gets a half-scaled font or an
 * arbitrary aspect ratio.
 */
enum class BystiCardSize(
    val label: String,
    val widthDp: Dp,
    val titleSp: Int,
    val metaSp: Int,
    val paddingDp: Int
) {
    Small("Компактные", 156.dp, 11, 9, 8),
    Standard("Стандартные", 172.dp, 12, 9, 9),
    Medium("Средние", 188.dp, 13, 10, 10),
    Large("Крупные", 204.dp, 13, 10, 10),
    ExtraLarge("Очень крупные", 220.dp, 14, 10, 11),
    Huge("Максимальные", 236.dp, 14, 11, 11),
    Maximum("Кинематографичные", 252.dp, 15, 11, 12)
}

fun bystiCardSize(): BystiCardSize = when {
    BystiRuntime.cardScalePercent <= 92 -> BystiCardSize.Small
    BystiRuntime.cardScalePercent <= 97 -> BystiCardSize.Standard
    BystiRuntime.cardScalePercent <= 102 -> BystiCardSize.Medium
    BystiRuntime.cardScalePercent <= 107 -> BystiCardSize.Large
    BystiRuntime.cardScalePercent <= 112 -> BystiCardSize.ExtraLarge
    BystiRuntime.cardScalePercent <= 117 -> BystiCardSize.Huge
    else -> BystiCardSize.Maximum
}

object BystiDimens {
    val SidebarWidth = 144.dp
    val SidebarCollapsedWidth = 56.dp
    val ContentPadding = 20.dp
    val CardWidth: Dp get() = bystiCardSize().widthDp
    val CardGap = 10.dp
}

/** Multiplier for card-derived heights/avatars outside the video grid. */
fun bystiCardSizeFactor(): Float =
    (BystiDimens.CardWidth.value / 188f).coerceIn(0.72f, 1.35f)

/**
 * One standard artwork frame for every video card:
 * a full-bleed dark backdrop plus the whole poster fitted on top. Portrait or
 * 4:3 previews no longer look cropped or squeezed and 16:9 posters fill it fully.
 */
@Composable
fun BystiArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    maxWidth: Int = 512,
    maxHeight: Int = 288
) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(BystiColors.SurfaceElevated, BystiColors.Surface)
            )
        )
    ) {
        if (!url.isNullOrBlank()) {
            // One full-bleed thumbnail, exactly like the reference player.
            CatalogImage(
                url = url,
                modifier = Modifier.fillMaxSize(),
                scale = ContentScale.Crop,
                maxWidth = maxWidth,
                maxHeight = maxHeight
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.62f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.42f)
                    )
                )
            )
        } else {
            BystiIconView(
                icon = BystiIcon.Play,
                tint = Color.White.copy(alpha = 0.12f),
                modifier = Modifier.align(Alignment.Center).size(40.dp)
            )
        }
    }
}

/** Top-level destinations of the app. */
@Composable
fun BystiScreen(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) { content() }
}

@Composable
fun BystiPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title.uppercase(),
                color = BystiColors.TextPrimary,
                fontSize = 19.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = BystiColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

/** Section label for horizontal media rows. */
@Composable
fun BystiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(BystiColors.Accent)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = title.uppercase(),
            color = BystiColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** Small uppercase label used on artwork and metadata lines. */
@Composable
fun BystiChip(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = Color.Black.copy(alpha = 0.62f),
    textColor: Color = BystiColors.TextPrimary
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.uppercase(),
            color = textColor,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
            maxLines = 1
        )
    }
}

/** Pill-shaped TV button. Primary = filled accent, secondary = quiet surface. */
@Composable
fun BystiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = BystiColors.Accent,
    primary: Boolean = false,
    icon: BystiIcon? = null,
    enabled: Boolean = true,
    minWidth: Dp = 0.dp,
    dense: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    val neon = if (enabled) accent else BystiColors.TextDisabled
    val background = when {
        !enabled -> Color.White.copy(alpha = 0.03f)
        focused -> BystiColors.SurfaceElevated
        primary -> neon.copy(alpha = 0.10f)
        else -> Color.White.copy(alpha = 0.04f)
    }
    Row(
        modifier = modifier
            .then(if (minWidth > 0.dp) Modifier.widthIn(min = minWidth) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(background)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.06f)
                    focused -> BystiColors.TextPrimary
                    primary -> neon.copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.12f)
                },
                shape = shape
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .padding(
                horizontal = if (dense) 10.dp else 14.dp,
                vertical = if (dense) 5.dp else 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val contentColor = when {
            !enabled -> BystiColors.TextDisabled
            primary -> BystiColors.AccentHover
            focused -> BystiColors.TextPrimary
            else -> BystiColors.TextPrimary
        }
        if (icon != null) {
            BystiIconView(
                icon = icon,
                tint = contentColor,
                modifier = Modifier.size(if (dense) 12.dp else 13.dp)
            )
            Spacer(Modifier.width(if (dense) 4.dp else 6.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = if (dense) 11.sp else 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 16:9 media tile with progress bar and a play affordance that appears only on
 * focus. Everything is a single layer and a short scale tween so cheap TV
 * boxes stay smooth.
 */
@Composable
fun BystiMediaCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = BystiColors.Accent,
    badge: String? = null,
    badgeColor: Color = BystiColors.Accent,
    duration: String? = null,
    progress: Float? = null,
    width: Dp? = BystiDimens.CardWidth
) {
    // Grid cards have no explicit width: estimate the cell so compact cells use
    // compact typography instead of overflowing with home-row font sizes.
    val effectiveWidth = width ?: BystiDimens.CardWidth
    val cardSize = when {
        effectiveWidth < 190.dp -> BystiCardSize.Small
        effectiveWidth < 225.dp -> BystiCardSize.Standard
        effectiveWidth < 245.dp -> BystiCardSize.Medium
        effectiveWidth < 258.dp -> BystiCardSize.Large
        effectiveWidth < 270.dp -> BystiCardSize.ExtraLarge
        effectiveWidth < 285.dp -> BystiCardSize.Huge
        else -> BystiCardSize.Maximum
    }
    val titleSize = cardSize.titleSp.sp
    val metaSize = cardSize.metaSp.sp
    val bodyPaddingH = cardSize.paddingDp.dp
    val bodyPaddingV = (cardSize.paddingDp - 2).dp
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) BystiColors.SurfaceElevated else BystiColors.Surface)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) BystiColors.TextPrimary else Color.White.copy(alpha = 0.08f),
                shape = shape
            )
            .clickable(
                role = Role.Button,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(BystiColors.SurfaceElevated)
        ) {
            BystiArtwork(
                url = imageUrl,
                modifier = Modifier.fillMaxSize()
            )
            if (badge != null) {
                BystiChip(
                    text = badge,
                    background = badgeColor,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                )
            }
            if (duration != null) {
                BystiChip(
                    text = duration,
                    background = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                )
            }
            if (focused) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(2.dp, accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    BystiIconView(
                        icon = BystiIcon.Play,
                        tint = BystiColors.AccentHover,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (progress != null && progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(accent)
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = bodyPaddingH, vertical = bodyPaddingV)
        ) {
            Text(
                text = title,
                color = BystiColors.TextPrimary,
                fontSize = titleSize,
                lineHeight = titleSize * 1.3f,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                minLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = BystiColors.TextSecondary,
                fontSize = metaSize,
                lineHeight = metaSize * 1.25f,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Empty / error / loading states share one calm, centered layout. */
@Composable
fun BystiMessageState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(46.dp).clip(CircleShape).background(BystiColors.Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            BystiIconView(
                icon = BystiIcon.Play,
                tint = BystiColors.Accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            color = BystiColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = message,
            color = BystiColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            BystiPillButton(text = actionText, onClick = onAction, primary = true)
        }
    }
}

@Composable
fun BystiLoadingState(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(BystiColors.Accent)
            )
            Spacer(Modifier.height(12.dp))
            Text(text, color = BystiColors.TextSecondary, fontSize = 14.sp)
        }
    }
}

/**
 * Soft neon halo drawn as a few thin inner strokes. Deliberately avoids
 * `Modifier.shadow`: coloured shadows look glitchy on several cheap TV GPUs.
 */
fun Modifier.bystiNeonRing(
    focused: Boolean,
    accent: Color,
    cornerRadius: Dp
): Modifier = drawBehind {
    if (!focused) return@drawBehind
    val baseRadius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
    val stroke = 1.5.dp.toPx()
    repeat(3) { layer ->
        val inset = stroke / 2f + layer * 1.4.dp.toPx()
        val width = size.width - inset * 2f
        val height = size.height - inset * 2f
        if (width <= 0f || height <= 0f) return@repeat
        drawRoundRect(
            color = accent.copy(alpha = 0.08f + layer * 0.04f),
            topLeft = Offset(inset, inset),
            size = Size(width, height),
            cornerRadius = CornerRadius((baseRadius - inset).coerceAtLeast(0f)),
            style = Stroke(width = stroke)
        )
    }
}

private fun currentClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

/**
 * Some Boosty posts have an empty title. Fall back to the first description
 * line or the creator name instead of rendering a blank card title.
 */
