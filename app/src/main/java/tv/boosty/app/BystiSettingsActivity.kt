package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.launch
import org.json.JSONObject

class BystiSettingsActivity : ComponentActivity() {
    private val settingsViewModel by lazy { ViewModelProvider(this)[SettingsViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(0xFFFF5C00.toInt())
        window.decorView.background = BoostyBackgroundDrawable(this, settings.backgroundStyle(), accent)

        setContent {
            BystiTheme {
                BystiAppFrame(section = BystiSection.Settings) {
                    BystiSettingsScreen(
                        settingsViewModel = settingsViewModel,
                        onBack = { finish() }
                    )
                }
            }
        }
    }
}

private data class AccentPreset(val label: String, val enLabel: String, val color: Color)

private val AccentPresets = listOf(
    AccentPreset("Boosty", "Boosty", Color(0xFFFF5C00)),
    AccentPreset("Коралл", "Coral", Color(0xFFFF6B6B)),
    AccentPreset("Красный", "Red", Color(0xFFE53950)),
    AccentPreset("Малина", "Raspberry", Color(0xFFFF4D8D)),
    AccentPreset("Пурпур", "Purple", Color(0xFFE539C7)),
    AccentPreset("Фиолет", "Violet", Color(0xFFA855F7)),
    AccentPreset("Индиго", "Indigo", Color(0xFF6366F1)),
    AccentPreset("Синий", "Blue", Color(0xFF3B82F6)),
    AccentPreset("Небо", "Sky", Color(0xFF38BDF8)),
    AccentPreset("Бирюза", "Turquoise", Color(0xFF22D3EE)),
    AccentPreset("Морская волна", "Sea green", Color(0xFF14B8A6)),
    AccentPreset("Изумруд", "Emerald", Color(0xFF10B981)),
    AccentPreset("Зелёный", "Green", Color(0xFF4ADE80)),
    AccentPreset("Лайм", "Lime", Color(0xFFA3E635)),
    AccentPreset("Жёлтый", "Yellow", Color(0xFFFACC15)),
    AccentPreset("Янтарь", "Amber", Color(0xFFF59E0B)),
    AccentPreset("Песок", "Sand", Color(0xFFD6B47A)),
    AccentPreset("Розовый", "Pink", Color(0xFFF472B6)),
    AccentPreset("Мята", "Mint", Color(0xFF6EE7B7)),
    AccentPreset("Серый", "Gray", Color(0xFF94A3B8)),
    AccentPreset("Белый", "White", Color(0xFFE5E7EB))
)

@Composable
private fun BystiSettingsScreen(
    settingsViewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { SettingsRepository(context) }
    BackHandler(onBack = onBack)

    var accentInt by remember { mutableIntStateOf(repository.accentColor(0xFFFF5C00.toInt())) }
    var themeId by remember { mutableStateOf(repository.appTheme()) }
    var cardScale by remember { mutableIntStateOf(repository.cardScalePercent()) }
    var recordHistory by remember { mutableStateOf(repository.recordHistory()) }
    var recordProgress by remember { mutableStateOf(repository.recordProgress()) }
    var showClearLibrary by remember { mutableStateOf(false) }
    var showSignOut by remember { mutableStateOf(false) }
    var language by remember { mutableStateOf(repository.language()) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateAvailable by remember { mutableStateOf<AvailableUpdate?>(null) }
    var playerDialog by remember { mutableStateOf<SettingsChoiceDialogState?>(null) }
    val allToggleable = remember { listOf(BystiSection.Catalog, BystiSection.Subscriptions, BystiSection.Live, BystiSection.Search, BystiSection.History) }
    var sidebarCompact by remember { mutableStateOf(repository.sidebarCompact()) }
    var menuOrder by remember {
        mutableStateOf(
            run {
                val visibleOrdered = BystiSection.visibleFromSettings(repository).filter { it in allToggleable }
                val missing = allToggleable.filter { it !in visibleOrdered }
                visibleOrdered + missing
            }
        )
    }
    var menuVisible by remember {
        mutableStateOf(
            run {
                val visible = BystiSection.visibleFromSettings(repository).toSet()
                allToggleable.associateWith { it in visible }.toMutableMap()
            }
        )
    }
    val scope = rememberCoroutineScope()
    val firstSwatch = remember { androidx.compose.ui.focus.FocusRequester() }

    fun persistMenuSettings() {
        val orderedEnabled = menuOrder.filter { menuVisible[it] == true }.map { it.name }
        // Ensure at least one content section remains.
        val safeEnabled = if (orderedEnabled.isEmpty()) listOf(BystiSection.Catalog.name) else orderedEnabled
        repository.setSidebarSections((listOf(BystiSection.Home.name) + safeEnabled + listOf(BystiSection.Settings.name)).joinToString(","))
        repository.setSidebarCompact(sidebarCompact)
    }

    fun applySnapshot(snapshot: AppearanceSnapshot) {
        accentInt = snapshot.accent
        repository.setAccentColor(accentInt)
        BystiRuntime.updateAccent(Color(accentInt))
        themeId = snapshot.themeId
        repository.setAppTheme(themeId)
        BystiRuntime.setTheme(themeId)
        cardScale = snapshot.cardScale
        repository.setCardScalePercent(cardScale)
        BystiRuntime.setCardScale(cardScale)
        recordHistory = snapshot.recordHistory
        repository.setRecordHistory(recordHistory)
        recordProgress = snapshot.recordProgress
        repository.setRecordProgress(recordProgress)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                exportAppearanceSettings(context, uri, readAppearance(context, repository))
            }.isSuccess
            Toast.makeText(
                context,
                if (ok) "Настройки экспортированы" else "Не удалось экспортировать настройки",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = runCatching { importAppearanceSettings(context, uri) }.getOrNull()
            if (imported != null) {
                applySnapshot(imported)
                Toast.makeText(context, "Настройки импортированы", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Файл настроек повреждён", Toast.LENGTH_LONG).show()
            }
        }
    }
    val exportLibraryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val json = org.json.JSONObject()
                    .put("version", 2)
                    .put("library", org.json.JSONObject(PersonalLibraryRepository.get(context).exportJson()))
                    .put("history", org.json.JSONArray(HistoryStore.exportJson(context)))
                    .put("progress", org.json.JSONArray(WatchProgressRepository.get(context).exportJson()))
                    .toString()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("no stream")
                true
            }.isSuccess
            Toast.makeText(
                context,
                if (ok) BystiStrings.tr("Библиотека экспортирована", "Library exported") else BystiStrings.tr("Не удалось экспортировать библиотеку", "Could not export library"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val importLibraryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                val root = org.json.JSONObject(json)
                val libraryOk = if (root.has("library")) {
                    PersonalLibraryRepository.get(context).importJson(root.optJSONObject("library")?.toString() ?: "{}")
                } else {
                    // Backward compatibility with v1 library-only export.
                    PersonalLibraryRepository.get(context).importJson(json)
                }
                val historyOk = if (root.has("history")) HistoryStore.importJson(context, root.optJSONArray("history")?.toString() ?: "[]") else true
                val progressOk = if (root.has("progress")) WatchProgressRepository.get(context).importJson(root.optJSONArray("progress")?.toString() ?: "[]") else true
                libraryOk || historyOk || progressOk
            }.getOrDefault(false)
            Toast.makeText(
                context,
                if (ok) BystiStrings.tr("Библиотека импортирована", "Library imported") else BystiStrings.tr("Файл библиотеки повреждён", "Library file is invalid"),
                Toast.LENGTH_LONG
            ).show()
        }
    }
    val firstTheme = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // Wait for the first layout pass so the swatch has a focusable node.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        runCatching { firstSwatch.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 30.dp, end = 30.dp, top = 22.dp, bottom = 40.dp)
    ) {
        BystiPageHeader(
            title = BystiStrings.tr("Настройки", "Settings"),
            subtitle = BystiStrings.tr("Оформление приложения и воспроизведение", "Appearance and playback"),
            modifier = Modifier.padding(bottom = 16.dp),
            trailing = {
                BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, icon = BystiIcon.Back)
            }
        )

        BystiSectionHeader(title = BystiStrings.tr("Язык", "Language"))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                "Русский",
                onClick = {
                    language = "ru"
                    repository.setLanguage("ru")
                    BystiRuntime.applyLanguage("ru")
                },
                primary = language == "ru"
            )
            BystiPillButton(
                "English",
                onClick = {
                    language = "en"
                    repository.setLanguage("en")
                    BystiRuntime.applyLanguage("en")
                },
                primary = language == "en"
            )
        }
        Spacer(Modifier.height(18.dp))

        BystiSectionHeader(title = BystiStrings.tr("Основной цвет", "Accent color"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr("Цвет применяется кнопкам, фокусу, прогрессу и акцентам на всех экранах.", "Used for buttons, focus, progress and accents across the app."),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(12.dp))
        AccentColorBar(
            presets = AccentPresets,
            value = accentInt,
            modifier = Modifier.focusRequester(firstSwatch),
            downFocus = firstTheme,
            onChange = { preset ->
                accentInt = preset.color.toArgb()
                repository.setAccentColor(accentInt)
                BystiRuntime.updateAccent(preset.color)
            }
        )
        Spacer(Modifier.height(6.dp))

        Spacer(Modifier.height(14.dp))
        BystiSectionHeader(title = BystiStrings.tr("Фон приложения", "App background"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr("Тема меняет фон, панели и прозрачность сайдбара во всём приложении.", "Changes the background, panels and sidebar transparency across the app."),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(12.dp))
        BackgroundThemeCarousel(
            themes = BystiBackgroundTheme.all,
            selectedId = themeId,
            firstFocus = firstTheme,
            onSelected = { theme ->
                themeId = theme.id
                repository.setAppTheme(theme.id)
                BystiRuntime.setTheme(theme.id)
            }
        )
        Text(
            BystiStrings.tr("← → листайте темы в одной строке", "← → browse themes in one row"),
            color = BystiColors.TextDisabled,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp)
        )

        Spacer(Modifier.height(14.dp))
        BystiSectionHeader(title = BystiStrings.tr("Размер карточек", "Card size"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr("Влияет на ширину карточек на главной и количество колонок в каталоге.", "Affects card width on Home and the number of columns in Videos."),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                BystiCardSizeSlider(
                    value = cardScale,
                    onValueChange = { next ->
                        cardScale = next
                        repository.setCardScalePercent(next)
                        BystiRuntime.setCardScale(next)
                    }
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BystiPillButton(
                        BystiStrings.tr("Меньше", "Smaller"),
                        onClick = {
                            val next = (cardScale - 5).coerceIn(
                                SettingsRepository.MIN_CARD_SCALE,
                                SettingsRepository.MAX_CARD_SCALE
                            )
                            cardScale = next
                            repository.setCardScalePercent(next)
                            BystiRuntime.setCardScale(next)
                        }
                    )
                    BystiPillButton(
                        BystiStrings.tr("Больше", "Larger"),
                        onClick = {
                            val next = (cardScale + 5).coerceIn(
                                SettingsRepository.MIN_CARD_SCALE,
                                SettingsRepository.MAX_CARD_SCALE
                            )
                            cardScale = next
                            repository.setCardScalePercent(next)
                            BystiRuntime.setCardScale(next)
                        }
                    )
                }
            }
            Box(
                modifier = Modifier.width(BystiDimens.CardWidth),
                contentAlignment = Alignment.Center
            ) {
                BystiMediaCard(
                    title = BystiStrings.tr("Пример карточки", "Sample card"),
                    subtitle = BystiStrings.tr("Размер ${cardScale}%", "Size ${cardScale}%"),
                    imageUrl = null,
                    onClick = {},
                    badge = BystiStrings.tr("ПРЕВЬЮ", "PREVIEW"),
                    duration = "12:48",
                    progress = 0.35f,
                    width = BystiDimens.CardWidth
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("Меню", "Menu"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr(
                "Настройте видимость и порядок разделов бокового меню. «Главная» и «Настройки» остаются всегда.",
                "Configure sidebar section visibility and order. Home and Settings are always visible."
            ),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            BystiStrings.tr(
                "Меню автоматически сжимается до иконок, когда фокус находится в контенте, и раскрывается при переходе в меню.",
                "The menu collapses to icons when content is focused and expands when you move focus into it."
            ),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            menuOrder.forEachIndexed { index, section ->
                val enabled = menuVisible[section] == true
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BystiPillButton(
                        text = (if (enabled) "✓ " else "") + section.displayLabel(),
                        onClick = {
                            val updated = menuVisible.toMutableMap()
                            updated[section] = !enabled
                            if (updated.values.any { it }) {
                                menuVisible = updated
                                persistMenuSettings()
                            }
                        },
                        primary = enabled,
                        icon = if (enabled) BystiIcon.Check else BystiIcon.Close,
                        modifier = Modifier.weight(1f)
                    )
                    BystiPillButton(
                        text = "↑",
                        onClick = {
                            if (index > 0) {
                                val list = menuOrder.toMutableList()
                                val item = list.removeAt(index)
                                list.add(index - 1, item)
                                menuOrder = list
                                persistMenuSettings()
                            }
                        },
                        enabled = index > 0
                    )
                    BystiPillButton(
                        text = "↓",
                        onClick = {
                            if (index < menuOrder.lastIndex) {
                                val list = menuOrder.toMutableList()
                                val item = list.removeAt(index)
                                list.add(index + 1, item)
                                menuOrder = list
                                persistMenuSettings()
                            }
                        },
                        enabled = index < menuOrder.lastIndex
                    )
                }
            }
        }
        Text(
            BystiStrings.tr("Изменения меню применятся при переходе на другой экран.", "Menu changes apply when you open another screen."),
            color = BystiColors.TextDisabled,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("Приватность", "Privacy"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr("Отключает запись истории и прогресса на этом устройстве. Уже сохранённые данные остаются до очистки в «Библиотеке».", "Disables history and progress recording on this device. Existing data stays until you clear the Library."),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                if (recordHistory) BystiStrings.tr("История: вкл", "History: on") else BystiStrings.tr("История: выкл", "History: off"),
                onClick = {
                    recordHistory = !recordHistory
                    repository.setRecordHistory(recordHistory)
                },
                primary = recordHistory,
                icon = if (recordHistory) BystiIcon.Check else BystiIcon.Close
            )
            BystiPillButton(
                if (recordProgress) BystiStrings.tr("Прогресс: вкл", "Progress: on") else BystiStrings.tr("Прогресс: выкл", "Progress: off"),
                onClick = {
                    recordProgress = !recordProgress
                    repository.setRecordProgress(recordProgress)
                },
                primary = recordProgress,
                icon = if (recordProgress) BystiIcon.Check else BystiIcon.Close
            )
        }
        Spacer(Modifier.height(8.dp))
        BystiPillButton(
            BystiStrings.tr("Очистить библиотеку", "Clear library"),
            onClick = { showClearLibrary = true },
            icon = BystiIcon.Close
        )

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("Плеер", "Player"))
        Spacer(Modifier.height(10.dp))
        var playerRowFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { playerRowFocused = it.isFocused }
                .clip(RoundedCornerShape(14.dp))
                .background(BystiColors.Surface)
                .bystiNeonRing(
                    focused = playerRowFocused,
                    accent = BystiColors.Accent,
                    cornerRadius = 14.dp
                )
                .border(
                    width = if (playerRowFocused) 2.dp else 1.dp,
                    color = if (playerRowFocused) BystiColors.Accent else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable(
                    role = Role.Button,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = { playerDialog = buildPlayerDialog(context, settingsViewModel) }
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    BystiStrings.tr("Видеоплеер", "Video player"),
                    color = BystiColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    currentPlayerLabel(settingsViewModel) + " · OK, чтобы изменить",
                    color = BystiColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                BystiStrings.tr("Выбрать", "Choose"),
                color = BystiColors.AccentHover,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        val exportDiagnosticsLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain")
        ) { uri ->
            if (uri != null) {
                val ok = runCatching {
                    val text = buildPlaybackDiagnostics(context)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("no stream")
                    true
                }.isSuccess
                Toast.makeText(
                    context,
                    if (ok) BystiStrings.tr("Журнал экспортирован", "Log exported")
                    else BystiStrings.tr("Не удалось экспортировать журнал", "Could not export log"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("Диагностика", "Diagnostics"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr(
                "Журнал ошибок плеера и сведения об устройстве. Ссылки на видео и токены не записываются.",
                "Player error log and device details. Stream URLs and tokens are not included."
            ),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                BystiStrings.tr("Экспорт лога", "Export log"),
                onClick = { exportDiagnosticsLauncher.launch("bysti-tv-diagnostics.txt") },
                icon = BystiIcon.Info
            )
            BystiPillButton(
                BystiStrings.tr("Очистить лог", "Clear log"),
                onClick = {
                    val ok = runCatching {
                        java.io.File(context.cacheDir, "playback_diagnostics.log").delete()
                        true
                    }.getOrDefault(false)
                    Toast.makeText(
                        context,
                        if (ok) BystiStrings.tr("Журнал очищен", "Log cleared")
                        else BystiStrings.tr("Журнал уже пуст", "Log is already empty"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                icon = BystiIcon.Close
            )
        }

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("Аккаунт", "Account"))
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(BystiColors.Surface)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Text(
                BystiStrings.tr("Вход в аккаунт Boosty", "Boosty account"),
                color = BystiColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                BystiStrings.tr("По номеру телефона или QR-кодом с телефона", "Sign in by phone or QR code"),
                color = BystiColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BystiPillButton(
                    BystiStrings.tr("По телефону", "By phone"),
                    onClick = {
                        context.startActivity(Intent(context, BystiPhoneLoginActivity::class.java))
                    },
                    primary = true,
                    icon = BystiIcon.User
                )
                BystiPillButton(
                    "QR-вход",
                    onClick = {
                        context.startActivity(Intent(context, BystiPairingActivity::class.java))
                    },
                    icon = BystiIcon.Wifi
                )
            }
            Spacer(Modifier.height(10.dp))
            BystiPillButton(
                BystiStrings.tr("Выйти из аккаунта", "Sign out"),
                onClick = { showSignOut = true },
                icon = BystiIcon.Close
            )
            Spacer(Modifier.height(10.dp))
            Text(
                BystiStrings.tr("Открыть сайт Boosty", "Open Boosty website"),
                color = BystiColors.TextDisabled,
                fontSize = 11.sp,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clickable {
                        context.startActivity(Intent(context, BoostyWebActivity::class.java))
                    }
                    .padding(4.dp)
            )
        }

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("О приложении", "About"))
        Spacer(Modifier.height(4.dp))
        Text(
            "BYSTI TV · ${BuildConfig.VERSION_NAME}",
            color = BystiColors.TextSecondary,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(10.dp))
        BystiPillButton(
            if (checkingUpdate) BystiStrings.tr("Проверяем…", "Checking…")
            else BystiStrings.tr("Проверить обновления", "Check for updates"),
            onClick = {
                if (checkingUpdate) return@BystiPillButton
                checkingUpdate = true
                scope.launch {
                    UpdateChecker.check(BuildConfig.VERSION_NAME)
                        .onSuccess { update ->
                            checkingUpdate = false
                            if (update != null) {
                                updateAvailable = update
                            } else {
                                Toast.makeText(
                                    context,
                                    BystiStrings.tr("У вас последняя версия", "You have the latest version"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        .onFailure {
                            checkingUpdate = false
                            Toast.makeText(
                                context,
                                BystiStrings.tr(
                                    "Не удалось проверить обновления. Открываю страницу релизов.",
                                    "Could not check for updates. Opening the releases page."
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/LokiLoop/BystiTV/releases"))
                                )
                            }
                        }
                }
            },
            icon = BystiIcon.Refresh
        )

        Spacer(Modifier.height(20.dp))
        BystiSectionHeader(title = BystiStrings.tr("Перенос настроек", "Transfer settings"))
        Spacer(Modifier.height(4.dp))
        Text(
            BystiStrings.tr("Только оформление и плеер: без аккаунта, токенов и истории просмотров.", "Appearance and player only: no account, tokens or watch history."),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                BystiStrings.tr("Экспорт", "Export"),
                onClick = { exportLauncher.launch("boosty-tv-settings.json") },
                icon = BystiIcon.Refresh
            )
            BystiPillButton(
                BystiStrings.tr("Импорт", "Import"),
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                icon = BystiIcon.Check
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            BystiStrings.tr(
                "Резервная копия библиотеки (история, прогресс, позже, избранное, очередь, отметки) для текущего аккаунта.",
                "Library backup (history, progress, watch later, favorites, queue, marks) for the current account."
            ),
            color = BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                BystiStrings.tr("Экспорт библиотеки", "Export library"),
                onClick = { exportLibraryLauncher.launch("boosty-tv-library.json") },
                icon = BystiIcon.Catalog
            )
            BystiPillButton(
                BystiStrings.tr("Импорт библиотеки", "Import library"),
                onClick = { importLibraryLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                icon = BystiIcon.Refresh
            )
        }

        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                BystiStrings.tr("Сбросить оформление", "Reset appearance"),
                onClick = {
                    val defaultAccent = Color(0xFFFF5C00)
                    accentInt = defaultAccent.toArgb()
                    repository.setAccentColor(accentInt)
                    BystiRuntime.updateAccent(defaultAccent)
                    themeId = BystiBackgroundTheme.Obsidian.id
                    repository.setAppTheme(themeId)
                    BystiRuntime.setTheme(themeId)
                    cardScale = SettingsRepository.DEFAULT_CARD_SCALE
                    repository.setCardScalePercent(cardScale)
                    BystiRuntime.setCardScale(cardScale)
                    Toast.makeText(context, "Оформление сброшено", Toast.LENGTH_SHORT).show()
                },
                icon = BystiIcon.Refresh
            )
        }
    }

    updateAvailable?.let { update ->
        AlertDialog(
            onDismissRequest = { updateAvailable = null },
            title = { Text(BystiStrings.tr("Доступно обновление", "Update available")) },
            text = {
                Text(
                    BystiStrings.tr(
                        "Новая версия ${update.version}. Текущая: ${BuildConfig.VERSION_NAME}.",
                        "New version ${update.version}. Current: ${BuildConfig.VERSION_NAME}."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    updateAvailable = null
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(update.url)))
                    }
                }) { Text(BystiStrings.tr("Открыть", "Open")) }
            },
            dismissButton = {
                TextButton(onClick = { updateAvailable = null }) { Text(BystiStrings.tr("Позже", "Later")) }
            }
        )
    }

    if (showSignOut) {
        AlertDialog(
            onDismissRequest = { showSignOut = false },
            title = { Text(BystiStrings.tr("Выйти из аккаунта?", "Sign out?")) },
            text = {
                Text(
                    BystiStrings.tr(
                        "Сессия Boosty будет удалена с этого телевизора. История и библиотека останутся и вернутся при входе в тот же аккаунт.",
                        "The Boosty session will be removed from this TV. History and library stay and return when you sign in to the same account."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    BoostyApiClient(context).clearSession()
                    context.getSharedPreferences(MainActivity.PREFS, android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(MainActivity.KEY_SESSION_SAVED, false)
                        .remove("account_display_name")
                        .remove(SettingsRepositoryCompat.KEY_ACCOUNT)
                        .apply()
                    showSignOut = false
                    Toast.makeText(
                        context,
                        BystiStrings.tr("Вы вышли из аккаунта", "Signed out"),
                        Toast.LENGTH_SHORT
                    ).show()
                    context.startActivity(
                        android.content.Intent(context, MainActivity::class.java)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }) { Text(BystiStrings.tr("Выйти", "Sign out")) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOut = false }) { Text(BystiStrings.tr("Отмена", "Cancel")) }
            }
        )
    }

    if (showClearLibrary) {
        AlertDialog(
            onDismissRequest = { showClearLibrary = false },
            title = { Text(BystiStrings.tr("Очистить библиотеку?", "Clear library?")) },
            text = { Text(BystiStrings.tr("Будут удалены история, прогресс, «Позже», «Избранное», отметки и очередь текущего аккаунта.", "History, progress, Watch later, Favorites, marks and the queue of the current account will be deleted.")) },
            confirmButton = {
                TextButton(onClick = {
                    SharedPreferencesHistoryRepository(context).clear()
                    PersonalLibraryRepository.get(context).clearAll()
                    showClearLibrary = false
                    Toast.makeText(context, "Библиотека очищена", Toast.LENGTH_SHORT).show()
                }) { Text(BystiStrings.tr("Очистить", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearLibrary = false }) { Text(BystiStrings.tr("Отмена", "Cancel")) }
            }
        )
    }

    SettingsChoiceDialog(
        state = playerDialog,
        accent = BystiColors.Accent,
        onDismiss = { playerDialog = null }
    )
}

@Composable
private fun AccentColorBar(
    presets: List<AccentPreset>,
    value: Int,
    onChange: (AccentPreset) -> Unit,
    modifier: Modifier = Modifier,
    downFocus: FocusRequester? = null
) {
    if (presets.isEmpty()) return
    val index = presets.indexOfFirst { it.color.toArgb() == value }.coerceAtLeast(0)
    val current = presets[index]
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    val target = downFocus
                    if (target != null) {
                        runCatching { target.requestFocus() }.isSuccess
                    } else false
                } else false
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onChange(presets[(index - 1 + presets.size) % presets.size])
                        true
                    }
                    Key.DirectionRight -> {
                        onChange(presets[(index + 1) % presets.size])
                        true
                    }
                    Key.DirectionDown -> {
                        val target = downFocus
                        if (target != null) {
                            runCatching { target.requestFocus() }.isSuccess
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        onChange(presets[(index + 1) % presets.size])
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .clip(shape)
            .background(BystiColors.Surface)
            .bystiNeonRing(focused = focused, accent = current.color, cornerRadius = 14.dp)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) current.color else Color.White.copy(alpha = 0.10f),
                shape = shape
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(current.color)
                .bystiNeonRing(focused = focused, accent = current.color, cornerRadius = 26.dp)
                .border(2.dp, Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            BystiIconView(
                icon = BystiIcon.Check,
                tint = if (current.color.luminance() > 0.55f) Color.Black else Color.White,
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.2.dp
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (BystiRuntime.language == "en") current.enLabel else current.label,
                color = BystiColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                presets.forEach { preset ->
                    Box(
                        Modifier
                            .size(if (preset === current) 10.dp else 7.dp)
                            .clip(CircleShape)
                            .background(preset.color)
                            .border(
                                1.dp,
                                if (preset === current) Color.White else Color.Transparent,
                                CircleShape
                            )
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                if (focused) BystiStrings.tr("← → переключить цвет", "← → change color") else BystiStrings.tr("Цвет интерфейса", "Accent color"),
                color = BystiColors.TextSecondary,
                fontSize = 11.sp
            )
        }
        Text("‹", color = BystiColors.AccentHover, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text("›", color = BystiColors.AccentHover, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BackgroundThemeCarousel(
    themes: List<BystiBackgroundTheme>,
    selectedId: String,
    firstFocus: FocusRequester,
    onSelected: (BystiBackgroundTheme) -> Unit
) {
    val listState = rememberLazyListState()
    val fling = rememberSnapFlingBehavior(listState)
    val selectedIndex = themes.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)

    androidx.compose.runtime.LaunchedEffect(selectedIndex) {
        if (themes.isNotEmpty()) {
            runCatching { listState.scrollToItem(selectedIndex) }
        }
    }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().focusGroup(),
        flingBehavior = fling,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
    ) {
        itemsIndexed(themes, key = { _, theme -> theme.id }) { index, theme ->
            BackgroundThemeTile(
                theme = theme,
                selected = selectedId == theme.id,
                modifier = Modifier
                    .width(236.dp)
                    .then(if (selectedId == theme.id) Modifier.focusRequester(firstFocus) else Modifier),
                onClick = { onSelected(theme) }
            )
        }
    }
}

@Composable
private fun BackgroundThemeTile(
    theme: BystiBackgroundTheme,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                role = Role.Button,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .padding(vertical = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(theme.gradientTop, theme.gradientBottom)))
                .bystiNeonRing(
                    focused = focused,
                    accent = BystiColors.Accent,
                    cornerRadius = 12.dp
                )
                .border(
                    width = when {
                        selected -> 2.dp
                        focused -> 2.dp
                        else -> 1.dp
                    },
                    color = when {
                        selected -> BystiColors.Accent
                        focused -> BystiColors.AccentHover
                        else -> Color.White.copy(alpha = 0.14f)
                    },
                    shape = RoundedCornerShape(12.dp)
                )
        ) {
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .background(theme.sidebarBase.copy(alpha = 0.75f))
                )
                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth(0.75f).height(7.dp).clip(RoundedCornerShape(999.dp)).background(theme.elevatedBase))
                    Box(Modifier.fillMaxWidth(0.95f).height(22.dp).clip(RoundedCornerShape(6.dp)).background(theme.surfaceBase))
                    Box(Modifier.fillMaxWidth(0.55f).height(6.dp).clip(RoundedCornerShape(999.dp)).background(theme.elevatedBase))
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(BystiColors.Accent),
                    contentAlignment = Alignment.Center
                ) {
                    BystiIconView(
                        icon = BystiIcon.Check,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = BystiBackgroundTheme.labelFor(theme.id),
            color = if (selected || focused) BystiColors.TextPrimary else BystiColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun BystiCardSizeSlider(
    value: Int,
    onValueChange: (Int) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fraction = (value - SettingsRepository.MIN_CARD_SCALE).toFloat() /
        (SettingsRepository.MAX_CARD_SCALE - SettingsRepository.MIN_CARD_SCALE).toFloat()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                // Up/Down must stay free so focus can leave the slider.
                when (event.key) {
                    Key.DirectionLeft -> {
                        onValueChange((value - 5).coerceAtLeast(SettingsRepository.MIN_CARD_SCALE))
                        true
                    }
                    Key.DirectionRight -> {
                        onValueChange((value + 5).coerceAtMost(SettingsRepository.MAX_CARD_SCALE))
                        true
                    }
                    else -> false
                }
            }
            .background(if (focused) BystiColors.Accent.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.04f))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) BystiColors.Accent else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                BystiStrings.tr("Размер карточек", "Card size"),
                color = BystiColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                "$value% · ${bystiCardSize().label}",
                color = BystiColors.AccentHover,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val trackHeight = 6.dp.toPx()
            val y = size.height / 2f - trackHeight / 2f
            val radius = CornerRadius(trackHeight / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(0f, y),
                size = Size(size.width, trackHeight),
                cornerRadius = radius
            )
            drawRoundRect(
                color = BystiColors.Accent,
                topLeft = Offset(0f, y),
                size = Size(size.width * fraction, trackHeight),
                cornerRadius = radius
            )
            drawCircle(
                color = if (focused) BystiColors.AccentHover else BystiColors.Accent,
                radius = 9.dp.toPx(),
                center = Offset((size.width * fraction).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), size.height / 2f)
            )
            drawCircle(
                color = Color.White,
                radius = 4.dp.toPx(),
                center = Offset((size.width * fraction).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), size.height / 2f)
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${SettingsRepository.MIN_CARD_SCALE}%", color = BystiColors.TextDisabled, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text(BystiStrings.tr("стандарт 100%", "standard 100%"), color = BystiColors.TextDisabled, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text("${SettingsRepository.MAX_CARD_SCALE}%", color = BystiColors.TextDisabled, fontSize = 10.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (focused) BystiStrings.tr("Шаг 5% · кнопки ← →", "Step 5% · use ← →") else BystiStrings.tr("Выберите и меняйте кнопками ← →", "Choose and adjust with ← →"),
            color = BystiColors.TextSecondary,
            fontSize = 11.sp
        )
    }
}

