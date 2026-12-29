# 任务和定时

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| ScheduledTaskEditorScreen.kt | 46 → 0 | 8e1c1b3a4（共用日期时间控件基于电脑线 a6ae62719，合入 d93ab8cf0） | task49-preset-editor、task49-wifi-editor、task48-weekly、task48-switch-model、task48-cancel-invalid-reopen、task45-scheduled | 仅前台订阅 Wi-Fi 新连接，系统通知订阅需 system_basic，手机操作和后台虚拟屏按约定排除。基础字号 411vp 截图按系统栏差值比对，任务名和指令位置误差 1.5vp。待真机网络切换、通知权限和锁屏。 |
| ScheduledTaskDetailScreen.kt | 25 → 0 | 255f059cc | task49-run-archive（44 步，试跑、点开归档继续聊天、再进历史、取消与确认删除）、task45-scheduled | 前台运行；系统不支持的设备操作项不显示。真机归档和实时长回复待复核。 |
| ScheduledTaskUiFormatting.kt | 17 → 0 | 255f059cc | 同一时间线的来源、完成、耗时和时间格式；scheduleDelivery49 的状态、清除和取消竞态 | 已接入任务详情，未单独移植无入口的辅助页。 |
| ScheduledTasksScreen.kt | 14 → 0 | e9856dd95（复用 70b88c262 的收紧标题，合入 faef80291） | task49-health 从首页进出、点击通知修复、预设保存和状态汇总，46 个任务测试通过。411vp 安卓首个预设 y=344.5，高 84；扣除系统栏后鸿蒙 y=289，高 84。 | 电量豁免和精确闹钟是 Android 专用授权，鸿蒙显示通知授权状态。通知系统跳转还需真机验证。 |
| TaskEvidenceStorageScreen.kt | 20 → 0 | 327d3a187（崩溃与启动记录来自 70b88c262） | task49-storage 和 task49-storage-dark 共 53 步，19 个专项测试。安卓 storage-cleanup-light 扣系统栏后分组 y=189、高 368，鸿蒙 y=189、高 367.5。 | 真机文件、通知及持久化失败仍待复核。任务证据只处理应用私有副本，待完成卡片接入。 |
