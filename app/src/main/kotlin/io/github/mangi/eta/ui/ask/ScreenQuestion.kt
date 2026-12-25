package io.github.mangi.eta.ui.ask

import android.app.KeyguardManager
import android.content.*
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.theme.*
import kotlinx.coroutines.*

internal fun isRecentShot(folder: String, created: Long, now: Long): Boolean =
    now - created in 0..5 && folder.trimEnd('/').substringAfterLast('/').lowercase() in
        setOf("screenshots", "截屏", "截图", "螢幕截圖")

/** Scoped to the existing app ViewModel. Observe changes only, never open pixels until the tap. */
internal class ScreenQuestion(private val context: Context, private val scope: CoroutineScope, private val taskActive: () -> Boolean = { false }) {
    private val prefs = context.getSharedPreferences("screen_question", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var pill: TextView? = null
    private var last: Uri? = null
    private var epoch = 0
    private val handler = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (uri == null || uri.authority != MediaStore.AUTHORITY || uri.lastPathSegment?.toLongOrNull() == null ||
                uri == last || !eligible()) return
            val current = epoch
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val fields = arrayOf(MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.DATE_ADDED,
                        MediaStore.Images.Media.IS_PENDING, MediaStore.Images.Media.OWNER_PACKAGE_NAME)
                    runCatching {
                        context.contentResolver.query(uri, fields, null, null, null)?.use { c ->
                            c.moveToFirst() && c.getInt(2) == 0 && c.getString(3) != context.packageName &&
                                isRecentShot(c.getString(0).orEmpty(), c.getLong(1), System.currentTimeMillis() / 1000)
                        } == true
                    }.getOrDefault(false)
                }
                if (ok && current == epoch && uri != last && eligible()) show(uri)
            }
        }
    }

    private fun eligible() = !taskActive() && prefs.getBoolean("enabled", true) && prefs.getInt("ignored", 0) < 5 &&
        Settings.canDrawOverlays(context) && Environment.isExternalStorageManager() &&
        context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false &&
        context.getSystemService(PowerManager::class.java)?.isInteractive == true

    private fun dismiss() {
        epoch++
        main.removeCallbacksAndMessages(null)
        pill?.let { view -> runCatching { manager?.removeViewImmediate(view) } }
        pill = null
    }

    private fun show(uri: Uri) {
        dismiss()
        val wm = manager ?: return
        val scale = context.resources.displayMetrics.density
        fun px(dp: Int) = (dp * scale).toInt()
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        val colors = if (night == android.content.res.Configuration.UI_MODE_NIGHT_YES) darkEtaColors() else lightEtaColors()
        val view = TextView(context).apply {
            setText(if (prefs.getBoolean("hint", false)) R.string.ask_capture else R.string.ask_capture_hint)
            setPadding(px(16), px(12), px(16), px(12))
            background = GradientDrawable().apply {
                cornerRadius = EtaShapes.md.value * scale
                setColor(colors.primaryButton.toArgb())
            }
            setTextColor(colors.onPrimaryButton.toArgb())
            setOnClickListener {
                dismiss()
                if (!eligible()) return@setOnClickListener
                prefs.edit { putInt("ignored", 0) }
                runCatching {
                    context.startActivity(Intent(context, MainActivity::class.java)
                        .setAction(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        lp.x = px(12)
        if (runCatching { wm.addView(view, lp) }.isFailure) return
        prefs.edit { putBoolean("hint", true) }
        last = uri
        pill = view
        main.postDelayed({
            dismiss()
            val count = prefs.getInt("ignored", 0) + 1
            prefs.edit {
                putInt("ignored", count)
                putBoolean("enabled", count < 5 && prefs.getBoolean("enabled", true))
            }
        }, 5000L)
    }

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "enabled" && !prefs.getBoolean(key, true)) dismiss()
    }

    fun start() {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        runCatching {
            context.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, handler)
        }
        scope.coroutineContext[Job]?.invokeOnCompletion {
            Handler(Looper.getMainLooper()).post {
                prefs.unregisterOnSharedPreferenceChangeListener(listener)
                context.contentResolver.unregisterContentObserver(handler)
                dismiss()
            }
        }
    }
}

@Composable
internal fun ScreenQuestionPreference() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("screen_question", Context.MODE_PRIVATE) }
    var checked by remember { mutableStateOf(prefs.getBoolean("enabled", true)) }
    EtaSwitchPreference(stringResource(R.string.ask_capture_setting), checked, { enabled ->
        checked = enabled
        prefs.edit {
            putBoolean("enabled", enabled)
            putInt("ignored", 0)
        }
    }, summary = stringResource(R.string.ask_capture_detail))
}
