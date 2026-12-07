package tv.boosty.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BystiSection(val label: String, val icon: BystiIcon) {
    Home("Главная", BystiIcon.Home),
    Catalog("Видео", BystiIcon.Catalog),
    Subscriptions("Подписки", BystiIcon.Subscriptions),
    Live("Эфиры", BystiIcon.Live),
    Search("Авторы", BystiIcon.Search),
    History("Библиотека", BystiIcon.History),
    Settings("Настройки", BystiIcon.Settings);

    fun displayLabel(): String = when (this) {
        Home -> BystiStrings.tr("Главная", "Home")
        Catalog -> BystiStrings.tr("Видео", "Videos")
        Subscriptions -> BystiStrings.tr("Подписки", "Subscriptions")
        Live -> BystiStrings.tr("Эфиры", "Live")
        Search -> BystiStrings.tr("Авторы", "Authors")
        History -> BystiStrings.tr("Библиотека", "Library")
        Settings -> BystiStrings.tr("Настройки", "Settings")
    }

    companion object {
        val defaultOrder: List<BystiSection> = entries.toList()

        fun visibleFromSettings(settings: tv.boosty.settings.SettingsRepository): List<BystiSection> {
            val raw = settings.sidebarSections()?.trim().orEmpty()
            if (raw.isBlank()) return defaultOrder
            val names = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val byName = entries.associateBy { it.name }
            val ordered = LinkedHashSet<BystiSection>()
            names.forEach { name -> byName[name]?.let { ordered.add(it) } }
            // Always keep Home and Settings accessible.
            ordered.add(Home)
            ordered.add(Settings)
            // Keep Home first and Settings last for predictable navigation.
            val middle = ordered.filter { it != Home && it != Settings }
            return listOf(Home) + middle + listOf(Settings)
        }
    }
}

/**
 * Launches a top-level screen from anywhere in the app.
 *
 * Activities stay independent (each one keeps its own ViewModel and extras),
 * so the sidebar is just a thin router over the existing entry points.
 */
object BystiNavigator {
    fun open(context: Context, section: BystiSection) {
        // Tapping the already open section should not stack another copy.
        val alreadyOpen = when (section) {
            BystiSection.Home -> context is MainActivity
            BystiSection.Settings -> context is BystiSettingsActivity
            BystiSection.Catalog -> context is BystiCatalogActivity
            BystiSection.Subscriptions -> context is ComposeSubscriptionsActivity
            BystiSection.Live -> context is ComposeLiveActivity
            BystiSection.Search -> context is CreatorSearchActivity
            BystiSection.History -> context is ComposeHistoryActivity
        }
        if (alreadyOpen) return
        val intent = when (section) {
            BystiSection.Home -> Intent(context, MainActivity::class.java)
            BystiSection.Catalog -> Intent(context, BystiCatalogActivity::class.java)
            BystiSection.Subscriptions ->
                Intent(context, ComposeSubscriptionsActivity::class.java)
                    .putExtra(CatalogContract.EXTRA_MODE, "subscriptions")
            BystiSection.Live ->
                Intent(context, ComposeLiveActivity::class.java)
                    .putExtra(CatalogContract.EXTRA_MODE, "live")
            BystiSection.Search -> Intent(context, CreatorSearchActivity::class.java)
            BystiSection.History ->
                Intent(context, ComposeHistoryActivity::class.java)
                    .putExtra(CatalogContract.EXTRA_MODE, "history")
            BystiSection.Settings -> Intent(context, BystiSettingsActivity::class.java)
        }
        if (section == BystiSection.Home) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { context.startActivity(intent) }
    }
}

/**
 * App shell: fixed dark canvas with a left navigation rail and a content area.
 * Used by every top-level screen so navigation never jumps between layouts.
 */
@Composable
fun BystiAppFrame(
    section: BystiSection,
    accountName: String = "",
    focusSidebarOnStart: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val resolvedAccount = accountName.ifBlank {
        context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
            .getString("account_display_name", "")
            .orEmpty()
    }
    Row(modifier = Modifier.fillMaxSize()) {
        BystiSidebar(
            active = section,
            accountName = resolvedAccount,
            focusActive = focusSidebarOnStart,
            onSelect = { target -> BystiNavigator.open(context, target) }
        )
        Box(Modifier.width(1.dp).fillMaxHeight().background(BystiColors.Divider))
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) { content() }
    }
}

