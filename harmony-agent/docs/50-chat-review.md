# 聊天第二遍核对

## components/ConversationPanePanel.kt 删除撤销
- 第 6 批云检 52682499201 的第 3 片，点撤销时日志只收到 Dialog 点击。删除成功后确认框还在退场，后面的撤销已经出现，点下去没有恢复。
- 只有删除写入成功且确认框完全消失才显示撤销并开始原有的 4.5 秒倒计时。关框和落盘两种先后顺序都只通知一次，取消和失败不显示撤销。
- 会话管理 8 项通过。SDK 原 chat49-delete-undo 逐步点到第 22 步，触摸命中 pane-undo-delete，恢复标题、打开会话和原回复均通过。未改场景、触摸时序和断言。

## app/WaitingForNetwork37.kt

- 正式首页选远程模型，首次解析或建连失败留为待发。打开会话后可以检查网络、确认发送、编辑和删除。连网变化与回前台都只检查当前模型主机，收到内容、超时或发出工具后断开按失败保留。
- 已去掉 GET_NETWORK_INFO。鸿蒙用首次实际请求的建连错误判断，待发才解析域名，不发密钥、内容或探测请求。域名解析成功不能保证服务可用，仍需本人确认。无需新增权限，系统广播不可用时有手动检查。
- 本地 28 条测试通过，含空值、首启、拒绝、错误、恢复、切后台、SQLite 重开、安卓备份往返。正式首页脚本 chat50-network.json 包含手动失败、重开和确认，预览及真机飞行模式待验。

## ui/components/TopBarBackdrop.kt、ui/components/AgentChatFileAttachments.kt、agent/model/CompletionGate.kt

- 云检 162645774005 的六处失败分别来自来源注释、绕开空串保护的编码、两处分享预览清单未登记、日历取消和无效时间重复复核。补全移植源路径，文件夹清单走公共 UTF-8 编码器，仅向两处严格数组追加已有分享场景。
- 首页工具调用经确认后，用户取消或日程参数非法都只保留失败卡及原因，不再让模型代猜日历内容。系统故障仍复核。原日历拒绝、取消、错误、正常断言不变，新增同类错误和其他工具的边界测试。
- 以上针对性 48 条本地测试通过。真实日历首次使用和拒绝授权待设备侧检查。

## components/AgentChatFileAttachments.kt

- 正式首页点加号，选文件夹之前说明只读取这一层名称与文件大小，发送后模型能看到清单。取消不创建附件，重开使用本地快照。没有新增权限，首次打开聊天不调用文件夹选择器。
- 直接执行 ChatAttachmentStore 与 Utf8 代码，模拟首次创建私有目录、空文件夹、取消、拒绝和系统错误。五个原生适配器测试因引入 Utf8 后测试装配少了模块而失败，现接入同一实现，检测条件不变。
- 原五条、两个新增用例及三个编码检查共十条通过。chat49-paths 增加用途提示断言，等待预览和真机验证。

## components/AgentChatBody.kt

- 消息列表上的上下渐隐条和中间占位挡住了列表点击、长按和滚动。采用联调分支 3619a0f92 的修正，所有装饰层都不参与触摸命中。
- 从正式首页重跑 chat50-network、chat49-network、85-pang-home-link-confirm、chat49-retry、chat49-paths 和 69-pang-long-reply，六份预览脚本 205 步全部通过。可确认重连、处理链接、手动重试、选择文件夹、滚动并重开长回复、长按多选。
- 本轮聊天、附件、系统工具和桌面入口定向测试合计 309 条通过。网络与文件夹预览使用模拟端口，真机权限、系统面板和飞行模式仍需验。

## widget/ChatWidget.kt 与 LauncherChatShortcuts.kt

- 桌面点新会话、语音、最近项目或任务会进正式首页处理。最近三项取未归档会话，卡片仅缓存会话名、任务进度和结果。首启未写、读失败或损坏时显示空卡，避免把坏数据当成已配置的麦克风或会话。
- 修复拒绝更新一张卡时阻断其余卡、相同状态不再更新和系统同步抛错。下一次首页发出变更时，只重试上次失败的卡片发布或快捷方式，不加轮询或权限。已经缓存的卡片重开可读。
- 内核与实际适配器共八条通过，覆盖空卡、损坏、拒绝、同步和异步失败、重试、过期 ID 和冷启动导航。Linux 预览器不含系统桌面，添加卡片、语音快捷方式与跨进程更新待真机。

## components/ChatMessageItem.kt、ui/markdown/MarkdownContent.kt 与 app/ConversationShare.kt

