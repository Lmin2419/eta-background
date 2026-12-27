# 45 · 接手说明（给新的 agent）

> 你是第一次接手。先读完这一份，再按需要翻 [40 号清单](https://github.com/Lmin2419/eta-background/blob/claude/deepseek-mobile-sync-j54ub0/etax/design/40-harmony-native.md)、[43 号](43-ALL-ITEMS.md)（80 条现状、接线办法、交回条件）、[44 号](44-NEXT-WAVES.md)（四块大的怎么拆）和 `AGENTS.md`（ArkUI 的坑）。
> 说法不同的地方以这份为准。

## 1. 要做成什么

**PANG 是一个安卓 AI 助手，这里在做它的鸿蒙原生版。页面和功能全部对齐安卓原版。**

- 鸿蒙工程：`harmony-agent/`（ArkTS + ArkUI，API 26）。纯逻辑放 `core/**/*.ts`，能用 Node 直接测。
- 安卓原版：提交 `bc97071` 的 `app/src/main/kotlin/io/github/mangi/eta/`，测试在 `app/src/test/`。**安卓的代码和测试就是说明书**，照着搬，不要自己发明页面或文案。
- 电脑端插件：分支 `claude/deepseek-mobile-sync-j54ub0` 的 `dsh-bridge/`，协议在里面的 `PROTOCOL.md`。只运行，不修改。

## 2. 从哪里开始

起点：`origin/harmony/pang-claude`。上一位的统一候选 `818704c` 和数据线最后一个提交都已经合进来，之前九条线不用再合。

| 已经有的 | 数 |
| --- | --- |
| 接进应用的页面 | 15 |
| 聊天里能用的工具 | **0 组** |
| 单测 | 1568 过，0 失败 |
| 装机走通的清单条目 | 1 / 80 |

上一位最后的候选在真安装包里**编译不过**（宽屏那两个列表，类型没写明），已经修好。原因是子分支的云端检查只编一部分文件。以后每合成一版，都要用第 7 节的整包编译再查一次。

起点在云端模拟器里装机跑过一轮（提交 `28e1b1e`，Claude 的分支）：**114 个场景走通 109 个**。没过的 5 个：

| 场景 | 原因 | 谁处理 |
| --- | --- | --- |
| `43-pang-known-usage` | 用量页变短了，一屏放得下，场景还要往上滑 | 你：改成先看能不能滑，后面的检查都留着 |
| `53-pang41-local-settings-entries` | 诊断报告多了「上次退出类别」，说明文字跟着改了，场景还在等旧的那句 | 你：改成现在这句 |
| `64-pang-adaptive-workspace-settings-route` | 「导入聊天记录」已经挪进「数据备份」里，场景还在外面找 | 你：改成从「数据备份」点进去 |
| `model43-preset-apply-in-app` | 换过一次模型后，马上再点模型按钮，面板没出来。没查清是产品的问题还是点得太快 | 你：先查清，是产品的问题就修产品 |
| `model43-local-failure-notices` | 装机用的假模型服务不认识这几个新的测试口令 | Claude |

## 3. 前两轮为什么慢，你要避开什么

1. **绕开了最重要的几块。** 电脑连接、聊天工具、合并三件事一直被当成「整机控制」而停下。实际是这样：
   - **电脑连接**：PANG 里的一个客户端页面。用户在自己的电脑上装了插件，用配对码连上，看自己的对话、发消息、点批准。开发时只连你自己在本机起的测试服务，不碰任何真的电脑。
   - **聊天工具**：应用里的函数。用户问天气，模型说要搜索，应用去搜，把结果给模型。只读的直接做，会改东西的先弹窗问用户。开发时用假模型加本机假服务。
   - **推送 `harmony/pang`**：云端会在模拟器里装上本应用，和假模型聊三轮，再重开看记录在不在。没有真手机，也不碰别的应用。
   - **真正操作手机的那组**（C1–C12、D3、D4、I4）归 Claude，不在你的范围。
2. **时间花在小地方。** 公式间距、弹窗高度、位图像素改了几十次。这些放到最后。
3. **一条线一条线分着做，不合。** 公共文件改不到一起，也没有能装的包。

如果你自己的规则不允许做其中某一步，写清楚是哪一步，跳过它做下一条。**不要做一个没有功能的空页面来代替。**

## 4. 第一步：让聊天用上第一批工具

这一步最先做，做完就能证明路是通的。**代码大多已经有了，只差接上：**

| 工具 | 已有的代码 | 还差 |
| --- | --- | --- |
| 读网页 | `core/webTools.ts` 的 `WebTools`、`WEB_TOOLS` 里的 `web_fetch` | 接上 |
| 联网搜索 | 同一个类的 `web_search`，但要用户自己填搜索服务地址 | 照安卓 `agent/web/BuiltInWebSearch`、`BingWebSearch`、`AgentWebTools` 搬，不填地址也能搜 |
| 设备状态、日历 | `core/systemTools.ts`、`platform/SystemPort.ets` | 接上；写日历前弹窗确认 |
| 工作区文件 | `core/workspace.ts`、`platform/WorkspaceStore.ets` | 接上；写和删之前确认 |
| MCP | `core/mcp.ts` 的 `McpClient`、`platform/McpTransport.ets`，服务器配置页已在应用里 | 把启用的服务器接上 |

接的地方只有一个：`platform/FoundationHost.ets` 里的 `FoundationDependencies`，加一项 `chatTools`：

```ts
chatTools:(conversationId:string)=>combineChatTools([
  {definitions:WEB_TOOLS,device:new WebTools(new HarmonyHttpTransport())},
  // 其他几组照样往后加
])
```

搜索没搬好之前，先从 `WEB_TOOLS` 里去掉 `web_search`，不要让模型调一个必定失败的工具。合并、执行、结果送回、步骤保存都已经写好，看 `core/foundation/chatTools.ts` 和 `tests/pang/base/chatTools.test.ts`。模型的能力里写明不支持工具时，不要带工具。

然后做**实时步骤卡**：`FoundationRunProjection` 现在只处理正文和思考，加上工具开始、完成、失败，画面照安卓 `ui/components/AgentWorkProcess.kt`、`AgentWorkSteps.kt`。

做到什么算完：在应用里问一句 → 看到「正在搜索」 → 看到结果卡 → 看到回答 → 重开后步骤还在。四种协议各跑一次。

## 5. 接着做，按这个顺序

每一项都要**从首页点得进去、能用、重开还在**，做完一项合一项。

1. **电脑**（E1–E5）。拆法见 44 号 4.1。先让协议在 Node 里对着本机的 `dsh-bridge` 跑通：配对 → 列表 → 对话 → 发一句 → 流式回复 → 批准 → 断线重连。再接三个页面，底栏第三格换成「电脑」。证书只认配对码里的指纹，核对过才发令牌，不许跳过校验。
2. **附件**（A7、F7）。系统选择器里选图片、文件、拍照 → 输入框上方缩略图 → 随消息发给四种协议 → 历史里能点开。用户选了就是同意读这一个文件。现在只支持 16KB 的文本，限制改成和安卓一样。
3. **备份恢复**（H5）。用户的记录都在安卓版里，这条能把它们搬过来，很重要。按 44 号第 3 节的步骤做，样本自己按安卓格式造。
4. **系统通知**（D2）、**搜索和工具设置页**（`WebToolsSettings`、`Tools`）、**MCP 三页**。
5. **角色对话和项目说明**（A13、A15）：现在页面有了，内容没有带进对话。放进系统提示词，位置和安卓一样；四个角色子页接完。
6. **对话的几个缺口**：排队和插话（A6）、模型起标题（A10）、手动压缩（A11）、报错分清楚（B7）、社区目录（B3）。
7. **权限页和引导**（I3）、安全模式（I5）、展开双栏接进正式入口（I7）。
8. **技能**（F4）启用后随对话带上；子代理、浏览器、本机 MCP 服务。
9. **语音**（G）：先系统自带的识别和朗读，再接设置页，最后连续对话。画图（F8）、文档（F7 其余）。
10. 定时任务（D5）、提醒（F11）、桌面卡片和快捷方式（I8）、接收分享（I9）、长图保存和分享（H3）。
11. 最后才是样子：深浅色、外屏内屏、大字体、三种语言，对着安卓截图逐页修。

可以同时开的：1、2、3、4 互不相干，各给一组子代理。

## 6. 怎么干活

- 工作分支：推 `harmony/pang`，先快进到起点。子代理用 `harmony/pang-41-<线>`，做完一条就合进 `harmony/pang`，不攒。
- 加一页只改两个文件：`core/pang/base/routes/<线>.ts` 和 `ui/pang/<线>/<线>Pages.ets`，样板是 `ModelPresets`。细节在 43 号第 3 节。
- 加文案：`scripts/eta-port/pang-keys/<线>.txt`，再跑 `scripts/port-eta-pang.py`。
- 新页面换掉旧页面后，旧的删掉。只测旧页面的场景改成测新页面，步骤不能少，并记一句。
- 同一个问题试三次不过，记一行，换下一条。
- 每做完第 5 节的一项，写三行：接进了哪几页、多了哪几组工具、提交号。然后直接做下一项，不停下来等。

## 7. 检查

```bash
cd harmony-agent
npm ci && npm run check && npm test       # 单测
npm run check:ets                         # ArkTS、ArkUI
PANG_CI_ROOT=<空目录> bash scripts/pang-ci/native/build.sh   # 整包编译，编的是已提交的内容
```

界面场景：`bash scripts/ui-preview/run.sh <场景.json>`。环境怎么装看 `docs/EXECUTOR_GUIDE.md`。

界面预览有 5 条一直是红的，归 Claude 处理，不改、不跳过、也不为它们停下来：`42-pang-local-memory`、`41-library-memory-seeded-lifecycle`、`model41-context-preview`、`model41-catalog-preview`、`51-pang-queue`。上一位另外记了几条红：`43` 用量页滑动、模型大面板预设、62、提供商的深色和窄屏。这几条归你，做到那一页时一起修。

合成一版就把提交号交回来，Claude 会装进云端模拟器走一遍，把结果给你。

## 8. 不能做的

- 仓库是公开的：密钥、配对码、令牌、真实 IP、设备名、人名、诊断报告都不进仓库，测试全用编造的数据。
- 不要华为账号、证书、密码；签名配置保持为空。
- 不关证书校验，不加上报，不做绕过系统限制的事。
- 不改 `app/`、`dsh-bridge/`、`etax/`。不推 `main`，不强推，不开 PR，不发布。
- 不删、不跳过、不放宽测试。清单数字不改，没试过的不说能用。
- 操作手机那组、D3、D4、I4 不做。

## 9. 什么时候交回

第 5 节全部做完，或者剩下的每一条都只差装机看结果、真账号、用户决定、手机操作这四种。交回表一条一行：`条目 | 从哪里点进去 | 过了哪些检查 | 只剩什么`。
