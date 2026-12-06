package io.github.mangi.eta.ui.components

import android.content.pm.PackageManager
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** 「＋ → 拍照」的中转文件：地址走本应用的 FileProvider，旧片按时清掉，没有相机时不显示入口。 */
@RunWith(RobolectricTestRunner::class)
class CameraCaptureTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun theTargetIsAContentUriUnderTheCameraFolder() {
        val uri = CameraCapture.newTarget(context, now = 1_000L)!!
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        assertEquals("/camera_photos/photo_1000.jpg", uri.path)
    }

    @Test
    fun oldPhotosArePrunedButRecentOnesStay() {
        val directory = File(context.cacheDir, CameraCapture.DIRECTORY).apply { mkdirs() }
        val now = 10 * CameraCapture.KEEP_MILLIS
        val old = File(directory, "photo_old.jpg").apply { writeText("x"); setLastModified(now - CameraCapture.KEEP_MILLIS - 1) }
        val recent = File(directory, "photo_recent.jpg").apply { writeText("x"); setLastModified(now - 1_000L) }
        CameraCapture.newTarget(context, now = now)
        assertFalse(old.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun theEntryFollowsWhetherTheDeviceHasACamera() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, false)
        assertFalse(CameraCapture.available(context))
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        assertTrue(CameraCapture.available(context))
    }
}
