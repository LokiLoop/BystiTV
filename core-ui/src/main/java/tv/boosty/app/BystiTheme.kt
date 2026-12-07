package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * One of the whole-app background palettes. Surfaces stay in the same family so
 * cards, the sidebar and panels always look like one design system.
 */
data class BystiBackgroundTheme(
    val id: String,
    val label: String,
    val gradientTop: Color,
    val gradientBottom: Color,
    val sidebarBase: Color,
    val surfaceBase: Color,
    val elevatedBase: Color
) {
    companion object {
        val Obsidian = BystiBackgroundTheme(
            id = "obsidian",
            label = "Обсидиан",
            gradientTop = Color(0xFF0C0C0E),
            gradientBottom = Color(0xFF060607),
            sidebarBase = Color(0xFF0D0D10),
            surfaceBase = Color(0xFF141418),
            elevatedBase = Color(0xFF1C1C22)
        )
        val Graphite = BystiBackgroundTheme(
            id = "graphite",
            label = "Графит",
            gradientTop = Color(0xFF17171A),
            gradientBottom = Color(0xFF0A0A0C),
            sidebarBase = Color(0xFF101013),
            surfaceBase = Color(0xFF1B1B21),
            elevatedBase = Color(0xFF26262E)
        )
        val Midnight = BystiBackgroundTheme(
            id = "midnight",
            label = "Полночь",
            gradientTop = Color(0xFF0B1226),
            gradientBottom = Color(0xFF060913),
            sidebarBase = Color(0xFF0D1528),
            surfaceBase = Color(0xFF101A31),
            elevatedBase = Color(0xFF1A294A)
        )
        val Emerald = BystiBackgroundTheme(
            id = "emerald",
            label = "Изумруд",
            gradientTop = Color(0xFF081812),
            gradientBottom = Color(0xFF040B08),
            sidebarBase = Color(0xFF0A1A14),
            surfaceBase = Color(0xFF0E241B),
            elevatedBase = Color(0xFF17382B)
        )
        val Wine = BystiBackgroundTheme(
            id = "wine",
            label = "Вино",
            gradientTop = Color(0xFF1A0A11),
            gradientBottom = Color(0xFF0B0508),
            sidebarBase = Color(0xFF170B12),
            surfaceBase = Color(0xFF241018),
            elevatedBase = Color(0xFF381A26)
        )
        val Ocean = BystiBackgroundTheme(
            id = "ocean",
            label = "Океан",
            gradientTop = Color(0xFF081820),
            gradientBottom = Color(0xFF040C10),
            sidebarBase = Color(0xFF0A1A22),
            surfaceBase = Color(0xFF0F232C),
            elevatedBase = Color(0xFF1A3945)
        )
        val Warm = BystiBackgroundTheme(
            id = "warm",
            label = "Тёплый",
            gradientTop = Color(0xFF17110A),
            gradientBottom = Color(0xFF0B0806),
            sidebarBase = Color(0xFF16110C),
            surfaceBase = Color(0xFF241C13),
            elevatedBase = Color(0xFF35291C)
        )
        val Slate = BystiBackgroundTheme(
            id = "slate",
            label = "Сланец",
            gradientTop = Color(0xFF11151A),
            gradientBottom = Color(0xFF090B0E),
            sidebarBase = Color(0xFF12171D),
            surfaceBase = Color(0xFF1A2028),
            elevatedBase = Color(0xFF28313C)
        )
        val Coral = BystiBackgroundTheme(
            id = "coral",
            label = "Коралл",
            gradientTop = Color(0xFF1C100E),
            gradientBottom = Color(0xFF0C0706),
            sidebarBase = Color(0xFF1A110F),
            surfaceBase = Color(0xFF2A1A17),
            elevatedBase = Color(0xFF3D2621)
        )
        val Crimson = BystiBackgroundTheme(
            id = "crimson",
            label = "Багряный",
            gradientTop = Color(0xFF1A0A0E),
            gradientBottom = Color(0xFF0B0406),
            sidebarBase = Color(0xFF180B10),
            surfaceBase = Color(0xFF261016),
            elevatedBase = Color(0xFF381821)
        )
        val Berry = BystiBackgroundTheme(
            id = "berry",
            label = "Ягода",
            gradientTop = Color(0xFF180B16),
            gradientBottom = Color(0xFF0A0509),
            sidebarBase = Color(0xFF160C14),
            surfaceBase = Color(0xFF24111E),
            elevatedBase = Color(0xFF361A2D)
        )
        val Magenta = BystiBackgroundTheme(
            id = "magenta",
            label = "Магента",
            gradientTop = Color(0xFF190A18),
            gradientBottom = Color(0xFF0B040A),
            sidebarBase = Color(0xFF170B16),
            surfaceBase = Color(0xFF251023),
            elevatedBase = Color(0xFF371834)
        )
        val Violet = BystiBackgroundTheme(
            id = "violet",
            label = "Фиолет",
            gradientTop = Color(0xFF120C20),
            gradientBottom = Color(0xFF08060F),
            sidebarBase = Color(0xFF120D1D),
            surfaceBase = Color(0xFF1C1530),
            elevatedBase = Color(0xFF2A2047)
        )
        val Indigo = BystiBackgroundTheme(
            id = "indigo",
            label = "Индиго",
            gradientTop = Color(0xFF0E1022),
            gradientBottom = Color(0xFF060710),
            sidebarBase = Color(0xFF0F1220),
            surfaceBase = Color(0xFF171A33),
            elevatedBase = Color(0xFF23284C)
        )
        val Sky = BystiBackgroundTheme(
            id = "sky",
            label = "Небо",
            gradientTop = Color(0xFF091723),
            gradientBottom = Color(0xFF040A10),
            sidebarBase = Color(0xFF0B1822),
            surfaceBase = Color(0xFF102233),
            elevatedBase = Color(0xFF18344D)
        )
        val Teal = BystiBackgroundTheme(
            id = "teal",
            label = "Тиффани",
            gradientTop = Color(0xFF071918),
            gradientBottom = Color(0xFF040C0B),
            sidebarBase = Color(0xFF091A19),
            surfaceBase = Color(0xFF0D2523),
            elevatedBase = Color(0xFF153836)
        )
        val Lime = BystiBackgroundTheme(
            id = "lime",
            label = "Лайм",
            gradientTop = Color(0xFF12180A),
            gradientBottom = Color(0xFF080B04),
            sidebarBase = Color(0xFF13190C),
            surfaceBase = Color(0xFF1C2410),
            elevatedBase = Color(0xFF2A3718)
        )
        val Amber = BystiBackgroundTheme(
            id = "amber",
            label = "Янтарь",
            gradientTop = Color(0xFF1A1408),
            gradientBottom = Color(0xFF0C0904),
            sidebarBase = Color(0xFF18130A),
            surfaceBase = Color(0xFF262010),
            elevatedBase = Color(0xFF383018)
        )
        val Sand = BystiBackgroundTheme(
            id = "sand",
            label = "Песок",
            gradientTop = Color(0xFF17140E),
            gradientBottom = Color(0xFF0B0907),
            sidebarBase = Color(0xFF16130F),
            surfaceBase = Color(0xFF231F18),
            elevatedBase = Color(0xFF342E23)
        )
        val Rose = BystiBackgroundTheme(
            id = "rose",
            label = "Роза",
            gradientTop = Color(0xFF1A0F14),
            gradientBottom = Color(0xFF0B0608),
            sidebarBase = Color(0xFF181013),
            surfaceBase = Color(0xFF26161D),
            elevatedBase = Color(0xFF38212C)
        )
        val Mint = BystiBackgroundTheme(
            id = "mint",
            label = "Мята",
            gradientTop = Color(0xFF0A1814),
            gradientBottom = Color(0xFF050C0A),
            sidebarBase = Color(0xFF0C1815),
            surfaceBase = Color(0xFF10231E),
            elevatedBase = Color(0xFF18352E)
        )

        val all = listOf(
            Obsidian, Graphite, Midnight, Emerald, Wine, Ocean, Warm, Slate,
            Coral, Crimson, Berry, Magenta, Violet, Indigo, Sky, Teal, Lime, Amber, Sand, Rose, Mint
        )


        fun labelFor(id: String): String = when (id) {
            "obsidian" -> BystiStrings.tr("Обсидиан", "Obsidian")
            "graphite" -> BystiStrings.tr("Графит", "Graphite")
            "midnight" -> BystiStrings.tr("Полночь", "Midnight")
            "emerald" -> BystiStrings.tr("Изумруд", "Emerald")
            "wine" -> BystiStrings.tr("Вино", "Wine")
            "ocean" -> BystiStrings.tr("Океан", "Ocean")
            "warm" -> BystiStrings.tr("Тёплый", "Warm")
            "slate" -> BystiStrings.tr("Сланец", "Slate")
            "coral" -> BystiStrings.tr("Коралл", "Coral")
            "crimson" -> BystiStrings.tr("Багряный", "Crimson")
            "berry" -> BystiStrings.tr("Ягода", "Berry")
            "magenta" -> BystiStrings.tr("Магента", "Magenta")
            "violet" -> BystiStrings.tr("Фиолет", "Violet")
            "indigo" -> BystiStrings.tr("Индиго", "Indigo")
            "sky" -> BystiStrings.tr("Небо", "Sky")
            "teal" -> BystiStrings.tr("Тиффани", "Teal")
            "lime" -> BystiStrings.tr("Лайм", "Lime")
            "amber" -> BystiStrings.tr("Янтарь", "Amber")
            "sand" -> BystiStrings.tr("Песок", "Sand")
            "rose" -> BystiStrings.tr("Роза", "Rose")
            "mint" -> BystiStrings.tr("Мята", "Mint")
            else -> id
        }

        fun byId(id: String?): BystiBackgroundTheme =
            all.firstOrNull { it.id == id } ?: Obsidian
    }
}

