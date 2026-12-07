# 开发约定

- **Codex 接手（2026-12-01）先读 [`etax/design/18-codex-handoff.md`](etax/design/18-codex-handoff.md)**：第 0 节是不能碰的规矩（配对码 / 令牌不进仓库、不关 TLS、不暴露 17788 / 7788、玻璃与小框弹窗、三语），第 1 节是分支、构建、CI 和测试踩过的坑，第 3 节是按顺序领的任务包。2026111643–1657 已合进 `main`（2026-12-01），从 `main` 开始。
- **界面主题（2026120301 起）按 [`etax/design/19-theme-layouts.md`](etax/design/19-theme-layouts.md)**：四套主题既换颜色也换布局，但骨架统一——手机导航都在底部、首页顶行按钮顺序固定、首页只有「首页 → 全部对话」两层、对话页连续显示不分页、「我」的顺序一样；主题只能在第 2 节表里列的地方变化。省钱模式已下线，不要加回。浅色页面底保持纯白（用户决定）。
- `main` 即最新版本。新工作直接基于 `main`，不要再从 `etax-340-step1-foundation` 等旧集成分支开始。
- 底座是上游 v3.3.5，**按功能选择性合入**上游 3.4.x（三方合并：上游改动前后 + 我们的文件；冲突时保留我们的界面与后台引擎，只取上游逻辑）。不整体跟进上游的 COUI 主题与自带虚拟屏。只做必要修改，不重构上游代码。
- 例外：**UI 改版**已确定全 App 换装，按 `etax/design/`（先读 `README.md`，再按 `04-implementation-plan.md` 分阶段执行）改界面层，可以改上游的界面代码；业务逻辑、运行时、引擎仍按上一条只做必要修改。一个阶段一次提交、一次发版。
- **下一版（阶段 13–16）按 `etax/design/05-liquid-glass-v2.md` 执行**：先读它的第 0 节。玻璃只用于浮在内容上面的控件，内容层保持实色。
- **15 号方案（2026111645 起，用户要求，跟上游 4.0）**：界面只用 **Miuix 0.9.5 液态玻璃**（`miuix-glass` / `miuix-material`），COUI 2.1.0 和 `thirdparty/coui` 已删掉，不要再加回；方案见 `etax/design/15-miuix-glass.md`。封装层名字沿用 `ui/components/coui/EtaCoui*`，调用处不变：弹层宿主 `EtaCouiOverlayRoot`（根上的 Miuix Scaffold，放在 `AgentAppTheme`）；对话框 `EtaCouiDialog` = `GlassDialog(largeScreen = true)`，**`EtaSheet` / `EtaWindowDialog` 都是居中小框，不是贴底半窗——用户明确要小框**；输入对话框 `EtaCouiInputDialog`；菜单 `EtaCouiMenu`（`GlassPopup`，调用处不放布局节点，锚点 `etaMenuAnchor`）；二级页骨架 `EtaCouiPage`（`GlassTopAppBar`）；浮动玻璃控件 `EtaFloatingSurface`（`glassPanel`），采样源 `rememberEtaBackdrop` / `Modifier.etaBackdrop`（Miuix `LayerBackdrop`）。COUI 17 磨砂于 2026111642 去掉，不要再加回。整页采样源**按需录制**：弹窗、菜单经 `EtaDemandSceneBackdrop` 取样（只有在取用时才录），其他整页模糊消费者挂 `demandPageRecording`；新增采样源要用 `trackRenderSource` 登记。本机测试（Robolectric）画不了 Miuix 的圆角遮罩、玻璃按钮遮罩和阴影着色器：`EtaCouiSupport.liquidControls` 为假时退回普通按钮、实色面板（`LocalSquircleEnabled` 在 `AgentAppTheme` 里按它关掉）；涉及玻璃的改动看真机模式截图（`DeviceModeScreens`、`CouiOverlaysDeviceModeTest`，CI 产物 `device-mode-screens`），出包前先看截图。字体只用系统无衬线体（不用衬线体），`EtaTheme.type` 字号对齐 Miuix `textStyles`。按下标取 `measurables` 的自定义布局，每个子项各包一层容器。
- **后台执行提速**：`etax/design/11-background-speed-plan.md`（接手 10 号第四、五期：后台动作后自动回看、只核对目标元素、少走弯路、系统提示瘦身、文件工具提速；先读第 0、2 节和执行守则，每期一个版本）。
- **本地小模型快手层（2026120703 起）**：`etax/design/22-local-fast-layer.md`（后台常规小步交给手机本地小模型做选择题，没把握交回大模型；录制和回放只在本机、默认关；先读第 0、2 节和执行守则，每期一个版本）。
- **底层 Agent 执行的计划**：`etax/design/10-agent-execution-plan.md`（交卷前自检、工具报错讲人话、只读查询并行、界面操作少几轮、系统提示瘦身；先读第 0–2 节和执行守则，每期一个版本）。
- **界面优化计划**：`etax/design/09-optimization-plan.md`（2026111603 之后的优化方案：不要做的事、分期、每项的做法与验收；最后一节是执行守则，动手前先读；界面示意见文件开头的方案页面链接）。
- 发版：提高 `app/build.gradle.kts` 的 `versionCode`（`yyyyMMdd` + 两位序号）；改动引擎时同步 `etax/engine/src/VDrive.java` 的 `BUILD`；在 `etax/README.md` 顶部「版本更新记录」和根目录 `README.md`「最新测试版本」写更新说明。推送到 `main` 后 CI 自动签名并发布 GitHub Release。
- 构建与测试流程见 `.github/RELEASING.md`。
