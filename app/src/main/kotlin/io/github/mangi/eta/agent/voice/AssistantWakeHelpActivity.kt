package io.github.mangi.eta.agent.voice

import android.content.Context
import android.util.TypedValue
import io.github.mangi.eta.core.compat.AppLanguage
import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.OverlayPermissionSettings

/** A single dialog-themed window, never an AlertDialog on top of a blank activity. */
class AssistantWakeHelpActivity : Activity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val keyguard = getSystemService(KeyguardManager::class.java)
        val locked = keyguard.isKeyguardLocked || intent.getBooleanExtra(LOCKED, false)
        if (locked && Build.VERSION.SDK_INT >= 37) {
            // Only this static explanation can cover keyguard. No screen context, mic or unlock request.
            setShowWhenLocked(true)
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val permission = !locked && intent.getBooleanExtra(PERMISSION, false)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            val padding = TypedValue()
            val inset = if (theme.resolveAttribute(android.R.attr.dialogPreferredPadding, padding, true) &&
                padding.type == TypedValue.TYPE_DIMENSION) padding.getDimension(resources.displayMetrics).toInt()
            else paddingStart
            setPaddingRelative(inset, inset, inset, inset / 2)
        }
        fun line(style: Int, message: Int) {
            body.addView(TextView(this).apply {
                setTextAppearance(style)
                setText(message)
                setPaddingRelative(0, 0, 0, body.paddingBottom)
            }, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        line(android.R.style.TextAppearance_Material_Title, R.string.native_assistant_title)
        line(android.R.style.TextAppearance_Material_Body1, when {
            locked -> R.string.power_wake_locked
            permission -> R.string.native_assistant_overlay_required
            else -> R.string.power_wake_interrupted
        })
        if (permission) body.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            id = android.R.id.button1
            setText(R.string.native_assistant_overlay)
            setOnClickListener {
                if (!keyguard.isKeyguardLocked) OverlayPermissionSettings.open(this@AssistantWakeHelpActivity)
                finish()
            }
        })
        body.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            id = android.R.id.button2
            setText(if (locked) android.R.string.ok else android.R.string.cancel)
            setOnClickListener { finish() }
        })
        setContentView(ScrollView(this).apply { addView(body) })
        setFinishOnTouchOutside(true)
    }

    companion object {
        internal const val PERMISSION = "permission"
        internal const val LOCKED = "locked"
    }
}
