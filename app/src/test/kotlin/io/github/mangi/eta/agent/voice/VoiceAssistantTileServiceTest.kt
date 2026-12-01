package io.github.mangi.eta.agent.voice

import android.Manifest
import android.app.Application
import android.content.Intent
import android.service.quicksettings.TileService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 35], application = Application::class)
class VoiceAssistantTileServiceTest {
    @Test fun systemCanDiscoverTheTileAndItsActionResolvesToTheExistingAssistant() {
        val app = RuntimeEnvironment.getApplication()
        val manager = app.packageManager
        val service = manager.queryIntentServices(Intent(TileService.ACTION_QS_TILE).setPackage(app.packageName), 0)
            .single { it.serviceInfo.name == VoiceAssistantTileService::class.java.name }.serviceInfo
        assertTrue(service.exported)
        assertEquals(Manifest.permission.BIND_QUICK_SETTINGS_TILE, service.permission)
        assertTrue(service.icon != 0)
        val launch = VoiceAssistantTileService.assistantLaunch(app)
        assertFalse(launch.isMutable)
        assertTrue(requireNotNull(launch.pendingIntent).isImmutable)
        val intent = launch.intent
        assertEquals(Intent.ACTION_ASSIST, intent.action)
        assertEquals(EtaVoiceAssistActivity::class.java.name, manager.resolveActivity(intent, 0)!!.activityInfo.name)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