/**
 * Process-wide appearance state. Activities refresh it from [SettingsRepository]
 * on resume, and the settings screen updates it immediately for live preview.
 * Values are snapshot state, so any composable that reads them recomposes.
 */
object BystiRuntime {
    var accent by mutableStateOf(Color(0xFFFF5C00))
    var themeId by mutableStateOf(BystiBackgroundTheme.Obsidian.id)
    var cardScalePercent by mutableIntStateOf(100)
    var language by mutableStateOf("ru")

    val theme: BystiBackgroundTheme
        get() = BystiBackgroundTheme.byId(themeId)

    fun applyFrom(context: Context) {
        val repository = SettingsRepository(context)
        accent = Color(repository.accentColor(0xFFFF5C00.toInt()))
        themeId = BystiBackgroundTheme.byId(repository.appTheme()).id
        cardScalePercent = repository.cardScalePercent()
        language = repository.language()
    }

    fun updateAccent(color: Color) {
        accent = color
    }

    fun setTheme(id: String) {
        themeId = BystiBackgroundTheme.byId(id).id
    }

    fun applyLanguage(value: String) {
        language = if (value == "en") "en" else "ru"
    }

    fun setCardScale(percent: Int) {
        cardScalePercent = percent.coerceIn(
            SettingsRepository.MIN_CARD_SCALE,
            SettingsRepository.MAX_CARD_SCALE
        )
    }
}

