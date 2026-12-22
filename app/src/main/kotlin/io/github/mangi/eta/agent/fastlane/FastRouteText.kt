package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings

/** 路线进度的文案，对话里那一行和操作胶囊共用。 */
internal object FastRouteText {
    /** 按路线操作走到哪一步：「第 2/5 步 · 点「显示」」。输入的文字不写出来。 */
    fun step(position: Int, total: Int, step: FastRoute.Step): String {
        fun short(name: String) = name.take(ROUTE_NAME_CHARS)
        val what = when (step) {
            is FastRoute.Step.Open ->
                AppStrings.get(R.string.trace_route_step_open, "打开「%1\$s」", short(step.app))
            is FastRoute.Step.Tap ->
                AppStrings.get(R.string.trace_route_step_tap, "点「%1\$s」", short(step.name))
            is FastRoute.Step.Toggle -> when (step.on) {
                true -> AppStrings.get(R.string.trace_route_step_on, "打开「%1\$s」开关", short(step.name))
                false -> AppStrings.get(R.string.trace_route_step_off, "关掉「%1\$s」开关", short(step.name))
                null -> AppStrings.get(R.string.trace_route_step_toggle, "切换「%1\$s」开关", short(step.name))
            }
            is FastRoute.Step.Type ->
                AppStrings.get(R.string.trace_route_step_type, "输入文字")
            is FastRoute.Step.Wait ->
                AppStrings.get(R.string.trace_route_step_wait, "等「%1\$s」出现", short(step.text))
            FastRoute.Step.Back ->
                AppStrings.get(R.string.trace_route_step_back, "返回上一页")
        }
        return AppStrings.get(R.string.trace_route_step, "第 %1\$d/%2\$d 步 · %3\$s", position + 1, total, what)
    }

    /** 一条路线的样子：「设置 › 连接 › 蓝牙（关）」。[appName] 把包名换成应用名。 */
    fun chain(steps: List<FastRoute.Step>, appName: (String) -> String = { it }): String = steps.joinToString(" › ") { step ->
        when (step) {
            is FastRoute.Step.Open -> appName(step.app)
            is FastRoute.Step.Tap -> step.name
            is FastRoute.Step.Toggle -> when (step.on) {
                true -> AppStrings.get(R.string.trace_route_chain_on, "%1\$s（开）", step.name)
                false -> AppStrings.get(R.string.trace_route_chain_off, "%1\$s（关）", step.name)
                null -> step.name
            }
            is FastRoute.Step.Type -> AppStrings.get(R.string.trace_route_step_type, "输入文字")
            is FastRoute.Step.Wait -> step.text
            FastRoute.Step.Back -> AppStrings.get(R.string.trace_route_step_back, "返回上一页")
        }
    }

    private const val ROUTE_NAME_CHARS = 16
}
