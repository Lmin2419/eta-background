# 15 · 界面大升级：换成 Miuix 玻璃，去掉 COUI

2026-11-30 用户确定：跟上游 4.0（Mangi-11/eta v4.0.0，c2ee7813「移除 COUI，统一 Miuix」）走，全 App 换成 Miuix 0.9.5 的液态玻璃组件，
分 0–4 期做完，同时修上游 1a36a162 那个闪退。与 06、07、14 号方案冲突时以本文为准。

## 0. 已定的事（不要改）

- **只要液态玻璃**：Miuix `miuix-glass` / `miuix-material`（折射、边缘高光、按需模糊背后页面）。COUI 17 磨砂、COUI 材质模糊不再加回。
- **弹窗是居中小框**：`GlassDialog(largeScreen = true)`，手机上也居中、缩放淡入；不用 `GlassBottomSheet` 半屏面板（上游用的那个）。
  调用处的 `EtaSheet` / `EtaWindowDialog` / `EtaOverlayDialog` / `EtaCouiDialog` 名字不变，全 App 一起换。
- **一个页面一个采样源，按需录**：没有弹层、菜单在用时不录整页（2026111642 的 `demandPageRecording` 规则保留）。
- **调用处少动**：先换 `ui/components/coui/*` 这一层封装的内部实现，页面代码只在必须时改。
- **不整体 rebase 到上游 4.0**：上游这次重排了目录（package 边界、AppContainer 等），我们的电脑会话、电源键、后台屏引擎改动太大。只挑着拿。
- 本机测试（Robolectric）没有着色器：`EtaCouiSupport.shaders == false` 时玻璃组件拿到的 `backdrop` 是 `null`，退回实色面板，组件照常画。

## 闪退修复（先做，已完成）

上游 1a36a162：Gemini 搜索建议用系统 WebView 画在液态玻璃的离屏层（layerBackdrop）里，触发 Vulkan SIGTRAP 闪退。我们也有液态玻璃和这个 WebView。

- 去掉整条搜索建议链路（`SearchSuggestionsView`、`SearchSuggestionsPayload`、IPC 事件、预算）。
- 正文不再插 `[[1]]` 角标；Gemini、OpenAI 托管搜索和本地 `fetch_url` / `web_search` 的来源合并去重，挂在 `AssistantBlockEnd.sources`。
- 回答末尾「来源 · N」小标签，点开是居中小框（`EtaSheet`），每条点开用浏览器打开。
- 数据库 30 → 31：`conversation_messages.sources_json`。

## 第 0 期 · 地基

| 项 | 做法 | 验收 |
| --- | --- | --- |
| 依赖 | `miuix` 0.9.4 → 0.9.5-rc01；加 `miuix-glass`、`miuix-glass-icons`、`miuix-material` | 编译通过；`isRuntimeShaderSupported` 改从 `miuix.kmp.material` 引入 |
| 玻璃令牌 | 新文件 `ui/components/glass/EtaGlassTokens.kt`：弹窗、菜单、按钮、输入框的圆角、宽度上限、背后录制的底色，全 App 只从这里取 | 页面里不再出现散落的玻璃圆角/透明度数字 |
| 采样源 | `EtaCouiOverlayRoot` 改成 Miuix `LayerBackdrop`，仍按需录；`currentEtaGlassBackdrop()` 给弹窗、菜单取用；登记到渲染诊断 | 没有弹层时「渲染诊断」里该源不在录 |
| 卡顿基准 | 渲染诊断加「近 10 秒掉帧」读数（`FrameMetrics` 统计 >16.6ms / >33ms 帧），17 Max 上换装前后各记一次 | 设置 › 渲染诊断能看到数字 |

## 第 1 期 · 换组件（全 App 外观变化在这一期）

