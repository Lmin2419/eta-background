# 41 · 鸿蒙原生版：对齐安卓、多线并行（给 dot）

> 用户 2026-12-26 拍板两件事：**太慢了，要多线程一起做**；**页面和功能全部对齐安卓原版**。
> 40 号工单里的规矩、80 条清单、第 7 节交付要求照旧。和 40 号或进度文件说法不同的地方，以这份为准。

> 2026-12-27 起先看 [43-ALL-ITEMS.md](43-ALL-ITEMS.md)：80 条现状、怎么把页面接进应用、什么时候交回。

## 1. 现在到哪了（核对到 `3c4c49f0`，2026-12-26 13:55 UTC）

| | 数字 |
| --- | --- |
| 模拟器走通 | **1 / 80**（只有 A9），★ 1 / 33 |
| 进度表里还没动过 | **49 条**：C 全部 12 条、E 全部 8 条、F 全部 12 条、G 全部 4 条，B、D、I 和 A 共 13 条 |
| 已推的分支 | 65 条，三个多小时 106 个提交，其中 77 个带 `[skip ci]` |
| 总分支最近 11 次云端检查 | 全部失败 |

慢的原因，按影响排：

1. **做的不是安卓那些页面。** 自己另做了「角色资料库」「备份体检」「本机诊断」「主题项目」等简化页，和安卓的样子、功能都对不上，做得再多也不能勾清单。设置还是一层长列表（I1 写着「代码写完」，不对，退回「没做」）；底栏默认应是 **对话、项目、电脑、任务**，现在把「电脑」换成了「成品库」。
2. **只有一条验收通道。** 模拟器任务只会跑固定三轮聊天加一个改名场景。改名卡在「控件树里那一行的 `longClick` 不是 true」，从 13:12 起为它推了三个提交，后面 79 条都在等。
3. **子分支没有云端检查。** 只有合进总分支才编译、才跑界面，错误都堆在总分支上一个一个修。
4. **所有人都要改同几个文件**：`AgentAppShell.ets`、`controller.ts`、`SettingsScreen.ets`、`conversations.ts`，只能排队合。
5. 界面预览 43 个场景排成一队跑，每次 10 分钟。
6. 进度文件每次写几百字的过程，花时间，也没人看。

## 2. 对齐安卓：什么叫「一样」

- **代码参照**：`bc97071646536047e93e2c1f2ca8a19f68e89816`，只读。界面在 `app/src/main/kotlin/io/github/mangi/eta/ui/`，逻辑在 `agent/`、`data/`。
- **截图参照**：不用自己生成，安卓的云端已经有 530 张逐页截图：
  `gh api repos/lmin2419/eta-background/actions/artifacts/17910641250/zip > android.zip`（到 2027-01-25）。`page-<页面名>.png` 是每一页；`-light`、`-dark`、`-font200`、`-cover`、`-unfolded` 是浅色、深色、大字、外屏、展开。只作对照，不进仓库。截图里有的是英文界面，中文文案看资源文件。
- 每一页都照安卓的 Kotlin 源文件翻译：**有哪些区块、顺序、按钮、菜单、空状态、报错、确认框，全部照搬**。文案只从安卓的字符串资源来，缺的改 `scripts/port-eta-pang.py` 补，不自己写句子。
- **不许自己发明页面和文案。** 「仅在本机保存、不会发给模型」这类说明全部删掉；功能没做完就继续做，不拿一句说明代替。
- 自己另做的页面换成安卓的真页面，能用的数据逻辑留下，界面重写：

| 现在的 | 换成安卓的 |
| --- | --- |
| `PangLocalRoleScreen` | `ui/screens/characters/` 整组 |
| `PangProjectsScreen` | `ui/app/hub/ProjectsHubTab.kt`、`ui/screens/projects/` |
| `PangGalleryScreen` | `ui/library/LibraryScreen.kt`、`ui/screens/imagegen/ImageGenGalleryScreen.kt` |
| `PangTaskCenter` | `ui/screens/tasks/TasksScreen.kt` |
| `PangUsageScreen` | `ui/screens/usage/UsageScreen.kt` |
| `PangBackupInventoryScreen`、`LocalConversationImportScreen` | `ui/screens/backup/` 整组 |
| `PangLocalDiagnosticsScreen`、`DiagnosticsPage` | `ui/LocalDiagnosticsScreen.kt` |
| `SettingsScreen` 一层长列表 | `ui/app/hub/SettingsHome.kt`、`ui/SettingsCategory.kt`（9 个分类，两层）、`ui/app/hub/SettingsSearch.kt` |
| `ui/foundation/` 里的旧壳和旧页面 | 没人用了就删 |

- **只有系统不给的可以不做**，对应的行直接不出现，其他行的分组、顺序、文案不变：Linux 环境、终端、Linux 文件、共享文件夹、系统增强（Root、Xposed、Shizuku）、灵动岛和摄像头校正、长按电源键和默认助手、圈选、应用内更新。**除此之外要少做任何一页，先问用户。**
- 「试一试」和「手机操作」两页安卓没有，是试验用的，由 Claude 在 1.0.0 之前收进「权限与安全」里的鸿蒙连接卡（`HarmonyLinkCard.kt`），别人不用管。