private fun currentPlayerLabel(viewModel: SettingsViewModel): String {
    if (!viewModel.useExternalPlayer()) return "Встроенный плеер"
    return viewModel.externalPlayerPackage() ?: "Спрашивать каждый раз"
}

private fun buildPlayerDialog(
    context: android.content.Context,
    viewModel: SettingsViewModel
): SettingsChoiceDialogState {
    val packageManager = context.packageManager
    val candidates = linkedMapOf<String, android.content.pm.ResolveInfo>()
    val intents = listOf(
        Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("https://example.com/video.mp4"), "video/*"),
        Intent(Intent.ACTION_VIEW).setType("video/*"),
        Intent(Intent.ACTION_GET_CONTENT).setType("video/*")
    )
    intents.forEach { query ->
        runCatching {
            packageManager.queryIntentActivities(query, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList()).forEach { info ->
            val candidatePackage = info.activityInfo?.packageName ?: return@forEach
            if (candidatePackage != context.packageName) {
                candidates.getOrPut(candidatePackage) { info }
            }
        }
    }
    val players = candidates.values.toList()
    val entries = mutableListOf("Встроенный плеер", "Спрашивать каждый раз")
    entries.addAll(players.map { it.loadLabel(packageManager).toString() })
    val currentPackage = viewModel.externalPlayerPackage()
    val currentIndex = when {
        !viewModel.useExternalPlayer() -> 0
        currentPackage.isNullOrBlank() -> 1
        else -> (players.indexOfFirst { it.activityInfo.packageName == currentPackage } + 2).coerceAtLeast(1)
    }
    return SettingsChoiceDialogState(
        title = BystiStrings.tr("Видеоплеер", "Video player"),
        options = entries,
        selectedIndex = currentIndex,
        dismissLabel = BystiStrings.tr("Назад", "Back"),
        onSelected = { which ->
            when (which) {
                0 -> viewModel.selectBuiltInPlayer()
                1 -> viewModel.selectAskEveryTime()
                else -> players.getOrNull(which - 2)?.let { selected ->
                    viewModel.selectExternalPlayer(selected.activityInfo.packageName)
                }
            }
            Toast.makeText(context, "Плеер сохранён", Toast.LENGTH_SHORT).show()
        }
    )
}

