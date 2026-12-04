package io.github.mangi.eta.ui.app

/**
 * 20 号方案 L1：「返回回到哪」的总表。每一行在 `HomeBackRulesTest` 里有一条测试；**加新入口先加表**。
 *
 * | 从哪返回 | 回到 | 代码 |
 * | --- | --- | --- |
 * | 首页的电脑、我等标签 | 首页的「对话」标签 | [io.github.mangi.eta.ui.app.hub.HubLaunch.backTarget] |
 * | 首页的「对话」标签 | 退到后台 | 同上 |
 * | 对话页 | 首页（对话保持选中，点一下回来） | [fromChat] |
 * | 在对话里点「+」开的新对话 | 原来那个对话（被删了就回首页） | [fromChat] |
 * | 从设置搜索点进的对话 | 设置搜索 | [fromChat] |
 * | 全部对话 | 对话首页 | `ChatHubPage` 的 `back()` |
 * | 多选、看图、小窗、选择模式、终端看文件 | 先退出这一层 | `EtaOverlayBackHandler` 等（后注册的先拿到返回） |
 * | 分享进来、开始角色故事 | 直接到首页，不扫过中间页 | `AgentNavigator.popToHome` + `navigationResetKey` |
 */
internal object HomeBackRules {
    sealed interface ChatBack {
        /** 回到首页（对话页这一层退出）。[forgetReturn] 为真时清掉「+」的来处。 */
        data class ToHub(val forgetReturn: Boolean) : ChatBack
        data class ToConversation(val id: String) : ChatBack
        data object ToSettingsSearch : ChatBack
    }

    /** 对话页按返回回到哪。 */
    fun fromChat(returnToSearch: Boolean, selectedId: String?, returnId: String?, exists: (String) -> Boolean): ChatBack {
        if (returnToSearch) return ChatBack.ToSettingsSearch
        return when (val action = WorkbenchBack.decide(selectedId, returnId, exists)) {
            WorkbenchBack.Action.ToWorkbench -> ChatBack.ToHub(forgetReturn = false)
            is WorkbenchBack.Action.ToConversation -> ChatBack.ToConversation(action.id)
            WorkbenchBack.Action.Exit -> ChatBack.ToHub(forgetReturn = true)
        }
    }

    /** 返回手势拖动时预览首页：只有这次返回真的回首页时才预览（回搜索页、回原来那个对话都不预览）。 */
    fun previewsHub(returnToSearch: Boolean, selectedId: String?, returnId: String?, exists: (String) -> Boolean): Boolean =
        fromChat(returnToSearch, selectedId, returnId, exists) is ChatBack.ToHub
}