/**
 * BYSTI TV design tokens.
 *
 * Values read [BystiRuntime], so changing the accent or background in settings
 * updates every screen without restarting activities.
 */
object BystiColors {
    val Background: Color get() = BystiRuntime.theme.gradientBottom
    val Sidebar: Color get() = BystiRuntime.theme.sidebarBase.copy(alpha = 0.74f)
    val Surface: Color get() = BystiRuntime.theme.surfaceBase.copy(alpha = 0.92f)
    val SurfaceElevated: Color get() = BystiRuntime.theme.elevatedBase.copy(alpha = 0.96f)
    val Glass: Color get() = Color(0x0FFFFFFF) // white 6%
    val GlassStrong: Color get() = Color(0x1AFFFFFF) // white 10%
    val Divider: Color get() = Color(0x14FFFFFF)
    val Accent: Color get() = BystiRuntime.accent
    val AccentHover: Color get() = lerp(BystiRuntime.accent, Color.White, 0.18f)
    val AccentPressed: Color get() = lerp(BystiRuntime.accent, Color.Black, 0.18f)
    val Live: Color get() = Color(0xFFE53935)
    val Success: Color get() = Color(0xFF7BE0A3)
    val Warning: Color get() = Color(0xFFFFC46B)
    val TextPrimary: Color get() = Color(0xFFF5F5F7)
    val TextSecondary: Color get() = Color(0xFFA8A8B2)
    val TextDisabled: Color get() = Color(0xFF5C5C66)
    val ScrimTop: Color get() = Color(0x000A0A0C)
    val ScrimBottom: Color get() = BystiRuntime.theme.gradientBottom.copy(alpha = 0.95f)
}