private data class AppearanceSnapshot(
    val accent: Int,
    val themeId: String,
    val cardScale: Int,
    val recordHistory: Boolean,
    val recordProgress: Boolean,
    val seekStepSeconds: Int,
    val endAction: String,
    val videoScale: String,
    val playbackSpeed: Float,
    val qualityLabel: String?,
    val bufferSeconds: Int
)

private fun readAppearance(
    context: android.content.Context,
    repository: SettingsRepository
): AppearanceSnapshot {
    val player = PlayerPreferences(context)
    val options = player.load()
    return AppearanceSnapshot(
        accent = repository.accentColor(0xFFFF5C00.toInt()),
        themeId = repository.appTheme(),
        cardScale = repository.cardScalePercent(),
        recordHistory = repository.recordHistory(),
        recordProgress = repository.recordProgress(),
        seekStepSeconds = options.seekStepSeconds,
        endAction = options.endAction.id,
        videoScale = options.videoScale.id,
        playbackSpeed = options.playbackSpeed,
        qualityLabel = options.qualityLabel,
        bufferSeconds = player.bufferSeconds()
    )
}

private fun exportAppearanceSettings(
    context: android.content.Context,
    uri: android.net.Uri,
    snapshot: AppearanceSnapshot
) {
    val json = JSONObject()
        .put("schema", 1)
        .put("accent", snapshot.accent)
        .put("theme", snapshot.themeId)
        .put("cardScale", snapshot.cardScale)
        .put("recordHistory", snapshot.recordHistory)
        .put("recordProgress", snapshot.recordProgress)
        .put("seekStep", snapshot.seekStepSeconds)
        .put("endAction", snapshot.endAction)
        .put("videoScale", snapshot.videoScale)
        .put("playbackSpeed", snapshot.playbackSpeed.toDouble())
        .put("quality", snapshot.qualityLabel ?: JSONObject.NULL)
        .put("bufferSeconds", snapshot.bufferSeconds)
    context.contentResolver.openOutputStream(uri)?.use { output ->
        output.write(json.toString().toByteArray(Charsets.UTF_8))
    } ?: error("Не удалось открыть файл")
}

