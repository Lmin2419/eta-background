package io.github.mangi.eta.agent.voice

import android.app.KeyguardManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.github.mangi.eta.assistant.PowerProbe
import io.github.mangi.eta.assistant.WakeStage

import io.github.mangi.eta.core.compat.parcelsOrNull
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.graphics.Bitmap
import android.service.voice.VoiceInteractionSession
import android.view.View

/**
 * 系统数字助理的入口桥接。
 *
 * 系统会为本类创建 TYPE_VOICE_INTERACTION 窗口，但 Eta 的实际界面由自己的
 * TYPE_APPLICATION_OVERLAY 窗口承载，避免把厂商助手动画和输入层级绑定到系统会话窗口。
 */
internal class EtaVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    private var screenContext: EtaAssistantScreenContext? = null
    private var shown = false
    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_HIDE_FOR_FOREGROUND_OPERATION) {
                hide()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        setUiEnabled(false)
        ContextCompat.registerReceiver(context,
            controlReceiver,
            IntentFilter(ACTION_HIDE_FOR_FOREGROUND_OPERATION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onCreateContentView(): View = View(context)

    private fun lockedOnAndroid17() = Build.VERSION.SDK_INT >= 37 &&
        context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        shown = false
        if (PowerProbe.testing || lockedOnAndroid17()) {
            EtaAssistantScreenContexts.release(screenContext?.id)
            screenContext = null
            return
        }
        screenContext = EtaAssistantScreenContexts.begin(
            showFlags,
            if (Build.VERSION.SDK_INT >= 35) {
                args?.parcelsOrNull(KEY_FOREGROUND_ACTIVITIES, ComponentName::class.java).orEmpty()
            } else emptyList(),
        )
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        shown = true
        PowerProbe.reached(WakeStage.SESSION)
        if (lockedOnAndroid17()) {
            if (!PowerProbe.testing) showExplanation(permission = false, locked = true)
            return
        }
        if (!android.provider.Settings.canDrawOverlays(context)) {
            if (!PowerProbe.testing) showExplanation(true)
            return
        }
        try {
            EtaAssistantOverlayService.show(context, screenContext?.id)
        } catch (_: IllegalStateException) {
            serviceBlocked()
        } catch (_: SecurityException) {
            serviceBlocked()
        }
    }

    private fun serviceBlocked() {
        PowerProbe.reached(WakeStage.BLOCKED)
        if (!PowerProbe.testing) showExplanation(false)
    }

    private fun showExplanation(permission: Boolean, locked: Boolean = false) {
        // Use the current voice session only for a failed launch. Never start a second
        // activity alongside an accepted overlay, or open Settings without a user tap.
        val intent = Intent(context, AssistantWakeHelpActivity::class.java)
            .putExtra(AssistantWakeHelpActivity.PERMISSION, permission)
            .putExtra(AssistantWakeHelpActivity.LOCKED, locked)
        runCatching { startAssistantActivity(intent) }.onFailure {
            Toast.makeText(context, if (permission)
                io.github.mangi.eta.R.string.native_assistant_overlay_required
            else io.github.mangi.eta.R.string.power_wake_interrupted, Toast.LENGTH_LONG).show()
        }
    }

    override fun onHandleAssist(state: AssistState) {
        screenContext?.acceptAssist(context.applicationContext, state)
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        val capture = screenContext
        if (capture == null) screenshot?.recycle() else capture.acceptScreenshot(screenshot)
    }

    override fun onHide() {
        EtaAssistantScreenContexts.release(screenContext?.id)
        screenContext = null
        shown = false
        super.onHide()
    }

    override fun onBackPressed() {
        EtaAssistantOverlayService.dismiss(context)
        hide()
    }

    override fun onCloseSystemDialogs() {
        EtaAssistantOverlayService.dismiss(context)
        hide()
    }

    override fun onDestroy() {
        // 浮窗拥有独立生命周期；系统会话重建不代表用户关闭了助理。
        if (!shown) EtaAssistantScreenContexts.release(screenContext?.id)
        screenContext = null
        context.unregisterReceiver(controlReceiver)
        super.onDestroy()
    }

    internal companion object {
        private const val ACTION_HIDE_FOR_FOREGROUND_OPERATION =
            "io.github.mangi.eta.agent.voice.HIDE_FOR_FOREGROUND_OPERATION"

        fun requestHideForForegroundOperation(context: Context) {
            context.sendBroadcast(
                Intent(ACTION_HIDE_FOR_FOREGROUND_OPERATION)
                    .setPackage(context.packageName),
            )
        }
    }
}
