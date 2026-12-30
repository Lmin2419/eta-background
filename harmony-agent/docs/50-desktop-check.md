# 电脑组第二遍验收

对照安卓 bc970716，入口均从首页“电脑”开始。下表区分本地库、电脑插件和页面临时状态。SDK 预览使用正式界面和示例会话，不能替代在设备上连接真实电脑。

## DesktopChatScreen.kt 和文件选择

- 首页 → 电脑 → 会话 → 附件。插件仅支持图片时，点文件会在面板内说明原因，重进不保留该告警。有文件能力时才启动系统文档选择器。取消不改原稿。文件空、拒绝访问、读取中改动、总量超限及其他读取错误分别提示，先前选择仍在。没有新增权限。
- 多个文件全部读取并关闭后才一次加入当前草稿。对照安卓保留 8 个文件及总共 14,000,000 个 Base64 字符。读取图片和文件时遇到换会话、换连接、页面退出，旧的结果不会追加到新会话。图片临时副本有独立的清理错误。按安卓做法，待发送附件只在本次选中的会话页面存在，不持久存储。
- desktopUpload50 覆盖取消、拒绝、多次短读、零字节、读取中变化及失败后关闭。SDK 原场景 desktop-reask 加入不支持文件和重进验证，40 步通过。desktop-file-reference 31 步、desktop-workflow 32 步也通过。真机仍需在具备 files 的插件上分别选择普通文件、空文件和中途失去访问权的文件，确认未发送的文件不串到其他会话。

## DesktopSessionsScreen.kt 和 DesktopLinkSettings.kt

- 安卓的“最近”、工作区和“其他”通过 toggleGroup 保存相对默认值的变化。原鸿蒙代码只写页面字段。现由 DesktopClient 通过 desktop_link_options 保存，返回再进、重新连接同一台电脑及重新加载本机库都恢复原选择。安卓归档区用当前页的 showArchived，保留退出再进收起的行为。
- 读旧版设置时默认没有手动展开项。空键、重复键和归档临时状态不写入分组偏好。修改不申请通知权限。存储出错保留旧状态，提示未保存，可以重试。输入搜索或清空查询不会改写展开状态。
- desktopGroup50 用真实存储适配接口重建偏好、模拟写入失败，再保存成功。原 desktop-search 新增重进后收起、行不可见及手动展开三项检查，继续原审批流程，58 步通过。desktop-session-actions 55 步也通过，归档重进后收起。真实平台需折叠最近、展开工作区后关闭应用，重开验证，并单独检查归档恢复收起。

## DesktopLinkSettingsSections.kt 和 DesktopBridgeSettingsScreen.kt

- 同一设置库保存连接开关、通知档位、声音、范围、事件类别和会话例外。首开只读设置，不为分组操作申请授权。申请通知时，拒绝访问和系统服务不可用会得到不同提示，设置没有写入。同步和通知在系统挂起后可能中断。
- 配对信息使用系统安全存储，空记录留在未连接页。只在地址和证书指纹都匹配时支持复用已保存设置。重新配置或忘记电脑会重置这台电脑的偏好。未把密钥、文件内容或会话标题写到通知诊断。
- 本轮 desktopGroup50、desktopPlatformErrors、desktopSession49、desktopReference、desktopUpload50 合计 20 项通过。实际通知栏、拒绝权限后的系统设置返回、冷启动重连和真实 HAP 仍需设备复核。

## 其他安卓文件的操作核对