val UbuntuFontFamily = FontFamily(
    Font(tv.boosty.coreui.R.font.ubuntu_regular, FontWeight.Normal),
    Font(tv.boosty.coreui.R.font.ubuntu_medium, FontWeight.Medium),
    Font(tv.boosty.coreui.R.font.ubuntu_bold, FontWeight.Bold)
)

/**
 * TV type scale: large enough to read from ~3 metres, with a strict hierarchy.
 * Ubuntu stays as the bundled family until a Golos Text build is added.
 */
val BystiTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = (-0.3).sp
    ),
    displayMedium = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 38.sp, lineHeight = 46.sp, letterSpacing = (-0.2).sp
    ),
    displaySmall = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 31.sp, lineHeight = 38.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 27.sp, lineHeight = 34.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 24.sp, lineHeight = 31.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 20.sp, lineHeight = 27.sp
    ),
    titleLarge = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 19.sp, lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 21.sp
    ),
    titleSmall = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 19.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 16.sp, lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = UbuntuFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp
    )
)

@Composable
fun BystiTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) BystiRuntime.applyFrom(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        BystiRuntime.applyFrom(context)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val accent = BystiRuntime.accent
    val theme = BystiRuntime.theme

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent.copy(alpha = 0.18f),
            onPrimaryContainer = Color.White,
            secondary = BystiColors.TextSecondary,
            onSecondary = Color.Black,
            background = theme.gradientBottom,
            onBackground = BystiColors.TextPrimary,
            surface = theme.surfaceBase,
            onSurface = BystiColors.TextPrimary,
            surfaceVariant = theme.elevatedBase,
            onSurfaceVariant = BystiColors.TextSecondary,
            error = BystiColors.Live,
            onError = Color.White
        ),
        typography = BystiTypography
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(theme.gradientTop, theme.gradientBottom)
                    )
                )
        ) {
            BystiNatureBackdrop(theme)
            content()
        }
    }
}

/**
 * One quiet, static nature scene per background theme. Drawn with a handful of
 * vector paths so it costs nothing on a weak TV GPU and never distracts from
 * cards and text.
 */
