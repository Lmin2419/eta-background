package io.github.mangi.eta.config

/**
 * 后台任务的进度显示在哪（31 号方案 31.1，2026122101）。
 *
 * 系统实况（安卓 16 的实况通知，小米超级岛、ColorOS 流体云、三星 Now Bar）长什么样、出不出来全看厂商；
 * 三星 One UI 8 的 Now Bar 只收白名单应用，打开「所有应用实况通知」也不一定显示（2026-12-21 Fold7 实测）。
 * 所以 App 自己画一颗悬浮胶囊（[io.github.mangi.eta.agent.overlay.AgentOverlayCapsule]），和系统实况二选一，
 * 绝不同时出现：用胶囊时任务通知不申请实况，只当普通常驻通知。
 */
internal enum class TaskProgressSurface(val wireValue: String) {
    /** 自动（默认）：系统能显示实况就交给系统；没有实况、系统没收，或者是三星，就用悬浮胶囊。 */
    AUTO("auto"),

    /** 总是用悬浮胶囊：任何手机都一样；锁屏时看不到（锁屏看通知）。 */
    CAPSULE("capsule"),

    /** 只用系统实况通知：不画胶囊；系统不显示实况时，进度只在通知栏里。 */
    SYSTEM("system");

    /**
     * 按这一档要不要画悬浮胶囊（还要看胶囊画不画得出来，见 `AgentExecutionService.capsuleOwnsTaskSurface`）。
     *
     * @param liveUpdates 系统这会儿能显示实况：安卓 16 起、通知开着、没关掉这个 App 的实况通知、发出去的实况没被系统拒收。
     * @param manufacturer `Build.MANUFACTURER`。
     */
    fun wantsCapsule(liveUpdates: Boolean, manufacturer: String?): Boolean = when (this) {
        CAPSULE -> true
        SYSTEM -> false
        AUTO -> !liveUpdates || systemLiveUnreliable(manufacturer)
    }

    companion object {
        val DEFAULT = AUTO

        fun fromWireValue(raw: String?): TaskProgressSurface = entries.firstOrNull { it.wireValue == raw } ?: DEFAULT

        /**
         * 系统说支持实况、实际上不给第三方显示的厂商。三星的 Now Bar 按类目白名单收录，
         * 系统照样给通知打上「已提升」标记，只能按厂商判断。
         */
        fun systemLiveUnreliable(manufacturer: String?): Boolean = manufacturer.equals("samsung", ignoreCase = true)
    }
}