| 封装 | 换成 | 备注 |
| --- | --- | --- |
| `EtaCouiDialog`（所有对话框、`EtaSheet` 小框） | `GlassDialog(largeScreen = true)` + `GlassDialogButton` 按钮行 | `MiuixDialogActions` 声明的「取消 / 确定」照旧变成底部按钮；危险操作用 `GlassDialogButtonRole` 警示色 |
| `EtaCouiInputDialog` | `GlassDialog` + `GlassTextField`（打开时聚焦）+ 按钮行 | 错误提示用警示色小字 |
| `EtaCouiMenu` / `EtaContextMenu` | 根上的菜单层改画 `GlassPopup`，每项 `GlassPopupItem` | 锚点仍是 `etaMenuAnchor`；按住滑动选中这一 COUI 特性去掉 |
| `EtaCouiSwitch` | Miuix `Switch` | 打开时轨道颜色不变（正文色） |
| `EtaCouiSheet` | 删除（没有调用处） | |
| 对话页顶栏按钮、输入框、侧栏底部栏（`EtaFloatingSurface`、`EtaCouiButton`） | `Modifier.glassPanel` / `GlassIconButton` | 原来 thirdparty/coui 的流体材质、聚光、轮廓光退役 |
| 侧栏搜索框（thirdparty/coui/search） | `GlassTextField` 做的搜索框 | |
| 设置类页面骨架（`EtaCouiPage`） | Miuix `Scaffold` + 现有顶栏 | 去掉 COUI Scaffold 与 COUI 主题 |

## 第 2 期 · 换页面

- 设置首页按上游 c88bbad1 分组，加上胖小胖自己的「后台执行」，共 9 组：
  模型（服务商、默认深度思考、思考强度、模型预设）/ 对话与记忆（上下文压缩、对话标题、记忆）/
  扩展（Skills、MCP、Subagent、角色、定时任务、电脑）/ 工具（工具列表、联网、生图、设备、终端、Linux 环境）/
  后台执行 / 通用（外观、语音、语言、触感、数据备份；原「数据」组并入）/ 系统助手（含长按电源键）/ 权限与增强 / 关于。
  所有设置项保留，只换位置（`SettingsReorganizationTest` 逐项检查）。
- 侧栏、对话页顶栏图标换 `MiuixIcons.Glass`（有对应图标的才换；终端、浏览器暂无对应，保持线条图标）。
  玻璃图标视口四周留了安全边距，尺寸比原来的线条图标大 4dp（`GlassIconSize` = 26dp），看起来一样大。
- **字体统一（用户追加，参考上游）**：全 App 只用系统无衬线体（小米上是 MiSans），去掉问候语、页面大标题、
  对话框标题、Markdown 一二级标题的衬线体（宋体），标题字重 SemiBold；`EtaTheme.type` 的字号对齐 Miuix 的
  `textStyles`（标题 32/24/20、标题行 17、正文 16、说明 14、脚注 13/11），两套名字指向同一套字号；代码仍用 JetBrains Mono。
  胶囊按钮与 `EtaButton` 其他样式同一字号（以前切到加载中时宽度会跳 3px）。

## 第 3 期 · 打磨

- 页面切换、弹窗、菜单统一用 Miuix 的动效（`GlassMotion`），去掉我们自己叠的第二套弹簧。
- 深色、大字体（1.3×）、横屏/宽屏各截一组图检查。

## 第 4 期 · 清理与交付

- 删除 COUI 2.1.0 依赖（`coui-kmp-ui`、`coui-kmp-blur`）和 `thirdparty/coui`（MPL-2.0 代码一起退役，NOTICE 保留说明）。
- 全量单测、lint；真机模式截图（`device-mode-screens`）先看再出包。
- 版本号、`etax/README.md`、根 `README.md`。

## 执行守则

1. 每期编译 + 相关单测；最后一期全量单测 + lint。
2. 不改业务逻辑、运行时、引擎；只动界面层。
3. 新的整页采样源必须 `trackRenderSource` 登记、必须按需录。
4. 截图对照：浅色、深色、简体中文；弹层截图用 `deviceMode = false`。
