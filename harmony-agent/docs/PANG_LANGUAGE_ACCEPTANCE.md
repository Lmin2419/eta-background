# I6：本应用三语设置人工验收单
本单仅供本人在自己明确选择的测试安装中操作 PANG。不要进入操作系统设置、改系统语言、读取其他应用、登入账号或发送模型请求。未执行的步骤不得标通过。

**前置实证与限制：** 3c4c49f0849b982f7991a6d3e184992826dddcd9 的 GitHub Previewer artifact 17915472700，06 设置入口 9/9、22 设置摘要 11/11，实际简中语言行可见（06 原图 SHA-256 `5d208779b9f0a4ff1fa9f38e6fb11bb0f5d789eadb4ac7debad3dd4d485ff1dd`），但并未选择其他语言。现有 locale 资源测试只对静态文件；Linux Previewer 当时缺 `libi18n.so`、`libi18n_napi.so` 和 `i18n.abc`，且常用 preview fixture 没有实际语言服务。不得把模拟 setter 或静态译文当切换结果。当前仅修正繁中重启提示及其确定性生成来源。

| 步骤 | 本应用操作及实证 |
|---|---|
| 1 | 在 PANG 的设置→语言，记下**原选项**（跟随系统、简体、English 或繁體）。仅用合成无敏感草稿记录是否保留。记录开始界面、测试版本。 |
| 2 | 明确选「简体中文」。等真实界面刷新，检查「设置」「语言」「外观与主题」「模型提供商」的文字及当前选择；记录截图。 |
| 3 | 同一语言下拉选「English」，确认真正页面文字变化：Settings/set up、Language、Appearance & Theme、Model providers，而不只是下拉选中标签；记录截图。 |
| 4 | 选「繁體中文」，检查「設定」「語言」「外觀與主題」「模型供應商」，及「切換為跟隨系統後，重新開啟應用程式生效」；记录截图。 |
| 5 | 从该应用内返回并重开设置，检查偏好和合成未发送草稿仍在。本人正常退出后重新打开 PANG，确认繁中仍选中、实际页面文字仍为繁中。 |
| 6 | 明确恢复步骤 1 记录的原选项；若为跟随系统，按界面提示正常退出并重开 PANG。确认原偏好和实际界面语言恢复。删除合成草稿仅由本人决定，不发送。 |

要求：仅应用级语言变化可记实证；记录步骤实际结果、截图、版本和失败点，不能凭资源存在推断 native 已通过。若任何一步失败，保留失败并尽量恢复原应用选项；不要为测试改系统语言。

官方说明：[应用偏好语言](https://developer.huawei.com/consumer/cn/doc/harmonyos-guides-V14/i18n-preferred-language-V14/)（只影响应用；恢复 `default` 后冷启动生效）。固定 Android PANG 参考：`bc97071646536047e93e2c1f2ca8a19f68e89816` 的 `LanguageSettingsRepository` 使用 applicationLocales；Harmony 对应现有 `i18n.System.setAppPreferredLanguage` 与应用 Context `setLanguage`，不改系统设置。
