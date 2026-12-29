# 电脑

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| DesktopSchedulesScreen.kt | 5 → 0 | a6ae62719 | desktop48-schedule-details、life、rules、weekdays，另跑会话菜单和统计面板 | 云检 52478778302 已过。随后找到安卓 desk-schedule-detail-light 样例，按详情表格行距 6、列距 12、左列 32% 比对，实测偏差小于 1vp。待真插件。 |
| DesktopScheduleDraft.kt | 1 → 0 | beaddc068 | desktop49-schedule-reference（desk-schedules-light、desk-schedule-detail-light、desk-schedule-editor-weekly-light） | Android 样例日程、今天与跨月日期已走。鸿蒙原生面板标题、关闭按钮与状态栏仍有差异，待真机和插件。 |
| DesktopScheduleDraft.kt 回归 | 0 → 0 | 5e2a7c2ed | desktop48-schedule-life | 修复未收到下次排期时列表缺投递会话。原断言保留，复跑云检 52488267575 全过。 |
| DesktopSessionSheets.kt | 52 → 0 | f84115926 | desktop49-session-sheets（37 步，计算耗时和首字、打开子代理并返回、会话提醒、压缩和分支），75 个电脑单测，真实 dsh-bridge 回环 TLS | 实插件已测分支、/compact、空子代理列表及导出取数。系统文档保存、跨设备提醒与锁屏尚需真机。 |
| DesktopLinkSettingsSections.kt | 29 → 0 | 2a2c8593f | desktop49-link-options（32 步）、77 个桌面测试、真实 dsh-bridge 回环联调关闭同步、重开不连、恢复并核对插件元数据。 | 桌面通知请求仅在明确选择时发生。鸿蒙没有不可移除通知，安静与标准接系统槽位。运行提示先用连接状态开关，后续和外观页共用。安卓独立英语样例和嵌入设置的中文版尚不能逐像素比较。 |
| DesktopSessionsScreen.kt | 1 → 0 | 2a2c8593f | 同步关闭后从会话页重新启用，支持应用启动恢复。 | 等真机确认锁屏、挂起和通知跳转行为。 |
| DesktopBridgeSettingsScreen.kt | 8 → 0 | 3789a09b2（共用标题紧凑布局来自 70b88c262，tightTitleBottom 与任务线 37f28c956 一致） | desktop49-manual-setup、desktop48-manual、desktop49-link-options、desktop-setup；4 个配对单测。安卓 desktop-settings-light 扣系统栏后配对卡 y=117.5，高 138，鸿蒙 y=119，高 137.5。 | 仅相同端点与证书指纹可复用已保存的令牌。粘贴使用系统安全控件。已配对时按原测试保留直接重新配对及清除入口。真机粘贴、密码显隐待复核。 |
