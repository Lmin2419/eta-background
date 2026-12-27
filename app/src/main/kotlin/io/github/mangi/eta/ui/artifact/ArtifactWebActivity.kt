package io.github.mangi.eta.ui.artifact

import android.graphics.Color
import android.util.Base64
import android.view.View
import io.github.mangi.eta.core.compat.AppLanguage
import io.github.mangi.eta.core.compat.LegacyWebView
import java.util.concurrent.atomic.AtomicReference
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.core.net.toUri
import io.github.mangi.eta.R
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

internal object CardPolicy {
    const val LIMIT = 320_000
    private const val RULES = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; " +
        "img-src data:; media-src 'none'; connect-src 'none'; object-src 'none'; frame-src 'none'; " +
        "form-action 'none'; base-uri 'none'; worker-src 'none'; font-src 'none'; manifest-src 'none'"
    fun page(body: String): String {
        require(body.length in 1..LIMIT)
        return """<!doctype html><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="$RULES"><meta name="referrer" content="no-referrer"><meta name="viewport" content="width=device-width, initial-scale=1">$body"""
    }
    fun external(url: String, gesture: Boolean): Boolean = gesture && url.length <= 2048 &&
        url.none { it.isWhitespace() || it.isISOControl() || it == '\\' } &&
        runCatching {
            val uri = java.net.URI(url)
            uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() && uri.rawUserInfo == null
        }.getOrDefault(false)
}

/** WebView can send its own loadData URL through shouldInterceptRequest too.
 * Permit only this view's exact initial document once, never a data: scheme in general. */
internal class LocalCardDocument(encoded: String) {
    private val pending = AtomicReference<String?>("data:text/html;base64,$encoded")

    fun consumeInitial(url: String, main: Boolean, method: String, gesture: Boolean): Boolean {
        if (!main || method != "GET" || gesture) return false
        val expected = pending.get() ?: return false
        return url == expected && pending.compareAndSet(expected, null)
    }
}

private object CardProcess {
    val ready by lazy { runCatching {
        WebView.setDataDirectorySuffix("eta_local_artifacts")
        CookieManager.getInstance().setAcceptCookie(false)
    }.isSuccess }
}