- 从首页的消息菜单、选中消息栏和会话菜单打开复制、网页确认、文本分享与文档分享。空值不能覆盖系统剪贴板或触发分享，恢复公式原文失败给出提示。继续保留链接打开前的二次来源校验，失败时显示错误弹框。
- Markdown 分享首次使用时才创建私有目录，写完再交给系统选择。过期目录恰被清除不阻断本次分享。空 URI、拒绝、写入或刷盘异常清除本次临时文件，操作失败不假报完成，不改变原会话。
- 实际适配器和文字、链接、分享内核共 12 条通过。首页脚本 75、77、85 及会话共享对应失败、取消和重新打开，85 已在本轮通过。模拟系统接口没有访问真实剪贴板、分享面板和浏览器，仍需安装检查。

## 按 49-GAPS 的安卓文件回查动作

下表按源码回调和鸿蒙接线核对，列出负责保存、重开或报错的环节。脚本名供复现，不代表本轮已跑完所有脚本。未注明目录的文件在安卓 ui/components 下。标注其他模块的行需要在联调版检查，不能用聊天子线代替整体验收。

| 安卓文件 | 由首页进入和实际动作 | 重开或出错的检查点 |
| --- | --- | --- |
| AgentChatInputBar.kt | 输入、停止、按住打断、追加、撤回、更改模型与推理、附件 | storyComposer49、queueDurability 与 appState49 核对当前草稿、排队和停发。电脑文件选择属于电脑聊天 |
| ChatStatsPopover.kt | 点用量查看单轮、会话和耗时，再点压缩 | chatStats49 与 homeCompaction 读取持久轮次和检查点。缺失统计不虚构用量 |
| ChatMessageItem.kt | 长按复制、分支、改写、选候选、删除、复核与重试 | replyActions49、selectedDeletion 检查新分支和旧记录。安卓 RunTraceMessageUi 与 SuggestionChipsMessageUi 仅找到类型声明，实际工作过程与空白建议另见下方 |
| ConversationPanePanel.kt | 侧栏搜索、选会话、重命名、归组、导出与删除 | conversationManagement49 和 conversationShare49 检查仓库写入与失败回退，关联入口见下方 |
| FileActivityCard.kt | 消息内展开文件卡、打开完整差异、关闭 | fileActivity49 检查已写入活动记录，不能把未落盘操作当作成功 |
| FileActivityPresentation.kt | 将工具记录还原为文件增删改视图 | 同上，缺旧内容时保留实际回执 |
| AgentChatFileAttachments.kt | 加号添加文件、图片、文件夹或路径，移除引用 | chat49-paths、nativeAttachmentStore，见上方。设备面板待验 |
| HomeEmptyState.kt | 选建议填入草稿、打开工作台 | homeEmptyState49 与 chat49-workbench，填入不发送，未配置时沿用首页提示 |
| AgentToolActivity.kt | 展开工具调用，查看结果或打开浏览器 | agentToolActivity49、87-pang-home-tool-reopen 取已保存工具步骤，不重跑工具 |
| ChatImageViewer.kt | 打开原图、缩放、切换控件、关闭 | chatImage49、chat49-photos 检查读取错误和退出。生成图编辑由生成图模块接入 |
| ConversationGroupDialogs.kt | 新建、改名、移组和删除分组 | conversationManagement49、chat49-groups 复查会话归属及失败保留 |
| app/hub/ChatHubTab.kt | 侧栏查看全部会话、检索和返回 | chat49-all-conversations 从同一会话仓库读取，搜索不改原记录 |
| AgentWorkProcess.kt | 展开思考、计划、工具和分身工作，折叠后重开 | turnProcessFold49、plan49、planFailure49 校验失败步骤和原历史 |
| ContextCompactionSheet.kt | 查看压缩摘要、原话和统计，复制并退出 | homeCompaction、retainedSummary49、96-pang-home-compaction-reopen，旧摘要缺失时不填造原话 |
| PermissionHealthCard.kt | Android 手机控制权限状态 | 原先排除，未接手机控制或新增授权 |
| AgentChatModelControls.kt | 打开模型选择及上下文统计 | contextRing、chat49-model-next-turn，未配置与上下文未知分开处理 |
| ChatFind.kt | 找消息、前后定位和退出 | chatFind49、chat49-find，临时查询不写入会话，零结果可返回 |
| ConversationLiveTasks.kt | 点正在运行的普通任务 | homeDone49，基于当前运行状态。手机控制部分维持排除 |
| PhoneSystemPicker.kt | Android 手机控制服务选择 | 原先排除 |
| BackgroundReadiness.kt | Android 手机控制后台条件 | 原先排除，不声称鸿蒙后台常驻 |
| ChatCommandPanel.kt | 输入斜线或加号打开命令，选中、关闭或回填 | chatCommand49、chat49-commands，无匹配和关闭保留原输入 |
| HomeConversationTopBar.kt | 切模型、预设、标题、更多、查找、分享与设置 | titleNextTurn49、chat49-title-picker、chat49-model-next-turn 核对持久配置与仅下一轮覆盖 |
| AgentChatQueueStrip.kt | 撤回、移除、引导排队消息 | queueDurability 与 appState49，重新打开读保存队列，拒绝时不丢附件 |
| ConversationSelectionControls.kt | 长按后全选、归档、分组、删除或取消 | conversationManagement49、chat49-selection、chat49-delete-undo 检查删除与撤销 |
| EtaSheet.kt | 上下拖动、关闭或返回 | 临时状态不写库。关闭回调和列表手势需在不同面板复测 |
| EtaStepper.kt | 电脑定时任务编辑间隔、加减和直接输入 | 电脑模块校验安卓的 1 至 99999，提交后由插件保存，岛校准排除 |
| HomeBackgroundTasks.kt | 点运行条或结束提示打开来源 | homeDone49、chat49-done，运行记录与短暂提示分开，旧结果不再次提示 |
| MessageSourcesSheet.kt | 消息内打开出处列表及原文件 | 资料库模块 messageSources49 与 library49-sources-in-app，需联调版验 |
| widget/ChatWidget.kt | 桌面任务、最近会话、快捷方式进首页 | chatCardPlatform50 与 chatWidget，见上方，桌面真机待验 |
| app/ConversationShare.kt | 会话菜单分享文档或导出 | conversationShare49、chatTextPlatform50 与 chat49-share，见上方 |
| AgentChatBody.kt | 滚动、加载早期消息、长按、点击链接、回到末尾 | chatPaging47、bottomUnread、workScrollPolicy，六份首页脚本结果见上方 |
| AgentModelPicker.kt | 搜索、选择模型、推理强度和管理服务 | auxiliaryModelPicker49、titleModelPicker。预设的落库与失效由模型模块验证 |
| EtaPullRefresh.kt | 电脑任务页下拉刷新 | pullRefresh49，越过阈值松手才调用，掉线保留可重试入口 |
| EtaSkeleton.kt | 加载时占位，完成或失败后移除 | 属于临时状态，首屏缓慢加载的可见跳动仍需逐帧看 |
| MessageCitation.kt | 点击消息内出处 | 同资料库出处列表，文件不可用时需要联调版复查 |
| PendingReplyIndicator.kt | 等待、重试、停发与恢复 | pendingReply49 与 retryCountdown49，重开旧记录不自动重新请求 |
| RegenerateWithModel.kt | 选择另一模型、记住选择、重新生成 | regenerateModel49、chat49-regenerate-model 核对取消和模型不可用时原回复仍在 |
| StatusRing.kt | 区别运行、待审批和结果 | homeDone49 和电脑审批行读取本次状态，圈本身没有单独持久化或点击动作 |

