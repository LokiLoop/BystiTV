package tv.boosty.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import java.util.concurrent.Executors

/** Phone + SMS-code sign-in, matching Boosty's web client flow. */
class BystiPhoneLoginActivity : ComponentActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val deviceId = UUID.randomUUID().toString()

    private var phone by mutableStateOf("+7")
    private var code by mutableStateOf("")
    private var challenge by mutableStateOf<BoostyApiClient.PhoneChallenge?>(null)
    private var busy by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var notice by mutableStateOf(BystiStrings.tr("Введите номер, привязанный к Boosty", "Enter the phone number linked to Boosty"))
    private var resendIn by mutableIntStateOf(0)
    private val resendTicker = object : Runnable {
        override fun run() {
            if (resendIn > 0) {
                resendIn -= 1
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        setContent {
            BystiTheme {
                BystiScreen {
                    PhoneLoginScreen(
                        phone = phone,
                        code = code,
                        codeStep = challenge != null,
                        busy = busy,
                        error = error,
                        notice = notice,
                        resendIn = resendIn,
                        onPhoneChange = { value ->
                            if (!busy) {
                                phone = value.filter { it.isDigit() || it == '+' }.take(16)
                                error = null
                            }
                        },
                        onCodeChange = { value ->
                            if (!busy) {
                                code = value.filter(Char::isDigit).take(6)
                                error = null
                            }
                        },
                        onRequestCode = ::requestCode,
                        onConfirm = ::confirmCode,
                        onResend = ::requestCode,
                        onChangePhone = {
                            challenge = null
                            code = ""
                            resendIn = 0
                            error = null
                            notice = BystiStrings.tr("Введите номер, привязанный к Boosty", "Enter the phone number linked to Boosty")
                        },
                        onOpenQr = {
                            startActivity(Intent(this@BystiPhoneLoginActivity, BystiPairingActivity::class.java))
                        },
                        onBack = { finish() }
                    )
                }
            }
        }
    }

    private fun requestCode() {
        if (busy) return
        val normalized = normalizePhone(phone)
        if (normalized == null) {
            error = BystiStrings.tr("Введите номер в формате +7 999 123-45-67", "Enter a number like +7 999 123-45-67")
            return
        }
        busy = true
        error = null
        io.execute {
            val result = runCatching {
                BoostyApiClient(this).requestPhoneCode(normalized, deviceId)
            }
            runOnUiThread {
                busy = false
                result.onSuccess { value ->
                    challenge = value
                    notice = when (value.delivery?.lowercase()) {
                        "sms" -> BystiStrings.tr("Код отправлен по SMS", "Code sent by SMS")
                        "call" -> BystiStrings.tr("Код продиктуют звонком", "Code will be provided by call")
                        else -> BystiStrings.tr("Код отправлен", "Code sent")
                    }
                    error = null
                    resendIn = 120
                    startResendTicker()
                }.onFailure { failure ->
                    error = failure.message ?: BystiStrings.tr("Не удалось отправить код", "Could not send the code")
                }
            }
        }
    }

    private fun confirmCode() {
        val currentChallenge = challenge ?: return
        if (busy) return
        if (code.length != 6) {
            error = BystiStrings.tr("Введите шестизначный код из SMS", "Enter the 6-digit SMS code")
            return
        }
        val normalized = normalizePhone(phone) ?: return
        busy = true
        error = null
        io.execute {
            val result = runCatching {
                BoostyApiClient(this).confirmPhoneCode(normalized, currentChallenge.verificationId, code, deviceId)
            }
            runOnUiThread {
                busy = false
                result.onSuccess {
                    getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                        .putBoolean(MainActivity.KEY_SESSION_SAVED, true)
                        .remove("account_display_name")
                        .apply()
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                    finish()
                }.onFailure { failure ->
                    error = failure.message ?: BystiStrings.tr("Не удалось войти", "Could not sign in")
                }
            }
        }
    }

    private fun startResendTicker() {
        handler.removeCallbacks(resendTicker)
        handler.postDelayed(resendTicker, 1_000L)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }
}

internal fun normalizePhone(value: String): String? {
    val digits = value.filter { it in '0'..'9' }
    if (digits.length !in 8..15) return null
    return "+" + if (!value.trim().startsWith('+') && digits.length == 11 && digits.startsWith("8")) {
        "7" + digits.drop(1)
    } else {
        digits
    }
}

@Composable
private fun PhoneLoginScreen(
    phone: String,
    code: String,
    codeStep: Boolean,
    busy: Boolean,
    error: String?,
    notice: String?,
    resendIn: Int,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onConfirm: () -> Unit,
    onResend: () -> Unit,
    onChangePhone: () -> Unit,
    onOpenQr: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val phoneFocus = remember { FocusRequester() }
    val codeFocus = remember { FocusRequester() }
    LaunchedEffect(codeStep) {
        if (codeStep) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            runCatching { codeFocus.requestFocus() }
        } else {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { phoneFocus.requestFocus() }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 34.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
            BystiPageHeader(
                title = BystiStrings.tr("Вход по телефону", "Phone sign-in"),
                subtitle = BystiStrings.tr("Номер и SMS-код от Boosty", "Boosty phone number and SMS code"),
                modifier = Modifier.padding(bottom = 20.dp),
                trailing = { BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, icon = BystiIcon.Back) }
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(BystiColors.Surface)
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    if (codeStep) BystiStrings.tr("Введите код из SMS", "Enter the SMS code") else BystiStrings.tr("Введите номер телефона", "Enter phone number"),
                    color = BystiColors.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    notice ?: "",
                    color = BystiColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = onPhoneChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(phoneFocus),
                    singleLine = true,
                    enabled = !busy && !codeStep,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    label = { Text(BystiStrings.tr("Телефон", "Phone")) },
                    placeholder = { Text("+7 999 123-45-67") }
                )

                if (codeStep) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = onCodeChange,
                        modifier = Modifier.fillMaxWidth().focusRequester(codeFocus),
                        singleLine = true,
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        label = { Text(BystiStrings.tr("Код из SMS", "SMS code")) },
                        placeholder = { Text("6 цифр") }
                    )
                }

                if (error != null) {
                    Text(
                        error,
                        color = BystiColors.Warning,
                        fontSize = 13.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!codeStep) {
                        BystiPillButton(
                            BystiStrings.tr("Получить код", "Get code"),
                            onClick = onRequestCode,
                            primary = true,
                            enabled = !busy,
                            icon = BystiIcon.User
                        )
                    } else {
                        BystiPillButton(
                            if (busy) BystiStrings.tr("Проверяем…", "Checking…") else BystiStrings.tr("Войти", "Sign in"),
                            onClick = onConfirm,
                            primary = true,
                            enabled = !busy && code.length == 6,
                            icon = BystiIcon.Check
                        )
                        BystiPillButton(
                            if (resendIn > 0) BystiStrings.tr("Код через ${resendIn}с", "Code in ${resendIn}s") else BystiStrings.tr("Отправить снова", "Send again"),
                            onClick = onResend,
                            enabled = !busy && resendIn == 0,
                            icon = BystiIcon.Refresh
                        )
                        BystiPillButton(
                            BystiStrings.tr("Изменить номер", "Change number"),
                            onClick = onChangePhone,
                            enabled = !busy,
                            icon = BystiIcon.Back
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BystiPillButton(
                        BystiStrings.tr("Вход по QR", "QR sign-in"),
                        onClick = onOpenQr,
                        enabled = !busy,
                        icon = BystiIcon.Wifi
                    )
                    Text(
                        BystiStrings.tr("Введите номер, привязанный к Boosty. Код придёт по SMS; аккаунт останется на этом телевизоре.", "Enter the phone number linked to Boosty. You will receive an SMS code; the account stays on this TV."),
                        color = BystiColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
