package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class ComposeLiveActivity : ComponentActivity() {
    private val viewModelFactory by lazy(LazyThreadSafetyMode.NONE) {
        LiveViewModelFactory(DefaultLiveRepository(BoostyApiClient(applicationContext)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        val backgroundStyle = settings.backgroundStyle()
        window.decorView.background = BoostyBackgroundDrawable(this, backgroundStyle, accent)

        setContent {
            val liveViewModel: LiveViewModel = viewModel(factory = viewModelFactory)
            var missingStreamDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
            BystiTheme {
                BystiAppFrame(section = BystiSection.Live) {
                    LiveScreen(
                        viewModel = liveViewModel,
                        accent = BystiColors.Accent,
                        onBack = { finish() },
                        onPlayLive = { creator, status ->
                            val streamUrl = status.streamUrl
                            if (streamUrl.isNullOrBlank()) {
                                missingStreamDialog = creator.name to status.title
                            } else {
                                startActivity(
                                    Intent(this@ComposeLiveActivity, NativePlayerActivity::class.java)
                                        .putExtra(NativePlayerActivity.EXTRA_STREAM_URL, streamUrl)
                                        .putExtra(NativePlayerActivity.EXTRA_MEDIA_ID, "live_${creator.blogUrl}")
                                        .putExtra(NativePlayerActivity.EXTRA_MEDIA_TITLE, status.title.ifBlank { creator.name })
                                        .putExtra(NativePlayerActivity.EXTRA_REFERER, "https://boosty.to/${creator.blogUrl}/")
                                )
                            }
                        }
                    )
                    missingStreamDialog?.let { (creatorName, streamTitle) ->
                        AlertDialog(
                            onDismissRequest = { missingStreamDialog = null },
                            title = { Text("Эфир обнаружен") },
                            text = {
                                Text(
                                    "У автора «$creatorName» обнаружен активный эфир «${streamTitle.ifBlank { "Прямой эфир" }}», " +
                                        "но Boosty не предоставил прямой HLS/DASH-адрес для отдельного плеера."
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { missingStreamDialog = null }) {
                                    Text("OK")
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveScreen(
    viewModel: LiveViewModel,
    accent: Color,
    onBack: () -> Unit,
    onPlayLive: (BoostyApiClient.Creator, BoostyApiClient.LiveStatus) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val firstCard = remember { FocusRequester() }

    LaunchedEffect(state.creators) {
        if (state.creators.isNotEmpty()) runCatching { firstCard.requestFocus() }
    }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp)) {
        BystiPageHeader(
            title = BystiStrings.tr("Эфиры", "Live"),
            subtitle = BystiStrings.tr("Прямые трансляции ваших авторов", "Live streams from your authors"),
            modifier = Modifier.padding(bottom = 14.dp),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BystiPillButton(
                        BystiStrings.tr("Проверить", "Check"),
                        onClick = { viewModel.refresh() },
                        accent = accent,
                        icon = BystiIcon.Refresh,
                        enabled = !state.isLoading
                    )
                    BystiPillButton(
                        BystiStrings.tr("Назад", "Back"),
                        onClick = onBack,
                        accent = accent,
                        icon = BystiIcon.Back
                    )
                }
            }
        )

        when {
            state.isLoading -> BystiLoadingState(BystiStrings.tr("Проверяем эфиры…", "Checking live streams…"))
            state.error != null -> BystiMessageState(
                title = BystiStrings.tr("Не удалось проверить эфиры", "Could not check live streams"),
                message = state.error.orEmpty(),
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = { viewModel.refresh() }
            )
            state.creators.isEmpty() -> BystiMessageState(
                title = BystiStrings.tr("Подписок не найдено", "No subscriptions found"),
                message = BystiStrings.tr("Подпишитесь на авторов в Boosty, чтобы видеть их трансляции.", "Subscribe to authors on Boosty to see their streams.")
            )
            else -> {
                Text(
                    BystiStrings.tr("Красная точка — автор в эфире. Серая — активной трансляции нет.", "Red dot — author is live. Gray — no active stream."),
                    color = BystiColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = BystiDimens.CardWidth),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(state.creators, key = { _, item -> item.creator.blogUrl }) { index, item ->
                        LiveCreatorCard(
                            item = item,
                            accent = accent,
                            modifier = Modifier.then(if (index == 0) Modifier.focusRequester(firstCard) else Modifier),
                            onClick = {
                                if (item.status.isLive) onPlayLive(item.creator, item.status)
                                else Toast.makeText(context, BystiStrings.tr("Сейчас активная трансляция не обнаружена", "No active stream detected"), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveCreatorCard(
    item: CreatorLiveInfo,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isLive = item.status.isLive

    BoostyGlassCard(
        modifier = modifier.fillMaxWidth().height((208f * bystiCardSizeFactor()).dp),
        accent = accent,
        radius = 14.dp,
        onClick = onClick
    ) {
        Column(
            Modifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size((92f * bystiCardSizeFactor()).dp), contentAlignment = Alignment.TopEnd) {
                CatalogImage(
                    item.creator.avatar,
                    Modifier.fillMaxSize().clip(CircleShape),
                    maxWidth = 256,
                    maxHeight = 256
                )
                Box(
                    Modifier
                        .padding(5.dp)
                        .size(18.dp)
                        .background(if (isLive) BystiColors.Live else BystiColors.TextDisabled, CircleShape)
                        .border(2.dp, Color.White, CircleShape)
                )
            }
            Text(
                item.creator.name,
                color = BystiColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                if (isLive) BystiStrings.tr("● В ЭФИРЕ", "● LIVE") else BystiStrings.tr("Эфир не активен", "Not live"),
                color = if (isLive) BystiColors.Live else BystiColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isLive) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
    }
}