private fun importAppearanceSettings(
    context: android.content.Context,
    uri: android.net.Uri
): AppearanceSnapshot? {
    val text = context.contentResolver.openInputStream(uri)?.use { input ->
        input.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } ?: return null
    if (text.length > 64 * 1024) return null
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
    if (json.optInt("schema", 0) != 1) return null

    val repository = SettingsRepository(context)
    val themeId = BystiBackgroundTheme.byId(json.optString("theme")).id
    val cardScale = json.optInt("cardScale", SettingsRepository.DEFAULT_CARD_SCALE)
        .coerceIn(SettingsRepository.MIN_CARD_SCALE, SettingsRepository.MAX_CARD_SCALE)
    val accent = json.optInt("accent", repository.accentColor(0xFFFF5C00.toInt()))
    val seekStep = json.optInt("seekStep", 10).takeIf { it in listOf(5, 10, 15, 30) } ?: 10
    val speed = json.optDouble("playbackSpeed", 1.0).toFloat()
        .takeIf { it.isFinite() && it in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f) } ?: 1f
    val buffer = json.optInt("bufferSeconds", 50).coerceIn(10, 120)
    val endAction = json.optString("endAction", "next")
    val videoScale = json.optString("videoScale", "fit")
    val quality = json.optString("quality").takeIf { it.isNotBlank() && it != "null" }

    repository.setAccentColor(accent)
    repository.setAppTheme(themeId)
    repository.setCardScalePercent(cardScale)
    repository.setRecordHistory(json.optBoolean("recordHistory", true))
    repository.setRecordProgress(json.optBoolean("recordProgress", true))

    val player = PlayerPreferences(context)
    player.saveSeekStep(seekStep)
    player.saveEndAction(tv.boosty.player.EndAction.fromId(endAction))
    player.saveScale(tv.boosty.player.VideoScale.fromId(videoScale))
    player.saveSpeed(speed)
    player.saveQuality(quality)
    player.saveBufferSeconds(buffer)

    return AppearanceSnapshot(
        accent = accent,
        themeId = themeId,
        cardScale = cardScale,
        recordHistory = repository.recordHistory(),
        recordProgress = repository.recordProgress(),
        seekStepSeconds = seekStep,
        endAction = endAction,
        videoScale = videoScale,
        playbackSpeed = speed,
        qualityLabel = quality,
        bufferSeconds = buffer
    )
}

