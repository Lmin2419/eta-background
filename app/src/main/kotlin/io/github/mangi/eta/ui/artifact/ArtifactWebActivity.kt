package io.github.mangi.eta.ui.artifact

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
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

private object CardProcess {
    val ready by lazy { runCatching {
        WebView.setDataDirectorySuffix("eta_local_artifacts")
        CookieManager.getInstance().setAcceptCookie(false)
    }.isSuccess }
}

/** Non-exported activity in :artifact. No shared WebView, profile, app bridge or implicit URL handler. */
internal class ArtifactWebActivity : Activity() {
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
        root = FrameLayout(this)
        setContentView(root)
        if (CardProcess.ready) open() else failed()
    }

    private fun failed() {
        dispose()
        root.addView(Button(this).apply {
            setText(R.string.artifact_retry)
            setOnClickListener { if (CardProcess.ready) open() else finish() }
        })
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun open() {
        root.removeAllViews()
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
        view.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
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
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView?, request: WebResourceRequest) =
                WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))
            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (request.isForMainFrame && CardPolicy.external(url, request.hasGesture())) {
                    AlertDialog.Builder(this@ArtifactWebActivity).setTitle(R.string.artifact_leave).setMessage(url)
                        .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok) { _, _ ->
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }
                        }.show()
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
        view.loadData(android.util.Base64.encodeToString(CardPolicy.page(body).toByteArray(), android.util.Base64.NO_WRAP),
            "text/html", "base64")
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
        fun prepare(context: Context, text: String): Intent {
            require(text.length in 1..CardPolicy.LIMIT)
            val dir = File(context.cacheDir, "artifact-view").apply { mkdirs() }
            dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach(File::delete)
            val token = UUID.randomUUID().toString()
            File(dir, token).writeText(text)
            return Intent(context, ArtifactWebActivity::class.java).putExtra("card", token)
        }
    }
}
