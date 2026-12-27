# 44 · 下一程：先合起来，再把大块做出来（给 dot）

> 接着 [43 号](43-ALL-ITEMS.md) 用。接线办法、交回条件看 43；先后和做法以这份为准。

## 1. 上一程的问题

质量没问题，方向偏了。

- 36 个提交大多在抠预览细节：公式间距、弹窗高度、图表日期、长图像素。**这些到此为止。**
- 电脑、工具、任务三条线各只有 1 个提交，附件 5 个。这四块恰好占了没做的大半。
- 43 号给了接线口，现在用上的页面只有 3 个：`Usage`、`ModelPresets`、`Characters`。
- 九条线没合过，所以没有能装的包。

从现在起只看两个数：**接进应用的页面有几个**、**聊天里能用的工具有几组**。每做一段报这两个数，不报跑了多少步预览。

## 2. 第一步：今天就合

顺序：`shell → chat → model → library → data → media → tasks → tools → desktop`，从 `harmony/pang-claude` 起，合进 `harmony/pang`。

已经试合过，**只有 4 个文件冲突**：

| 文件 | 怎么合 |
| --- | --- |
| `scripts/ui-preview/shard-plan.py` | 两边的条目都留 |
| `tests/pang/base/linePages.test.ts` | 两边的断言都留 |
| `ui/eta/navigation/AgentAppShell.ets` | 保留 `SPECIAL_SCREENS` 和 `linePages` 的写法；角色页的内容放进 `LibraryPages.ets` |
| `ui/harmony/PangLocalDiagnosticsScreen.ets` | 以数据线为底，补上外壳线加的字段 |

以后不再攒：一条做完就合进 `harmony/pang`，开始下一条前先把 `harmony/pang` 合回自己的线。公共文件谁先合谁先得，后来的自己解冲突，不用等底座线。

每合成一版，把提交号交回来，Claude 拿到自己的分支上装进云端模拟器走一遍，结果给你。你不用等结果，接着做下一条。

## 3. 上次停住的地方，这样定

| 停住的理由 | 定法 |
| --- | --- |
| A7：不能证明选中的文件是本地的 | 不用证明。用户在系统选择器里点了，就是同意读这一个文件。读进应用自己的目录，随消息发出，删消息时一起删。大小、类型的限制照安卓 |
| H5：整份恢复会覆盖现有数据，不安全 | 这条就是要做的，40 号写明了「能恢复安卓版 PANG 导出的备份」。安全靠步骤：选文件 → 显示里面有什么 → 用户确认 → 先存一份现在的 → 写进临时库 → 核对 → 换上；任何一步失败换回原样。带密码的照 `EtaBackupEncryption.kt` |
| A13：项目说明还不会带进对话 | 接上，放进系统提示词，位置和安卓一样 |
| H3：长图多选没有入口 | 照安卓：更多 → 多选消息 → 底部栏 → 存图。选中的消息点了就算数，切换会话时清掉，不用一层层复核身份 |
| I7：收起的抽屉被检测算作「还在」 | 收起后不要建那棵节点，不用改检测 |
| 没有真账号、真服务 | 对本机假服务做完。真账号是最后一步，由用户做 |
| 没有注册就先不做页面 | 反过来：先接页面，空状态照安卓写，功能一项项补。没做好的按钮不要显示 |

安全底线不变：不关证书校验，不提交密钥，不做绕过系统限制的事，工具要改东西前先问用户。除了这些，**安卓怎么做就怎么做，不要自己多加限制。**

## 4. 四块大的，同时开，每块至少两个子代理

安卓代码都在 `app/src/main/kotlin/io/github/mangi/eta/` 下，测试在 `app/src/test/`。

### 4.1 电脑（E1–E8）——最重要，人手最多

1. **协议**：搬 `agent/remote/` 的 `DesktopBridgeProtocol`、`DesktopBridgeConfig`、`DesktopSessionState`、`DesktopDesk`、`DesktopErrorText`，放 `core/pang/desktop/`，不碰界面和系统接口。
2. **连接**：搬 `DesktopBridgeClient`，网络做成一个接口：测试用 Node，真机用鸿蒙的 TLS 接口。证书照 40 号「E1 的证书」那段，搬 `DesktopBridgeTls`。
3. **对着真的插件跑**：插件在 `origin/claude/deepseek-mobile-sync-j54ub0` 的 `dsh-bridge/`，用 `git worktree` 单独取出来，**只运行不修改**。照 `test/bridge.test.js` 起服务，用里面那个测试令牌。对照 `DesktopBridgeClientE2ETest`、`DesktopBridgePairingTest` 写测试。协议说明在 `dsh-bridge/PROTOCOL.md`。
4. **页面**：`ui/screens/desktop/` 四个文件对四页：`DesktopSessions`、`DesktopChat`、`DesktopBridgeSettings`、`DesktopSchedules`。先做前三个。
5. **接入口**：底栏第三格换成「电脑」，成品库挪进侧栏（`homeTabs.ts` 已经支持）。

