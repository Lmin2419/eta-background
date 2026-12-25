package io.github.mangi.eta.agent.safety

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** 17.2「交出去放心」：AI 不碰的应用、关键动作先问你。 */
internal data class ProtectedApp(val packageName: String, val label: String)

/** 出厂预填的常见银行、支付、证券应用（可以删）；没装的也保留，装上后自动受保护。 */
internal object ProtectedAppDefaults {
    val apps: List<ProtectedApp> = listOf(
        ProtectedApp("com.eg.android.AlipayGphone", "支付宝"),
        ProtectedApp("com.unionpay", "云闪付"),
        ProtectedApp("com.icbc", "中国工商银行"),
        ProtectedApp("com.chinamworld.main", "中国建设银行"),
        ProtectedApp("com.android.bankabc", "中国农业银行"),
        ProtectedApp("com.chinamworld.bocmbci", "中国银行"),
        ProtectedApp("cmb.pb", "招商银行"),
        ProtectedApp("com.bankcomm.Bankcomm", "交通银行"),
        ProtectedApp("com.yitong.mbank.psbc", "邮储银行"),
        ProtectedApp("cn.com.spdb.mobilebank.per", "浦发银行"),
        ProtectedApp("com.ecitic.bank.mobile", "中信银行"),
        ProtectedApp("com.pingan.paces.ccms", "平安口袋银行"),
        ProtectedApp("com.cib.cibmb", "兴业银行"),
        ProtectedApp("com.cmbc.cc.mbank", "民生银行"),
        ProtectedApp("com.jd.jrapp", "京东金融"),
        ProtectedApp("com.hexin.plat.android", "同花顺"),
        ProtectedApp("com.eastmoney.android.berlin", "东方财富"),
        ProtectedApp("com.lphtsccft", "涨乐财富通"),
        ProtectedApp("cn.futu.trader", "富途牛牛"),
        ProtectedApp("com.tigerbrokers.stock", "老虎证券"),
        ProtectedApp("com.paypal.android.p2pmobile", "PayPal"),
        ProtectedApp("com.google.android.apps.walletnfcrel", "Google Wallet"),
    )
}

internal enum class CriticalActionKind(val wire: String) { PAY("pay"), SEND("send"), DELETE("delete") }

/** 当前生效的安全设置（一次读出，判断时不再碰存储）。 */
internal data class ActionSafetySnapshot(
    val protectedApps: List<ProtectedApp>,
    val confirmKinds: Set<CriticalActionKind>,
) {
    private val packages = protectedApps.mapTo(mutableSetOf()) { it.packageName }
    fun isProtected(packageName: String?): Boolean = !packageName.isNullOrBlank() && packageName in packages
    fun appFor(packageName: String?): ProtectedApp? = protectedApps.firstOrNull { it.packageName == packageName }

    /** 用应用名找（launch_app 只给了 app_name 时）：忽略大小写和空格，名字一致才算。 */
    fun appNamed(name: String?): ProtectedApp? {
        val wanted = name?.let(::normalizeLabel)?.takeIf { it.isNotEmpty() } ?: return null
        return protectedApps.firstOrNull { normalizeLabel(it.label) == wanted }
    }
}

internal fun normalizeLabel(value: String): String = value.filterNot(Char::isWhitespace).lowercase(Locale.ROOT)

/** 设置存在主进程的 SharedPreferences「eta_action_safety」；没存过名单时用出厂预填。 */
internal object ActionSafetySettings {
    private const val PREFS = "eta_action_safety"
    private const val KEY_APPS = "protected_apps"
    @Volatile private var prefs: SharedPreferences? = null
    private val version = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = version

    fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun snapshot(): ActionSafetySnapshot = ActionSafetySnapshot(
        protectedApps(),
        CriticalActionKind.entries.filterTo(mutableSetOf()) { confirmEnabled(it) },
    )

    fun protectedApps(): List<ProtectedApp> {
        val raw = prefs?.getString(KEY_APPS, null) ?: return ProtectedAppDefaults.apps
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val pkg = item.optString("package").trim()
                if (pkg.isEmpty()) null else ProtectedApp(pkg, item.optString("label").ifBlank { pkg })
            }.distinctBy { it.packageName }
        }.getOrDefault(ProtectedAppDefaults.apps)
    }

    fun setProtectedApps(apps: List<ProtectedApp>) {
        val array = JSONArray()
        apps.distinctBy { it.packageName }.forEach { array.put(JSONObject().put("package", it.packageName).put("label", it.label)) }
        prefs?.edit()?.putString(KEY_APPS, array.toString())?.apply()
        version.value++
    }

    fun confirmEnabled(kind: CriticalActionKind): Boolean = prefs?.getBoolean("confirm_${kind.wire}", true) ?: true

    fun setConfirm(kind: CriticalActionKind, enabled: Boolean) {
        prefs?.edit()?.putBoolean("confirm_${kind.wire}", enabled)?.apply()
        version.value++
    }
}