/** Canvas for detail screens that do not need the navigation rail. */
@Composable
fun BystiSidebar(
    active: BystiSection,
    accountName: String,
    onSelect: (BystiSection) -> Unit,
    modifier: Modifier = Modifier,
    focusActive: Boolean = false,
    onSidebarFocused: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val settings = remember { tv.boosty.settings.SettingsRepository(context) }
    val activeRequester = remember { FocusRequester() }
    // Dynamic rail: icons only while content is focused, full labels as soon as
    // the user moves focus into the menu. Width changes instantly (no animation)
    // so low-end TV boxes do not spend frames on a reflow tween.
    var sidebarFocused by remember { mutableStateOf(false) }
    val expanded = sidebarFocused
    // The rail is truly dynamic: compact icon width when content is focused,
    // full width with labels as soon as the user enters the menu.
    val width = if (expanded) BystiDimens.SidebarWidth else BystiDimens.SidebarCollapsedWidth
    LaunchedEffect(focusActive) {
        if (focusActive) runCatching { activeRequester.requestFocus() }
    }
    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .onFocusChanged {
                sidebarFocused = it.hasFocus
                if (it.hasFocus) onSidebarFocused?.invoke()
            }
            .focusGroup()
            .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
            .background(BystiColors.Sidebar)
            .padding(start = 12.dp, end = 10.dp, top = 22.dp, bottom = 18.dp)
    ) {
        BystiLogo(
            expanded = expanded,
            modifier = Modifier.padding(bottom = 26.dp)
        )
        val visibleSections = remember { BystiSection.visibleFromSettings(settings) }
        visibleSections
            .filter { it != BystiSection.Settings }
            .forEach { section ->
                BystiSidebarItem(
                    section = section,
                    active = section == active,
                    expanded = expanded,
                    onClick = { onSelect(section) },
                    modifier = if (section == active && focusActive) {
                        Modifier.focusRequester(activeRequester)
                    } else {
                        Modifier
                    },
                    onFocusChanged = { sidebarFocused = it }
                )
                Spacer(Modifier.height(4.dp))
            }
        Spacer(Modifier.weight(1f))
        if (expanded) {
            BystiSidebarClock(Modifier.padding(start = 10.dp, bottom = 10.dp))
        }
        BystiAccountChip(
            accountName = accountName,
            expanded = expanded,
            modifier = Modifier.padding(
                start = if (expanded) 4.dp else 0.dp,
                end = if (expanded) 2.dp else 0.dp,
                bottom = 10.dp
            )
        )
        BystiSidebarItem(
            section = BystiSection.Settings,
            active = active == BystiSection.Settings,
            expanded = expanded,
            onClick = { onSelect(BystiSection.Settings) },
            onFocusChanged = { sidebarFocused = it }
        )
    }
}

@Composable
private fun BystiLogo(expanded: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(BystiColors.Accent.copy(alpha = 0.20f))
                .border(1.5.dp, BystiColors.Accent, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            BystiIconView(
                icon = BystiIcon.Play,
                tint = BystiColors.Accent,
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.4.dp
            )
        }
        if (expanded) {
            Spacer(Modifier.width(9.dp))
            Column {
                Text(
                    text = "BYSTI",
                    color = BystiColors.TextPrimary,
                    fontSize = 21.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp
                )
                Text(
                    text = "TV",
                    color = BystiColors.Accent,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

@Composable
private fun BystiSidebarItem(
    section: BystiSection,
    active: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            }
            .clip(shape)
            .background(
                when {
                    focused -> BystiColors.SurfaceElevated
                    active -> Color.White.copy(alpha = 0.06f)
                    else -> Color.Transparent
                }
            )
            .border(
                width = when {
                    focused -> 2.dp
                    active -> 1.dp
                    else -> 0.dp
                },
                color = when {
                    focused -> BystiColors.TextPrimary
                    active -> BystiColors.Accent.copy(alpha = 0.40f)
                    else -> Color.Transparent
                },
                shape = shape
            )
            .clickable(
                role = Role.Button,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .padding(horizontal = if (expanded) 8.dp else 0.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
    ) {
        BystiIconView(
            icon = section.icon,
            tint = when {
                focused -> BystiColors.TextPrimary
                active -> BystiColors.Accent
                else -> BystiColors.TextSecondary
            },
            modifier = Modifier.size(18.dp)
        )
        if (expanded) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = section.displayLabel(),
                color = if (active || focused) BystiColors.TextPrimary else BystiColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (active || focused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (active) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(15.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(BystiColors.Accent)
                )
            }
        }
    }
}

@Composable
private fun BystiSidebarClock(modifier: Modifier = Modifier) {
    var clock by remember { mutableStateOf(currentClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = currentClock()
            kotlinx.coroutines.delay(30_000L)
        }
    }
    Text(
        text = clock,
        color = BystiColors.TextPrimary,
        fontSize = 17.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier,
        letterSpacing = 0.4.sp
    )
}

@Composable
private fun BystiAccountChip(
    accountName: String,
    expanded: Boolean,
    modifier: Modifier = Modifier
) {
    val label = accountName
        .replace("Вход сохранён · ", "")
        .replace("Вход сохранён на устройстве", "Гость")
        .ifBlank { "Гость" }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = if (expanded) 8.dp else 0.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(24.dp).clip(CircleShape).background(BystiColors.Accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.firstOrNull()?.uppercase() ?: "B",
                color = BystiColors.Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (expanded) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = BystiColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Big page heading with an optional subtitle. */

private fun currentClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
