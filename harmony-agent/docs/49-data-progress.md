# 49 备份和诊断

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| screens/backup/ExternalChatPreviewSheet.kt | 11→0 | 7ef5c2e13 | data49-external-chat、data48-import-check-in-app | 安卓 14 段示例、取消第三段，亮色 411×896dp 下 24 项偏差均在 2dp 内。真实系统选文件和冷启动待验；SQLite 重开和重复导入由单测覆盖 |
| screens/backup/DataBackupScreen.kt | 5→0（含说明改写 1） | 1ec363cdf | data48-backup-in-app | 确认导入后进入权限页、返回、重开原对话已过。安装版文件选择器走取消，仍需外部文件验收 |
| LocalDiagnosticsScreen.kt、EngineSmokeReportPreference.kt | 20→0（含鸿蒙退出来源说明 1） | 70b88c262 | data49-diagnostics、34、53 | 23 处高度和中心误差 ≤2dp。保留 10 次启动和 30 条脱敏异常，最近 5 次作图。保留原报告在顶栏。未获系统事件时只显示上次退出类别，不猜异常时间。安装版文件选择、真实退出事件和启动计时仍待验 |
| screens/usage/UsageScreen.kt | 7→0 | 753dc1d79 | data49-usage、data49-usage-gallery、model48-usage-history | 首页设提醒、取消、重开和关闭，写失败保留旧值，重试成功。按运行编号记账，删聊天不抹去已记用量。安卓英文 7 天样例 39 项位置和高度误差 ≤2dp。系统真机跨日提醒待验 |
| components/EtaRenderDiagnostics.kt | 2→0 | aa2b7f244 | data49-render | 30 步含无信号重试、复制报告、返回重开、关掉后注销。API 20 只量 ArkUI 帧回调到 willDraw 的用时，报告明确不含 GPU，采样源只计实际模糊顶栏。Linux 观察器无帧，预览入口用固定回调测 60Hz、3 帧、超时 1、均值 12.0ms。正式回调与剪贴板待真机验 |
| app/AgentAppState.kt:392–434（只计备份与追加） | 3→0 | 342c229c8 | data49-external-chat 75 步、data48-backup-in-app 91 步，含失败重试、导入和重开。58 个定向单测通过 | 鸿蒙对话和分身运行状态由本进程持有。整库替换和追加期间拒绝旧文档的新写入，提交或失败后解锁。其余 AgentAppState 由各功能线跟进。 |
| artifact/ChartPreview.kt、ChartPlot.kt | 2→0 | 5192a45cd | data49-chart 43 步，原 59-pang41-existing-gallery-grid 72 步，18 个定向单测 | 成品库用原负值、正值、零值示例。按安卓绘图算法实现分桶、坐标、点选和表格。聊天成品卡复用入口随 ArtifactCard.kt 继续做，环图与折线目前仅单测几何。 |
| artifact/ArtifactCard.kt、ArtifactHistory.kt | 2→0 | 7947ff5ad | data49-revisions 48 步，47-pang-web-artifact 和 47-pang-svg-artifact 各 17 步，data49-chart 43 步，25 项定向单测 | 连发两次后切版 57→24→57，打开旧版、表格、查看旧源码，切出对话再打开仍是两版。多文件、不同标题、未完成回复不归组。单测含边界和错误。导出及图表截图对齐另接。 |
| artifact/ArtifactExport.kt、WebArtifactBar.kt | 1→0 | 25fbf3ab0 | data49-artifact-gallery 四组各 28 步、原网页和 SVG 各 17 步、data49-revisions 48 步、20 项单测 | 只保存当前版本，图表导出 PNG，HTML、SVG、CSV、TSV 按原格式导出。预览模拟保存失败及重试。measure-artifact49.py 对比安卓 web-bar38 和 charts38 的 21 个控件，最大差 1dp。系统选择器、分享目标及图层编码仍待设备。 |
| export/LongImageGalleryActions.kt | 2→0 | 965e81616 | data49-album-save 31 步、data48-long-image-in-app 58 步、原 69-pang-long-image-output 26 步、长图及选择单测 35 项 | 按顺序逐页生成，单次系统相册授权最多 100 张，213 页跨 3 批。取消、过期、部分写入均尝试清理新建条目，拒绝清理时给出提示并防止重复保存。预览器实测写入失败和重开，成功落盘与系统删除确认待设备。 |
| export/LongImagePreviewSheet.kt | 1→0 | 本行所在提交 | data49-image-omission 54 步，选择与长图定向 43 项，重开后再次从已发图片生成并检查截图 | 只按已出现在消息里的有效图片标识计数，不读文件内容。纯图、图文、文档混合、同数量换图已测。 |
