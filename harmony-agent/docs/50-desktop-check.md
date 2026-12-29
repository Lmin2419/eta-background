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
- DesktopBridgeConfig.kt、DesktopBridgeTls.kt 和 DesktopErrorText.kt。空设置显示未连接。读不到本机安全存储时报告存储异常，无法连接时提示检查网络。校验不通过不会保存配对，既有插件错误场景通过。真实手机安全存储、扫码、从 Wi-Fi 切蜂窝网络和跨设备恢复仍待检查。
- DesktopLinkService.kt、DesktopReminders.kt 和 DesktopDesk.kt。通知只显示类型，点击才进入对应会话。系统授权前后都验证状态，发布前再次查授权。系统返回空结果、缺少应用信息、跳转目标或文案时停止发送，仅记录失败环节。上游是本地示例服务，插件回环不能替代装机验收。安卓前台服务和跨应用胶囊均未引入。

## DesktopSessionSheets.kt 和 EtaEffortSlider.kt

- 英文 SDK，411vp、2 倍密度，同一 DeepSeek 会话和 7s、21.4k、85% 统计。对齐 Android desktop-session-controls-light。首轮会话设置标题偏下约 18dp，统计和模型左右各少 16dp，计划模式横向偏 4dp。补上内边距、明细区底边和标题间距。滑杆按原版 44dp 轨道区、4dp 轨道和 26dp 滑块，触摸区保留 48vp。
- Android desktop-goal-dialog-light 和 desktop-jobs-sheet-light 同样例的目标状态与三条作业在独立弹层匹配。运行中的作业会持续绘制进度环，用连续三次相同的检查树和相同标签、坐标验证排版稳定。
- 窄屏、宽屏、深色和放大字号以同一会话检查。当前安卓素材只有部分同尺寸示例。未验证的手机横竖屏切换、真实网络延迟期间的变化及全部页面的 2dp 阈值仍保留。
