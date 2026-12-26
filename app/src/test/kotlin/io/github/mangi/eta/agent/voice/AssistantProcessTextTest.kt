package io.github.mangi.eta.agent.voice

import android.app.Application
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.util.AndroidRuntimeException
import androidx.compose.foundation.text.contextmenu.data.ProcessTextKey
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AssistantProcessTextTest {
    class PanelService : Service() {
        override fun onBind(intent: Intent?) = null
    }

    @Test
    fun menuKeepsLocalSelectionActionsAndDropsOnlyExternalProcessors() {
        val key = ProcessTextKey::class.java.getDeclaredConstructor(Int::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(0)
        assertTrue(allowPanelTextAction(TextContextMenuItem(key = "copy", label = "复制") {}))
        assertTrue(!allowPanelTextAction(TextContextMenuItem(key = key, label = "查词") {}))
    }

    @Test
    fun foundationProcessTextLaunchRequiresAnActivityContext() {
        val controller = Robolectric.buildService(PanelService::class.java).create()
        try {
            val target = ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = "example.test"
                    name = "example.test.Dict"
                }
            }
            // 调用实际依赖的选词回调，验证在服务里把它直接交给系统会怎样。
            val api = Class.forName("androidx.compose.foundation.text.contextmenu.ProcessTextApi23Impl")
            @Suppress("UNCHECKED_CAST")
            val process = api.getMethod("getOnClickProcessTextItem").invoke(api.getField("INSTANCE").get(null))
                as (Context, ResolveInfo, Boolean, CharSequence, TextRange) -> Unit
            val failure = assertThrows(AndroidRuntimeException::class.java) {
                process(controller.get(), target, true, "示例", TextRange(0, 2))
            }
            assertTrue(failure.message.orEmpty().contains("FLAG_ACTIVITY_NEW_TASK"))
        } finally {
            controller.destroy()
        }
    }
}