/**
 * 按要点的按钮上的字判断是不是付款、发送、删除。只看按钮本身的短文字（「发送(3)」「删除聊天记录」算，
 * 一大段说明文字不算）；「支付宝」「转账记录」「支付设置」这类查看、设置入口不算。
 */
internal object CriticalActions {
    private val keywords: Map<CriticalActionKind, List<String>> = mapOf(
        CriticalActionKind.PAY to listOf("确认支付", "立即支付", "确认付款", "立即付款", "去支付", "去付款", "支付", "付款",
            "确认转账", "转账", "提交订单", "确认订单", "确认购买", "买单", "paynow", "pay", "confirmpayment", "placeorder",
            "checkout", "transfer", "buynow"),
        CriticalActionKind.SEND to listOf("发送", "发表", "发布", "send", "post"),
        CriticalActionKind.DELETE to listOf("永久删除", "彻底删除", "确认删除", "删除", "清空", "移除", "卸载",
            "delete", "remove", "uninstall"),
    )
    private val viewOnly = listOf("宝", "记录", "方式", "设置", "管理", "明细", "帮助", "说明", "历史", "详情", "码", "history",
        "settings", "method", "methods", "details")
    private const val SLACK = 4

    fun classify(text: String?, description: String? = null): CriticalActionKind? =
        listOfNotNull(text, description).firstNotNullOfOrNull { classifyOne(it) }

    private fun classifyOne(raw: String): CriticalActionKind? {
        val label = normalizeLabel(raw).trim('(', ')', '（', '）')
        if (label.isEmpty() || label.length > 16) return null
        // 「转账记录」「支付设置」「发送历史」是查看入口；「删除聊天记录」仍是删除。
        val viewEntry = viewOnly.any { label.endsWith(it) }
        for ((kind, words) in keywords) for (word in words) {
            if (viewEntry && kind != CriticalActionKind.DELETE) continue
            if (label == word) return kind
            val ascii = word.all { it.code < 128 }
            if (ascii) {
                // 英文按词：「send」「send(2)」算，「sender」不算。
                if (label.startsWith(word) && label.length <= word.length + SLACK &&
                    label.drop(word.length).none { it.isLetter() }) return kind
            } else if ((label.startsWith(word) || label.endsWith(word)) && label.length <= word.length + SLACK) {
                return kind
            }
        }
        return null
    }
}

/**
 * 「先问你」的记录：同一个对话里，某个关键动作第一次被拦下时记一笔；**之后的另一轮**（用户回复后才会有新的一轮）
 * 对同一个目标再做，就放行一次。同一轮里模型自己再试不放行，所以模型没法替用户确认。15 分钟后作废。
 */
internal object CriticalActionLedger {
    private const val WINDOW_MS = 15 * 60 * 1000L
    private data class Entry(val runId: String, val at: Long, val kind: CriticalActionKind?, val label: String)
    private val entries = ConcurrentHashMap<String, Entry>()

    /** 某一轮里被拦下、还在等用户确认的动作（通知里显示「要付款：xxx」和「允许 / 不要」）。 */
    data class Pending(val kind: CriticalActionKind, val label: String)

    fun allow(conversationKey: String, runId: String, targetKey: String, nowMs: Long,
        kind: CriticalActionKind? = null, label: String = ""): Boolean {
        val key = "$conversationKey|$targetKey"
        entries.entries.removeIf { nowMs - it.value.at > WINDOW_MS }
        val previous = entries[key]
        if (previous != null && previous.runId != runId) {
            entries.remove(key)
            return true
        }
        if (previous == null) entries[key] = Entry(runId, nowMs, kind, label)
        return false
    }

    /** [runId] 这一轮最后拦下、还没过期的确认请求。 */
    fun pendingFor(runId: String, nowMs: Long = System.currentTimeMillis()): Pending? = entries.values
        .filter { it.runId == runId && nowMs - it.at <= WINDOW_MS && it.kind != null }
        .maxByOrNull { it.at }?.let { Pending(it.kind!!, it.label) }

    internal fun clearForTest() = entries.clear()
}

/** 要点的那个元素（文字、描述、所在应用）。 */
internal data class ActionTarget(
    val text: String,
    val description: String,
    val packageName: String?,
    val privateInput: Boolean = false,
)

/**
 * 所有工具调用先过这里（RoutingToolExecutor）。返回非空就是拒绝的结果（工具没执行）。
 *  - 「AI 不碰的应用」：不打开（launch_app / open_uri）、前台是它时不观察不操作。
 *  - 关键动作（付款、发送、删除）：先拦下，让模型问用户；用户回复后的下一轮才放行同一个目标。
 */
