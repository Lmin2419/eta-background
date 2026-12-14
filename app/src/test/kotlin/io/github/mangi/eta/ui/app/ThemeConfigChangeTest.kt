package io.github.mangi.eta.ui.app

import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 28.3（跟上游 49200eec）：切换深浅色由页面自己接住，不整页重建。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeConfigChangeTest {
    @Test
    fun mainAndBrowserWindowsHandleUiModeChangesThemselves() {
        val context = RuntimeEnvironment.getApplication()
        @Suppress("DEPRECATION")
        val activities = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES)
            .activities
            .orEmpty()
            .associateBy { it.name }
        listOf(MainActivity::class.java, AgentBrowserActivity::class.java).forEach { activity ->
            val info = requireNotNull(activities[activity.name]) { "${activity.simpleName} missing from manifest" }
            assertTrue("${activity.simpleName} must handle uiMode", info.configChanges and ActivityInfo.CONFIG_UI_MODE != 0)
        }
    }
}
