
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