## 3. 起点（2026-12-27 更新）

`harmony/pang` 和九条 `harmony/pang-41-*` 分支的成果已经全部合进 `origin/harmony/pang-claude`，冲突都解完了，编译、ArkTS、资源、单测都过。这些分支都是它的前身，**直接快进到它就能接着做**，不用再各自合一遍。

合的时候顺带修好的：

- `ModelPresetsScreen`、`CompletedTaskList` 里名叫 `enabled` 的 `@Prop` 让真的安装包编不出来，已改名，并加了检查；
- 两层设置里丢掉的四个入口（手机操作、试一试、导出运行诊断、源代码）补回来了；
- 首页右上角「搜索」在真的安装包里会变成「⋯」；发出消息、打开侧栏后键盘不收；选中的本地图片打不开。原因写在 `AGENTS.md` 的「真的安装包里才看得出」那几条，写新页面时照着避开。

`tests/ui` 里带 `"only": "device"` 或 `"only": "preview"` 的步骤，是真的安装包和预览本来就不同的地方，各写各的断言，不是跳过测试。

`pang_native_*` 那 16 个图标是同一件事的临时办法，源图标已经修好，改回用原来的名字后删掉重复的。

## 4. 分工：10 条线同时开

**一条线一个子代理、一个 worktree、一个分支 `harmony/pang-41-<线>`。** 一条线从头管到尾：页面、逻辑、单测、模拟器场景、和安卓比图都是它自己做完，不再拆成「写一个小函数就推一个分支」。能同时开几个就开几个；开不满 10 个时，按表里的顺序先开前面的，做完一条马上接下一条。**各线从第一分钟就开工，不等底座。**

| 线 | 清单 | 安卓源文件（`ui/` 下，另写的除外） | 对照截图 |
| --- | --- | --- | --- |
| **1 底座** `base` | 第 5 节；之后专管合并和全量验收 | — | — |
| **2 外壳** `shell` | A1 I1 I2 I3 I6 I7 | `app/hub/`、`SettingsCategory*.kt`、`AppearanceSettingsScreen.kt`、`screens/permissions/` | `hub-*` `settings-*` `page-Settings*` `global-search-*` `appearance-*` `page-Onboarding` `page-Permissions` |
| **3 聊天** `chat` | A2 A3 A4 A5 A6 A7 A8 A10 A11 A12 | `components/AgentChat*`、`Chat*`、`AgentWork*`、`markdown/`、`screens/home/`、`agent/context/` | `home-*` `panel-add-*` `commands-*` `sidebar-*` |
| **4 模型** `model` | B1–B8 H6 | `pages/providers/`、`components/AgentModelPicker.kt`、`screens/settings/ModelPresetsScreen.kt`、`screens/usage/`、`agent/model/` | `page-ModelProvider*` `page-CommunityCatalog*` `page-ModelPresets` `panel-model-*` `page-Usage` |
| **5 电脑** `desktop` | E1–E8 | `screens/desktop/`、`agent/remote/`、`dsh-bridge/PROTOCOL.md` | `page-Desktop*` `desktop-*` |
| **6 工具** `tools` | F1–F6 F12 | `screens/tools/` `screens/browser/` `screens/mcp/` `screens/skills/` `screens/subagent/` `screens/terminal/WorkspaceScreen.kt`、`agent/{web,browser,mcp,skill,subagent}/` | `page-Tools` `page-WebToolsSettings` `page-Browser` `page-Mcp*` `mcp-oauth-*` `page-Skills` `page-Subagents` `page-Workspace` |
| **7 任务** `tasks` | D1 D2 D5 D6 F9 F10 F11 I8 I9 | `screens/tasks/TasksScreen.kt`、`screens/scheduled/`、`notifications/`、`widget/`、`agent/scheduler/` | `page-Tasks` `page-Scheduled*` `capsule-*` `notification-*` `37-widget-*` |
| **8 项目记忆角色** `library` | A13 A14 A15 | `app/hub/ProjectsHubTab.kt`、`screens/projects/`、`screens/memory/`、`screens/characters/`、`agent/{memory,roleplay,project}/` | `hub-projects-*` `page-Memory` `page-Character*` `role-*` |
| **9 成品和数据** `data` | H1–H5 I5 | `artifact/` `export/` `library/` `screens/backup/` `SafeModeScreen.kt` `LocalDiagnosticsScreen.kt`、`data/` | `page-DataBackup` `backup-*` `external-chat-*` `library39-search` `safe-mode-*` `page-LocalDiagnostics` |
| **10 语音画图文件** `media` | G1–G4 F7 F8 | `voice/` `screens/imagegen/`、`agent/{voice,imagegen,document}/` | `page-Speech*` `voice-entry-*` `page-ImageGen*` |
| **Claude**（dot 不做） | C1–C12 D3 D4 I4 | `screens/safety/`、`screens/tasks/CommonTasksScreen.kt`、`TaskEvidenceStorageScreen.kt`、`agent/{operate,device,phone,safety}/` | `page-ActionSafety` `page-ActionTimeline` `page-CommonTasks` `page-EvidenceStorage` |