| 安卓文件 | 点击之后及状态归属 | 已有场景和待验项 |
| --- | --- | --- |
| DesktopSessionControls.kt | 模式条和标题进入权限、目标、计划、作业。目录不可用展示重试，选中权限或终止作业经必要的确认后发送到插件，返回重新读取插件状态。 | 本轮 desktop-overview、desktop-mode-strip 通过。需要实际插件复核。 |
| DesktopSessionSheets.kt | 会话提醒写本地，模型、推理强度、分支、压缩走插件。导出走系统文档保存。 | desktop-session-sheets。真机需测试文档取消和存储不可用。 |
| DesktopQuestionSheet.kt | 选择或手写答案后提交，按问题标识处理迟到回复，退出不代答。 | desktop-question-sheet。超时及插件状态续接待联机。 |
| DesktopFileReferenceDialog.kt | 选择路径写进会话草稿，搜索失败可重试，退出不附带文件原文。 | 本轮 desktop-file-reference 通过。 |
| DesktopFilesSheet.kt | 浏览、搜索、预览使用插件读接口，空文件、部分内容、读取失败和解码失败有不同呈现。 | desktop-inspect、desktop-unreadable，待设备实测图片和 PDF。 |
| DesktopFailureHint.kt、DesktopInlineCards.kt | 打开详情、重试、切模型、取消建议按当前会话和插件能力执行。复制诊断只在显式点击后发生。 | desktop-failure-hint、desktop-inline-cards。待设备剪贴板授权复核。 |
| DesktopToolPresentation.kt、DesktopOutputBlocks.kt、DesktopToolDetail.kt | 展开、查看完整输出、改动详情、文件差异均按插件回传的事件序号读取。打开状态只属于当前页。 | 本轮 desktop-tool-details 36 步通过，包含重进后插件返回的建议卡状态。 |
| DesktopDeskSheets.kt、WorkflowRunCard.kt | 工作台查询上下文、团队、账本和作业，团队修改送至插件。运行阶段在本页折叠或展开。 | desktop-desk-tabs、desktop-stats-details。本轮 desktop-workflow 通过。 |
| DesktopScheduleDraft.kt、DesktopSchedulesScreen.kt | 新建、运行、编辑、启停、删除和历史分页由电脑端管理，未保存的编辑只在当前页面。 | desktop-schedule-life、desktop-schedule-rules、desktop-schedule-offline。待真机断网恢复和删除后重新查询。 |
| DesktopComponents.kt、DesktopChatProjector.kt | 连接横幅按配置状态去配对或重试，历史、实时状态和子会话只投影服务端数据。 | desktop-linked、desktop-connection-status。待设备挂起、唤醒。 |
| LocalNetworkPermissionUi.kt、DeviceCapabilitiesUi.kt | 电脑配对不读取当前 Wi-Fi，不申请位置、局域网扫描或操作手机的权限。 | 实际网络不通时从配对页重试。 |
| ConsoleStore.kt、UserTerminalStore.kt | 仅显示电脑明确回传的终端作业日志，停止须确认。不会在手机上执行终端操作。 | desktop-job-logs、desktop-terminal-exit。 |

## DesktopBridgeClient.kt、DesktopBridge.kt、DesktopBridgeProtocol.kt 和 DesktopSessionState.kt

- 使用 scripts/test-desktop-bridge.sh 原脚本，从 origin/claude/deepseek-mobile-sync-j54ub0 提交 595d87ec8e 取出 dsh-bridge，在本机回环运行真实插件。配对、列表、已读、搜索、工具、图片、问答、审批、会话、连接中断及插件重启恢复、重新打开和忘记电脑均沿既有测试运行。本轮 1 项通过，0 失败、0 跳过。
- DesktopBridgeConfig.kt、DesktopBridgeTls.kt 和 DesktopErrorText.kt。空设置显示未连接。读不到本机安全存储时报告存储异常，无法连接时提示检查网络。校验不通过不会保存配对，既有插件错误场景通过。真实手机安全存储、系统粘贴授权、从 Wi-Fi 切蜂窝网络和跨设备恢复仍待检查。
- DesktopLinkService.kt、DesktopReminders.kt 和 DesktopDesk.kt。通知只显示类型，点击才进入对应会话。系统授权前后都验证状态，发布前再次查授权。系统返回空结果、缺少应用信息、跳转目标或文案时停止发送，仅记录失败环节。上游是本地示例服务，插件回环不能替代装机验收。安卓前台服务和跨应用胶囊均未引入。

## DesktopSessionSheets.kt 和 EtaEffortSlider.kt

- 英文 SDK，411vp、2 倍密度，同一 DeepSeek 会话和 7s、21.4k、85% 统计。对齐 Android desktop-session-controls-light。首轮会话设置标题偏下约 18dp，统计和模型左右各少 16dp，计划模式横向偏 4dp。补上内边距、明细区底边和标题间距。滑杆按原版 44dp 轨道区、4dp 轨道和 26dp 滑块，触摸区保留 48vp。
- Android desktop-goal-dialog-light 和 desktop-jobs-sheet-light 同样例的目标状态与三条作业在独立弹层匹配。运行中的作业会持续绘制进度环，用连续三次相同的检查树和相同标签、坐标验证排版稳定。
- 窄屏、宽屏、深色和放大字号以同一会话检查。当前安卓素材只有部分同尺寸示例。未验证的手机横竖屏切换、真实网络延迟期间的变化及全部页面的 2dp 阈值仍保留。

## 按安卓文件逐项追踪

下面逐行追到按钮回调和保存位置。只有上文注明实跑的项目有本轮预览记录。其余是读代码和检查已有场景，不能据此认定已在手机上走通。

