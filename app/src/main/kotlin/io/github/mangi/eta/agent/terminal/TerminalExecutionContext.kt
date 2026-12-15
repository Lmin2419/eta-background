package io.github.mangi.eta.agent.terminal

import android.content.Context
import io.github.mangi.eta.data.repository.LinuxEnvironmentSettingsRepository
import java.io.File
import org.json.JSONObject

/** 同一次运行固定目录和 Linux 环境；Android 默认身份根据已确认的授权选择。 */
internal data class TerminalExecutionContext(
    val linuxEnvironment: TerminalEnvironment,
    val linuxRootfsPath: String?,
    val userWorkspacePath: String = TerminalRuntime.userWorkspacePath,
    val sharedMounts: List<SharedFolderMount> = emptyList(),
    val projectAndroidCwd: String? = null,
    val projectLinuxCwd: String? = null,
    /** 所有文件访问权限；null 表示按当前系统授权实时判断，只在换算 PRoot 共享存储路径时读取。 */
    val publicStorageGranted: Boolean? = null,
) {
    init {
        require(linuxEnvironment.isLinux)
    }

    val linuxBackend: LinuxExecutionBackend
        get() = LinuxEnvironmentPaths.backendOf(linuxRootfsPath)

    val linuxIdentity: String
        get() = if (linuxBackend == LinuxExecutionBackend.PROOT) "user" else "root"

    val linuxWorkspacePath: String
        get() = TerminalRuntime.LINUX_WORKSPACE_PATH

    /** Linux 中能否看到宿主共享存储：chroot 始终挂载，PRoot 仅在授予所有文件访问权限后挂载。 */
    val sharedStorageVisible: Boolean
        get() = linuxBackend == LinuxExecutionBackend.CHROOT || (publicStorageGranted ?: TerminalRuntime.publicStorageGranted)

    val effectiveLinuxCwd: String
        get() = projectLinuxCwd?.takeIf { it.isNotBlank() } ?: linuxWorkspacePath

    /** Linux /workspace 绑定的宿主物理目录：chroot 为 Root 工作区，PRoot 或未配置 Linux 时为 App 私有工作区。 */
    val linuxHostWorkspacePath: String
        get() = if (linuxBackend == LinuxExecutionBackend.CHROOT && !linuxRootfsPath.isNullOrBlank()) {
            TerminalRuntime.ROOT_WORKSPACE_PATH
        } else {
            userWorkspacePath
        }

    /**
     * Android Shell 的默认工作区。Root 身份与 Linux /workspace 共用同一物理目录，
     * 两个环境始终看到同一份文件；App 身份无权访问 Root 工作区，只能使用私有工作区。
     */
    fun androidWorkspaceFor(identity: String): String =
        if (identity == "root") linuxHostWorkspacePath else userWorkspacePath

    fun androidCwdFor(identity: String): String =
        projectAndroidCwd?.takeIf { it.isNotBlank() } ?: androidWorkspaceFor(identity)

    val linuxReady: Boolean
        get() = LinuxEnvironmentPaths.rootfsReady(linuxRootfsPath)

    val linuxCommonToolsReady: Boolean
        get() = AlpineEnvironmentPaths.commonToolsReady(linuxRootfsPath)

    val linuxInstalledProfiles: List<String>
        get() {
            if (!linuxReady || linuxRootfsPath.isNullOrBlank()) return emptyList()
            val rootfs = File(linuxRootfsPath)
            return buildList {
                LinuxPackageProfiles.ALL.forEach { profile ->
                    if (linuxPackageProfileReady(rootfs, profile)) add(profile.id)
                }
                if (linuxApkAnalysisReady(rootfs)) add(APK_ANALYSIS_PROFILE_ID)
            }
        }

    fun identityFor(environment: TerminalEnvironment, rootAvailable: Boolean): String =
        if (environment.isLinux) linuxIdentity else if (rootAvailable) "root" else "user"

    fun description(rootAvailable: Boolean): String = buildString {
        val androidIdentity = identityFor(TerminalEnvironment.ANDROID, rootAvailable)
        val androidCwd = androidCwdFor(androidIdentity)
        append("本次运行的命令和文件工具共用默认执行上下文。")
        append("environment=linux 使用已选择的 ")
        append(linuxEnvironment.wireName)
        append("，backend=")
        append(linuxBackend.wireName)
        append("，identity=")
        append(linuxIdentity)
        append("，ready=")
        append(linuxReady)
        append("，common_tools=")
        append(linuxCommonToolsReady)
        append("，profiles=")
        append(linuxInstalledProfiles.ifEmpty { listOf("none") }.joinToString("/"))
        append("，默认 cwd=")
        append(JSONObject.quote(effectiveLinuxCwd))
        if (!projectLinuxCwd.isNullOrBlank()) append("（项目目录）")
        append("。environment=android（工具默认）identity=")
        append(androidIdentity)
        append("，默认 cwd=")
        append(JSONObject.quote(androidCwd))
        if (!projectAndroidCwd.isNullOrBlank()) append("（项目目录）")
        append("；已授权 Root 时直接使用 Root，未确认授权时使用 App 身份，identity=user 可显式选择普通身份。\n")
        append("工作区：Linux ")
        append(JSONObject.quote(linuxWorkspacePath))
        append(" 配置映射到 Android ")
        append(JSONObject.quote(linuxHostWorkspacePath))
        append("（bind mount；挂载成功后是同一物理文件夹，实际是否可用以本次挂载和命令执行结果为准）")
        if (linuxHostWorkspacePath != userWorkspacePath) {
            append("，Android 侧需 Root 身份访问；identity=user 的默认目录是 App 私有工作区 ")
            append(JSONObject.quote(userWorkspacePath))
            append("，与工作区不互通")
        }
        append("。")
        if (sharedMounts.isEmpty()) {
            append("当前未配置额外共享目录（/workspace/mounts 仅在配置并成功挂载后可见）。")
        } else {
            append("已配置的额外共享目录（Linux 挂载点 <-> Android 源目录；这是配置映射，挂载成功时底层为同一物理文件夹，但不是本次挂载已验证成功的证明，实际可用性以终端或文件操作结果为准；Android 侧请使用源目录）：")
            append(
                sharedMounts.joinToString("，") { mount ->
                    "${JSONObject.quote("${SharedFolderMounts.LINUX_MOUNTS_ROOT}/${mount.name}")} <-> ${JSONObject.quote(mount.sourcePath)}"
                },
            )
            append("。")
        }
        val sdcardLink = "/" + "sdcard"
        if (linuxBackend == LinuxExecutionBackend.CHROOT) {
            append("chroot 配置将宿主 \"/storage/emulated/0\"（及符号链接 ")
            append(JSONObject.quote(sdcardLink))
            append("）与 \"/data/local/tmp\" 默认挂载至 Linux 同路径，实际可见性以本次挂载结果为准。")
        } else {
            append("PRoot 在已授予所有文件访问权限且源目录可读时，会配置将宿主 \"/storage/emulated/0\" 默认挂载至 Linux 同路径；实际可见性以本次挂载结果为准。")
        }
        append("Linux 路径按 Linux 环境解释。")
    }

    companion object {
        private const val APK_ANALYSIS_PROFILE_ID = "apk_analysis"

        fun capture(context: Context): TerminalExecutionContext {
            val appContext = context.applicationContext
            val environment = LinuxEnvironmentSettingsRepository.current(appContext).terminalEnvironment
            return TerminalExecutionContext(
                linuxEnvironment = environment,
                linuxRootfsPath = LinuxEnvironmentPaths.rootfsDir(
                    appContext,
                    checkNotNull(environment.linuxDistribution),
                ).absolutePath,
                sharedMounts = SharedFolderMounts.current(),
            )
        }
    }
}
