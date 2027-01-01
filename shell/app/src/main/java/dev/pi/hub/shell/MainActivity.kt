package dev.pi.hub.shell

import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
import java.util.Locale

/**
 * 薄壳 PoC 的唯一 Activity：WebView 承载 `pi-hub-server/packages/web`（不内嵌副本，直接加载服务器同源页面），
 * 只通过 [ShellBridge] 暴露 L3 平台能力（Keystore / TLS pin / 分享入出 / TTS / 返回 / 安全区 / 全屏 / 防截屏）。
 *
 * 安全口径：
 * - 只允许加载用户配置的服务器同源页面；跨源链接交给外部浏览器（桥不被任意站点调用）；
 * - `onReceivedSslError` 只认已存 pin 的叶子 SPKI 指纹（`proceed()`），否则 `cancel()`（fail-closed）；
 * - WebView 设置：禁 file/content 访问、禁混合内容、禁 JS 弹窗、允许 DOM storage 供 web 会话使用；
 * - 附件选择走系统文档选择器（ACTION_OPEN_DOCUMENT，多选），不请求任何存储权限；取消/失败必回调 `null`；
 * - 下载只允许 http/https，经系统 DownloadManager 落公共 Downloads/pi-hub（不申请存储权限），
 *   Cookie 头取自 CookieManager 以保留同源鉴权；
 * - `FLAG_SECURE` 按页开关（web 驱动），默认不全局开（理由见 [applySecureScreen]）。
 *
 * 主题/系统栏（P0-5）：状态栏/导航栏透明交给 edge-to-edge（`setDecorFitsSystemWindows(false)` + web 安全区注入），
 * 图标明暗与窗口/WebView/首配页配色按系统 uiMode 走 `values`（Light）/`values-night`（Dark）资源，
 * 浅色系统下不再出现顶部黑条或恒暗首配页，深色系统保持暗色外观。
 */
class MainActivity : Activity() {

    lateinit var secretStore: SecretStore
    lateinit var tts: TtsEngine