## components/TurnProcessFold.kt 与 ChatMessageItem.kt 的复核标记

- 云检 162668059469 第 11 步失败。工具失败后预览能点开复核标记，最终回答结束时，工作过程收起把复核也一起藏掉，第二次点击找不到。
- 新断言先复现了折叠后标记从一条变为零条的失败。复核记录现在使用折叠规则已有的 keepVisible，展开和收起各显示一次。chat49-review 保留原步骤，追加正式首页历史重开和再次展开。
- 修正后 appState49、turnProcessFold49、chatToolSteps、completionGate 共 20 条通过。预览复跑和真机尚待确认。

## 安装检查的模型服务与截图

- chat49-review 的安装版也从正式首页提问。补上假服务原先不认识的复核口令，首次返回读不存在的示例文档，后续由产品流程产生复核请求。重开前后均须恰好有三次对话请求，展开发现、关闭、回看历史均不得额外发送。
- 原生场景框架 17 项检查通过，尚未装机执行。单独复扫聊天子线的五个缺口分别在外壳 EtaSheet 和资料库 MessageSourcesSheet、MarkdownText，已核对联调代码中的实现，没有调整豁免。
- 411dp 浅色与深色稳定帧逐张比对 23 处，共用的 22 处误差在 1.5dp 内，输入框占位文字右端差 5.5dp。200% 字号正文换行一致。900dp 宽屏的侧边导航轨与安卓不同，右栏换行也有差异。鸿蒙仍有单独的删除按钮。早期抓帧会取到上一张或空白帧，保留首帧和稳定帧两份记录，不把过渡帧表现算过关。

## 正式宽屏路由与占位文字

