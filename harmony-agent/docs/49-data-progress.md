# 49 备份和诊断

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| screens/backup/ExternalChatPreviewSheet.kt | 11→0 | 7ef5c2e13 | data49-external-chat、data48-import-check-in-app | 安卓 14 段示例、取消第三段，亮色 411×896dp 下 24 项偏差均在 2dp 内。真实系统选文件和冷启动待验；SQLite 重开和重复导入由单测覆盖 |
| screens/backup/DataBackupScreen.kt | 5→0（含说明改写 1） | 本行所在提交 | data48-backup-in-app | 确认导入后进入权限页、返回、重开原对话已过。安装版文件选择器走取消，仍需外部文件验收 |