/** Non-exported activity in :artifact. No shared WebView, profile, app bridge or implicit URL handler. */
internal class ArtifactWebActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.configuration(base)?.let(::applyOverrideConfiguration)
    }

    private var stopped by mutableStateOf(false)
    private var pendingUrl by mutableStateOf<String?>(null)
    private var web: WebView? = null
    private var body = ""
    private lateinit var root: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = intent.getStringExtra("card")
        if (token == null || !token.matches(Regex("[a-f0-9-]{36}"))) { finish(); return }
        val file = File(cacheDir, "artifact-view/$token")
        body = runCatching {
            require(file.length() in 1..CardPolicy.LIMIT * 4L)
            file.readText().also { require(it.length <= CardPolicy.LIMIT) }
        }.getOrNull() ?: run { finish(); return }
        val type = if (body.trimStart().startsWith("<svg", true)) "svg" else "html"
        val item = Artifact.read(type, body, streaming = false) ?: run { finish(); return }
        val version = intent.getIntExtra("version", 1).coerceAtLeast(1)
        val dark = intent.getBooleanExtra("dark", false)
        val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val appearance = AppearanceSettings(themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT)
        // The activity handles size changes. Resizing the AndroidView must never call loadData again.
        root = FrameLayout(this)
        val oldWebView = CardProcess.ready && LegacyWebView.unavailable()
        if (CardProcess.ready && !oldWebView) open() else failed()
        setContent {
            AgentAppTheme(appearance, applyInterfaceScale = false, captureSceneBackdrop = false) {
                Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).safeDrawingPadding()) {
                    WebArtifactBar(item, version, ::finish)
                    if (stopped) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (oldWebView) Text(stringResource(R.string.device_update_webview))
                        else EtaButton(stringResource(R.string.artifact_retry), { if (CardProcess.ready) open() else finish() })
                    } else AndroidView(factory = { root }, modifier = Modifier.fillMaxWidth().weight(1f))
                }
                val link = pendingUrl
                EtaCouiDialog(link != null, stringResource(R.string.artifact_leave), null,
                    onDismissRequest = { pendingUrl = null }, closeText = null) {
                    Text(link.orEmpty(), Modifier.verticalScroll(rememberScrollState()), color = EtaTheme.colors.textPrimary)
                    MiuixDialogActions(stringResource(R.string.artifact_open), onCancel = { pendingUrl = null }, onConfirm = {
                        if (link != null && link == pendingUrl) {
                            pendingUrl = null
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, link.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }
                        }
                    })
                }
            }
        }
    }

    private fun failed() {
        dispose()
        pendingUrl = null
        stopped = true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun open() {
        root.removeAllViews()
        stopped = false
        val view = WebView(this)
        web = view
        view.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            blockNetworkLoads = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            domStorageEnabled = false
            databaseEnabled = false
            setGeolocationEnabled(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            javaScriptEnabled = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.isLongClickable = false
        view.setOnLongClickListener { true }
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) =
                callback.invoke(origin, false, false)
            override fun onJsAlert(v: WebView?, url: String?, message: String?, result: JsResult): Boolean {
                result.cancel()
                return true
            }
            override fun onJsConfirm(v: WebView?, url: String?, message: String?, result: JsResult): Boolean {
                result.cancel()
                return true
            }
            override fun onJsPrompt(v: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean {
                result.cancel()
                return true
            }
            override fun onShowFileChooser(v: WebView?, callback: ValueCallback<Array<Uri>>, params: FileChooserParams?): Boolean {
                callback.onReceiveValue(null)
                return true
            }
        }
        val encoded = Base64.encodeToString(CardPolicy.page(body).toByteArray(), Base64.NO_WRAP)
        val document = LocalCardDocument(encoded)
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView?, request: WebResourceRequest): WebResourceResponse? {
                if (v === view && document.consumeInitial(request.url.toString(), request.isForMainFrame,
                        request.method, request.hasGesture())) return null
                return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))
            }
            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (request.isForMainFrame && CardPolicy.external(url, request.hasGesture())) {
                    if (v === web && pendingUrl == null) pendingUrl = url
                }
                return true
            }
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (web === v) failed()
                return true
            }
        }
        view.setWebViewRenderProcessClient(object : WebViewRenderProcessClient() {
            override fun onRenderProcessResponsive(v: WebView, renderer: WebViewRenderProcess?) = Unit
            override fun onRenderProcessUnresponsive(v: WebView, renderer: WebViewRenderProcess?) {
                if (v === web) renderer?.terminate()
            }
        })
        root.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        view.loadData(encoded, "text/html", "base64")
    }

    private fun dispose() {
        val old = web
        web = null
        root.removeAllViews()
        old?.destroy()
    }
    override fun onDestroy() {
        if (::root.isInitialized) dispose()
        if (isFinishing) intent.getStringExtra("card")?.takeIf { it.matches(Regex("[a-f0-9-]{36}")) }
            ?.let { File(cacheDir, "artifact-view/$it").delete() }
        super.onDestroy()
    }

    companion object {
        fun prepare(context: Context, text: String, version: Int = 1, dark: Boolean = false): Intent {
            require(text.length in 1..CardPolicy.LIMIT)
            val dir = File(context.cacheDir, "artifact-view").apply { mkdirs() }
            dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach(File::delete)
            val token = UUID.randomUUID().toString()
            File(dir, token).writeText(text)
            return Intent(context, ArtifactWebActivity::class.java).putExtra("card", token)
                .putExtra("version", version).putExtra("dark", dark)
        }
    }
}
