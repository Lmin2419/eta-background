
### K1 调试版动效陈列室与逐帧导出 — 部分

- 提交 [a1b9749](https://github.com/Lmin2419/eta-background/commit/a1b9749882ab75bbb615f00870b034e699661f08)
- 只在 debug 注册独立入口，按压与正式版共用 pressSurface。每格可拖进度、调阻尼和刚度、1/2 和 1/5 倍速、往返、重播。沿用 PressDownStiffness 1500，短按不用等待。
- 新增 testDebug 的 MotionStudioTest，按场景与明暗各输出 12 帧拼图到 eta-stage3/motion，同时检查外层组合和测量次数。构建环境首次下载依赖，定向执行待核对。测试目录用于隔离正式构建，无跨线修改。
- 留给合并和真机看：安装调试版打开第二个图标，检查拖动、慢放、切后台停止。后续各包逐步登记场景。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K2 把会话、任务、角色和大图过渡接到真实来源 — 部分

- 提交 [7e00131](https://github.com/Lmin2419/eta-background/commit/7e00131558a3e4de70b9cf901fea7e4527e2a503)
- 行坐标由同一导航宿主保存，ID 不匹配或没有来源时沿用整页进入。任务卡实际目标是会话，保留预览与直达路径。角色页使用现有导航库的 expansion。看图沿用缩略图并接手势。
- 非归属列表内的 ui/app/AgentAppRoot.kt 用于注册角色路由与首页来源，30 号表登记共享动效。建议微调 PageReturn 1000、正文延时 60ms。陈列室新增 conversation。
- 云端 Gradle 已进入资源阶段，MotionStudioTest、EtaLevelHostTest 尚无结论。待验收首帧、快速反向、滚动后返回和折叠双栏，未声称实测。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K3 输入条起飞、首字脚印和步骤收尾 — 部分

- 提交 [5630dd6](https://github.com/Lmin2419/eta-background/commit/5630dd61a8e8d47c820aeea004a02aaefea151bb)
- 输入框与新用户行同根坐标，发送时仅冻结矩形，不存文字。脚印接光标，步骤圆弧接完成勾或失败提示，保留原折叠和手动滚动策略，离底时保留未读点。复用 pawPeriod 1400、calm 550。无跨线。
- MotionStudioTest 加 reply、done、failed。首次构建还在处理依赖，长对话、3 万字尾段重组和混排拼图未验，未改阈值。停止没有单独终态信号，未伪造。真机看输入法展开时发送、上翻中完成、回底消点。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K4 岛与药丸横滑切任务和环形收尾 — 部分

- 提交 [44e518a](https://github.com/Lmin2419/eta-background/commit/44e518aeec164eb071f8d3bb4a2a3b5763b31128)
- 手机任务共用横划选择，保留竖划与现有触摸区域。岛在几何变化时重新出生，内容淡入延后，完成驻留 1200ms 后收起。复用数字滚动和进度环，成功、失败使用连续轨迹。新增 4 个原轮廓样本及共用终态轨迹。
- 非归属列表仅 30 号令牌表。TaskIslandTest、CapsuleMotionFramesTest、StatusRingTest 尚待构建。真机看极窄展开、全屏和快速双向切换。宿主若先销毁则不能保证驻留，未改服务生命周期，横滑尚未连带文字色彩插值。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K5 菜单随按点展开、弹框缩放和面板拖动 — 部分

- 提交 [f7f4cce](https://github.com/Lmin2419/eta-background/commit/f7f4cce8016dd213e7ab4b428edc71423ee78d01)
- 菜单按实际窗口锚点计算缩放中心，长按滑到普通菜单项后可直接释放，危险项仍须明确点击。手柄跟手并沿用宿主嵌套滚动、速度与高度限制，输入法可见时不叠加高度弹簧。panelScale 0.94 / 0.97，陈列室 panel。
- 30 号表登记令牌，无跨线。EtaSheetGestureTest 与键盘逐帧单调性待验证。二级菜单没有统一堆栈，本次不重写导航。真机检查矮屏底部、拖动中取消、200% 字号和切换键盘。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K6 会话分组排序手柄与多选过渡 — 部分

- 提交 [379356b](https://github.com/Lmin2419/eta-background/commit/379356b9317c2024e1e022dd0614efc7b6b36a6a)
- 盘点（动作 / 原状 / 补充）

| 列表 | 已有 | 本包 |
|---|---|---|
|会话|滑动、归档撤回、最近删除|多选圈横展|
|分组|菜单上移下移|长按箭头上下拖移一位、边缘滚动、箭头旋转|
|任务和角色|稳定键与 etaAnimateItem|保留，不引入新删除操作|

- 无跨线，复用 calm，陈列室 lift。未覆盖任意跨组拖动、连删 10 条和中途撤销，删除保持原确认及恢复流程。真机检查千行虚拟化和菜单手势冲突。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K7 发送停止、播放暂停和复制勾单色路径插值 — 部分

- 提交 [748a2ba](https://github.com/Lmin2419/eta-background/commit/748a2ba61688fbd22522d39e71a5ca7a7a23ac48)
- 三组路径用同一坐标系连续插值，保留可访问标签和已有按压。按 25 号只用纯色，24 单位画布 2 单位线宽，复用 calm；陈列室三组同源图标。无跨线。
- 未新增震动，未覆盖收藏、底栏、系统开关和全图标总表。待验收暂停期间直接恢复、复制连按、关闭触感及浅深色。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K8 列表空态脚印与常用任务重试 — 部分

- 提交 [6be573c](https://github.com/Lmin2419/eta-background/commit/6be573c5ae68c24c8ce49a49403de2312d109adc)
- 复用单次抵达脚印，网络错误保留明确图标，常用任务初读用骨架，重试复用 loading。CommonTasksScreen 是任务页的保存列表。陈列室 empty。无跨线。
- PageCrawlTest 引用与额外入口按名称静查，含编辑路由、组合和别名，不能代替 57 页逐帧验收。未覆盖全部下拉和刷新态。真机看加载转内容是否跳动。

| 入口 | 同名页 | 静态命中 |
|---|---|---|
| Home | 组合路由或其他命名 | 需检查子组件 |
| SettingsCategory | 组合路由或其他命名 | 需检查子组件 |
| Settings | 组合路由或其他命名 | 需检查子组件 |
| AppearanceSettings | 组合路由或其他命名 | 需检查子组件 |
| SettingsSearch | 组合路由或其他命名 | 需检查子组件 |
| ModelProviders | 组合路由或其他命名 | 需检查子组件 |
| ModelProviderNew | 组合路由或其他命名 | 需检查子组件 |
| CommunityCatalog | 组合路由或其他命名 | 需检查子组件 |
| ModelPresets | ModelPresetsScreen.kt | 需检查子组件 |
| ConversationTitleSettings | ConversationTitleSettingsScreen.kt | 需检查子组件 |
| ContextCompactionSettings | ContextCompactionSettingsScreen.kt | 需检查子组件 |
| IslandCalibration | IslandCalibrationScreen.kt | 需检查子组件 |
| AssistantOverlaySettings | AssistantOverlaySettingsScreen.kt | 需检查子组件 |
| AssistantSettings | 组合路由或其他命名 | 需检查子组件 |
| CharacterDetail | CharacterDetailScreen.kt | loading, busy |
| CharacterEditor | CharacterEditorScreen.kt | loading, busy |
| CharacterMemory | 组合路由或其他命名 | 需检查子组件 |
| ScheduledTaskDetail | ScheduledTaskDetailScreen.kt | 需检查子组件 |
| ScheduledTaskEditor | ScheduledTaskEditorScreen.kt | 需检查子组件 |
| McpServerDetail | 组合路由或其他命名 | 需检查子组件 |
| ModelProviderDetail | 组合路由或其他命名 | 需检查子组件 |
| CommunityCatalogProvider | 组合路由或其他命名 | 需检查子组件 |
| Tools | 组合路由或其他命名 | 需检查子组件 |
| WebToolsSettings | WebToolsSettingsScreen.kt | ListEmptyState, loading |
| McpServers | McpServersScreen.kt | ListEmptyState |
| Subagents | 组合路由或其他命名 | 需检查子组件 |
| SystemEnhance | SystemEnhanceScreen.kt | 需检查子组件 |
| Permissions | 组合路由或其他命名 | 需检查子组件 |
| ActionSafety | ActionSafetyScreen.kt | 需检查子组件 |
| ActionTimeline | ActionTimelineScreen.kt | ListEmptyState |
| EvidenceStorage | 组合路由或其他命名 | 需检查子组件 |
| LocalDiagnostics | 组合路由或其他命名 | 需检查子组件 |
| Usage | UsageScreen.kt | ListEmptyState |
| DataBackup | DataBackupScreen.kt | loading, busy |
| SpeechSettings | 组合路由或其他命名 | 需检查子组件 |
| SpeechRecognition | 组合路由或其他命名 | 需检查子组件 |
| SpeechSynthesis | 组合路由或其他命名 | 需检查子组件 |
| SpeechOss | 组合路由或其他命名 | 需检查子组件 |
| DesktopSessions | DesktopSessionsScreen.kt | Skeleton, ListEmptyState, retry, loading, busy |
| DesktopSchedules | DesktopSchedulesScreen.kt | ListEmptyState, retry, loading, busy |
| DesktopBridgeSettings | DesktopBridgeSettingsScreen.kt | retry |
| DesktopChat | DesktopChatScreen.kt | Skeleton, retry, loading, busy |
| Terminal | 组合路由或其他命名 | 需检查子组件 |
| LinuxFiles | LinuxFilesScreen.kt | Skeleton, ListEmptyState, loading |
| CommonTasks | CommonTasksScreen.kt | Skeleton, ListEmptyState, retry, loading, busy |
| Browser | 组合路由或其他命名 | 需检查子组件 |
| Tasks | TasksScreen.kt | ListEmptyState |
| ScheduledTasks | ScheduledTasksScreen.kt | 需检查子组件 |
| Skills | 组合路由或其他命名 | 需检查子组件 |
| Memory | 组合路由或其他命名 | 需检查子组件 |
| Characters | 组合路由或其他命名 | 需检查子组件 |
| CharacterPersona | 组合路由或其他命名 | 需检查子组件 |
| ImageGenGallery | ImageGenGalleryScreen.kt | ListEmptyState |
| ImageGenSettings | ImageGenSettingsScreen.kt | loading |
| LinuxEnvironment | LinuxEnvironmentScreen.kt | loading, busy |
| SharedFolders | SharedFoldersScreen.kt | loading |
| Workspace | WorkspaceScreen.kt | Skeleton, ListEmptyState, loading, busy |
| Onboarding | 组合路由或其他命名 | 需检查子组件 |
| sidebar | 组合路由或其他命名 | 需检查子组件 |
| chatConversation | 组合路由或其他命名 | 需检查子组件 |
| conversationPane | 组合路由或其他命名 | 需检查子组件 |
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K9 让听写波形收拢成环，限定自动展开高度 — 部分

- 提交 [7709bf9](https://github.com/Lmin2419/eta-background/commit/7709bf9e4f4694c27b8c51d02157071bbd514821)
- 真实音量轨迹收拢成环，复用原听写、输入法焦点与交接；自动阅读档限制在可用高度一半或基础档，用户仍能展开。voiceColumnNanos 70ms、voiceFirstLight 12%，30 号表同步。
- 首次编译发现 K4 陈列室 IntSize 无 copy，已修正重编。新增 voice 轨迹样本。冷启动首帧未量，未宣称提速。待真机看从聆听中退出、长回答手动上拉及实际挖孔对接，十组状态切换未全验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.1 首页排版 — 部分

- 提交 [5280a56](https://github.com/Lmin2419/eta-background/commit/5280a56fcdc0680fff71a268ecbcc6f6209168ff)
- 旧产物 device-mode-screens #17740466595，home-workbench-light.png。分区标题弱、行距局促。提高分区对比，行高 48→52，标题下留 8dp。HomeEmptyState.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.2 任务页排版 — 部分

- 提交 [d838ed3](https://github.com/Lmin2419/eta-background/commit/d838ed32a9f457d61eccc4b6575c9cfef99723b6)
- 旧产物 device-mode-screens #17740466595，page-Tasks.png。分段栏和首行间距叠加。缩短列表顶部间距，卡片间距统一为 10dp。TasksScreen.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.3 定时任务详情排版 — 部分

- 提交 [edd6dfd](https://github.com/Lmin2419/eta-background/commit/edd6dfde9f61d3b41398acfb4d252a22db5acc1a)
- 旧产物 device-mode-screens #17740466595，page-ScheduledTaskDetail.png。指令一栏无前导图标，与其余三项左沿错开。指令加同规格文本图标，保留完整原文。ScheduledTaskDetailScreen.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.4 角色库排版 — 部分

- 提交 [51299bc](https://github.com/Lmin2419/eta-background/commit/51299bcf35446642958e4c145bb820672f399d57)
- 旧产物 device-mode-screens #17740466595，page-Characters.png。加载占位为普通细线，与肖像格比例不符。改为两列卡片骨架，标题占位独立留白。CharacterLibraryScreen.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.5 角色详情排版 — 部分

- 提交 [8352c14](https://github.com/Lmin2419/eta-background/commit/8352c141c6e913895a6629a4371060d78c21b6bd)
- 旧产物 device-mode-screens #17740466595，page-CharacterDetail.png。没有开场白仍占整张高卡片。单条空开场白按内容收高，长文本与分页保留原高度。CharacterHero.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.6 服务商列表排版 — 部分

- 提交 [570d5b9](https://github.com/Lmin2419/eta-background/commit/570d5b92f014f38e901e1f958c3f9c5ec8959ded)
- 旧产物 device-mode-screens #17740466595，page-ModelProviders.png。目录入口和服务商列表密集，地址和模型行难区分。增加搜索下留白，分开模型摘要和地址。ModelProviderListScreen.kt 为选中页（实际在 ui/pages/providers，按 §3 限于本页），未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.7 模型设置排版 — 部分

- 提交 [25ad0b9](https://github.com/Lmin2419/eta-background/commit/25ad0b9cb10405b1c506f8a7abba71e5b6930f5b)
- 旧产物 device-mode-screens #17740466595，page-ModelProviderDetail.png。分段栏紧贴连接表单，末组贴底。增大分段栏上下间隔并给表单底部留 24dp。ModelProviderDetailScreen.kt 为选中页（实际在 ui/pages/providers，按 §3 限于本页），未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.8 工具能力排版 — 部分

- 提交 [70bcb13](https://github.com/Lmin2419/eta-background/commit/70bcb13271cb714de3f22d5a8487e52b1f81b280)
- 旧产物 device-mode-screens #17740466595，page-Tools.png。权限组与设备范围切换紧贴。加宽上下留白并统一分组侧距。AgentToolsScreen.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.9 终端排版 — 部分

- 提交 [b5aa45d](https://github.com/Lmin2419/eta-background/commit/b5aa45d910ee6525586c34245d119b349e77de3a)
- 旧产物 device-mode-screens #17740466595，page-Terminal.png。空态提示字号小、在窄屏过早折行。缩小侧距，增大图标底及提示字级。UserTerminalScreen.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10.10 浏览器排版 — 部分

- 提交 [5d2827d](https://github.com/Lmin2419/eta-background/commit/5d2827d3f84fafee1a61d0ce4134c62f6f2aa598)
- 旧产物 device-mode-screens #17740466595，page-Browser.png。巡检截到宿主页，地址栏代码中横向留白偏少。导航区高度 52→56、命中区保持 44，地址与导航图标统一留白。BrowserAddressBar.kt 为选中页，未改入口与行为。
- 改后待 PageCrawlTest 出图，需复核浅深色、200% 字号、内外屏。此包仅排版，无新动画。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K复核 修正多选分支与绘图坐标容器 — 部分

- 提交 [8babe52](https://github.com/Lmin2419/eta-background/commit/8babe52cb0dcec7f64fd5a3c5e7994a05ae91754)
- 编译发现 Offset 是内联类，不能用作可变长参数，改用 List。多选标记使用动画后，原图标的 else 分支改为独立条件。无跨线。
- 此前 K9 构建报上述两错，已启动 K 全线定向复验，最终状态以本次 CI 为准。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K2-fix 只在注册导航条目的角色库绑定转场 — 部分

- 提交 [534a6d4](https://github.com/Lmin2419/eta-background/commit/534a6d438c85bbcd2da721a21a0a5352c453ac0a)
- [全量反馈](https://github.com/Lmin2419/eta-background/actions/runs/51525137486) 中角色网格、导入和渲染共 4 项失败。独立渲染和嵌入页没有 NavDisplay，不能绑定路由。CharacterLibraryScreen 默认不注册，AgentAppRoot 仅完整 entry 显式开启。无测试改动。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K9-fix 完成回复后恢复手势停靠高度 — 部分

- 提交 [489c31a](https://github.com/Lmin2419/eta-background/commit/489c31a1b52b6b31ca9544cf9ccb8fd78fda7eca)
- 首轮云端 3932 条里有 3 项 EtaVoicePanelTouchTest 失败，半高裁切改变已完成回复的停靠点。只在流式生成时限制自动长高，完成后恢复原有高度和手势。保留原断言。此前云环境补齐并校验 Robolectric API 36 依赖后，8 个定向类共 28 条通过，未包含本次修订和触摸类，待复验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10-fix 恢复服务商列表可滚动步距 — 部分

- 提交 [c285137](https://github.com/Lmin2419/eta-background/commit/c28513728deb7327d88092afe81cb43b96857d9b)
- [上轮巡检](https://github.com/Lmin2419/eta-background/actions/runs/51528697247) 11 组中 10 组通过，settings.txt 的 ModelProviders 在「设为默认 #8」未滚入屏幕。移除每行累加的 2dp，搜索框下方增加留白从上方等量移入，列表高度和步距恢复，未改测试及交互。
- 上轮单测 3932 项，0 失败、6 跳过，Lint 0 错误、1022 警告。对照起点差异仅搜索上下间距互换，复验仍以本提交 CI 为准。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10-browser 直接渲染浏览器地址栏，补五种配置的退出和布局检查 — 部分

- 提交 [2ff9b33](https://github.com/Lmin2419/eta-background/commit/2ff9b33a9a4fb35824b69d02c184690e8508735d)
- [改前巡检产物](https://github.com/Lmin2419/eta-background/actions/artifacts/17740466595) 和 [改后巡检产物](https://github.com/Lmin2419/eta-background/actions/runs/51532983311/artifacts/17748370575) 同名 PNG 逐像素比较。下列数字为发生差异的像素数，包含渲染时机和数据，不能当作视觉评分。对照十页的原图位置见上方 K10.1–10。

|页面|差异像素|复核|
|---|---:|---|
|首页|41674|分区标题和行距|
|任务|15226|脚印与分段栏|
|任务详情|5466|指令图标和左沿|
|角色库|456204|改前截图停在加载中，不能直接对比成品|
|角色详情|152424|空开场白占用减少|
|服务商列表|16472|登录入口与列表间距，已复原列表步距|
|模型详情|212868|分段与表单间距|
|工具页|230197|分组留白|
|终端|15347|空态说明宽度|
|浏览器|0|两轮都拍到宿主，另测实际组件|

- 新建 BrowserBarLayoutTest。渲染真实地址栏，检查输入区不与两边控件重叠且空历史下点返回会退出。浅色、深色、双倍字体、300dp 外屏、780dp 展开屏本地 5/5 通过。图在 ui-component-previews 的 eta-stage3/browser，窄屏长网址只露开头，未改地址显示策略。非整页真机验证。无越界。
- [上轮完整 CI](https://github.com/Lmin2419/eta-background/actions/runs/51532983311) 3932 条、6 跳过、0 失败和 11 组巡检通过。[32 张动效拼图](https://github.com/Lmin2419/eta-background/actions/runs/51532983311/artifacts/17748126535) 在 eta-stage3/motion。其余九页尚缺每页五种完整对照。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K7-sheet 收藏星沿原轮廓填实并生成明暗图标总表 — 部分

- 提交 [de70231](https://github.com/Lmin2419/eta-background/commit/de70231961d68afd21668ab52807db1c38495a9f)
- 角色库和角色详情的星标共享一条轮廓，选中由中心向外填充，撤销可中断。保留原语义、热区、颜色和触感。陈列室收藏、发送、播放、复制与应用共用 EtaMotion 的 CalmDamping 1 和 CalmStiffness 550，便于只调一处，30 号同步。
- 本地编译通过。MotionStudioTest 2、MotionTokenSourceTest 2、SettingsIconConsistencyTest 1、CharacterImportPreviewTest 20 全部通过。实看收藏 12 帧和深色总表。eta-stage3/motion 内有 17 场 × 明暗两套 12 帧图，另有 icons-false.png、icons-true.png 和 icon-index.txt。210 个 EtaSymbols 在明暗下逐一检查有效笔画。上轮 [K 全量](https://github.com/Lmin2419/eta-background/actions/runs/51541672978) 为 3937 条含 6 跳过和 11 组巡检，本轮新增总表测试另计。
- 留给合并核对图标视觉重量和两处星标连点，底栏与系统开关的完整变形仍缺。未改依赖及触感。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K10-matrix 用五种配置核对首页、角色和设置等十个界面 — 部分

- 提交 [0cea359](https://github.com/Lmin2419/eta-background/commit/0cea3595f3c4da46b0cedaaea1b92ab21bcf5824)
- SprintLayoutTest 走生产组件和独立测试库，PageCrawler 保持默认字号，允许指定字号。原来有控件、有颜色的截图也会捕获“无法读取角色”。改为加载测试角色并断言两个页面都出现其名字后截图。只动测试文件，无生产越界。
- 本地编译与 SprintLayoutTest、BrowserBarLayoutTest 各 5/5，耗时 1 分 42 秒。浅、深、200% 字号、300dp、780dp，前九页 45 张在 device-mode-screens 的 k10-*.png，浏览器 5 张为 eta-stage3/browser/address-*.png，覆盖地址栏而非网页。人工核过窄屏和大字拼图，模型的长地址在大字下换行，部分行尾缩略。未把截图数量当作逐页无障碍或折叠转场验收，合并后仍需真机确认。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。

### K7-tabs 让底栏和宽屏竖栏的选中图标沿轮廓填实 — 部分

- 提交 [9fbdacc](https://github.com/Lmin2419/eta-background/commit/9fbdacc026fd51d15cc737f1a3874ca9d9d40455)
- 用同一条像素边界把图标从线稿填实，离开时原路退回，保留 10 个标签已有的两端图标、触摸区域、徽标和读屏语义。按原 EtaMotion.calm() 调整，切换过程中再点可反向，减少动效时直接到位。不改路由。无越界。
- 陈列室调用生产 TabInk，浅深各 12 帧，见 eta-stage3/motion/tab-{false,true}.png。实看浅色，文字气泡与任务图标没有叠影。两套各 18 个动作的绘制期间外层重组和测量计数未增长。MotionStudioTest、MotionTokenSourceTest 和 MainHubScreensTest 17/17 通过。
- 合并时请看窄屏快切、宽屏栏和屏幕阅读器。录音与开关完整形变和所有触感关闭路径仍待补。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。
