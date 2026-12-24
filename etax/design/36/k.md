
### K1 调试版动效陈列室与逐帧导出 — 部分

- 提交 [a1b9749](https://github.com/Lmin2419/eta-background/commit/a1b9749882ab75bbb615f00870b034e699661f08)
- 只在 debug 注册独立入口，按压与正式版共用 pressSurface。每格可拖进度、调阻尼和刚度、1/2 和 1/5 倍速、往返、重播。沿用 PressDownStiffness 1500，短按不用等待。
- 新增 testDebug 的 MotionStudioTest，按场景与明暗各输出 12 帧拼图到 eta-stage3/motion，同时检查外层组合和测量次数。构建环境首次下载依赖，定向执行待核对。测试目录用于隔离正式构建，无跨线修改。
- 留给合并和真机看：安装调试版打开第二个图标，检查拖动、慢放、切后台停止。后续各包逐步登记场景。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fk) 以最后一轮实际结果为准，取消的轮次不算通过。
