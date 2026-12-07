package tv.boosty.app

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.concurrent.Executors

/**
 * Phone pairing based on the Boosty VP flow: the TV serves a one-shot local
 * page, the phone seals its Boosty session with the key from the QR, and the
 * TV stores the resulting tokens. No typing of a TV keyboard.
 */
class BystiPairingActivity : ComponentActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private var server: BystiPairingServer? = null
    private var uiState by mutableStateOf<PairingUiState>(PairingUiState.Starting)
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        setContent {
            BystiTheme {
                BystiScreen {
                    PairingScreen(
                        state = uiState,
                        onRetry = ::startPairing,
                        onBack = { finish() }
                    )
                }
            }
        }
        startPairing()
    }

    private fun startPairing() {
        server?.stop()
        uiState = PairingUiState.Starting
        val pairing = BystiPairingServer(this)
        server = pairing
        when (val result = pairing.start { auth, clientId ->
            acceptSession(auth, clientId)
        }) {
            is BystiPairingStartResult.Ready -> {
                val qr = runCatching { qrBitmap(result.offer.url) }.getOrNull()
                uiState = PairingUiState.Waiting(result.offer, qr)
            }
            is BystiPairingStartResult.Failed -> {
                uiState = PairingUiState.Failed(result.message)
            }
        }
    }

    private fun acceptSession(auth: String, clientId: String) {
        runOnUiThread { uiState = PairingUiState.Receiving }
        io.execute {
            val result = runCatching {
                BoostyApiClient(this).importSession(auth, clientId)
            }
            runOnUiThread {
                result.onSuccess {
                    getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                        .putBoolean(MainActivity.KEY_SESSION_SAVED, true)
                        .remove("account_display_name")
                        .apply()
                    uiState = PairingUiState.Success
                    handler.postDelayed({
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        )
                        finish()
                    }, 900L)
                }.onFailure { failure ->
                    uiState = PairingUiState.Failed(
                        failure.message ?: BystiStrings.tr("Не удалось сохранить сессию Boosty", "Could not save the Boosty session")
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        server?.stop()
        io.shutdownNow()
        super.onDestroy()
    }

    private fun qrBitmap(content: String, size: Int = 640): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val pixels = IntArray(matrix.width * matrix.height)
        for (y in 0 until matrix.height) {
            val row = y * matrix.width
            for (x in 0 until matrix.width) {
                pixels[row + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        return Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
            .apply { setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height) }
    }
}

private sealed interface PairingUiState {
    data object Starting : PairingUiState
    data class Waiting(val offer: BystiPairingOffer, val qr: Bitmap?) : PairingUiState
    data object Receiving : PairingUiState
    data object Success : PairingUiState
    data class Failed(val message: String) : PairingUiState
}

@Composable
private fun PairingScreen(
    state: PairingUiState,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 34.dp, vertical = 24.dp)
    ) {
        BystiPageHeader(
            title = BystiStrings.tr("Вход с телефона", "Phone sign-in"),
            subtitle = BystiStrings.tr("Подключите Boosty через QR-код", "Connect Boosty with a QR code"),
            modifier = Modifier.padding(bottom = 18.dp),
            trailing = { BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, icon = BystiIcon.Back) }
        )

        when (state) {
            PairingUiState.Starting -> BystiLoadingState(
                BystiStrings.tr("Готовим подключение…", "Preparing connection…"),
                modifier = Modifier.height(280.dp)
            )

            is PairingUiState.Failed -> BystiMessageState(
                title = BystiStrings.tr("Не удалось включить подключение", "Could not start the connection"),
                message = state.message,
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = onRetry
            )

            PairingUiState.Receiving -> BystiLoadingState(
                BystiStrings.tr("Получаем сессию с телефона…", "Receiving the session from your phone…"),
                modifier = Modifier.height(280.dp)
            )

            PairingUiState.Success -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 50.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(BystiStrings.tr("Готово", "Done"), color = BystiColors.Accent, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(
                    BystiStrings.tr("Сессия Boosty сохранена. Открываем главный экран…", "Boosty session saved. Opening Home…"),
                    color = BystiColors.TextSecondary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            is PairingUiState.Waiting -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(34.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .width(330.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.White)
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (state.qr != null) {
                        Image(
                            bitmap = state.qr.asImageBitmap(),
                            contentDescription = "QR-код для входа с телефона",
                            modifier = Modifier.size(294.dp),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Text("QR недоступен", color = Color.Black, fontSize = 16.sp)
                    }
                }

                Column(Modifier.weight(1f)) {
                    Text(
                        BystiStrings.tr("Отсканируйте QR камерой телефона", "Scan the QR code with your phone camera"),
                        color = BystiColors.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        BystiStrings.tr("Телефон и телевизор должны быть в одной Wi-Fi сети.", "The phone and TV must be on the same Wi-Fi network."),
                        color = BystiColors.TextSecondary,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(18.dp))
                    listOf(
                        "1. Откройте ссылку с телефона.",
                        "2. Скопируйте код закладки на странице и сохраните его как закладку браузера.",
                        "3. Откройте Boosty на телефоне и войдите в аккаунт.",
                        "4. Запустите закладку на странице Boosty — сессия придёт на телевизор."
                    ).forEach { step ->
                        Text(
                            step,
                            color = BystiColors.TextPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.offer.url,
                        color = BystiColors.Accent,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        BystiPillButton(BystiStrings.tr("Обновить QR", "Refresh QR"), onRetry, icon = BystiIcon.Refresh)
                    }
                }
            }
        }
    }
}