internal class ActionSafetyGate(
    private val conversationKey: String,
    private val runId: String,
    private val settings: () -> ActionSafetySnapshot,
    private val resolveUriPackage: (String) -> String? = { null },
    private val foregroundPackage: () -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun check(name: String, args: JSONObject, background: Boolean, target: () -> ActionTarget?): JSONObject? {
        val safety = settings()
        when (name) {
            "launch_app" -> {
                val app = safety.appFor(args.optString("package_name").trim().ifBlank { null })
                    ?: safety.appNamed(args.optString("app_name"))
                if (app != null) return protectedError(app)
            }
            "open_uri" -> {
                val pkg = runCatching { resolveUriPackage(args.optString("uri").trim()) }.getOrNull()
                safety.appFor(pkg)?.let { return protectedError(it) }
            }
        }
        if (name in GUI_TOOLS && !background) {
            safety.appFor(runCatching { foregroundPackage() }.getOrNull())?.let { return protectedError(it) }
        }
        if (name in TARGETED_TOOLS && safety.confirmKinds.isNotEmpty()) {
            // 没有节点的地方（看截图按位置点）：用调用里写明的那个按钮的名字判断。
            val found = runCatching { target() }.getOrNull()
            val named = args.optString("name").trim()
            val hit = when {
                found != null && (found.text.isNotBlank() || found.description.isNotBlank() || named.isEmpty()) -> found
                named.isNotEmpty() -> ActionTarget(named, "", found?.packageName)
                else -> return null
            }
            safety.appFor(hit.packageName)?.let { return protectedError(it) }
            val kind = CriticalActions.classify(hit.text, hit.description)?.takeIf { it in safety.confirmKinds } ?: return null
            val label = hit.text.ifBlank { hit.description }.trim()
            val key = "${hit.packageName.orEmpty()}|${kind.wire}|${normalizeLabel(label)}"
            if (!CriticalActionLedger.allow(conversationKey, runId, key, now(), kind, label)) return confirmError(kind, label)
        }
        return null
    }

    /**
     * 17.2 AI 操作记录：打开应用、链接、点按、输入（只记字数）、按键、滑动；被拦下的也记。
     * [result] 是工具结果（解析不了时按「做了」记）。
     */
    fun record(name: String, args: JSONObject, background: Boolean, target: ActionTarget?, result: JSONObject?) {
        val visible = target.takeIf { name in TARGETED_TOOLS && result?.optString("code") != "APP_PROTECTED" }
        val detail = ActionTimeline.describeLocal(name, args, visible) ?: return
        val outcome = when (result?.optString("code")) {
            "APP_PROTECTED" -> TimelineEntry.Outcome.PROTECTED
            "USER_CONFIRMATION_REQUIRED" -> TimelineEntry.Outcome.CONFIRM
            else -> if (result != null && result.has("ok") && !result.optBoolean("ok")) TimelineEntry.Outcome.FAILED
                else TimelineEntry.Outcome.DONE
        }
        val pkg = when (name) {
            "launch_app" -> args.optString("package_name").ifBlank { null } ?: result?.optString("package")?.ifBlank { null }
            "open_uri" -> null
            else -> target?.packageName ?: if (!background) runCatching { foregroundPackage() }.getOrNull() else null
        }
        runCatching { ActionTimeline.record(TimelineEntry(now(), conversationKey, name, pkg, detail, outcome, background)) }
    }

    private fun protectedError(app: ProtectedApp) = JSONObject().put("ok", false).put("code", "APP_PROTECTED")
        .put("operationMayHaveRun", false).put("package", app.packageName)
        .put("message", "「${app.label}」在用户设置的「AI 不碰的应用」名单里：不能打开、观察或操作它，本次未执行。" +
            "请停下，告诉用户这一步需要他自己完成（或到「我 › 放心交给 AI」里把它移出名单后再让你做）。" +
            "不要换别的办法绕过（链接、搜索结果、其他应用里跳进去都不行）。")

    private fun confirmError(kind: CriticalActionKind, label: String): JSONObject {
        val what = when (kind) { CriticalActionKind.PAY -> "付款"; CriticalActionKind.SEND -> "发送"; CriticalActionKind.DELETE -> "删除" }
        return JSONObject().put("ok", false).put("code", "USER_CONFIRMATION_REQUIRED").put("kind", kind.wire)
            .put("operationMayHaveRun", false).put("target", label)
            .put("message", "这一步是「$what」（按钮「$label」），用户要求这类操作先问他，本次未执行。" +
                "请结束这一轮：在回复里写清楚要${what}什么（对象、内容、金额或要删的东西），请用户回复确认。" +
                "用户确认后的下一轮再做同一步；没确认就不要做，也不要换坐标、长按或别的按钮绕过。")
    }

    companion object {
        /** 前台时会读屏或动屏的工具：前台是「不碰的应用」就不做。 */
        val GUI_TOOLS = setOf("observe_screen", "tap", "tap_area", "tap_element", "long_press", "long_press_element",
            "swipe", "scroll", "scroll_element", "type_text", "press_key", "wait_for_text")
        /** 有明确目标元素的动作（看按钮上的字判断是不是付款、发送、删除）。 */
        val TARGETED_TOOLS = setOf("tap", "tap_element", "long_press", "long_press_element")
    }
}