- 安卓 DeviceModeScreensTest.kt 的 DeviceModeWideScreensTest.homeWide 样例是 900×700dp、xhdpi，单独进入 DeviceModeScreens.Home 和 AgentAppShell。ConversationSidePaneScaffold.kt 在该入口有 320dp 的列表，不经过外层自适应工作区。鸿蒙 PangConversationGallery49 使用正式 PangShellWorkspace，扣掉安卓样例 64dp 标题栏后截图 1800×1272 像素、320dpi。
- 安卓正式首页 AgentAppRoot.kt 通过 AdaptiveWorkspace 打开 WorkspacePage.Chat。鸿蒙 Index.ets → PangShellWorkspace → PangAdaptiveWorkspace 对应 80dp 导航轨和 312dp 会话列表。92 至 94 号聊天与 63、64 号外壳场景保留这两栏的检查。两张样例仍有 72dp 的左右分界差与换行差，不能当成 2dp 内一致。
- 会话输入框英文占位文字宽度安卓 126.5dp、鸿蒙 131.5dp。仅会话占位字按宽度比例校准，实际输入字号、光标、行高和空白首页保持原值，等待复拍。

## components/MessageSelection.kt 与 ChatComposerSurface.kt

- 75、77、84、85 与 chat49-share 在真实 Previewer 合计通过 179 步，覆盖剪贴板拒绝和选择器失败后保留选择、选择分享、复制公式、链接确认和会话导出。预览的模拟系统回执不能证明真机已经发出。
- 英文双选浅色和深色各对比一次。已选计数起点相差 20dp。安卓样例的删除回调为空，鸿蒙正式记录允许删除，保留该按钮以及 78 至 81 号场景。复制、分享仍保持 48dp 中心距。
- 对照安卓两层留白、18dp 起点和 8dp 右边距调整多选底栏，修正深色背景，计数放不下时允许换行。保留实际控件最少 48dp 的点击区和失败后原位确认。

## 复核工具失败后再试

- 045375f9c 云检 52576770078 的 TypeScript、ArkTS、HAP 和 5 个预览片均通过。第 5 片复核重开、第 3 片断网和重试、第 2 片工作过程折叠均已跑到末尾。本机复核脚本也跑通。仅编 FoundationPreview 的本机包不含网络和画廊页，另两个场景不能用该包验证。
- 另用本机正式首页多点一次「复核报错再试」。发送复核指令，看到新回复，重开后指令仍在，按钮从最新回复消失。补上安卓小虫图标、浅色文字与胶囊，失败过程改为按步骤计数，保留单个成功工具的直达操作。安装场景追加重开前后恰好 4 次请求，实际装机未验。
- 回复、折叠、改模型、多选与删除 19 条检查通过。安卓 DeviceModeScreens.Home 的 queued 样例只有标题使用 streaming，AgentChatBody 固定传 false。画廊同步这一点，不触发真实运行时的通知与停发状态。原本真实流式切换的回归仍保留。

## 多选栏第二次实测

- 411dp 浅深色计数文字起点都从 23dp 对齐到安卓 43dp，取消按钮文字在 327 至 366dp，安卓在 327.5 至 366dp。额外的删除按钮占 48dp，前两个操作仍比无删除的样例靠左。
- 300dp 和 200% 字号的实际树均显示计数另起一行，四个按钮完整可点。复制、分享与删除按钮各 48×48dp，取消按钮宽度跟着文字增加。
- 实测 Flex 在 56dp 最小高度之外又算了上下各 4dp，实际成了 64dp。改为 48dp 加两侧留白，缩小长图与操作行的间距，等待再测。

## 旧按钮和系统回执

- 加入实际请求计数测试。旧会话按钮、空白提示、连续点两次和重开后点旧回复均不能重复发送。原草稿始终保留在同一对话，只有首个有效点击把请求总数从 3 增至 4。
- 复核所需本地文字读取失败会显示「未能提交，请稍后重试」。复制操作仅在当前消息仍在屏幕上、消息内容不变且仍是最近一次点击时显示反馈，避免切换会话后错误标记另一条回复。
- appState49、chatTextPlatform50 和 replyActions49 合计 14 项通过。多选、复制失败、分享、删除并重开 4 个预览场景合计 184 步通过。最新的复制回执保护仍需新包复核。

## AgentChatInputBar.kt、HomeConversationTopBar.kt 与 EtaEffortSlider.kt

- 411dp 同内容重新测得会话浅深色各 23 个指标最大偏差都是 1.5dp。输入框英文占位字现在为安卓 69.5 至 195.5dp、鸿蒙 70 至 196dp。双倍字和真实模型面板也已取得稳定帧。
- 模型面板深色截面中安卓底色为 #333230，选中行为 #454441。鸿蒙原来是 #282725 和 #1B1A19，选中行方向相反。改用安卓同名的 surfaceRaised 和 controlFill，弹层内边距对准 24dp 起点，调节档位按 26dp 圆点、44dp 高度、4dp 轨道。
- 仍使用系统原生弹层处理拖动和关闭。安卓浮层最外圈与底部有 8dp 悬浮留白，鸿蒙原生容器仍贴底。改动后的大字、省略和触摸位置要继续复拍。