    private var webView: WebView? = null
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    @Volatile private var insetsPx: IntArray = intArrayOf(0, 0, 0, 0)
    @Volatile private var pendingShareJson: String? = null
    private var baseOrigin: String = ""
    private var selftest: Boolean = false
    private var setupVisible: Boolean = false
    private var pendingFileChooserCallback: ValueCallback<Array<Uri>>? = null
    /** Web 显式主题（"light"/"dark"）；null = 跟随系统 uiMode（冷启/auto）。 */
    @Volatile private var webTheme: String? = null
    /** 主框架连接看门狗：加载超过 LOAD_TIMEOUT_MS 仍未完成则回配置页，避免无限白屏。 */
    private val mainHandler = Handler(Looper.getMainLooper())
    private var loadWatchdog: Runnable? = null
    private var mainFrameLoaded: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secretStore = SecretStore(this)
        tts = TtsEngine(this).also { engine -> engine.onError = { msg -> Log.w(TAG, "tts_error=$msg") } }
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val wv = WebView(this)
        webView = wv
        configureWebView(wv)
        applySystemBars()
        ViewCompat.setOnApplyWindowInsetsListener(wv) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            insetsPx = intArrayOf(bars.top, bars.bottom, bars.left, bars.right)
            injectInsets()
            insets
        }

        selftest = intent?.getBooleanExtra(EXTRA_SELFTEST, false) == true
        handleShareIntent(intent)
        if (selftest) {
            Log.i(TAG, "load selftest")
            setupVisible = false
            setContentView(wv)
            wv.loadUrl("file:///android_asset/smoke.html")
        } else {
            startWithConfiguredBase()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /** Manifest 声明 configChanges=uiMode：系统切换浅/深色不重建 Activity，这里重算系统栏图标与页面配色。 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySystemBars()
        // 通知 web 重取 systemTheme()（旧 WebView 的 prefers-color-scheme 不跟随系统 uiMode）。
        webView?.evaluateJavascript("window.dispatchEvent(new Event('pihub:system-theme'))", null)
        if (setupVisible) setupViews?.let { applySetupTheme(it) }
    }

    internal fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /**
     * Web 当前主题模式（auto/light/dark）同步入口（桥 `setWebTheme`）：显式主题覆盖系统 uiMode，
     * auto/坏值清掉覆盖回到系统跟随；立即重算系统栏图标/窗口底色（主题切换实时同步）。
     */
    internal fun setWebTheme(mode: String) {
        val normalized = normalizeWebTheme(mode)
        runOnUiThread {
            webTheme = normalized
            applySystemBars()
        }
    }

    /**
     * 系统栏与窗口底色（P0-5）：透明状态栏/导航栏 + 图标明暗按 Web 生效主题（显式覆盖优先，否则系统 uiMode）。
     * 底色按生效主题取固定浅/深色（window_bg_light/window_bg_dark）同时设给窗口与 WebView，
     * 避免 Web 显式主题与系统不一致时出现浅底白图标/深底深图标。冷启未收到 Web 主题前 webTheme=null 跟随系统。
     */
    @Suppress("DEPRECATION")
    private fun applySystemBars() {
        val night = resolveNightMode(webTheme, isNightMode())
        val bg = getColor(if (night) R.color.window_bg_dark else R.color.window_bg_light)
        window.setBackgroundDrawable(ColorDrawable(bg))
        webView?.setBackgroundColor(bg)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        val controller = WindowInsetsControllerCompat(window, webView ?: window.decorView)
        controller.isAppearanceLightStatusBars = !night
        controller.isAppearanceLightNavigationBars = !night
    }

    private fun configureWebView(wv: WebView) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            userAgentString = "$userAgentString PiHubShell/0.1.0"
        }
        wv.setBackgroundColor(getColor(R.color.window_bg))
        wv.addJavascriptInterface(ShellBridge(this), "PiHubNative")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                if (selftest && url.startsWith("file:///android_asset/")) return false
                if (isSameOrigin(url)) return false
                openExternal(url)
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!setupVisible) {
                    mainFrameLoaded = true
                    cancelLoadWatchdog()
                }
                injectShim()
                injectInsets()
                deliverPendingShare()
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame != true) return
                val desc = error?.description?.toString().orEmpty()
                Log.w(TAG, "load_error main host=${request.url?.host} desc=$desc")
                val current = prefs.getString(PREFS_KEY_BASE_URL, "").orEmpty()
                runOnUiThread {
                    cancelLoadWatchdog()
                    showSetup("无法连接主机（$desc）。请检查地址与网络后重试。", current)
                }
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                if (request?.isForMainFrame != true) return
                val status = errorResponse?.statusCode ?: return
                if (status !in 400..599) return
                Log.w(TAG, "load_http_error main host=${request.url?.host} status=$status")
                val current = prefs.getString(PREFS_KEY_BASE_URL, "").orEmpty()
                runOnUiThread {
                    cancelLoadWatchdog()
                    showSetup("主机返回 HTTP $status，请检查地址或服务端状态后重试。", current)
                }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler, error: android.net.http.SslError?) {
                val url = error?.url.orEmpty()
                val host = Uri.parse(url).host?.lowercase(Locale.ROOT).orEmpty()
                val pins = pinsForHost(host)
                val certPin = runCatching { error?.certificate?.x509Certificate?.let { spkiPin(it) } }.getOrNull()
                if (pins.isNotEmpty() && certPin != null && matchesPin(pins, certPin)) {
                    Log.i(TAG, "tls_pin_match host=$host")
                    handler.proceed()
                } else {
                    Log.w(TAG, "tls_pin_reject host=$host pins=${pins.size}")
                    handler.cancel()
                    // fail-closed 之后不能停在空白 WebView：回原生配置页显示原因，并允许用户改地址或清除旧 pin 重试。
                    cancelLoadWatchdog()
                    runOnUiThread {
                        val current = prefs.getString(PREFS_KEY_BASE_URL, "").orEmpty().ifEmpty { url }
                        showSetup(
                            "TLS 证书校验失败（主机 ${host.ifEmpty { "?" }}，已保存指纹 ${pins.size} 条）。" +
                                "请检查地址/证书，必要时清除旧指纹后重试。",
                            current,
                            clearPinsHost = host.takeIf { pins.isNotEmpty() },
                        )
                    }
                }
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                Log.i(TAG + "Console", msg?.message().orEmpty())
                return true
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val t = title.orEmpty()
                if (t.startsWith("SMOKE") || t.startsWith("BACK")) Log.i(TAG_SMOKE, t)
                else Log.i(TAG, "title=$t")
            }

            override fun onShowFileChooser(
                view: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: WebChromeClient.FileChooserParams?,
            ): Boolean = handleShowFileChooser(filePathCallback, fileChooserParams)
        }
        wv.setDownloadListener { url, _, contentDisposition, mimetype, _ ->
            handleDownload(url, contentDisposition, mimetype)
        }
    }

    /**
     * L3-11 附件选择：系统性文件选择（ACTION_OPEN_DOCUMENT，支持多选与 MIME/图片过滤），不申请存储权限。
     * 安全口径：新请求先回落旧回调 `null`（WebView 要求每个 filePathCallback 恰回调一次）；
     * 取消/异常/无结果都回调 `null`；不打开 file/content 访问（WebView 设置保持 false）。
     */
    private fun handleShowFileChooser(
        callback: ValueCallback<Array<Uri>>?,
        params: WebChromeClient.FileChooserParams?,
    ): Boolean {
        if (callback == null) return false
        pendingFileChooserCallback?.let { stale -> runCatching { stale.onReceiveValue(null) } }
        pendingFileChooserCallback = callback
        val accept = normalizeChooserAcceptTypes(params?.acceptTypes?.toList())
        val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (accept.size == 1) accept[0] else "*/*"
            if (accept.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, accept.toTypedArray())
            if (allowMultiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        val started = runCatching { startActivityForResult(intent, REQUEST_FILE_CHOOSER) }.isSuccess
        if (!started) {
            pendingFileChooserCallback = null
            runCatching { callback.onReceiveValue(null) }
            Log.w(TAG, "file_chooser_start_failed")
        }
        return started
    }

    private fun finishFileChooser(resultCode: Int, data: Intent?) {
        val callback = pendingFileChooserCallback ?: return
        pendingFileChooserCallback = null
        if (resultCode != RESULT_OK) {
            callback.onReceiveValue(null)
            Log.i(TAG, "file_chooser cancelled")
            return
        }
        val picked = collectChooserUris(data?.data, data?.clipData)
        callback.onReceiveValue(picked)
        Log.i(TAG, "file_chooser picked=${picked?.size ?: 0}")
    }

    private fun collectChooserUris(single: Uri?, clip: ClipData?): Array<Uri>? {
        val uris = ArrayList<Uri>()
        if (clip != null) {
            for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let { uris.add(it) }
        }
        if (uris.isEmpty() && single != null) uris.add(single)
        return if (uris.isEmpty()) null else uris.toTypedArray()
    }

    /**
     * L3-11 下载：只允许 http/https（file/content/data/javascript/blob 一律拒绝并记日志）；
     * 用系统 DownloadManager 落公共 `Downloads/pi-hub/`（无需运行时存储权限），文件名消毒防穿越，
     * 带 CookieManager 的 Cookie 头保留 WebView 同源鉴权。仅记录文件名/协议/id，不记录 Cookie 值。
     */
    private fun handleDownload(url: String, contentDisposition: String?, mime: String?) {
        val safeUrl = normalizeDownloadUrl(url)
        if (safeUrl == null) {
            Log.w(TAG, "download_blocked scheme=${schemeOfUrl(url)}")
            return
        }
        val fileName = downloadFileName(safeUrl, contentDisposition, mime)
        val safeMime = normalizeDownloadMime(mime)
        val cookie = runCatching { CookieManager.getInstance().getCookie(safeUrl) }.getOrNull()
        Log.i(TAG, "download_start file=$fileName mime=${safeMime ?: "?"} cookie=${!cookie.isNullOrBlank()}")
        runCatching {
            val request = DownloadManager.Request(Uri.parse(safeUrl)).apply {
                setTitle(fileName)
                setDescription("pi-hub")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                // API 29+ 直接指定公共 Downloads/pi-hub（分区存储下无需权限）；26–28 不申请存储权限，
                // 交给 DownloadManager 默认落公共 Downloads（系统自己处理文件名，App 不触碰路径）。
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "$DOWNLOAD_SUBDIR/$fileName")
                }
                if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                if (safeMime != null) setMimeType(safeMime)
            }
            val manager = getSystemService(DOWNLOAD_SERVICE) as? DownloadManager
            val id = manager?.enqueue(request) ?: -1L
            Log.i(TAG, "download_enqueued id=$id file=$fileName")
        }.onFailure { Log.w(TAG, "download_failed ${it.javaClass.simpleName}: ${it.message}") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_FILE_CHOOSER) finishFileChooser(resultCode, data)
    }

    /**
     * 启动入口：不再回落到硬编码 127.0.0.1。优先级 intent extra `shell.baseUrl` → 已保存地址 → 首配界面。
     * 首次安装/无有效地址时展示原生主机地址配置页（L3 配置，不写 web 业务逻辑）。
     */
    private fun startWithConfiguredBase() {
        val extra = intent?.getStringExtra(EXTRA_BASE_URL)?.trim().orEmpty()
        if (extra.isNotEmpty()) {
            val normalized = normalizeBaseUrl(extra)
            if (normalized != null) {
                prefs.edit().putString(PREFS_KEY_BASE_URL, normalized).apply()
                loadBase(normalized)
            } else {
                showSetup("地址无效：需为 http:// 或 https:// 加主机名。", extra)
            }
            return
        }
        val saved = prefs.getString(PREFS_KEY_BASE_URL, "").orEmpty()
        val normalized = normalizeBaseUrl(saved)
        if (normalized != null) {
            loadBase(normalized)
        } else {
            showSetup(null, saved)
        }
    }

    private fun cancelLoadWatchdog() {
        loadWatchdog?.let { mainHandler.removeCallbacks(it) }
        loadWatchdog = null
    }

    private fun loadBase(base: String) {
        setupVisible = false
        setupViews = null
        baseOrigin = originOf(base)
        val wv = webView
        if (wv != null) {
            cancelLoadWatchdog()
            mainFrameLoaded = false
            (wv.parent as? ViewGroup)?.removeView(wv)
            setContentView(wv)
            val watchdog = Runnable {
                if (mainFrameLoaded || setupVisible) return@Runnable
                Log.w(TAG, "load_timeout host=${Uri.parse(base).host}")
                wv.stopLoading()
                val current = prefs.getString(PREFS_KEY_BASE_URL, "").orEmpty().ifEmpty { base }
                showSetup(
                    "连接超时（${LOAD_TIMEOUT_MS / 1000} 秒内未加载完成）。请检查主机地址（http 默认端口 6768）、网络或 VPN 后重试。",
                    current,
                )
            }
            loadWatchdog = watchdog
            mainHandler.postDelayed(watchdog, LOAD_TIMEOUT_MS)
            wv.loadUrl(base)
        }
        Log.i(TAG, "load base host=${Uri.parse(base).host}")
    }

    private data class SetupViews(
        val root: LinearLayout,
        val title: TextView,
        val hint: TextView,
        val input: EditText,
        val error: TextView,
        val button: Button,
        val clearPinsButton: Button,
    )

    private var setupViews: SetupViews? = null

    private fun showSetup(message: String?, prefill: String, clearPinsHost: String? = null) {
        cancelLoadWatchdog()
        setupVisible = true
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            clipToPadding = false
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val title = TextView(this).apply {
            text = "连接 Pi Hub 主机"
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(12))
        }
        val hintView = TextView(this).apply {
            text = "填写主机地址（如 http://192.168.1.10:6768）。省略协议时自动补 http://，http 未写端口时默认 6768；127.0.0.1 指手机自身，仅用于 USB 反向转发。"
            textSize = 14f
            setPadding(0, 0, 0, dp(12))
        }
        val input = EditText(this).apply {
            setHint("http://host:6768")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setText(prefill)
        }
        val error = TextView(this).apply {
            text = message.orEmpty()
            textSize = 13f
            setPadding(0, dp(8), 0, 0)
        }
        val button = Button(this).apply {
            text = "连接"
            setOnClickListener { connect(input.text?.toString(), error) }
        }
        val clearPinsButton = Button(this).apply {
            text = "清除该主机 TLS 指纹并重试"
            visibility = if (clearPinsHost.isNullOrEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            setOnClickListener {
                val host = clearPinsHost.orEmpty()
                if (host.isNotEmpty()) {
                    setTlsPins(host, "")
                    Log.i(TAG, "tls_pin_cleared host=$host")
                }
                val saved = normalizeBaseUrl(prefs.getString(PREFS_KEY_BASE_URL, "").orEmpty())
                if (saved != null) loadBase(saved) else showSetup("已清除 TLS 指纹，请重新填写主机地址。", input.text?.toString().orEmpty())
            }
        }
        val views = SetupViews(root, title, hintView, input, error, button, clearPinsButton)
        setupViews = views
        applySetupTheme(views)
        input.setOnEditorActionListener { _, _, _ ->
            connect(input.text?.toString(), error)
            true
        }
        root.addView(title)
        root.addView(hintView)
        root.addView(input)
        root.addView(error)
        root.addView(button)
        root.addView(clearPinsButton)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(dp(24) + bars.left, dp(24) + bars.top, dp(24) + bars.right, dp(24) + bars.bottom)
            insets
        }
        setContentView(root)
        root.requestApplyInsets()
        input.requestFocus()
    }

    /** 首配页浅/深配色（旧原生 Light 白底深字/蓝按钮；Dark 延续 #0F1115 暗底）。uiMode 变化时重应用。 */
    private fun applySetupTheme(v: SetupViews) {
        val inputPad = (12 * resources.displayMetrics.density).toInt()
        v.root.setBackgroundColor(getColor(R.color.window_bg))
        v.title.setTextColor(getColor(R.color.setup_title))
        v.hint.setTextColor(getColor(R.color.setup_secondary))
        v.input.setTextColor(getColor(R.color.setup_text))
        v.input.setHintTextColor(getColor(R.color.setup_hint))
        v.input.setBackgroundResource(R.drawable.setup_input_bg)
        v.input.setPadding(inputPad, inputPad, inputPad, inputPad)
        v.error.setTextColor(getColor(R.color.setup_danger))
        v.button.backgroundTintList = ColorStateList.valueOf(getColor(R.color.setup_primary))
        v.button.setTextColor(getColor(R.color.setup_on_primary))
        v.clearPinsButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.setup_secondary))
        v.clearPinsButton.setTextColor(getColor(R.color.setup_on_primary))
    }

    private fun connect(raw: String?, errorView: TextView) {
        val normalized = normalizeBaseUrl(raw)
        if (normalized == null) {
            errorView.text = "地址无效：需为 http:// 或 https:// 加主机名（可省略协议，自动补 http://）。"
            return
        }
        prefs.edit().putString(PREFS_KEY_BASE_URL, normalized).apply()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(errorView.windowToken, 0)
        errorView.text = ""
        Log.i(TAG, "base_configured host=${Uri.parse(normalized).host}")
        loadBase(normalized)
    }

    private fun originOf(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return ""
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return if (scheme.isEmpty() || host.isEmpty()) "" else "$scheme://$host$port"
    }

    private fun isSameOrigin(url: String): Boolean {
        if (baseOrigin.isEmpty()) return false
        return originOf(url) == baseOrigin
    }

    private fun openExternal(url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            Log.w(TAG, "blocked_navigation scheme=$scheme")
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun injectShim() {
        val js = runCatching {
            assets.open("shell-shim.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return
        webView?.evaluateJavascript(js, null)
    }

    private fun injectInsets() {
        val (top, bottom, left, right) = insetsPx
        webView?.evaluateJavascript(
            "window.PiHubShell&&window.PiHubShell._applyInsets&&window.PiHubShell._applyInsets($top,$bottom,$left,$right)",
            null,
        )
    }

    /**
     * TTS 播完通知 web（E-T7-2）：走 evaluateJavascript 调 shim 的 `_onSpeakDone`，不新增
     * `@JavascriptInterface` 方法（S1 白名单仍 16）。必须在 UI 线程调用。
     */
    internal fun notifySpeakDone() {
        webView?.evaluateJavascript("window.PiHubShell&&window.PiHubShell._onSpeakDone&&window.PiHubShell._onSpeakDone()", null)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type.orEmpty()
        if (!type.startsWith("text/")) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (text.isEmpty()) return
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val payload = JSONObject().put("text", text).put("subject", subject).toString()
        pendingShareJson = payload
        Log.i(TAG, "share_in len=${text.length}")
        deliverPendingShare()
    }

    private fun deliverPendingShare() {
        val payload = pendingShareJson ?: return
        val wv = webView ?: return
        wv.evaluateJavascript(
            "window.PiHubShell&&window.PiHubShell._receiveShare&&window.PiHubShell._receiveShare(${JSONObject.quote(payload)})",
            null,
        )
        pendingShareJson = null
    }

    fun takePendingShare(): String {
        val p = pendingShareJson ?: ""
        pendingShareJson = null
        return p
    }

    fun languageTags(): String = resources.configuration.locales.toLanguageTags()

    fun insetsJson(): String = JSONObject()
        .put("top", insetsPx[0])
        .put("bottom", insetsPx[1])
        .put("left", insetsPx[2])
        .put("right", insetsPx[3])
        .toString()

    fun tlsPinsCsv(host: String): String = pinsForHost(host).joinToString(",")

    private fun pinsForHost(host: String): List<String> {
        val key = host.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return emptyList()
        val raw = prefs.getString(PREFS_KEY_TLS_PINS + key, "").orEmpty()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun setTlsPins(host: String, pinsCsv: String) {
        val key = host.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return
        val normalized = pinsCsv.split(',').mapNotNull { TlsPin.toPin(it) }.distinct()
        if (normalized.isEmpty()) {
            prefs.edit().remove(PREFS_KEY_TLS_PINS + key).apply()
        } else {
            prefs.edit().putString(PREFS_KEY_TLS_PINS + key, normalized.joinToString(",")).apply()
        }
    }

    fun applyFullscreen(enabled: Boolean) {
        val wv = webView ?: return
        val controller = WindowInsetsControllerCompat(window, wv)
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        Log.i(TAG, "fullscreen=$enabled")
    }

    /**
     * 按页防截屏（FLAG_SECURE）：web 驱动的开关，**默认不全局开**。
     * 策略：令牌/登录/设置等含凭据的页面进入时 `setSecureScreen(true)`，离开时 `setSecureScreen(false)`；
     * 理由：常驻 FLAG_SECURE 会禁止全 App 截图/录屏（普通会话页用户需要截图分享），且让最近任务缩略图
     * 永远空白；旧端也是只在凭据屏加、退出即清（pi-hub-android/Ui.kt:538-542）。不要在 onCreate 无条件 addFlags。
     */
    fun applySecureScreen(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        Log.i(TAG, "secure_screen=$enabled")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (setupVisible) {
            finish()
            return
        }
        val wv = webView
        if (wv == null) {
            finish()
            return
        }
        wv.evaluateJavascript(
            "(function(){try{return window.PiHubShell&&window.PiHubShell.onBack?String(window.PiHubShell.onBack()):'';}catch(e){return '';}})()",
        ) { result ->
            val handled = result?.trim('"') == "handled"
            val list = wv.copyBackForwardList()
            val canBack = wv.canGoBack() || ((list?.currentIndex ?: 0) > 0)
            if (handled) {
                Log.i(TAG, "back_handled_by_web")
                return@evaluateJavascript
            }
            if (canBack) {
                // 部分 WebView（vivo Android 17 / WebView 144 实测）在 list idx>0 时 canGoBack() 仍返回 false，
                // 且 goBack() 静默 no-op；改用页面 history.back() 可靠退回上一历史项。
                Log.i(TAG, "back_to_history idx=${list?.currentIndex}/${list?.size}")
                wv.evaluateJavascript("history.back()", null)
            } else {
                finish()
            }
        }
    }

    override fun onDestroy() {
        cancelLoadWatchdog()
        pendingFileChooserCallback?.let { cb ->
            pendingFileChooserCallback = null
            runCatching { cb.onReceiveValue(null) }
        }
        runCatching { tts.shutdown() }
        webView?.let { wv ->
            wv.removeJavascriptInterface("PiHubNative")
            wv.destroy()
        }
        webView = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PiHubShell"
        private const val TAG_SMOKE = "PiHubShellSmoke"
        private const val PREFS = "pi-hub-shell"
        private const val PREFS_KEY_BASE_URL = "baseUrl"
        private const val PREFS_KEY_TLS_PINS = "tlsPins."
        const val EXTRA_BASE_URL = "shell.baseUrl"
        const val EXTRA_SELFTEST = "shell.selftest"
        private const val REQUEST_FILE_CHOOSER = 4101
        private const val LOAD_TIMEOUT_MS = 15_000L
    }
}
