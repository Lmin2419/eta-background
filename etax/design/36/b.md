
### B1 仅在充电空闲时回收无所属任务分块 — 部分

- 提交 [dc8f616](https://github.com/Lmin2419/eta-background/commit/dc8f6165afac3e4a609658ba0fff46beb898aa81)
- 已导入归档在 AgentAppState 等保存成功后即删除，未导入和未确认结果不设年龄淘汰。新增 JobScheduler，每次扫 32 行，400ms 软预算，取消后停，SQL 原子复查三个运行表，仅回收孤儿。Manifest 注册 JobService，安全模式不调度。
- 盘点：任务证据单文档 2MiB，生图下载 32MiB/批产物 48MiB，终端单次日志读取 64KiB，诊断摘要 20 条，启动记录 10 条，WebView 缓存由系统管理。单次限制不能当成总量，用户可见文件均不按空间删。
- 新增 ChunkMaintenanceTest，待 Gradle。未完成 5000 项 2GB、64MiB 峰值验证，删除释放的 SQLite 页供重用，不主动 VACUUM。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fb) 以最后一轮实际结果为准，取消的轮次不算通过。