做到：填配对码 → 看到会话列表 → 点进去 → 发一句 → 看到流式回复 → 批准一次操作 → 断开后自己连回来。全程对着真插件自动跑通。

### 4.2 工具（F1–F6、F9–F12）

1. **先搜索和读网页**：照 `agent/web/`，从 `AgentWebTools`、`BuiltInWebSearch`、`BingWebSearch`、`WebPageContent` 开始，作为第一组接进 `ports.chatTools`。`ScraplingRuntime` 是安卓专用的，跳过。
2. **同时做实时步骤卡**（A5，聊天线）：照 `AgentWorkProcess`、`AgentWorkSteps`。没有它，工具在跑用户看不见。
3. 接着：MCP 工具进聊天 → 技能 → 工作区文件 → 日历、提醒、设备状态 → 子代理 → 浏览器 → 本机 MCP 服务。
4. 页面：`Tools`、`WebToolsSettings`、`McpServers`、`McpServerDetail`、`Skills`、`Subagents`、`Browser`、`McpServerHost`、`McpServerCalls`，工作区页另加。

每组工具都要有一个测试：假模型要求用它 → 真的执行 → 结果送回 → 聊天里看到步骤和答案。四种协议各跑一次。

### 4.3 附件和语音（A7、F7、F8、G1–G4）

1. 选图片、选文件、拍照 → 输入框上方的缩略图 → 随消息发给四种协议 → 历史里能点开看。
2. PDF、Word、表格：照 `agent/document/`。`OfficeReader`、`TableReader` 不依赖安卓界面，先搬。
3. 画图：设置页、图库、聊天里出图。
4. 语音：先系统自带的识别和朗读，再接四个语音设置页，最后连续对话。

### 4.4 数据和任务（H3–H5、D1、D2、D5）

1. 备份恢复：照 `EtaBackupRepository`、`EtaBackupValidation`、`EtaBackupJsonStreams`、`EtaBackupEncryption`、`CharacterBackupData`，搬对应测试。样本按安卓格式自己造。`DataBackup` 页换掉现在两页。
2. 真的系统通知：进度、停止、完成、点开回到那个对话。
3. 任务页换成安卓的 `TasksScreen`；定时任务三页照 `agent/scheduler/`，先搬 `ScheduledTaskScheduleCalculator`、`ScheduledTaskChains`。
4. ChatGPT、Claude 的真实导出格式；导出 Markdown 真的存出文件；长图多选入口。

## 5. 剩下几条线把旧页面换掉

这些新页面已经写好，只差接上，一天内应该能清完：

| 线 | 接上 | 删掉 |
| --- | --- | --- |
| 资料库 | 项目 `PangProjectsHubTab`；`Memory`、`CharacterDetail`、`CharacterEditor`、`CharacterMemory`、`CharacterPersona` | `PangProjectsScreen`、`PangLocalRoleScreen`、旧记忆页 |
| 模型 | `ModelProviders`、`ModelProviderDetail`、`ModelProviderNew`、两个社区目录页、新的模型选择面板 | 旧的服务商页、`PangUsageScreen` |
| 数据 | `ArtifactLibrary`、`LocalDiagnostics` | `PangGalleryScreen`、自己做的诊断页 |
| 聊天 | `ConversationTitleSettings`（用模型起标题）、`ContextCompactionSettings`（手动压缩）、排队和插话 | — |
| 外壳 | `Permissions`、`Onboarding`、安全模式、展开双栏接进正式入口、桌面卡片、快捷方式、接收分享 | — |

删旧页面时，只测旧页面的场景改成测新页面，步骤不能少，在进度里写一句改了哪个。

## 6. 分段和交回

| 段 | 到什么程度 |
| --- | --- |
| 一 | 九条线合好；第 5 节的页面接完；搜索能在聊天里用；电脑协议对真插件跑通 |
| 二 | 电脑前三页能用；附件能发；备份能恢复安卓的；系统通知；MCP 和技能进聊天 |
| 三 | 其余工具、定时任务、文档、画图、语音、导入 |
| 四 | 外屏内屏、三种语言、大字体、深浅色对着安卓截图逐页修 |

- 每一段做完推一版 `harmony/pang`，写三行：接进了哪几页、多了哪几组工具、提交号。**写完直接进下一段，不停下来等回复。**
- 进度表一条一行，不写过程。时间花在做上。
- 同一个问题试三次还不过，写一行原因，换下一条。别的线不受影响。
- 第四段放最后。前三段没做完，不修间距、不修截图。
- 四段都走完，或者剩下的每一条都符合 43 号第 4 节，才算推不动，一次交回。
- 操作手机那组、D3、D4、I4 仍然不做。清单数字不改，测试不删、不跳过、不放宽。