| 安卓文件 | 点击与结果 | 重开时读哪里 | 出错、取消与限制 |
| --- | --- | --- | --- |
| DesktopBridgeSettingsScreen.kt | 首页电脑进入配对或设置，粘贴配对码或手填、连接、断开、忘记、查看运行提示。 | 连接配置在本机安全存储，启动读取。 | 输入无效不写，拒绝粘贴不覆盖旧记录，连接故障可重试。 |
| DesktopLinkSettingsSections.kt | 开关连接，调安静或标准、状态通知、响铃、完成、审批、提问、错误和提醒范围。 | desktop_link_options 记录偏好，当前会话提醒另有包含和静音名单。 | 关闭连接后其余开关不可用。开通状态和声音前有用途说明，拒绝或服务异常不保存新状态。 |
| DesktopSessionsScreen.kt | 新建、刷新、搜索标题和内容、置顶、改名、已读与未读、归档、订阅提醒、审批、展开分组、更多和定时任务入口。 | 会话与已读回查电脑。分组和提醒在本机，归档区展开只在本页。 | 无结果可清除查询，失败可刷新，不覆盖已显示列表。拒绝审批和取消改名均不执行原操作。 |
| DesktopChatScreen.kt | 选会话、输入、附件、引用、发送、排队、修改后重问、停止、切子会话、开设置。 | 已发送消息和作业从电脑回读。附件选择和未确认编辑只在本页。 | 文件读失败不发，断线不伪报发送成功，换会话后丢弃之前的异步回调。 |
| DesktopComponents.kt | 打开连接状态横幅，按实际状态去配置、重试或刷新。 | 重新连接由当前配置和插件状态决定。 | 重复点击合并，插件不可用仍可返回设置。 |
| DesktopSessionSheets.kt | 选模型、拖推理强度、会话提醒、分支、压缩、导出、更多数据、团队、账本、上下文、文件和子会话。 | 模型和分支回查插件，提醒落本机，导出到用户选定的文档。 | 不支持的能力不显示。导出区分历史读取和文件保存，取消不提示已保存。 |
| DesktopSessionControls.kt | 模式条或设置打开权限、计划、目标、后台作业。选择权限，切换计划，设置、暂停、继续、完成、编辑和清除目标，读日志及停止作业。 | 操作发送至插件，回到会话按同一会话号重新取状态。 | 权限列表失败可重试。高风险权限、清除目标、停止作业均需确认。计划模式文案和开关都可操作，等待插件时禁止重复提交。 |
| DesktopDeskSheets.kt | 选团队、上下文、账本等明细，开关团队，回到会话。 | 从电脑获取；选中的页签和展开状态不长期保存。 | 不支持或需要更新的项不执行，切会话后不留原记录。 |
| DesktopQuestionSheet.kt | 逐题选项或自填后提交。关闭并保留待处理。 | 问题及处理结果在电脑端。 | 空回答不提交，迟到答复不能覆盖下一问题。 |
| DesktopFailureHint.kt | 展开出错原因、重试、按需复制诊断。 | 当前失败随记录回读，复制不写入会话。 | 诊断隐藏路径及授权信息。真机需确认系统剪贴板拒绝行为。 |
| DesktopInlineCards.kt | 停止、查看详情、子会话、回答问题、切模型和重试。 | 重开使用服务器返回的最新事件。 | 已处理的事件不能再次答复。 |
| DesktopFilesSheet.kt | 切目录、返回上层、打开文件、查看内容。 | 文件仍在电脑，页面退出后重新请求。 | 空内容、截断、无法读取分别处理。 |
| DesktopFileReferenceDialog.kt | 打开引用、搜索、选择路径或取消。 | 只把路径插入当前草稿，不复制文件。 | 没有匹配时可换查询，退出不改草稿。 |
| DesktopScheduleDraft.kt | 修改触发规则、日期、时间、目标及通知设置。 | 草稿保留在编辑页；确认后才交给电脑。 | 非法输入不能提交。没有修改的平台规则原样保留。 |
| DesktopSchedulesScreen.kt | 新建、编辑、启停、立即运行、删除、历史翻页、打开投递会话。 | 实际调度与历史在电脑上，与手机本地定时任务分开。 | 断网保留旧列表可重试。编辑和删除比对修订，过期不能覆盖。 |
| DesktopToolDetail.kt | 点开工具和完整结果、展开文件改动、返回。 | 根据会话和事件序号取详情。 | 缺少回传时不冒充工具成功。 |
| DesktopToolPresentation.kt | 把摘要与详情按钮关联到当前工具记录。 | 展开状态不写入插件。 | 失败结果有独立状态。 |
| DesktopOutputBlocks.kt | 显示输出块和变更内容，用户可查看完整文本。 | 页面退出不修改原文件。 | 大段输出走详情，缺失内容不虚构。 |
| DesktopChatProjector.kt | 把历史、正在生成、工具和子会话投影到消息列表，本身没有写入按钮。 | 按插件快照和事件去重合并。 | 切会话和重连后不重复追加已显示内容。 |
| WorkflowRunCard.kt | 点击展开或收起阶段和结果。 | 流程进度来自插件，展开状态属于本页。 | 失败阶段保留错误，未完成不显示成功。 |