@Composable
private fun BystiNatureBackdrop(theme: BystiBackgroundTheme) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val hair = 1.dp.toPx()

        fun mountain(baseY: Float, color: Color, peaks: List<Pair<Float, Float>>) {
            val path = Path()
            path.moveTo(0f, h)
            path.lineTo(0f, baseY)
            peaks.forEach { (x, y) -> path.lineTo(w * x, h * y) }
            path.lineTo(w, baseY)
            path.lineTo(w, h)
            path.close()
            drawPath(path, color)
        }

        fun pine(x: Float, baseY: Float, height: Float, color: Color) {
            val canopy = Path().apply {
                moveTo(x, baseY - height)
                lineTo(x - height * 0.25f, baseY)
                lineTo(x + height * 0.25f, baseY)
                close()
            }
            drawPath(canopy, color)
            drawRect(
                color,
                topLeft = Offset(x - hair, baseY - height * 0.06f),
                size = Size(hair * 2f, height * 0.12f)
            )
        }

        fun wave(y: Float, amplitude: Float, color: Color, width: Float) {
            val path = Path().apply {
                moveTo(0f, y)
                var x = 0f
                var up = true
                while (x < w) {
                    val next = (x + w * 0.16f).coerceAtMost(w)
                    quadraticBezierTo(
                        x + (next - x) / 2f,
                        y + if (up) -amplitude else amplitude,
                        next,
                        y
                    )
                    x = next
                    up = !up
                }
            }
            drawPath(path, color, style = Stroke(width = width))
        }

        fun bird(x: Float, y: Float, span: Float, color: Color) {
            val path = Path().apply {
                moveTo(x - span, y)
                quadraticBezierTo(x - span / 2f, y - span * 0.55f, x, y)
                quadraticBezierTo(x + span / 2f, y - span * 0.55f, x + span, y)
            }
            drawPath(path, color, style = Stroke(width = hair))
        }

        when (theme.id) {
            "obsidian" -> {
                listOf(
                    0.10f to 0.18f, 0.18f to 0.10f, 0.27f to 0.23f, 0.34f to 0.13f,
                    0.46f to 0.20f, 0.55f to 0.09f, 0.62f to 0.24f, 0.72f to 0.14f,
                    0.83f to 0.21f, 0.91f to 0.11f, 0.96f to 0.26f
                ).forEach { (x, y) ->
                    drawCircle(Color.White.copy(alpha = 0.20f), hair * 0.9f, Offset(w * x, h * y))
                }
                drawCircle(Color.White.copy(alpha = 0.10f), w * 0.035f, Offset(w * 0.82f, h * 0.16f))
                mountain(h * 0.72f, Color(0xFF1C2029).copy(alpha = 0.45f), listOf(
                    0.08f to 0.56f, 0.24f to 0.63f, 0.40f to 0.48f, 0.58f to 0.61f,
                    0.73f to 0.50f, 0.90f to 0.60f
                ))
                mountain(h * 0.80f, Color(0xFF141820).copy(alpha = 0.60f), listOf(
                    0.02f to 0.70f, 0.18f to 0.74f, 0.32f to 0.63f, 0.48f to 0.72f,
                    0.66f to 0.60f, 0.80f to 0.73f, 0.97f to 0.66f
                ))
            }

            "graphite" -> {
                val tree = Color(0xFF1B1F25).copy(alpha = 0.58f)
                var x = 0.02f
                var index = 0
                while (x < 0.99f) {
                    pine(w * x, h * 0.88f, h * (0.16f + (index % 4) * 0.035f), tree)
                    x += 0.055f
                    index++
                }
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent)
                    ),
                    topLeft = Offset(0f, h * 0.74f),
                    size = Size(w, h * 0.10f)
                )
                mountain(h * 0.82f, Color(0xFF22262E).copy(alpha = 0.34f), listOf(
                    0.12f to 0.68f, 0.30f to 0.72f, 0.52f to 0.62f, 0.72f to 0.71f, 0.92f to 0.66f
                ))
            }

            "midnight" -> {
                listOf(
                    0.08f to 0.12f, 0.16f to 0.21f, 0.28f to 0.09f, 0.39f to 0.18f,
                    0.51f to 0.11f, 0.63f to 0.23f, 0.74f to 0.12f, 0.86f to 0.20f, 0.94f to 0.08f
                ).forEach { (x, y) ->
                    drawCircle(Color.White.copy(alpha = 0.23f), hair, Offset(w * x, h * y))
                }
                val aurora = Path().apply {
                    moveTo(w * 0.08f, h * 0.36f)
                    cubicTo(w * 0.30f, h * 0.16f, w * 0.48f, h * 0.46f, w * 0.72f, h * 0.22f)
                    cubicTo(w * 0.84f, h * 0.10f, w * 0.92f, h * 0.28f, w * 0.98f, h * 0.18f)
                }
                drawPath(aurora, Color(0xFF66D9C2).copy(alpha = 0.10f), style = Stroke(width = h * 0.045f))
                drawPath(aurora, Color(0xFF7C8CFF).copy(alpha = 0.07f), style = Stroke(width = h * 0.09f))
                mountain(h * 0.78f, Color(0xFF16233C).copy(alpha = 0.55f), listOf(
                    0.05f to 0.62f, 0.20f to 0.70f, 0.38f to 0.54f, 0.57f to 0.67f,
                    0.75f to 0.55f, 0.92f to 0.68f
                ))
            }

            "emerald" -> {
                val backHill = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.68f)
                    cubicTo(w * 0.22f, h * 0.54f, w * 0.40f, h * 0.78f, w * 0.62f, h * 0.62f)
                    cubicTo(w * 0.80f, h * 0.50f, w * 0.92f, h * 0.66f, w, h * 0.60f)
                    lineTo(w, h)
                    close()
                }
                drawPath(backHill, Color(0xFF163A2C).copy(alpha = 0.50f))
                val frontHill = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.80f)
                    cubicTo(w * 0.28f, h * 0.68f, w * 0.52f, h * 0.90f, w * 0.78f, h * 0.74f)
                    cubicTo(w * 0.88f, h * 0.68f, w * 0.95f, h * 0.76f, w, h * 0.72f)
                    lineTo(w, h)
                    close()
                }
                drawPath(frontHill, Color(0xFF0E2A20).copy(alpha = 0.66f))
                pine(w * 0.12f, h * 0.82f, h * 0.17f, Color(0xFF0A1E17).copy(alpha = 0.70f))
                pine(w * 0.17f, h * 0.84f, h * 0.12f, Color(0xFF0A1E17).copy(alpha = 0.70f))
                pine(w * 0.88f, h * 0.80f, h * 0.15f, Color(0xFF0A1E17).copy(alpha = 0.70f))
                listOf(0.30f to 0.58f, 0.46f to 0.66f, 0.66f to 0.54f, 0.78f to 0.62f).forEach { (x, y) ->
                    drawCircle(Color(0xFFB7F7C9).copy(alpha = 0.32f), hair * 1.2f, Offset(w * x, h * y))
                }
            }

            "wine" -> {
                drawCircle(Color(0xFFFF9C7A).copy(alpha = 0.12f), w * 0.045f, Offset(w * 0.76f, h * 0.24f))
                val mesaColor = Color(0xFF361721).copy(alpha = 0.60f)
                fun mesa(left: Float, right: Float, top: Float) {
                    val path = Path().apply {
                        moveTo(w * left, h)
                        lineTo(w * left, h * top)
                        lineTo(w * (left + 0.035f), h * (top - 0.06f))
                        lineTo(w * (right - 0.02f), h * (top - 0.06f))
                        lineTo(w * right, h * top)
                        lineTo(w * right, h)
                        close()
                    }
                    drawPath(path, mesaColor)
                }
                mesa(0.06f, 0.32f, 0.68f)
                mesa(0.38f, 0.58f, 0.76f)
                mesa(0.66f, 0.94f, 0.65f)
                val canyon = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.86f)
                    cubicTo(w * 0.30f, h * 0.78f, w * 0.66f, h * 0.92f, w, h * 0.82f)
                    lineTo(w, h)
                    close()
                }
                drawPath(canyon, Color(0xFF240E15).copy(alpha = 0.72f))
            }

            "ocean" -> {
                drawCircle(Color.White.copy(alpha = 0.16f), w * 0.035f, Offset(w * 0.78f, h * 0.20f))
                drawRect(
                    Color(0xFF11333E).copy(alpha = 0.45f),
                    topLeft = Offset(0f, h * 0.62f),
                    size = Size(w, h * 0.38f)
                )
                wave(h * 0.68f, h * 0.010f, Color.White.copy(alpha = 0.08f), hair * 1.4f)
                wave(h * 0.76f, h * 0.014f, Color.White.copy(alpha = 0.06f), hair * 1.8f)
                wave(h * 0.86f, h * 0.018f, Color.White.copy(alpha = 0.045f), hair * 2.2f)
                // Moon path on the water.
                var y = h * 0.66f
                var width = w * 0.030f
                while (y < h * 0.90f) {
                    drawRect(
                        Color.White.copy(alpha = 0.06f),
                        topLeft = Offset(w * 0.78f - width / 2f, y),
                        size = Size(width, hair)
                    )
                    y += h * 0.035f
                    width *= 1.22f
                }
            }

            "warm" -> {
                drawCircle(Color(0xFFFFC46B).copy(alpha = 0.15f), w * 0.055f, Offset(w * 0.22f, h * 0.24f))
                val duneBack = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.70f)
                    cubicTo(w * 0.24f, h * 0.56f, w * 0.48f, h * 0.78f, w * 0.68f, h * 0.64f)
                    cubicTo(w * 0.82f, h * 0.54f, w * 0.94f, h * 0.70f, w, h * 0.66f)
                    lineTo(w, h)
                    close()
                }
                drawPath(duneBack, Color(0xFF3A2918).copy(alpha = 0.55f))
                val duneFront = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, h * 0.86f)
                    cubicTo(w * 0.30f, h * 0.74f, w * 0.58f, h * 0.94f, w, h * 0.80f)
                    lineTo(w, h)
                    close()
                }
                drawPath(duneFront, Color(0xFF2A1D10).copy(alpha = 0.70f))
                bird(w * 0.58f, h * 0.30f, w * 0.016f, Color.White.copy(alpha = 0.16f))
                bird(w * 0.66f, h * 0.25f, w * 0.012f, Color.White.copy(alpha = 0.14f))
            }

            "slate" -> {
                drawCircle(Color.White.copy(alpha = 0.08f), w * 0.030f, Offset(w * 0.18f, h * 0.18f))
                mountain(h * 0.66f, Color(0xFF23313B).copy(alpha = 0.38f), listOf(
                    0.06f to 0.54f, 0.22f to 0.60f, 0.40f to 0.48f, 0.58f to 0.58f,
                    0.78f to 0.46f, 0.94f to 0.56f
                ))
                drawRect(
                    Color(0xFF0E171E).copy(alpha = 0.40f),
                    topLeft = Offset(0f, h * 0.72f),
                    size = Size(w, h * 0.28f)
                )
                wave(h * 0.78f, h * 0.006f, Color.White.copy(alpha = 0.045f), hair)
                var reedX = 0.02f
                var reedIndex = 0
                while (reedX < 0.16f) {
                    val height = h * (0.10f + (reedIndex % 3) * 0.03f)
                    drawLine(
                        Color(0xFF0A141A).copy(alpha = 0.75f),
                        Offset(w * reedX, h),
                        Offset(w * (reedX + 0.008f), h - height),
                        hair * 2f
                    )
                    reedX += 0.022f
                    reedIndex++
                }
                bird(w * 0.62f, h * 0.24f, w * 0.014f, Color.White.copy(alpha = 0.14f))
                bird(w * 0.70f, h * 0.19f, w * 0.011f, Color.White.copy(alpha = 0.12f))
            }

            "coral", "rose" -> {
                drawCircle(Color(0xFFFFB4A8).copy(alpha = 0.14f), w * 0.045f, Offset(w * 0.78f, h * 0.22f))
                mountain(h * 0.74f, theme.elevatedBase.copy(alpha = 0.42f), listOf(
                    0.08f to 0.58f, 0.24f to 0.66f, 0.42f to 0.50f, 0.60f to 0.64f, 0.80f to 0.52f, 0.94f to 0.62f
                ))
                bird(w * 0.36f, h * 0.28f, w * 0.014f, Color.White.copy(alpha = 0.14f))
                bird(w * 0.44f, h * 0.24f, w * 0.011f, Color.White.copy(alpha = 0.12f))
            }

            "crimson", "berry", "magenta" -> {
                listOf(0.12f to 0.14f, 0.26f to 0.22f, 0.44f to 0.12f, 0.66f to 0.18f, 0.84f to 0.10f).forEach { (x, y) ->
                    drawCircle(Color.White.copy(alpha = 0.16f), hair, Offset(w * x, h * y))
                }
                mountain(h * 0.76f, theme.elevatedBase.copy(alpha = 0.46f), listOf(
                    0.06f to 0.62f, 0.22f to 0.68f, 0.38f to 0.54f, 0.56f to 0.66f, 0.74f to 0.56f, 0.92f to 0.64f
                ))
                drawRect(theme.surfaceBase.copy(alpha = 0.35f), topLeft = Offset(0f, h * 0.82f), size = Size(w, h * 0.18f))
            }

            "violet", "indigo" -> {
                listOf(0.10f to 0.16f, 0.22f to 0.10f, 0.38f to 0.20f, 0.54f to 0.12f, 0.70f to 0.18f, 0.86f to 0.11f).forEach { (x, y) ->
                    drawCircle(Color.White.copy(alpha = 0.20f), hair, Offset(w * x, h * y))
                }
                drawCircle(Color(0xFFD8B4FE).copy(alpha = 0.08f), w * 0.06f, Offset(w * 0.78f, h * 0.18f))
                mountain(h * 0.78f, theme.elevatedBase.copy(alpha = 0.45f), listOf(
                    0.05f to 0.62f, 0.20f to 0.70f, 0.40f to 0.52f, 0.60f to 0.68f, 0.78f to 0.54f, 0.94f to 0.66f
                ))
            }

            "sky" -> {
                drawCircle(Color.White.copy(alpha = 0.14f), w * 0.04f, Offset(w * 0.72f, h * 0.20f))
                wave(h * 0.70f, h * 0.008f, Color.White.copy(alpha = 0.06f), hair * 1.3f)
                wave(h * 0.78f, h * 0.011f, Color.White.copy(alpha = 0.05f), hair * 1.6f)
                mountain(h * 0.64f, theme.elevatedBase.copy(alpha = 0.32f), listOf(
                    0.08f to 0.52f, 0.26f to 0.58f, 0.46f to 0.46f, 0.66f to 0.56f, 0.86f to 0.48f
                ))
                bird(w * 0.30f, h * 0.30f, w * 0.015f, Color.White.copy(alpha = 0.15f))
            }

            "teal" -> {
                drawRect(theme.surfaceBase.copy(alpha = 0.35f), topLeft = Offset(0f, h * 0.64f), size = Size(w, h * 0.36f))
                wave(h * 0.72f, h * 0.010f, Color.White.copy(alpha = 0.06f), hair * 1.4f)
                wave(h * 0.82f, h * 0.013f, Color.White.copy(alpha = 0.05f), hair * 1.8f)
                val bank = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.82f)
                    cubicTo(w * 0.2f, h * 0.74f, w * 0.4f, h * 0.88f, w * 0.6f, h * 0.80f)
                    lineTo(w * 0.6f, h); close()
                }
                drawPath(bank, theme.elevatedBase.copy(alpha = 0.55f))
            }

            "lime", "mint" -> {
                val hill = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.72f)
                    cubicTo(w * 0.25f, h * 0.58f, w * 0.5f, h * 0.82f, w * 0.75f, h * 0.66f)
                    cubicTo(w * 0.88f, h * 0.58f, w * 0.96f, h * 0.70f, w, h * 0.68f)
                    lineTo(w, h); close()
                }
                drawPath(hill, theme.elevatedBase.copy(alpha = 0.48f))
                pine(w * 0.10f, h * 0.84f, h * 0.15f, theme.sidebarBase.copy(alpha = 0.65f))
                pine(w * 0.16f, h * 0.86f, h * 0.11f, theme.sidebarBase.copy(alpha = 0.65f))
                pine(w * 0.86f, h * 0.82f, h * 0.14f, theme.sidebarBase.copy(alpha = 0.65f))
            }

            "amber", "sand" -> {
                drawCircle(Color(0xFFFFD38A).copy(alpha = 0.13f), w * 0.05f, Offset(w * 0.24f, h * 0.22f))
                val dune = Path().apply {
                    moveTo(0f, h); lineTo(0f, h * 0.76f)
                    cubicTo(w * 0.28f, h * 0.62f, w * 0.52f, h * 0.86f, w * 0.74f, h * 0.70f)
                    cubicTo(w * 0.88f, h * 0.60f, w * 0.96f, h * 0.72f, w, h * 0.68f)
                    lineTo(w, h); close()
                }
                drawPath(dune, theme.elevatedBase.copy(alpha = 0.50f))
                bird(w * 0.60f, h * 0.30f, w * 0.014f, Color.White.copy(alpha = 0.14f))
            }

            else -> {
                drawCircle(Color.White.copy(alpha = 0.10f), w * 0.035f, Offset(w * 0.76f, h * 0.20f))
                mountain(h * 0.74f, theme.elevatedBase.copy(alpha = 0.40f), listOf(
                    0.08f to 0.58f, 0.24f to 0.66f, 0.42f to 0.50f, 0.60f to 0.64f, 0.80f to 0.52f, 0.94f to 0.62f
                ))
                bird(w * 0.34f, h * 0.28f, w * 0.013f, Color.White.copy(alpha = 0.13f))
            }
        }

        // Keep the lower part readable behind cards and lists.
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.55f to Color.Transparent,
                1f to theme.gradientBottom.copy(alpha = 0.62f)
            )
        )
    }
}


/** Minimal runtime localization for the app chrome. Russian stays the default. */
object BystiStrings {
    fun tr(ru: String, en: String): String = if (BystiRuntime.language == "en") en else ru
}