## 双栏时的输入和附件

- 对照 4c995381e 手工套入同一层级。TextArea 从附件按钮左边起算，文字仍留 48dp 按钮和 4dp 内边距。原有占位字号、发送、语音、光标、命令和编辑取消逻辑保留。
- 新增 scripts/ui-preview/check-composer50.py，使用 pages/PangConversationGallery49 对 light、dark、font200 逐项检查。每次保留初帧与稳定帧，从空文本和有草稿两种状态分别点附件，确认显示文件夹用途、关闭后草稿不丢、触摸区仍至少 48dp。
- 旧版实测附件横坐标 16.5dp、输入框 64.5dp，新检查已能把旧帧判为错误。新包三种回放待跑。上一次双倍字占位宽度安卓 217dp、鸿蒙 216dp。

## 复测多选及工具恢复

- 082271343 实拍浅色及深色双选，计数、取消和图标纵向范围分别对到安卓的 0.5dp 内。长图按钮文字下沿还差 2.5dp，把与底栏的间距从 4dp 调为 6dp，保留原有 48dp 热区。
- 三份正式首页 Previewer 脚本共通过 96 步。复核旧回复且重开 34 步，断网重试 24 步，重新打开已完成的工具请求 38 步。装机场景将另验证请求次数。
- 输入与附件的独立验证直接执行 `python3 scripts/ui-preview/check-composer50.py BUILD MODE REPORT`。其中 MODE 依次为 light、dark 和 font200，先准备包含会话画廊的 Previewer 输出和双倍字动态库。

## 74d8c9338 的历史重开与示例文档

- 对话检索、分支、命令、撤销、完成提示、文件卡、查找、并行分身、模型出错、换模型重答、多选、等待和工作台 14 份首页脚本均保留原断言与顺序。与新脚本逐条核对的 Previewer 成功日志共 698 步。模拟器重启和请求次数另用设备步骤确认。
- 附件按钮改动后的 light、dark、font200 三次复测里，按钮和输入框都从 16.5dp 开始，按钮最小 48×48dp。空白与有草稿时都可反复打开和关闭面板，选文件夹前能看到用途。
- 安装包测试模型只对单独标明的三个场景首次写一份示例文档。工作区和文件页需要真实读取内容，重启不会重建。脚本单测 20 项通过，尚未装包验证。

## AgentChatFileAttachments.kt 与 ChatImageViewer.kt 的历史记录

- 首页选图、文件夹和文件后，输入相对路径不能确认，取消后原来的文字、图片与清单仍在。发送后新开会话，从历史回来读图和清单。chat49-photos 在本地预览过 59 步，chat49-paths 有一次在原来的关闭路径框断言超时，原样重跑过 76 步。设备另有进程重启和工作区文件缺失时保留已有附件的检查。
- 修掉文件和相册拒绝访问时误报大小超过 50 MB 的问题。相机错误或返回另一份内容不会当作选好照片。空列表保留为取消，空地址、系统报错和混合坏地址不会写入附件。诊断只记录选择、拒绝和复制失败的环节。
- 先用失败测试复现拒绝授权报错错误与相机错误，修正后实际适配器、临时副本回滚和路径定向 17 项通过。预览选图与文件夹来自模拟端口，安装包需操作系统选择器。未增加权限。

## ChatComposerAction.kt 和 AgentChatInputBar.kt 的按住再放开
- 从首页写入 hello，按住普通发送一秒再松开，接着发送第二条。安卓只有排队和麦克风启用长按。鸿蒙原先每个按钮都注册长按，超过阈值后普通发送被吞掉，停止也受影响。
- 拆开普通发送、停止和排队。普通按钮松手才执行，排队保留按住打断、移出取消以及在原回合仍有效时才发送的判断。动作变化会移除旧按钮。
- 旧构建在长按第 5 步稳定不发，修复后 SDK 记录松手触发点击并出现 hello。普通发送原场景另查失败提示与重进历史，设备重启仍需安装包回放。

## 文件卡、已发送附件与重开

- 对照 AgentChatFileAttachments.kt 的 AttachmentCard。草稿和历史消息都能显示文件扩展名、实际页数、段数或行数以及读取状态。附件不可用与内容损坏分开提示，无预览的文件单独标记。文件夹保留名称、图标和清单入口。
- 卡片按安卓的最小高度 56dp、最大宽度 276dp、8dp 间隔和两侧留白布局。末尾扩展名使用中间省略，错误最多四行。历史文档逐个读取，卡片消失后忽略迟到结果，不缓存正文与图片。
- 状态、移除后的异步返回、错误及路径定向 7 条通过，安装脚本 20 条与资源打包通过。chat49-paths 增加重新进入后已读好，workspace-draft 在两次启动都要读出 14 行。新卡片的实装结果和截图待核对。