private fun buildPlaybackDiagnostics(context: android.content.Context): String {
    val pkg = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
    }.getOrNull()
    val versionCode = if (pkg != null && android.os.Build.VERSION.SDK_INT >= 28) {
        pkg.longVersionCode
    } else {
        @Suppress("DEPRECATION")
        pkg?.versionCode?.toLong() ?: 0L
    }
    val network = runCatching {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        when {
            caps == null -> "none"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "other"
        }
    }.getOrDefault("unknown")
    val mediaPreferences = PlayerPreferences(context)
    val options = mediaPreferences.load()
    val logFile = java.io.File(context.cacheDir, "playback_diagnostics.log")
    val log = if (logFile.exists()) {
        runCatching { logFile.readText().takeLast(80_000) }.getOrDefault("")
    } else ""
    return buildString {
        appendLine("BYSTI TV — playback diagnostics")
        appendLine("time=" + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date()))
        appendLine("version=${pkg?.versionName ?: BuildConfig.VERSION_NAME} ($versionCode)")
        appendLine("device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        appendLine("android=${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
        appendLine("network=$network")
        appendLine("player=built-in")
        appendLine("buffer=${mediaPreferences.bufferSeconds()}s")
        appendLine("quality=${options.qualityLabel ?: "auto"}")
        appendLine("speed=${options.playbackSpeed}")
        appendLine()
        appendLine("--- playback log (last 80 KB) ---")
        if (log.isBlank()) appendLine("empty: no playback errors recorded") else append(log)
        appendLine()
        appendLine("Note: stream URLs and tokens are not written to this log.")
    }
}

