package tv.boosty.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight line-icon set drawn with Canvas.
 *
 * Android TV boxes like the first-generation Mi TV Stick have very little GPU
 * headroom, so the whole icon set is a handful of vector draw calls instead of
 * hundreds of bitmap assets or an extra icon dependency.
 */
enum class BystiIcon {
    Home, Catalog, Subscriptions, Live, Search, History, Settings,
    Back, Play, Pause, SkipPrevious, SkipNext, ChevronRight, Refresh, Wifi, User, Check, Close, Chat, Info
}

@Composable
fun BystiIconView(
    icon: BystiIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.7.dp
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, Offset(w * x1, h * y1), Offset(w * x2, h * y2), sw, StrokeCap.Round)
        }

        fun polyline(points: List<Pair<Float, Float>>, close: Boolean = false) {
            if (points.size < 2) return
            val path = Path().apply {
                moveTo(w * points.first().first, h * points.first().second)
                points.drop(1).forEach { (x, y) -> lineTo(w * x, h * y) }
                if (close) close()
            }
            drawPath(path, tint, style = stroke)
        }

        when (icon) {
            BystiIcon.Home -> {
                polyline(listOf(0.12f to 0.47f, 0.5f to 0.15f, 0.88f to 0.47f))
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.22f, h * 0.44f),
                    size = Size(w * 0.56f, h * 0.41f),
                    cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
                    style = stroke
                )
            }

            BystiIcon.Catalog -> {
                val cell = w * 0.30f
                val radius = CornerRadius(w * 0.05f, w * 0.05f)
                listOf(0.14f to 0.14f, 0.56f to 0.14f, 0.14f to 0.56f, 0.56f to 0.56f).forEach { (x, y) ->
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * x, h * y),
                        size = Size(cell, cell),
                        cornerRadius = radius,
                        style = stroke
                    )
                }
            }

            BystiIcon.Subscriptions -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.18f),
                    size = Size(w * 0.76f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                val path = Path().apply {
                    moveTo(w * 0.43f, h * 0.36f)
                    lineTo(w * 0.68f, h * 0.50f)
                    lineTo(w * 0.43f, h * 0.64f)
                    close()
                }
                drawPath(path, tint)
            }

            BystiIcon.Live -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.10f, h * 0.22f),
                    size = Size(w * 0.80f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
                    style = stroke
                )
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.74f, h * 0.36f))
            }

            BystiIcon.Search -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.26f,
                    center = Offset(w * 0.43f, h * 0.43f),
                    style = stroke
                )
                line(0.62f, 0.62f, 0.86f, 0.86f)
            }

            BystiIcon.History -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.35f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke
                )
                line(0.5f, 0.5f, 0.5f, 0.27f)
                line(0.5f, 0.5f, 0.69f, 0.58f)
            }

            BystiIcon.Settings -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.17f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke
                )
                repeat(8) { index ->
                    val angle = Math.toRadians((index * 45).toDouble())
                    val inner = 0.27f
                    val outer = 0.42f
                    val cx = 0.5f
                    val cy = 0.5f
                    val cos = kotlin.math.cos(angle).toFloat()
                    val sin = kotlin.math.sin(angle).toFloat()
                    line(
                        cx + cos * inner, cy + sin * inner,
                        cx + cos * outer, cy + sin * outer
                    )
                }
            }

            BystiIcon.Back -> polyline(listOf(0.62f to 0.20f, 0.34f to 0.5f, 0.62f to 0.80f))
            BystiIcon.ChevronRight -> polyline(listOf(0.40f to 0.20f, 0.64f to 0.5f, 0.40f to 0.80f))

            BystiIcon.Play -> {
                val path = Path().apply {
                    moveTo(w * 0.30f, h * 0.15f)
                    lineTo(w * 0.86f, h * 0.50f)
                    lineTo(w * 0.30f, h * 0.85f)
                    close()
                }
                drawPath(path, tint)
            }

            BystiIcon.Pause -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.26f, h * 0.18f),
                    size = Size(w * 0.15f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.59f, h * 0.18f),
                    size = Size(w * 0.15f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
            }

            BystiIcon.SkipPrevious -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.20f, h * 0.20f),
                    size = Size(w * 0.10f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
                )
                val path = Path().apply {
                    moveTo(w * 0.78f, h * 0.20f)
                    lineTo(w * 0.36f, h * 0.50f)
                    lineTo(w * 0.78f, h * 0.80f)
                    close()
                }
                drawPath(path, tint)
            }

            BystiIcon.SkipNext -> {
                val path = Path().apply {
                    moveTo(w * 0.22f, h * 0.20f)
                    lineTo(w * 0.64f, h * 0.50f)
                    lineTo(w * 0.22f, h * 0.80f)
                    close()
                }
                drawPath(path, tint)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.70f, h * 0.20f),
                    size = Size(w * 0.10f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
                )
            }

            BystiIcon.Refresh -> {
                drawArc(
                    color = tint,
                    startAngle = -55f,
                    sweepAngle = 275f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    style = stroke
                )
                polyline(listOf(0.66f to 0.10f, 0.86f to 0.20f, 0.74f to 0.38f))
            }

            BystiIcon.Wifi -> {
                drawArc(
                    color = tint,
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(w * 0.10f, h * 0.18f),
                    size = Size(w * 0.80f, h * 0.72f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(w * 0.28f, h * 0.40f),
                    size = Size(w * 0.44f, h * 0.42f),
                    style = stroke
                )
                drawCircle(tint, radius = w * 0.05f, center = Offset(w * 0.5f, h * 0.78f))
            }

            BystiIcon.User -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.16f,
                    center = Offset(w * 0.5f, h * 0.34f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.20f, h * 0.52f),
                    size = Size(w * 0.60f, h * 0.46f),
                    style = stroke
                )
            }

            BystiIcon.Check -> polyline(listOf(0.18f to 0.52f, 0.40f to 0.74f, 0.82f to 0.28f))

            BystiIcon.Close -> {
                line(0.22f, 0.22f, 0.78f, 0.78f)
                line(0.78f, 0.22f, 0.22f, 0.78f)
            }

            BystiIcon.Info -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.35f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke
                )
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.5f, h * 0.30f))
                line(0.5f, 0.44f, 0.5f, 0.70f)
            }

            BystiIcon.Chat -> {
                val path = Path().apply {
                    moveTo(w * 0.16f, h * 0.20f)
                    lineTo(w * 0.84f, h * 0.20f)
                    lineTo(w * 0.84f, h * 0.64f)
                    lineTo(w * 0.48f, h * 0.64f)
                    lineTo(w * 0.28f, h * 0.82f)
                    lineTo(w * 0.30f, h * 0.64f)
                    lineTo(w * 0.16f, h * 0.64f)
                    close()
                }
                drawPath(path, tint, style = stroke)
            }
        }
    }
}

private fun DrawScope.unused() = Unit