## 首次打开、拒绝和读取错误

- 正式入口 FoundationHost → RuntimeDatabase → DatabaseConversationStorage / RuntimeConversations。修前已复现数据库说有记录、游标却不前进时被当成空库。现核对实际行数、每段字符数和总长度。只在确实没有记录时走首次创建。已有空文件、旧会话有行却缺目录、分段短读和读取被拒都会中止，不覆盖原数据。
- 聊天正文实际经 AgentChatBody → MarkdownRenderStore → EtaMarkdownParser。首次空文本、工作线程不支持、拒绝或结果格式错误均测过，失败时正文仍可读，下一条可继续排版。EtaConversationDatabase、EtaLegacyRdbSource、EtaLegacyFileSource 和 SettingsStore 在正式代码无调用。偏好走 RuntimePreferencesRepository 加 DatabaseDocumentStorage，未把独立适配器算作正式入口。
- 使用真实 .ets 适配器和 SQLite，注入原生句柄失败，验证首次建库标记、重开、跨段 emoji、读写拒绝、游标异常、短读及回滚。含已有平台备份回归共 26 条通过，其中 4 条新增用例又单独通过。真机 RDB 游标与后台任务仍需实装复核。

## app/ModelIssueCard37.kt

- 核对安卓的详情、复制详情、模型设置、重试和接着做。账单问题进入服务商设置，空回复重试原请求，已有半截回复时另发核对问题。正文和复制内容经过脱敏，复制被拒会提示失败。
- 首页打开账单错误后返回、换会话、重开、复制，核对私密报错未显示。另从首页发出 743030，保留半截回复和未发草稿 keep51，再点接着做。重开核对原回复、新问题、新回复和草稿。安装包另测 503 无等待头时手动重试，两次请求后重启不重发。
- ChatMessageItem 和 ModelIssueDetails 的现有预览包实跑 chat49-model-issue 47 步、chat51-model-review 37 步通过。首次并跑侧栏短按被识别成长按，原场景单跑通过。预览实测换会话，杀进程重启和服务端计数仍待实装。

## app/RetryCountdown37.kt

- 安卓 RetryWindows 只让当前请求拥有倒计时。逐秒向上取整、点现在重试、到期重试、终止和过期点击均核对。已提交的聊天事件保留重试记录，不把定时器写入历史。60 秒和 8 次来自安卓 RetryAfter37、AgentModelRetry。
- 安装包增加三条首页场景。retry-now 由服务返回 503 及 55 秒等待头，点现在重试。retry-expiry 等 18 秒自动重试。retry-cold 在等待中重启。重开都只看见归档文字，没有活动倒计时，逐条核对实际请求数为 2、2、1。
- 模型错误、倒计时、重试及剪贴板相关测试 18 条通过。真实本地 HTTP 服务和安装脚本测试 21 条通过，含两种等待头、无等待头和已完成流。安装包场景尚待设备执行。

## platform/ModelHttp.ets

- 从首页模型服务获取远端列表，用聊天流和普通请求接入 NetworkKit。复现了首次 GET 已成功但清理抛错导致失败，并把原始异常回显。清理现只执行一次，不改变原结果，拒绝授权保留错误码，不回显原始错误、正文或地址。
- 响应缺状态、空白、非文本、损坏的 UTF-8、创建和监听失败都不能误报成功。同步异常或拒绝值为空时及时结束计时；系统无响应时取消会结束等待。空正文的 503 仍按状态与等待头处理。
- 直接运行正式 .ets，注入请求句柄，连同聊天和重试回归 23 条通过。服务先回 503，点现在重试后只交给聊天一次成功数据。严格 TypeScript 检查通过，真实设备网络回调顺序待验证。

## platform/pang/model/ModelPresetStore.ets

- 首页模型预设通过 FoundationHost 调用 createModelPresetRepository。直接运行正式工厂、DatabaseDocumentStorage 和 RuntimeDatabase，用 SQLite 核对实际文档 ID 为 pang_model_presets_v1。
- 首次无记录返回空列表。已有空白或损坏的文档、拒绝开库、同步或异步读写错误都不能覆盖旧内容。验证添加后重新创建仓库、改名失败后重开、未确认删除和确认删除后重开。
- 工厂与存储适配器共 7 项通过，原有 4 项均保留。首页预设管理和下一轮切换沿用现有场景，平台替身没有模拟设备的系统授权界面。

## platform/EtaConversationDatabase.ets