## 平台边界

| 文件与功能 | 空结果 | 第一次 | 用户拒绝或取消 | 系统异常 |
| --- | --- | --- | --- | --- |
| DesktopUploadPicker.ets | 空选择不追加，空内容和文件变化中止本批。 | 点附件才开系统选择器，明确选图片或文件。 | 取消不影响原选择，拒绝读取可重选。 | 打开、读取、解码失败分开处理，关闭已打开的句柄。 |
| DesktopNotices.ets | 未知授权不当作允许，内容或跳转信息为空不发布。 | 进入设置不询问。只在更改通知功能时请求，自动发送前仅检查。 | 保留旧值，提醒用户检查通知权限。 | 设置失败和授权拒绝分开提示，发布错误只记环节。 |
| DesktopLink.ets | 没有配置显示配对入口，不自动访问 Wi-Fi 名称。 | 用户提供具体电脑后才开始配对。 | 未完成配对不保存新配置。 | 安全存储失败、网络错误和证书错误分别处理。未在真机验证相关设备 API。 |
| DesktopPairingCard.ets | 空剪贴板和无效配对码不连接。 | 只有点击系统粘贴按钮才读取，支持直接输入。 | 授权失败显示无法粘贴。 | 异常后可手填。已切换配置的过期回调不能覆盖当前表单。 |

复测英文同样例后，SDK 会话设置标题首行纵向坐标 227.5dp，安卓 228.5dp。统计 285.5dp 对 286.5dp，模型名 386.5dp 对 387dp，推理强度标题 446.5dp 对 447.5dp，更多数据均为 819.5dp。上方是同一弹层，安卓样例使用空背景，SDK 保留实际会话。计划模式尾部文字一度贴近开关，已加间隔及开关点击区域，补查通过行内文字启用并重进的交互。电脑组脚本扫描缺口为零。本轮原 111 个单测通过。

## DesktopSessionSheets.kt 会话统计和计划模式

- 首页 → 电脑 → 设计新首页 → 会话设置。安卓 StatTile 第 427–428 行数值和标题都只排一行。鸿蒙的 200% 字号曾把 21.4k 拆成两行，改成单行后 300vp 显示成 Cach…，再次调整文字可用宽度和字号。重拍后 300vp 和双倍字号的 21.4k、Cache hit 都完整显示，411vp 的纵向坐标没有移动。
- 计划模式可以点开关或文字。desktop-mode-strip 的原检查后再由文字启用，回到列表再进同一会话，仍显示计划模式。正式首页 63 步已通过。
- desktop-overview 另从首页检查统计、权限读取失败、重试、目标取消和确认、目标空态、任务详情与返回。深色和展开屏仅有鸿蒙同样本复查，当前没有这些尺寸相配的安卓会话设置图，未按等尺寸误差验收。

## 真实首页和安装包重启复查

- desktop-manual-setup.json（desktop49-manual-setup）从首页电脑标签进设置，切手动配置，选择内置地址，只检查填入和按钮状态。未填写必要字段不能提交。切回配对码，填无效内容，确认显示配对码无效。离开后重进手动页，检查没有留下刚才的地址、错误或可提交状态。
- desktop-manual.json（desktop48-manual）同样走首页。保留原本的无效地址提示和退出重进，补充结束进程后重开，检查错误输入没有写成连接配置。desktop-setup.json（67-pang-desktop-setup）是旧版已有的正式首页场景，第 30 步本就包含设备重启，覆盖错误配对码和取消后的未连接状态。
- 三个场景的 page 均是 pages/FoundationPreview，安装包映射到正式首页。只在设备模式重启进程，SDK 预览实际执行离开并重新进入。没有把预置了已连接状态的专用页面计入正式入口，也未连接外部主机。真实配对成功、断网重连及系统保存由有授权的设备与插件另验。

SDK 同版预览已分别走到第 46 和第 57 步。设备分支的 restart 没有在本机执行，保留给实机安装包。

## DesktopSessionsScreen.kt 的首次提示

- 安卓第 106–109 行进入电脑会话列表时记住首次访问。以前鸿蒙每次返回都会重现提示。现改为首页首次点电脑才显示一次，关闭、打开设置后返回、离开电脑页和结束应用后重进都不再弹出。
- 使用应用私有偏好 pang-first-use 的 desktop 标记。首次没有记录时写入，空值、读取被拒、写入及落盘异常分开记录读写环节。本次使用仍只显示一次。读取失败不回写，写失败后下次启动可能再次提示。未新增权限。
- desktop-setup 在原有无效输入、取消、重启和重进检查中补首次出现及重开消失。desktopIntro51 和 desktopGroup50 五项单测通过。系统偏好落盘和设备进程重启留安装包验证。
