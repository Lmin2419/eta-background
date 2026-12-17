package io.github.mangi.eta.agent.voice

import android.app.Application
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SystemSpeechRecognizerTest {
    private fun service(
        packageName: String,
        name: String,
        permission: String? = null,
        exported: Boolean = true,
        flags: Int = 0,
    ) = ResolveInfo().apply {
        serviceInfo = ServiceInfo().apply {
            this.packageName = packageName
            this.name = name
            this.permission = permission
            this.exported = exported
            this.enabled = true
            applicationInfo = ApplicationInfo().apply { enabled = true; this.flags = flags }
        }
    }

    @Test fun configuredRecognitionServiceCanOmitBindPermission() {
        val configured = ComponentName("com.google.android.tts", "GoogleTTSRecognitionService")
        assertEquals(
            configured,
            SystemSpeechRecognizer.selectExternalService(
                listOf(service(configured.packageName, configured.className)),
                "io.github.mangi.eta",
                configured,
            ),
        )
    }

    @Test fun unconfiguredServiceWithoutBindPermissionIsNotSelected() {
        assertNull(
            SystemSpeechRecognizer.selectExternalService(
                listOf(service("third.party", "Recognizer")),
                "io.github.mangi.eta",
                null,
            ),
        )
    }

    @Test fun unexportedAndSelfRecognitionServicesAreExcluded() {
        val configured = ComponentName("third.party", "Hidden")
        assertNull(
            SystemSpeechRecognizer.selectExternalService(
                listOf(
                    service("third.party", "Hidden", exported = false),
                    service("io.github.mangi.eta", "EtaRecognitionService", permission = "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"),
                ),
                "io.github.mangi.eta",
                configured,
            ),
        )
    }

    private val bind = "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"

    @Test fun preinstalledVendorServiceWithoutBindPermissionIsSelected() {
        // 小布、小爱这类预装服务多数不声明绑定权限；PANG 当默认助手时默认识别服务又指向自己。
        assertEquals(
            ComponentName("com.vendor.speech", "AsrService"),
            SystemSpeechRecognizer.selectExternalService(
                listOf(
                    service("third.party", "Recognizer"),
                    service("com.vendor.speech", "AsrService", flags = ApplicationInfo.FLAG_SYSTEM),
                ),
                "io.github.mangi.eta",
                ComponentName("io.github.mangi.eta", "io.github.mangi.eta.agent.voice.EtaRecognitionService"),
            ),
        )
    }

    @Test fun sourcesPutTheChosenServiceFirstThenTheAutomaticOnes() {
        val candidates = SystemSpeechRecognizer.candidatesOf(
            listOf(
                service("third.party", "Recognizer"),
                service("store.app", "Asr", permission = bind),
                service("com.vendor.speech", "AsrService", flags = ApplicationInfo.FLAG_SYSTEM),
                service("com.google.android.tts", "Google", permission = bind, flags = ApplicationInfo.FLAG_UPDATED_SYSTEM_APP),
            ),
            "io.github.mangi.eta",
            null,
        )
        assertEquals(
            listOf("com.google.android.tts", "com.vendor.speech", "store.app"),
            SystemSpeechRecognizer.orderSources(candidates, null).map { it.packageName },
        )
        // 用户手动指定的后装服务排第一，即使它不能被自动选中。
        assertEquals(
            listOf("third.party", "com.google.android.tts", "com.vendor.speech", "store.app"),
            SystemSpeechRecognizer.orderSources(candidates, ComponentName("third.party", "Recognizer")).map { it.packageName },
        )
        // 指定的服务被卸载后退回自动。
        assertEquals(
            "com.google.android.tts",
            SystemSpeechRecognizer.orderSources(candidates, ComponentName("gone.app", "X")).first().packageName,
        )
    }

    @Test fun labelsUseTheAppNameAndNameTheServiceOnlyWhenAnAppHasSeveral() {
        val candidates = SystemSpeechRecognizer.candidatesOf(
            listOf(
                service("com.vendor.speech", "a.OnlineAsr", flags = ApplicationInfo.FLAG_SYSTEM),
                service("com.vendor.speech", "a.OfflineAsr", flags = ApplicationInfo.FLAG_SYSTEM),
                service("com.other", "b.Asr", flags = ApplicationInfo.FLAG_SYSTEM),
            ),
            "io.github.mangi.eta",
            null,
        ) { info ->
            SystemSpeechRecognizer.ServiceLabel(if (info.packageName == "com.vendor.speech") "小布助手" else null, null)
        }
        assertEquals(listOf("小布助手 · OnlineAsr", "小布助手 · OfflineAsr", "com.other"), candidates.map { it.label })
    }
}