- 这是独立适配器，正式首页仍用 RuntimeDatabase。单独运行 EtaConversationDatabase 和只读 EtaLegacyRdbSource，核对两个库名、只读标志、首次空表、迁移记录、提交和关闭后重开。
- 修前实测两个工厂都能接受空句柄。现直接报错并核对游标行数，旧文件为空白也会报错。注入系统拒绝、同步异常、异步拒绝、缺游标、游标提前结束、写入失败和关闭出错，核对回滚后旧记录不变。
- 新增独立库与旧来源两项，都使用正式 .ets 和真实 SQLite 语句，随上述 7 项一起通过。没有将独立库接到正式首页，也没有把探针当成实装验收。

## ConversationSidePaneScaffold.kt 和 chat49-title-picker 的返回

- 安装包 9f86c298a 的云端记录 52562527203 第 39 步，632px 屏幕截图左栏的常驻按钮是 pang-workspace-settings，读作“最近对话 · 设置”。触发失败的是右栏临时抽屉内的 eta-settings-open，读作“设置”。界面记录仍在 x51 至 99 报告它，右栏可见范围却从 x312 开始。日志在 16:32:31.368 开始关闭，16:32:33.389 才收到系统的延迟完成回调并卸载。
- SDK 的 springCurve 要先传刚度，再传阻尼。旧日志实际为 24.17、146，且使用默认 1000ms。现按安卓 EtaMotion 的 420 和阻尼比 0.86 计算弹簧参数，按实际像素距离衰减到半个像素，268.8px 对应 395ms。滑动结束即移除抽屉，迟到回调不能关闭新打开的面板。小于等于半像素的拖拽取消直接复位。
- 两个原实现失败用例在修正后通过，另测半像素拖拽，连同 4 条原有位置测试合计 7 条通过，严格类型检查通过。实测组件逻辑使用 SDK 替身。原场景 1.4 秒及其后“设置”消失、重启读回、取消覆盖的检查均未改，待云端安装包重跑。

## AgentWorkSteps.kt 与 AgentToolActivity.kt 的网页动作

- 安卓的 browser_use 不合并。鸿蒙调用时按打开、读取、截图、输入、点击、滚动、阅读正文和连续步骤分开命名，以前只有原始 browser_use 能免于分组，连续两次相同网页动作会误合并。实际将 16 条相邻记录合成了 8 条。
- 八种实际调用现在都保留独立行，读页面、阅读正文和批量动作也可进入现有浏览器入口。只读取结果和状态，重开不会重新执行这些动作，也不会从摘要推断网址。其他工具沿用原来的分组。
- 用真实会话仓库按操作顺序保存八对成功和失败结果，重开后逐条核对 16 个不同标识、顺序、结果和失败状态。工具、分组和会话共 14 项通过，严格类型检查通过。此检查没有访问网页。

## ConversationGroupDialogs.kt 的排序和移出

- 正式首页发送 alpha51，长按对话建 red51，验证单组不允许上下移。组内新建 beta51，再长按移入新建的 blue51，核对计数，将 blue51 上移到首位。
- 将 beta51 移出分组后，blue51 仍存在且计数为零，red51 保持一条，原消息还在。重进历史核对首位、下移至末位及边界按钮，再打开分组编辑并取消。安装包在重进历史前另有进程重启步骤。
- API 26 预览 chat51-group-order 走到第 102 步，保存 6 张图，安装包重启待测。SQLite 注入排序、移出两次提交失败，分别重开核对旧数据，另测过期顺序拒绝、成功上下移动及消息保留。会话管理 7 项和严格类型检查通过。

## AgentChatFileAttachments.kt、EtaEffortSlider.kt 和 HomeConversationTopBar.kt 的思考档位

- 安卓两个滑块都显示具体档位，原先鸿蒙附件面板把高、很高、最高都叫“深入”。现在两个滑块都展示细分档位，保存预设弹框、预设行和设置中的摘要统一用快、标准、深入。关闭和沿用设置各自保留。附件卡片按安卓设为 44dp 轨道区、26dp 圆钮、4dp 轨道、左右 16dp 内边距。
- 拖动时预览，松开或点击后落库。重复选中同一档不写入，切换会话后旧面板不写入新会话。保存失败时显示失败提示并复原，重试成功才显示新值。SQLite 提交失败后重开仍保留原档位，恢复沿用设置后重开不再保留覆盖。
- 标签、控件实际回调、会话数据库和模型选择器共 13 项通过。model51-attachment-effort 放在现有模型首页场景组，预览和安装包计划已生成，覆盖选档、重进、保存摘要、取消及不支持思考的模型。安装包从 Index 发送示例消息并重启，同预览实跑结果另记。

## Reasoning.kt 的顺序和 EtaEffortSliderTest.kt 的档位说明

