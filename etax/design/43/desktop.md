# 电脑会话

## 1.4 顶部提示

标题栏、完成提示和运行提示放进同一列。整列避开上方和两侧的挖孔，标题栏再补状态栏剩余高度。消息列表沿用整栏实测高度扣去渐隐带的留白。没有改动通知、任务筛选或跳转逻辑。

用 Kotlin PSI 扫了主工程的 Box、BoxWithConstraints 和把可组合参数放进它们的 40 个封装，筛出多条语句及由 CompositionLocalProvider 传递内容的调用点再看。ChatScrollEdge 有两处，手机首页自己竖排，电脑会话页是本次复现点。其他候选中，角标、输入框占位、转场、浮层有意重叠。EtaPreferenceRow 的尾部是 Row。EtaScrollEdgeListScope.item 虽用 Box 包内容，当前没有调用者，普通 LazyColumn.item 不经此封装。静态检查无法替代块 4 的实测。

[DesktopChatInsetsTest](../../../app/src/test/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopChatInsetsTest.kt) 用正在运行和刚完成的两个任务，向实际电脑会话组件派发状态栏 0、24、40、56dp × 无孔、顶部居中孔、顶部左孔、左侧孔。检查标题、两条提示、第一条消息的上下边界和点掉完成提示后收回的留白。截图存放在构建报告 eta-stage3 目录，真机没验过。

## 1.5 电脑模型

电脑明确说没有配置时，显示「电脑上没有配置这个模型」和「换个模型」。发送前被拒保留输入，开始一轮以后出错仍由用户点重试。两种卡片和历史消息原文均收进详情，复制沿用脱敏。只有电脑会话使用这条展示路径。

模型列表没有可用于额外禁选的逐项标记。核过 0.2.1-rc.2 的 sessionController.modelCatalog 和 0.3.0-rc.4、rc.5 的 modelController.catalog。三者的 buildModelCatalog 均先 listModels，再逐项 resolveModelInfo，异常的服务商整体进 failures，无可选项的组也不会进 groups。pi-ai 的 resolveModelInfo 已调用实际的 modelOf，插件再调一遍拿不到额外信息。因此不猜，不按名称屏蔽其他服务商的同名模型。打开会话设置时刷新电脑列表，仍只允许选 groups 内的组合。电脑返回空列表时引导去 DSH 检查服务商。

### 两代 DSH 常见原文和处理

来自上述三个候选版的 dsh-llm、dsh-llm-pi-ai、dsh-llm-deepseek-api-key、dsh-api-session-controller 和 dsh-api-settings-controller。长错误只列有辨识度的原文片段，名称换为示例。

| 电脑原文 | 手机提示和下一步 |
| --- | --- |
| `pi-ai provider "sample" has no configured model "Atlas"` | 电脑上没有配置这个模型，点「换个模型」 |
| `provider "sample" has no available models` | 模型不可用，换一个或检查服务商 |
| `Select an available model before sending a message.` | 发送前被拒，换模型后自行再发 |
| `pi-ai adapter does not own provider "sample"`、`no adapter registered for provider "sample"` | 服务商对应的模型不可用，换模型或检查 DSH 配置 |
| `llm-pi-ai: no credential for provider route "sample"`、`llm-deepseek: no API key for provider route "sample"` | 在电脑上填密钥或换模型 |
| `provider credentials are unavailable`、`llm-pi-ai: the API key resolved from EXAMPLE is blank`（后者见 0.3.0） | 检查电脑上的服务商密钥或换模型 |
| `Model "Atlas" does not support image input.` | 换模型或只发文字 |
| `pi-ai provider "sample" model "Atlas" does not support reasoning effort "high"` | 调整思考强度或换模型 |
| `workspace "archive" not found` | 电脑上重新打开工作区，再刷新 |
| `session search is unavailable: this deployment does not mount @deepseek-ai/dsh-session-query` | 电脑没开会话搜索，按标题找 |

[DesktopModelFailureTest](../../../app/src/test/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopModelFailureTest.kt) 覆盖表内原文、目录和同名模型、历史显示、两类卡片的控件与剪贴板。三语检查 0 错，dsh-bridge 测试 94/94。没用真实账号发模型请求。
