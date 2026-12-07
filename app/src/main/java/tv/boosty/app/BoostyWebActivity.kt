package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.text.InputType
import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager

/**
 * Official Boosty browser hosted by Android WebView.
 *
 * The browser chrome is native Android UI so it stays lightweight on Android TV.
 * WebView retains its own origin styling, cookies, JavaScript and official checkout flow.
 */
class BoostyWebActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var loadingBar: ProgressBar
    private lateinit var errorStatus: TextView
    private lateinit var toolbar: LinearLayout
    private lateinit var page: FrameLayout
    private lateinit var cursorView: RemoteCursorView
    private lateinit var addressField: EditText
    private lateinit var backButton: Button
    private lateinit var forwardButton: Button
    private lateinit var reloadButton: Button
    private lateinit var stopButton: Button
    private lateinit var pointerToggleButton: Button
    private lateinit var saveSessionButton: Button

    private var pointerMode = true
    private var cursorX = 480f
    private var cursorY = 270f
    private var cursorInitialized = false
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var cursorAnimator: ValueAnimator? = null
    private var scrollAnimator: ValueAnimator? = null
    private var pageLoading = false

    private val accentColor: Int by lazy {
        SettingsRepository(this).accentColor(Color.rgb(255, 92, 0))
    }
    private val themeColors: BrowserThemeColors by lazy {
        val mode = SettingsRepository(this).backgroundOverlay() ?: "dark"
        when (mode) {
            "light" -> BrowserThemeColors(
                panel = Color.argb(232, 247, 248, 250),
                raised = Color.argb(242, 255, 255, 255),
                text = Color.rgb(30, 32, 36),
                secondaryText = Color.rgb(85, 90, 98),
                border = Color.argb(110, 30, 32, 36)
            )
            "transparent" -> BrowserThemeColors(
                panel = Color.argb(164, 20, 23, 30),
                raised = Color.argb(190, 36, 40, 49),
                text = Color.WHITE,
                secondaryText = Color.rgb(218, 221, 228),
                border = Color.argb(40, 255, 255, 255)
            )
            else -> BrowserThemeColors(
                panel = Color.argb(238, 20, 20, 24),
                raised = Color.argb(246, 28, 28, 34),
                text = Color.WHITE,
                secondaryText = Color.rgb(168, 168, 178),
                border = Color.argb(40, 255, 255, 255)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        CookieManager.getInstance().setAcceptCookie(true)

        val colors = themeColors
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(10, 10, 12))
        }
        toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = roundedBackground(colors.panel, colors.border, 18)
        }

        backButton = toolbarButton("‹", BystiStrings.tr("Назад", "Back")) {
            if (webView.canGoBack()) webView.goBack() else finish()
        }
        forwardButton = toolbarButton("›", BystiStrings.tr("Вперёд", "Forward")) {
            if (webView.canGoForward()) webView.goForward()
        }
        reloadButton = toolbarButton("↻", BystiStrings.tr("Обновить", "Refresh")) { webView.reload() }
        stopButton = toolbarButton("×", BystiStrings.tr("Остановить загрузку", "Stop loading")) { stopLoadingPage() }.apply {
            visibility = View.GONE
        }
        toolbar.addView(backButton)
        toolbar.addView(forwardButton)
        toolbar.addView(reloadButton)
        toolbar.addView(stopButton)

        addressField = EditText(this).apply {
            setSingleLine(true)
            textSize = 11f
            setTextColor(colors.text)
            setHintTextColor(colors.secondaryText)
            hint = BystiStrings.tr("Введите адрес сайта", "Enter a website address")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(14), 0, dp(14), 0)
            background = roundedBackground(colors.raised, colors.border, 14)
            isFocusable = true
            isFocusableInTouchMode = true
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, actionId, event ->
                val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER
                if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                    navigateFromAddress()
                    true
                } else false
            }
        }
        toolbar.addView(addressField, LinearLayout.LayoutParams(0, dp(24), 1f).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        })

        toolbar.addView(toolbarButton("↗", BystiStrings.tr("Открыть во внешнем браузере", "Open in external browser")) { openExternalBrowser() })
        val homeButton = toolbarButton("⌂", BystiStrings.tr("Главная", "Home")) { webView.loadUrl(HOME_URL) }
        toolbar.addView(homeButton)
        pointerToggleButton = toolbarButton("◎", BystiStrings.tr("Режим курсора", "Pointer mode")) { togglePointerMode() }
        toolbar.addView(pointerToggleButton)
        saveSessionButton = toolbarButton(BystiStrings.tr("✓ Сохранить вход", "✓ Save sign-in"), BystiStrings.tr("Сохранить вход и вернуться в приложение", "Save sign-in and return to the app")) { saveSessionAndReturn() }.apply {
            textSize = 11f
            setPadding(dp(4), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(dp(108), dp(24)).apply {
                marginStart = dp(2); marginEnd = dp(2)
            }
        }
        toolbar.addView(saveSessionButton)
        val closeButton = toolbarButton("✕", BystiStrings.tr("Закрыть браузер", "Close browser")) { finish() }
        toolbar.addView(closeButton)

        val checkoutMode = intent.getBooleanExtra(EXTRA_CHECKOUT_MODE, false)
        if (checkoutMode) {
            homeButton.visibility = View.GONE
            saveSessionButton.visibility = View.GONE
        }

        loadingBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(accentColor)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(45, 255, 255, 255))
        }
        errorStatus = TextView(this).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(colors.text)
            setPadding(dp(36), dp(24), dp(36), dp(24))
            background = roundedBackground(colors.panel, colors.border, 20)
            visibility = View.GONE
            isFocusable = true
        }
        page = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(10, 10, 12))
        }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) settings.safeBrowsingEnabled = true
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            isFocusable = true
            isFocusableInTouchMode = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    return uri.scheme != "https" && uri.scheme != "http"
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    pageLoading = true
                    loadingBar.visibility = View.VISIBLE
                    stopButton.visibility = View.VISIBLE
                    reloadButton.visibility = View.GONE
                    errorStatus.visibility = View.GONE
                    url?.let { addressField.setText(it) }
                    updateNavigationButtons()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    pageLoading = false
                    loadingBar.progress = 100
                    loadingBar.visibility = View.GONE
                    stopButton.visibility = View.GONE
                    reloadButton.visibility = View.VISIBLE
                    url?.let { addressField.setText(it) }
                    CookieManager.getInstance().flush()
                    installFocusScrollAssist()
                    updateNavigationButtons()
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        pageLoading = false
                        loadingBar.visibility = View.GONE
                        stopButton.visibility = View.GONE
                        reloadButton.visibility = View.VISIBLE
                        errorStatus.text = BystiStrings.tr("Не удалось загрузить страницу. Проверьте подключение и нажмите «Обновить».", "Could not load the page. Check your connection and press Refresh.")
                        errorStatus.visibility = View.VISIBLE
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: android.webkit.WebResourceResponse?
                ) {
                    if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 500) {
                        errorStatus.text = BystiStrings.tr("Сайт временно недоступен. Попробуйте обновить страницу.", "The site is temporarily unavailable. Try refreshing.")
                        errorStatus.visibility = View.VISIBLE
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    loadingBar.progress = newProgress
                    if (newProgress in 1..99) {
                        loadingBar.visibility = View.VISIBLE
                        stopButton.visibility = View.VISIBLE
                        reloadButton.visibility = View.GONE
                    }
                }

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view == null || customView != null) {
                        callback?.onCustomViewHidden()
                        return
                    }
                    customView = view
                    customViewCallback = callback
                    toolbar.visibility = View.GONE
                    loadingBar.visibility = View.GONE
                    page.removeView(webView)
                    page.addView(view, FrameLayout.LayoutParams(-1, -1))
                    cursorView.visibility = View.GONE
                }

                override fun onHideCustomView() {
                    hideCustomView()
                }
            }
        }

        page.addView(webView, FrameLayout.LayoutParams(-1, -1))
        cursorView = RemoteCursorView()
        page.addView(cursorView, FrameLayout.LayoutParams(-1, -1))
        page.addView(errorStatus, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER).apply {
            setMargins(dp(80), dp(60), dp(80), dp(60))
        })

        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(32)))
        root.addView(loadingBar, LinearLayout.LayoutParams(-1, dp(3)))
        root.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val requestedUrl = intent.getStringExtra(EXTRA_START_URL)
        val startUrl = validatedStartUrl(requestedUrl) ?: HOME_URL
        addressField.setText(startUrl)
        webView.loadUrl(startUrl)
        webView.requestFocus()
        cursorView.visibility = if (pointerMode) View.VISIBLE else View.GONE
        updateNavigationButtons()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun roundedBackground(fill: Int, stroke: Int, radiusDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(fill)
        setStroke(dp(1), stroke)
    }

    private fun toolbarButton(label: String, description: String, action: () -> Unit) = Button(this).apply {
        text = label
        contentDescription = description
        isAllCaps = false
        textSize = 12f
        setTextColor(themeColors.text)
        minimumWidth = dp(28)
        minimumHeight = dp(26)
        setPadding(dp(3), 0, dp(3), 0)
        background = roundedBackground(themeColors.raised, themeColors.border, 13)
        isFocusable = true
        isFocusableInTouchMode = true
        setOnFocusChangeListener { view, focused ->
            view.background = roundedBackground(
                if (focused) Color.argb(235, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                else themeColors.raised,
                if (focused) Color.WHITE else themeColors.border,
                13
            )
        }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(30), dp(26)).apply {
            marginStart = dp(3)
            marginEnd = dp(3)
        }
    }

    private fun navigateFromAddress() {
        val raw = addressField.text?.toString()?.trim().orEmpty()
        if (raw.isBlank()) return
        val candidate = if ("://" in raw) raw else "https://$raw"
        val uri = runCatching { android.net.Uri.parse(candidate) }.getOrNull()
        if (uri == null || uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) {
            errorStatus.text = BystiStrings.tr("Введите корректный адрес сайта (например, https://boosty.to).", "Enter a valid website address (for example, https://boosty.to).")
            errorStatus.visibility = View.VISIBLE
            return
        }
        val keyboard = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        keyboard?.hideSoftInputFromWindow(addressField.windowToken, 0)
        webView.requestFocus()
        webView.loadUrl(uri.toString())
    }

    private fun installFocusScrollAssist() {
        // Keep native site styles untouched; only ask focused controls to reveal themselves
        // using the browser's own nearest-edge scrolling behavior.
        val script = """
            (function() {
              if (window.__boostyTvFocusAssist) return;
              window.__boostyTvFocusAssist = true;
              document.addEventListener('focusin', function(event) {
                var target = event.target;
                if (!target || !target.scrollIntoView) return;
                requestAnimationFrame(function() {
                  try { target.scrollIntoView({block:'nearest', inline:'nearest', behavior:'smooth'}); }
                  catch (_) { target.scrollIntoView(false); }
                });
              }, true);
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    private fun updateNavigationButtons() {
        if (!::webView.isInitialized) return
        backButton.isEnabled = webView.canGoBack()
        forwardButton.isEnabled = webView.canGoForward()
        backButton.alpha = if (backButton.isEnabled) 1f else 0.45f
        forwardButton.alpha = if (forwardButton.isEnabled) 1f else 0.45f
    }

    private fun validatedStartUrl(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val uri = runCatching { android.net.Uri.parse(value) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host !in setOf("boosty.to", "www.boosty.to")) return null
        return uri.toString()
    }

    private fun openExternalBrowser() {
        val currentUrl = webView.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: validatedStartUrl(intent.getStringExtra(EXTRA_START_URL))
            ?: run {
                showError(BystiStrings.tr("Не удалось определить адрес страницы для внешнего браузера.", "Could not determine the page address for the external browser."))
                return
            }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(currentUrl)))
        } catch (_: Exception) {
            showError(BystiStrings.tr("Не найден внешний браузер. Продолжайте в окне Boosty.", "No external browser found. Continue in the Boosty window."))
        }
    }

    private fun showError(message: String) {
        errorStatus.text = message
        errorStatus.visibility = View.VISIBLE
    }

    private fun hideCustomView() {
        val view = customView ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        customView = null
        toolbar.visibility = View.VISIBLE
        page.addView(webView, 0, FrameLayout.LayoutParams(-1, -1))
        cursorView.visibility = if (pointerMode) View.VISIBLE else View.GONE
        val callback = customViewCallback
        customViewCallback = null
        callback?.onCustomViewHidden()
    }

    private fun isToolbarFocused(): Boolean {
        var focused: View = currentFocus ?: return false
        while (true) {
            if (focused === toolbar) return true
            val parent = focused.parent as? View ?: return false
            focused = parent
        }
    }

    private fun handoffFocusToToolbar() {
        pointerMode = false
        cursorView.visibility = View.GONE
        pointerToggleButton.text = "⌖"
        pointerToggleButton.contentDescription = BystiStrings.tr("Режим навигации по странице включён", "Page navigation mode enabled")
        backButton.requestFocus()
    }

    private fun togglePointerMode() {
        pointerMode = !pointerMode
        cursorView.visibility = if (pointerMode) View.VISIBLE else View.GONE
        pointerToggleButton.text = if (pointerMode) "◎" else "⌖"
        pointerToggleButton.contentDescription = if (pointerMode) BystiStrings.tr("Режим курсора включён", "Pointer mode enabled") else BystiStrings.tr("Режим навигации по странице включён", "Page navigation mode enabled")
        if (pointerMode) webView.requestFocus() else backButton.requestFocus()
    }

    private fun stopLoadingPage() {
        webView.stopLoading()
        pageLoading = false
        loadingBar.visibility = View.GONE
        stopButton.visibility = View.GONE
        reloadButton.visibility = View.VISIBLE
    }

    private fun animateCursorTo(x: Float, y: Float) {
        cursorAnimator?.cancel()
        val startX = cursorX
        val startY = cursorY
        val targetX = x.coerceIn(2f, (page.width - dp(24)).coerceAtLeast(3).toFloat())
        val targetY = y.coerceIn(2f, (page.height - dp(36)).coerceAtLeast(3).toFloat())
        cursorAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 78L
            interpolator = DecelerateInterpolator(1.35f)
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                cursorX = startX + (targetX - startX) * fraction
                cursorY = startY + (targetY - startY) * fraction
                cursorView.postInvalidateOnAnimation()
                dispatchPointerHover()
            }
            start()
        }
    }

    private fun animatePageScroll(deltaX: Int, deltaY: Int) {
        scrollAnimator?.cancel()
        val startX = webView.scrollX
        val startY = webView.scrollY
        scrollAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 230L
            interpolator = DecelerateInterpolator(1.7f)
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                webView.scrollTo(startX + (deltaX * fraction).toInt(), startY + (deltaY * fraction).toInt())
            }
            start()
        }
    }

    private fun dispatchPointerHover() {
        val now = android.os.SystemClock.uptimeMillis()
        val hover = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE,
            cursorX - webView.left, cursorY - webView.top, 0)
        hover.setSource(InputDevice.SOURCE_MOUSE)
        webView.dispatchGenericMotionEvent(hover)
        hover.recycle()
    }

    private fun dispatchPointerClick() {
        val x = cursorX - webView.left
        val y = cursorY - webView.top
        val now = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 70, MotionEvent.ACTION_UP, x, y, 0)
        webView.dispatchTouchEvent(down)
        webView.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    private fun saveSessionAndReturn() {
        // WebView owns the authenticated cookie jar. Flush it to its private persistent store;
        // never copy session cookies into preferences, logs, files, or analytics.
        CookieManager.getInstance().flush()
        val cookieHeader = CookieManager.getInstance().getCookie(HOME_URL).orEmpty()
        try {
            BoostyApiClient(this).importCookies(cookieHeader)
            getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .edit().putBoolean(MainActivity.KEY_SESSION_SAVED, true).apply()
            android.widget.Toast.makeText(this, BystiStrings.tr("Вход подключён. Каталог Boosty TV готов к загрузке.", "Signed in. Boosty TV catalog is ready to load."), android.widget.Toast.LENGTH_LONG).show()
            setResult(RESULT_OK)
            finish()
        } catch (error: Exception) {
            android.widget.Toast.makeText(this, BystiStrings.tr("Не удалось подключить сессию: ${error.message}", "Could not connect the session: ${error.message}"), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK && pointerMode) {
            togglePointerMode()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_MENU) {
            togglePointerMode()
            return true
        }
        if (!pointerMode && event.action == KeyEvent.ACTION_DOWN &&
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && isToolbarFocused()) {
            currentFocus?.clearFocus()
            toolbar.findFocus()?.clearFocus()
            toolbar.clearFocus()
            pointerMode = true
            cursorY = dp(24).toFloat()
            cursorView.visibility = View.VISIBLE
            pointerToggleButton.text = "◎"
            pointerToggleButton.contentDescription = BystiStrings.tr("Режим курсора включён", "Pointer mode enabled")
            webView.requestFocusFromTouch()
            webView.requestFocus()
            cursorView.postInvalidateOnAnimation()
            dispatchPointerHover()
            return true
        }
        if (pointerMode && event.action == KeyEvent.ACTION_DOWN) {
            val repeat = event.repeatCount.coerceAtMost(12)
            val step = dp(BrowserRemoteControls.pointerStepDp(repeat)).toFloat()
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    animateCursorTo(cursorX - step, cursorY)
                    if (cursorX <= dp(8)) animatePageScroll(-dp(BrowserRemoteControls.edgeScrollDp(repeat)), 0)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    animateCursorTo(cursorX + step, cursorY)
                    if (cursorX >= page.width - dp(30)) animatePageScroll(dp(BrowserRemoteControls.edgeScrollDp(repeat)), 0)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    val nextY = cursorY - step
                    if (nextY <= dp(8)) handoffFocusToToolbar()
                    else animateCursorTo(cursorX, nextY)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (cursorY >= page.height - dp(42)) animatePageScroll(0, dp(BrowserRemoteControls.edgeScrollDp(repeat)))
                    else animateCursorTo(cursorX, cursorY + step)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (event.repeatCount == 0) dispatchPointerClick()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private inner class RemoteCursorView : View(this) {
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 22, 26)
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeJoin = Paint.Join.ROUND
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = dp(0.8f).toFloat()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (!cursorInitialized) {
                cursorX = w * 0.5f
                cursorY = h * 0.5f
                cursorInitialized = true
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!pointerMode) return
            // Classic Adwaita/X11-like white arrow with a dark contour. This is an
            // in-WebView overlay pointer, not a replacement for Android's system cursor.
            val arrow = Path().apply {
                moveTo(cursorX, cursorY)
                lineTo(cursorX + dp(1), cursorY + dp(18))
                lineTo(cursorX + dp(5), cursorY + dp(14))
                lineTo(cursorX + dp(9), cursorY + dp(22))
                lineTo(cursorX + dp(12), cursorY + dp(20))
                lineTo(cursorX + dp(8), cursorY + dp(13))
                lineTo(cursorX + dp(17), cursorY + dp(13))
                close()
            }
            canvas.drawPath(arrow, outline)
            canvas.drawPath(arrow, fill)
            canvas.drawPath(arrow, highlight)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (customView != null) {
                hideCustomView()
                return true
            }
            if (::webView.isInitialized && webView.canGoBack()) {
                webView.goBack()
                return true
            }
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        cursorAnimator?.cancel()
        scrollAnimator?.cancel()
        if (customView != null) hideCustomView()
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.loadUrl("about:blank")
            webView.removeAllViews()
            webView.destroy()
        }
        super.onDestroy()
    }

    private data class BrowserThemeColors(
        val panel: Int,
        val raised: Int,
        val text: Int,
        val secondaryText: Int,
        val border: Int
    )

    companion object {
        const val EXTRA_START_URL = "tv.boosty.app.extra.WEB_START_URL"
        const val EXTRA_CHECKOUT_MODE = "tv.boosty.app.extra.WEB_CHECKOUT_MODE"
        private const val HOME_URL = "https://boosty.to"
    }
}