- 继续查到安卓 Reasoning.kt 第 85 行先放“关”，再放“自动”。当前协议适配器优先返回“自动”。保留适配器顺序和既有的“沿用设置”，仅将两个滑块的可选项按安卓顺序排列，去重，点击和拖动结束时按同一顺序保存。
- 给两个滑块补上当前具体档位的读屏说明。按安卓标题、档位和脚注的 17/22、15/20、12/16 字号和行高设置，200% 字号时标题为 29dp。摘要沿用快、标准、深入。
- 新增顺序检查在旧实现先失败，改后逐一核对协议原始顺序、界面顺序和每项提交的值。结合控件挂载、重复提交、会话切换及协议发送，13 项通过。实际读屏手势待设备检查。

## components/RegenerateWithModel.kt、EtaSheet.kt 和 EtaSearchField.kt

- 安卓以 8 个模型为菜单和搜索半窗的分界。长按回答后，单个服务商里筛选结果变化仍会复用原行，现按选项、分组名、标题可见性和当前模型更新。半窗复用展开、收起、关闭、清空和取消控件，空结果给明示，保留初始可见高度。
- chat51-regenerate-search 从正式首页发消息，在同一服务的九个模型里查无结果、清空、只查 extra 并验证其余行消失，取消关窗，再选 fixture-extra 重答，重进历史。独立验收包只在首次空安装预置，取消时核对请求数为 1，选定及强制重开后均为 2。
- 与原有重答、附件档位合跑 7 项通过，严格类型检查通过，原生验收脚本 22 项通过。重跑 missing-rows 和两份计划，相关安卓文件无缺行。新增 100 步脚本的预览和安装包实跑另记，旧菜单场景原样保留。

## ChatMessageItem.kt 与 ConversationGroupDialogs.kt 的第二层弹窗

- 长按回答的第一个菜单已等退出才继续，选重答模型后仍可能在菜单或半窗的触摸层消失前弹旧答确认。现在等待对应的退出回调，再核对原会话、原回答、内容与可操作状态。取消、晚到和重复回执都不发送。
- 历史分组的重命名、删除、打开编辑器和新对话也等原半窗退出。删除前重新核对原分组和成员，成员同数换人也会拦下。窗口打不开时保留分组并提示重新选择，再次长按可重试。
- 在真实控件回调里模拟迟到、连点、关闭、成员变化、同会话内容变化和窗口失败，4 项通过，另有 4 项覆盖重答、切换和保存。保留 chat49-groups、chat49-regenerate-model 及新增的九模型场景，下一次联调检查实际点击。

## components/ChatCommandPanel.kt 的端口出错与组合键

- 角色、常用任务、内置及本地技能各自读取。任一项出错保留其余指令，在面板明确提示并允许重试。正常没有匹配项仍显示原空状态。重试保留草稿和当前项，退出或换会话之后的旧结果不重开面板。
- 安卓原有斜线查询 1 至 100 个 UTF-16 单元、面板高度为窗口四分之一且在 96 至 220dp 之间。对齐底边距与描边，条目变化后重新定位当前项。Ctrl、Shift、Alt、Meta 组合键和输入法组合中不选择指令，按住回车只选一次。
- 真实输入栏回调覆盖第一次空库、同步拒读、异步报错、重复重试、关闭后回执、键盘接口异常及重开，结合原查询排序共 6 项和严格类型检查通过。chat49-commands 原场景不改，首次拒读的首页场景另交。

## chat51-command-recovery 的正式首页与试验数据

- 预览从示例入口进入正式首页。安装包由 Index 直接进入，独立场景在测试库为空时插入 reader51 角色，只拒绝角色文档的第一次读取。重试读取原 SQLite 文档，重启不再预置或拒读。产品文件和原场景不注入试验逻辑。
- 输入 /reader51，核对读取错误、无假空状态、点重试恢复角色、打开详情、返回保留草稿。重新打开后从附件菜单进入指令并再次打开角色，安装包另核对两次均没有发模型请求。
- 独立场景 47 步已列入预览和安装包计划，原生脚本 23 项通过，包括预置互斥、失败一次、重开不重置和正式包无注入。模拟器和预览器中的这 47 步仍待实跑。

## ConversationPanePanel.kt 的单条会话与新建分组

- 长按会话后，重命名、删除、导出、移入分组、多选等菜单完全退出再继续。“移入分组”再点“新建”还要等分组半窗退出才打开名称框，取消、离开和重复的回调都不重复操作。
- 重命名输入仍同步保留草稿，额外核对原会话，确认和取消不作用到其他会话。重命名、删除、新建分组或导出确认窗无法打开时提示重试，删除和重命名解除等待状态。
- 实际回调覆盖两层退出、重复点击、目标变化、窗口失败、旧确认取消和重命名写盘。与会话历史和 Markdown 导出原测试合跑 29 项、严格类型检查通过。保留 chat51-group-order、shell48-history-reopen-in-app 和 38-pang-conversation-management，实际点击复跑待联调。
