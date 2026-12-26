package io.github.mangi.eta.agent.device

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import io.github.mangi.eta.config.Prefs
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 按 2026122607 的磁盘布局写旧数据，不用真实密钥，不启动后台恢复。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LegacyDebugCleanupTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("eta_agent_preferences", Context.MODE_PRIVATE)
    private val old = context.noBackupFilesDir.resolve("hdc")
    private val adb = context.noBackupFilesDir.resolve("adb/adbkey.bin")
    private val endpoint = "harmony_link_endpoint"
    private val desktop = "harmony_link_via_desktop"

    @Before fun setUp() {
        resetProcessCache()
        Prefs.initLocal(context)
        assertSame(prefs, Prefs.localAgentPreferences())
    }

    // Robolectric 每个用例会换 Application，但进程单例仍可能持有上个用例的「已清理」标记。
    @After fun resetProcessCache() {
        val field = Prefs::class.java.getDeclaredField("localAgent")
        field.isAccessible = true
        field.set(Prefs, null)
    }

    private fun clean() {
        Prefs.retireLegacyDebugData(context)
        assertFalse(prefs.contains(endpoint))
        assertFalse(prefs.contains(desktop))
        assertFalse(old.exists())
    }

    @Test fun upgradeRemovesOnlyTheOldFilesAndKeepsThePairedAndroidKeyByteForByte() {
        val fake = byteArrayOf(8, 1, 0, -1, 0, -128)
        old.mkdirs()
        old.resolve("hdckey.bin").writeBytes(byteArrayOf(1, 2))
        adb.parentFile!!.mkdirs()
        adb.writeBytes(fake)
        assertTrue(Prefs.setBuiltinAdbPaired(true))
        Prefs.setPhoneSystem("harmony")
        prefs.edit().putString(endpoint, "127.0.0.1:43210").putBoolean(desktop, true).apply()
        clean()
        assertArrayEquals(fake, adb.readBytes())
        assertTrue(Prefs.builtinAdbPaired())
        assertEquals("harmony", Prefs.phoneSystem())
    }

    @Test fun interruptedKeyWritesAndEmptyFilesAreRemovedToo() {
        old.resolve("archive").mkdirs()
        old.resolve("hdckey.bin.new").createNewFile()
        old.resolve("archive/hdckey.bin.bak").writeBytes(byteArrayOf(0, 1))
        clean()
        assertFalse(Prefs.builtinAdbPaired())
        assertFalse(adb.exists())
    }

    @Test fun corruptedPreferencesAndTruncatedDataDoNotNeedDecoding() {
        prefs.edit().putInt(endpoint, -1).putStringSet(desktop, setOf("unknown")).apply()
        old.writeBytes(byteArrayOf(10, -1))
        clean()
    }

    @Test fun nearbyKeysAndUnrelatedDirectoriesAreNotMatchedByPrefixOrValue() {
        val keep = endpoint + "_note"
        val value = "你好"
        prefs.edit().putString(endpoint, value).putString(keep, value).putBoolean(desktop, false).apply()
        val sibling = context.noBackupFilesDir.resolve(old.name + "-notes")
        sibling.writeText(value)
        clean()
        assertEquals(value, prefs.getString(keep, null))
        assertEquals(value, sibling.readText())
    }

    @Test fun cleanupIsAttemptedOnceEvenIfAFileAppearsAgain() {
        old.mkdirs()
        clean()
        old.writeText("later")
        prefs.edit().putBoolean(desktop, true).apply()
        Prefs.retireLegacyDebugData(context)
        assertEquals("later", old.readText())
        assertTrue(prefs.contains(desktop))
    }

    @Test fun localAddressIsDiscardedWithoutChangingAndroidSelection() {
        Prefs.setPhoneSystem("android")
        prefs.edit().putString(endpoint, "192.168.1.5：43210").apply()
        clean()
        assertEquals("android", Prefs.phoneSystem())
        assertFalse(HarmonyContainer.active(context))
    }

    @Test fun absenceOfStoredSettingsDoesNotLeaveAnUnpairedKeyBehind() {
        assertFalse(prefs.contains(endpoint))
        assertFalse(prefs.contains(desktop))
        old.mkdirs()
        old.resolve("hdckey.bin").writeText("unpaired")
        clean()
    }

    @Test fun storageFailureDoesNotBlockStartupOrKeepTheAddress() {
        prefs.edit().putString(endpoint, "invalid").putBoolean(desktop, true).apply()
        var attempts = 0
        val unavailable = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File {
                attempts++
                throw SecurityException("test")
            }
        }
        repeat(2) { Prefs.retireLegacyDebugData(unavailable) }
        assertEquals(1, attempts)
        assertFalse(prefs.contains(endpoint))
        assertFalse(prefs.contains(desktop))
    }

    @Test fun linksInsideTheOldDirectoryCannotRedirectCleanupToTheAndroidKey() {
        adb.parentFile!!.mkdirs()
        adb.writeText("paired")
        old.mkdirs()
        Files.createSymbolicLink(old.resolve("nested").toPath(), adb.parentFile!!.toPath())
        clean()
        assertEquals("paired", adb.readText())
    }
}
