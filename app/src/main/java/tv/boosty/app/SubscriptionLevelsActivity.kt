package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import java.util.Locale

class SubscriptionLevelsActivity : ComponentActivity() {
    private val blog by lazy(LazyThreadSafetyMode.NONE) {
        intent.getStringExtra(EXTRA_CREATOR_BLOG).orEmpty()
    }
    private val creatorName by lazy(LazyThreadSafetyMode.NONE) {
        intent.getStringExtra(EXTRA_CREATOR_NAME).orEmpty().ifBlank { blog }
    }
    private val creatorAvatar by lazy(LazyThreadSafetyMode.NONE) {
        intent.getStringExtra(EXTRA_CREATOR_AVATAR)
    }
    private var checkoutStarted = false

    private val factory by lazy(LazyThreadSafetyMode.NONE) {
        SubscriptionLevelsViewModelFactory(
            DefaultCatalogRepository(BoostyApiClient(applicationContext)),
            FavoriteCreatorsRepository(applicationContext),
            blog
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        window.decorView.background = BoostyBackgroundDrawable(this, settings.backgroundStyle(), accent)

        setContent {
            val vm: SubscriptionLevelsViewModel = viewModel(factory = factory)
            BystiTheme {
                SubscriptionLevelsScreen(
                    viewModel = vm,
                    creatorName = creatorName,
                    creatorAvatar = creatorAvatar,
                    blog = blog,
                    accent = BystiColors.Accent,
                    onBack = { finish() },
                    onOpenOfficialPage = { openOfficialPage() },
                    onContinue = { level -> openCheckout(level) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (checkoutStarted) {
            checkoutStarted = false
            // Returning from the official site is not proof of payment.
            // Re-read the server-owned subscription list instead.
            runCatching {
                val vm = androidx.lifecycle.ViewModelProvider(this, factory)
                    .get(SubscriptionLevelsViewModel::class.java)
                vm.verifySubscription()
            }
        }
    }

    private fun openOfficialPage() {
        val url = "https://boosty.to/${FavoriteCreatorsRepository.canonicalCreatorId(blog)}"
        startActivity(Intent(this, BoostyWebActivity::class.java)
            .putExtra(BoostyWebActivity.EXTRA_START_URL, url))
    }

    private fun openCheckout(level: CreatorSubscriptionLevel) {
        val slug = FavoriteCreatorsRepository.canonicalCreatorId(blog)
        if (!slug.matches(Regex("[A-Za-z0-9_-]+")) ||
            !level.id.matches(Regex("[A-Za-z0-9_-]+"))
        ) {
            openOfficialPage()
            return
        }
        val purchaseUrl = android.net.Uri.Builder()
            .scheme("https")
            .authority("boosty.to")
            .appendPath(slug)
            .appendPath("purchase")
            .appendPath(level.id)
            .appendQueryParameter("ssource", "DIRECT")
            .appendQueryParameter("share", "subscription_link")
            .build()
            .toString()
        checkoutStarted = true
        startActivity(Intent(this, BoostyWebActivity::class.java)
            .putExtra(BoostyWebActivity.EXTRA_START_URL, purchaseUrl)
            .putExtra(BoostyWebActivity.EXTRA_CHECKOUT_MODE, true))
    }

    companion object {
        const val EXTRA_CREATOR_BLOG = "tv.boosty.app.extra.SUBSCRIPTION_CREATOR_BLOG"
        const val EXTRA_CREATOR_NAME = "tv.boosty.app.extra.SUBSCRIPTION_CREATOR_NAME"
        const val EXTRA_CREATOR_AVATAR = "tv.boosty.app.extra.SUBSCRIPTION_CREATOR_AVATAR"
    }
}

@Composable
private fun SubscriptionLevelsScreen(
    viewModel: SubscriptionLevelsViewModel,
    creatorName: String,
    creatorAvatar: String?,
    blog: String,
    accent: Color,
    onBack: () -> Unit,
    onOpenOfficialPage: () -> Unit,
    onContinue: (CreatorSubscriptionLevel) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val firstLevelFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    BackHandler(onBack = onBack)

    LaunchedEffect(state.levels, state.error) {
        if (state.levels.isNotEmpty() && state.error == null) {
            runCatching { firstLevelFocus.requestFocus() }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp)) {
        BystiPageHeader(
            title = BystiStrings.tr("Подписка на автора", "Author subscription"),
            subtitle = BystiStrings.tr("Уровни поддержки", "Support levels"),
            modifier = Modifier.padding(bottom = 10.dp),
            trailing = {
                BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, accent = accent, icon = BystiIcon.Back)
            }
        )

        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CatalogImage(creatorAvatar, Modifier.size(54.dp).clip(CircleShape), maxWidth = 256, maxHeight = 256)
            Column(Modifier.padding(start = 14.dp)) {
                Text(creatorName, color = BystiColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(BystiStrings.tr("Выберите подходящий уровень поддержки", "Choose a support level"), color = BystiColors.TextSecondary, fontSize = 13.sp)
            }
        }

        if (state.isCheckingSubscription) {
            Text(BystiStrings.tr("Проверяем текущую подписку…", "Checking current subscription…"), color = BystiColors.TextSecondary, fontSize = 13.sp)
        } else if (state.subscriptionKnown && state.isSubscribed) {
            Text("✓ Подписка подтверждена данными Boosty", color = BystiColors.Success, fontSize = 14.sp)
        } else if (state.subscriptionKnown) {
            Text(BystiStrings.tr("Активная подписка не подтверждена данными Boosty.", "Active subscription is not confirmed by Boosty."), color = BystiColors.TextSecondary, fontSize = 13.sp)
        } else if (state.verificationError != null) {
            Text(BystiStrings.tr("Не удалось проверить подписку: ${state.verificationError}", "Could not verify subscription: ${state.verificationError}"), color = BystiColors.Warning, fontSize = 13.sp)
            BystiPillButton(BystiStrings.tr("Повторить проверку", "Retry check"), { viewModel.verifySubscription() }, accent = accent, icon = BystiIcon.Refresh)
        }

        when {
            state.isLoading -> BystiLoadingState(BystiStrings.tr("Загружаем уровни подписки…", "Loading support levels…"), modifier = Modifier.weight(1f))
            state.error != null -> BystiMessageState(
                title = BystiStrings.tr("Не удалось загрузить уровни", "Could not load levels"),
                message = state.error.orEmpty(),
                modifier = Modifier.weight(1f),
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = { viewModel.loadLevels() }
            )
            state.levels.isEmpty() -> BystiMessageState(
                title = BystiStrings.tr("Уровни не найдены", "No levels found"),
                message = BystiStrings.tr("У автора нет доступных уровней подписки.", "This author has no available support levels."),
                modifier = Modifier.weight(1f),
                actionText = BystiStrings.tr("Открыть Boosty", "Open Boosty"),
                onAction = onOpenOfficialPage
            )
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.levels, key = { it.id }) { level ->
                        val selected = state.selectedLevelId == level.id
                        BoostyGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 104.dp)
                                .then(if (level.id == state.levels.firstOrNull()?.id) Modifier.focusRequester(firstLevelFocus) else Modifier),
                            accent = if (selected) accent else BystiColors.TextDisabled,
                            onClick = { viewModel.selectLevel(level.id) }
                        ) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(level.name, color = BystiColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        if (selected) BystiStrings.tr("✓ ВЫБРАНО", "✓ SELECTED") else BystiStrings.tr("ВЫБРАТЬ", "SELECT"),
                                        color = if (selected) accent else BystiColors.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    subscriptionPrice(level),
                                    color = BystiColors.Warning,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                if (level.description.isNotBlank()) {
                                    Text(
                                        level.description,
                                        color = BystiColors.TextSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 5.dp)
                                    )
                                }
                                if (level.isLimited == true) {
                                    Text(
                                        level.availableSlots?.let { BystiStrings.tr("Ограниченный уровень • мест: $it", "Limited level • slots: $it") }
                                            ?: BystiStrings.tr("Количество мест ограничено", "Limited number of slots"),
                                        color = BystiColors.Warning,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    BoostyGlassButton(
                        if (state.subscriptionKnown && state.isSubscribed) BystiStrings.tr("Подписка активна", "Subscription active") else BystiStrings.tr("Продолжить к оформлению", "Continue to checkout"),
                        onClick = { state.levels.firstOrNull { it.id == state.selectedLevelId }?.let(onContinue) },
                        accent = accent,
                        enabled = !state.isCheckingSubscription &&
                            !(state.subscriptionKnown && state.isSubscribed) && state.selectedLevelId != null
                    )
                }
            }
        }
    }
}

private fun subscriptionPrice(level: CreatorSubscriptionLevel): String {
    if (level.price == 0.0 && level.currencyPrices.values.all { it == 0.0 }) return BystiStrings.tr("Бесплатный уровень", "Free level")
    if (level.currencyPrices.isNotEmpty()) {
        return level.currencyPrices.entries.joinToString("  •  ") { (currency, amount) ->
            "${formatSubscriptionNumber(amount)} $currency"
        }
    }
    return level.price?.let { BystiStrings.tr("Цена: ${formatSubscriptionNumber(it)} (валюта не указана Boosty)", "Price: ${formatSubscriptionNumber(it)} (currency not provided by Boosty)") }
        ?: BystiStrings.tr("Стоимость не предоставлена Boosty", "Price is not provided by Boosty")
}

private fun formatSubscriptionNumber(value: Double): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
    }.format(value)
