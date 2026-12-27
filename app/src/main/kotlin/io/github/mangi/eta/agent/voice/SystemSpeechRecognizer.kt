package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.core.compat.activitiesCompat
import io.github.mangi.eta.core.compat.servicesCompat
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * 挑系统里能给别的应用用的语音识别服务。
 *
 * PANG 设成默认助手后，系统的「默认识别服务」会指向 PANG 自己，原来的厂商服务就只能靠扫描找到。
 * 国内机型自带的识别服务（小布、小爱、讯飞等）多数没有声明 BIND_SPEECH_RECOGNITION_SERVICE，
 * 所以系统预装的服务不看这个权限；后装应用仍然要声明它才会被自动选中，用户手动指定的不限。
 */
internal object SystemSpeechRecognizer {
    internal data class Source(val component: ComponentName?) {
        val label: String get() = component?.flattenToShortString() ?: "on_device"
    }

    internal data class Selection(val recognizer: SpeechRecognizer, val source: Source)

    /** 设备上一个对外开放的识别服务。[label] 是应用名，同一应用有多个服务时带上服务名。 */
    internal data class Candidate(
        val component: ComponentName,
        val label: String,
        val system: Boolean,
        val bindPermission: Boolean,
        val configured: Boolean,
    ) {
        /** 不用用户指定也可以自动选它。 */
        val automatic: Boolean get() = configured || system || bindPermission
        val key: String get() = component.flattenToString()
    }

    fun create(context: Context): SpeechRecognizer? = select(context)?.recognizer

    fun select(context: Context, preferred: String? = null): Selection? =
        sources(context, preferred).firstOrNull()?.let { Selection(create(context, it), it) }

    fun create(context: Context, source: Source): SpeechRecognizer =
        if (source.component == null) {
            if (android.os.Build.VERSION.SDK_INT < 33) error("On-device source unavailable on this OS")
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context.applicationContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext, source.component)
        }

    /** 依次可以试的来源：用户指定的服务、自动挑出的服务，最后是系统的离线识别。 */
    fun sources(context: Context, preferred: String? = null): List<Source> {
        val appContext = context.applicationContext
        val ordered = orderSources(candidates(appContext), preferred?.let(ComponentName::unflattenFromString))
        val onDevice = android.os.Build.VERSION.SDK_INT >= 33 && runCatching { android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)
        return ordered.map(::Source) + if (onDevice) listOf(Source(null)) else emptyList()
    }

    fun candidates(context: Context): List<Candidate> {
        val pm = context.packageManager
        val configured = Settings.Secure.getString(context.contentResolver, VOICE_RECOGNITION_SERVICE)
            ?.let(ComponentName::unflattenFromString)
        val services = pm.servicesCompat(
            Intent(RecognitionService.SERVICE_INTERFACE),
            PackageManager.MATCH_ALL,
        )
        return candidatesOf(services, context.packageName, configured) { info ->
            val app = info.applicationInfo?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
            val own = runCatching { info.loadLabel(pm).toString() }.getOrNull()
            ServiceLabel(app, own)
        }
    }

    /** 有没有别的应用能弹出系统的「说话」输入框（找不到识别服务时的退路）。 */
    fun dialogAvailable(context: Context): Boolean = runCatching {
        context.packageManager.activitiesCompat(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
            PackageManager.MATCH_DEFAULT_ONLY,
        ).any { it.activityInfo?.packageName != context.packageName && it.activityInfo?.exported == true }
    }.getOrDefault(false)

    internal data class ServiceLabel(val app: String?, val service: String?)

    internal fun candidatesOf(
        services: List<ResolveInfo>,
        ownPackage: String,
        configured: ComponentName?,
        label: (ServiceInfo) -> ServiceLabel = { ServiceLabel(null, null) },
    ): List<Candidate> {
        val infos = services.asSequence()
            .mapNotNull { it.serviceInfo }
            .filter {
                it.packageName != ownPackage && it.exported && it.enabled &&
                    it.applicationInfo?.enabled != false
            }
            .distinctBy { it.packageName to it.name }
            .toList()
        val perPackage = infos.groupingBy { it.packageName }.eachCount()
        return infos.map { info ->
            val component = ComponentName(info.packageName, info.name)
            val names = label(info)
            val app = names.app?.takeIf(String::isNotBlank) ?: info.packageName
            val service = names.service?.takeIf { it.isNotBlank() && it != app }
                ?: info.name.substringAfterLast('.')
            val flags = info.applicationInfo?.flags ?: 0
            Candidate(
                component = component,
                label = if ((perPackage[info.packageName] ?: 0) > 1) "$app · $service" else app,
                system = flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
                bindPermission = info.permission == BIND_PERMISSION,
                configured = component == configured,
            )
        }.sortedWith(
            compareByDescending<Candidate> { it.configured }
                .thenByDescending { it.system && it.bindPermission }
                .thenByDescending { it.system }
                .thenByDescending { it.bindPermission },
        )
    }

    /** 用户指定的排第一（不论是否可以自动选），其余只留可以自动选的。 */
    internal fun orderSources(candidates: List<Candidate>, preferred: ComponentName?): List<ComponentName> {
        val pinned = preferred?.let { wanted -> candidates.firstOrNull { it.component == wanted } }
        return listOfNotNull(pinned?.component) +
            candidates.filter { it.automatic && it !== pinned }.map { it.component }
    }

    internal fun selectExternalService(
        services: List<ResolveInfo>,
        ownPackage: String,
        configured: ComponentName?,
        preferred: ComponentName? = null,
    ): ComponentName? = orderSources(candidatesOf(services, ownPackage, configured), preferred).firstOrNull()

    private const val BIND_PERMISSION = "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"
    private const val VOICE_RECOGNITION_SERVICE = "voice_recognition_service"
}
