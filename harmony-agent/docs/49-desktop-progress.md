# 电脑

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| DesktopSchedulesScreen.kt | 5 → 0 | a6ae62719 | desktop48-schedule-details、life、rules、weekdays，另跑会话菜单和统计面板 | 云检 52478778302 已过。随后找到安卓 desk-schedule-detail-light 样例，按详情表格行距 6、列距 12、左列 32% 比对，实测偏差小于 1vp。待真插件。 |
| DesktopScheduleDraft.kt | 1 → 0 | beaddc068 | desktop49-schedule-reference（desk-schedules-light、desk-schedule-detail-light、desk-schedule-editor-weekly-light） | Android 样例日程、今天与跨月日期已走。鸿蒙原生面板标题、关闭按钮与状态栏仍有差异，待真机和插件。 |
| DesktopScheduleDraft.kt 回归 | 0 → 0 | 5e2a7c2ed | desktop48-schedule-life | 修复未收到下次排期时列表缺投递会话。原断言保留，复跑云检 52488267575 全过。 |
| DesktopSessionSheets.kt | 52 → 0 | f84115926 | desktop49-session-sheets（37 步，计算耗时和首字、打开子代理并返回、会话提醒、压缩和分支），75 个电脑单测，真实 dsh-bridge 回环 TLS | 实插件已测分支、/compact、空子代理列表及导出取数。系统文档保存、跨设备提醒与锁屏尚需真机。 |