A9 已走通，各线别弄坏它。每条线内**先做 ★，再做其他**；都写到「等 Claude 合手机操作」的地方时，先接好接口，不要停。

### 谁能改哪些文件

- 每条线的新代码放自己的文件夹：`core/pang/<线>/`、`platform/pang/<线>/`、`ui/pang/<线>/`、`tests/pang/<线>/`、`tests/device/<线>/`。照安卓的分文件方式写，不往 `controller.ts` 里加。
- 公共文件只有**底座线**能改：`AgentAppShell.ets`、`controller.ts`、`EntryAbility.ets`、`module.json5`、`build-profile.json5`、云端脚本、`PANG_PROGRESS.md`。`SettingsScreen.ets` 和主页只有**外壳线**能改；`conversations.ts` 和会话存储只有**聊天线**能改；`ui/eta/components/` 里的公共控件只有**外壳线**能改。
- 别的线要动这些，写成一句话发给对应的线，它当场改完推上去。

## 5. 底座线：先做这四件，做完一件推一件

1. **拆路由。** 把安卓 `navigation/AppRoute.kt` 里除第 2 节「系统不给的」以外的页面一次全登记好，每条线一个路由文件，`AgentAppShell` 只按线分派。这样 10 条线加页面都不用再碰它。没做完的页面不显示入口。
2. **子分支也要有云端检查。** `harmony/pang-41-*` 每次推送都跑：编译、ArkTS、资源、单测，和**自己那条线**的界面与模拟器场景；同一分支来了新提交就取消旧的。总分支跑全部。以后不用 `[skip ci]`，只改文档的除外。
3. **模拟器并行。** 安装包只编一次，存成附件；每条线一个任务，各开一台模拟器，跑 `tests/device/<线>/`。直接用 `scripts/pang-ci/` 里的 `trial-build.sh`、`trial-emulator.sh`、`trial-drive.py`：找控件、点、滑、输入、截图、每步留结果的函数都有，已经在真的安装包上跑通。把公用函数抽成一个文件，每个场景只写「点什么、应该看到什么」。
   - 找一行用**文字所在的位置**，长按就按那个坐标。不要去判断 `longClick` 这类属性，它不代表能不能长按。
   - 假模型服务、假搜索、假 MCP、真的 `dsh-bridge` 都跑在模拟器旁边的宿主上，模拟器里连过去。不再为测试往应用里编假数据。
4. **界面预览分 5 份同时跑。** 预览器自己崩了重跑一次可以，断言失败不能靠重跑。

另外写一个比图脚本：同一页的安卓截图和鸿蒙截图左右拼一张，放进附件。外壳线先用它过一遍首页、侧栏、设置。

## 6. 怎么算做完，怎么合

一条功能要同时满足：
1. 真的安装包在模拟器里从头点到尾，结果是对的（不是「页面打开了」）；
2. 和安卓同一页的截图并排看过，区块、顺序、文案一致，没有跳、闪、错位；
3. 浅色、深色、大字、外屏都看过；
4. 安卓对应的单测一起搬过来并通过。

合并：
- 每条线**做完一条功能就合一次**，不攒到最后；自己分支的检查过了才合。底座线负责合，合完总分支必须是绿的。红了先修红的，修不好就退回那一次合并，别的线不停。
- **同一个测试步骤失败两次，就换一种测法**；同一件事三次过不去，写一句原因，换下一条。不要为一个测试问题让整条线停下来。
- 不删、不跳过、不放宽测试；断言真的过时了，改完写一句为什么。

进度文件只留这些，每次合并更新，**每条最多一行**，不写过程：
- 第一行：`走通 N / 80，★ N / 33，和安卓比过图的页面 N / 总数`
- 80 条的表：状态 + 云端运行编号 + 场景名
- 每条线一行：正在做什么、卡在什么

## 7. 先后

| 到哪 | 要有什么 |
| --- | --- |
| **先交** | 第 5 节四件做完；外壳换成安卓的（首页、侧栏、底栏、两层设置），用户一打开就看得出是 PANG |
| **0.10.0** | 33 条 ★ 全部走通（C 组和 D4 由 Claude 交），按 40 号第 7 节交付 |
| **1.0.0** | 至少 72 条走通，安卓有的页面全部比过图 |

中间不用停下来等用户。每多走通 10 条，给用户一段话：走通几条、新增了什么、卡在哪，附比图。

安全规矩不变：只推 `harmony/pang` 和 `harmony/pang-*`；密钥、配对码、真实地址不进仓库；不关证书校验；不放宽付款、发送、删除的确认；基础包不加 `USE_FLOAT_BALL`。
