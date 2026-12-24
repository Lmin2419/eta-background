
### A1 恢复 API 36 云端冷启与隔离快照 — 部分

- 提交 [7b25297](https://github.com/Lmin2419/eta-background/commit/7b25297628b2e0bf54d6ae18286e9cdc63a964b8)
- 只恢复历史烟测目录，另建独立 push 工作流。KVM 启动离线快照，复制后运行，安装后可写盘不进缓存。单次安装，5 次冷启均检查进程、前台和截图。未放宽 ABI，需查看转译。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2 按 root 和 shell 身份验六步引擎 — 部分

- 提交 [e918973](https://github.com/Lmin2419/eta-background/commit/e918973859c2d3dc90b5173d78722785c6b2749d)
- 同一离线夹具分两台独立 AVD。shell 仅用可调试测试包内部暂存，经设备本地管道交给 uid 2000，原部署配对完整。六步截图、按阶段累计的脱敏事件、桌面控制组，观察器/桌面原因需看运行结果，未改引擎。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A3 真窗口假任务、外部点按与转屏录像 — 部分

- 提交 [514dcbe](https://github.com/Lmin2419/eta-background/commit/514dcbee6bc2c55de4eff27149a6b308e9905418)
- 新增 androidTest 仪器启动产品 DesktopCapsuleWindow，检查开合、边界、外部可点击和结束 500ms 移除，三种屏宽采集截图和帧。使用普通浮层与合成孔几何，不等于系统无障碍层。未实证三星、面积单调、连通和全屏隐藏。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A4 真系统逐页进入、截图和返回 — 部分

- 提交 [6e1956c](https://github.com/Lmin2419/eta-background/commit/6e1956c0572b1aa8b2bbe6fb2d30ed26b47b0d98)
- 从 PageCrawlTest 提取路由及本地合成数据，至少 57 帧，穿插系统深色、大字、旋转、折叠分辨率。只在 androidTest 注册驱动。尚未逐一断言草稿、面板、滚动恢复，侧栏手势与机型差异需核对。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A5 旧包原地覆盖和进程丢失后的数据核对 — 部分

- 提交 [3635df5](https://github.com/Lmin2419/eta-background/commit/3635df5eed3d35a696b10021a9fb2b3417b5032b)
- 旧包只读固定 20dcd8c（2026111657），两包复用同一 runner 调试签名。合成两条会话、角色、禁用计划、服务商 ID 和设置，覆盖后与杀后台进程后两次检查。修正 A1 云端条件变量。旧包驱动二进制兼容性未验，未覆盖流式回答/活动任务中断、面板和幽灵通知。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A6 固定种子乱点与窗口留存检查 — 部分

- 提交 [3a4e73a](https://github.com/Lmin2419/eta-background/commit/3a4e73a590353c18c0bd235f446819de198eeb23)
- 10 个种子分别限时 300 秒，只跑离线测试包。会话、终端和浏览器各反复进出 30 次，记录 PSS、native 和窗口数。出于隐私不上传原始堆，预览窗及对象留存尚未补全。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A7 在模拟器上采样启动与长对话 Profile — 部分

- 提交 [95a250e](https://github.com/Lmin2419/eta-background/commit/95a250e8a8c51d39003680463ecbc4280cf2e15d)
- 独立 benchmark 变体采启动、500 条会话、滚动和设置/任务入口，再比较 None 与 Require 已打包规则。只作模拟器相对比较。留给 B 合并时审核 android36-profile 的规则再放 app/src/main/generated/baselineProfiles/baseline-prof.txt，当前没有可认领的新实测规则。
- YAML、Python 编译与 bash -n 通过，无跨线。仅 Actions 执行设备测试，实际报告待核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A1-fix 首次开机后在同一台云端设备继续测试 — 部分

- 提交 [1daa01e](https://github.com/Lmin2419/eta-background/commit/1daa01e42132c992fb29ecf165a0602adbbef813)
- [首轮运行](https://github.com/Lmin2419/eta-background/actions/runs/51525850263) 检查 pages 与 root 日志，首次成功走到保存快照，递归二次开机后等待 ADB 返回 124，尚未执行场景。改为暂停虚机写入，复制安装前的快照后原机继续。超时输出脱敏范围内的启动错误。bash -n 通过，待 GitHub Actions 复测。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-A4-diagnostics 保留失败位置并初始化页面夹具依赖 — 部分

- 提交 [046f0c1](https://github.com/Lmin2419/eta-background/commit/046f0c1b34de577a419809a0eb885845bf617be6)
- [第二轮](https://github.com/Lmin2419/eta-background/actions/runs/51527961831) launch 连续五次启动通过。Root 到第 4 步 tap 返回 INTERNAL，添加异常类型白名单，不输出原始消息。Shell 未解析到 foojay 插件。Overlay 两个尺寸 OK、第三个进程崩溃，仅收集本包栈位置。pages 的 IllegalStateException 曾被后续解包错误遮住，先检查执行结果，并显式准备角色、MCP、计划任务依赖。压力、恢复、profile 在本次推送前未有成功结论。脚本语法通过，原因仍待复验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-A4-fix 跟随字体切换后的新窗口，记录最近任务系统事件 — 部分

- 提交 [cf43c5d](https://github.com/Lmin2419/eta-background/commit/cf43c5d4caafa4e3d877f5d877e7af9405c68fb3)
- [9abe7f2 云端结果](https://github.com/Lmin2419/eta-background/actions/runs/51529767975) 启动通过。Root 与 Shell 皆通过操作和交还，最近任务两次点击后 takeover=0、ignored=2 不变。主屏对照通过，截图卡片在前台，尚不能归因桌面或引擎。在日志只保留数字事件计数，不调低验收要求。
- 页面测试在 SmokeDriver:204 观察到宿主失效，fontScale 会重建，改为等 200% 对应的恢复实例。浮层两种宽度通过，第三种在 241 行越界断言，改用相同坐标系当前 WindowMetrics 校验并保留实际矩形和失败截图。Python 解析和差异检查通过。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A5-fix 用历史版本编译旧库夹具 — 部分

- 提交 [18567b9](https://github.com/Lmin2419/eta-background/commit/18567b9ed610cc9fbffe9928991bfa9a37d832f2)
- [旧版安装报告](https://github.com/Lmin2419/eta-background/actions/runs/51529767975/job/159253215869) 已验证新驱动调用旧版 AgentMessageUi 构造器产生 NoSuchMethodError。旧包和 LegacySeed 使用同一固定源码编译，覆盖后再换当前驱动，保留数据一致性断言。核对历史构造参数、YAML、bash -n 成功，仍待真实覆盖验证。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A1-select 按受影响目录选择云端设备用例 — 部分

- 提交 [ce18b6e](https://github.com/Lmin2419/eta-background/commit/ce18b6e4724a71b84be31ddffdb86b6fad59877a)
- 旧工作流每次都跑 8 台，且任何修改都会取消正在跑的压力任务。现在按套件隔离并发，同一套件仍取消过时运行。对引擎、benchmark、测试驱动、工作流四类变更做选择断言，找不到起点时全选。YAML 与 Python 验证通过。
- [d7fa69d](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261243875) 在 GitHub 云端用原 ABI 再次完成连续五次冷启动。无本地模拟器，未修改构建参数。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A3-real 按系统挖孔和实际浮层类型测量岛 — 部分

- 提交 [965b683](https://github.com/Lmin2419/eta-background/commit/965b6835055d04c9d1fcfeee435b70dbf1e7b430)
- [上轮](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261243736) 普通屏可开合，1768px 宽时状态栏 y=3–39 的窗口点后仍高 36px。IslandPlan.kt 的 CapsulePlacement 明确要求状态栏上方使用无障碍浮层，烟测却强制普通浮层。现在用 Android 的 hole 模拟挖孔、实际无障碍服务与产品窗口解析器，点击可触摸的翼，保留外部点按和边界断言。
- 仅影响一次性 AVD，缺失系统挖孔包或服务连接即失败，不回退假几何。bash -n 与差异检查通过，尚待设备验证。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A4-lifetime 对独立巡检页面使用恢复后的宿主并保留失败前截图 — 部分

- 提交 [15da19f](https://github.com/Lmin2419/eta-background/commit/15da19fab599d9c5dcfcd43a919ca07b6b019cf8)
- [上一轮](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261243861) 在第 224 行发现宿主失效，此处发生在每次绘制后。现在各用例开始前检查前一次返回是否退出宿主，若已退出则为下一个独立用例启动新 Activity，不重放失败页面。绘制后检查与 57 页下限原样保留，输出路由名、返回结果及中断前快照。
- bash -n 通过。此改动不证明切换中状态完整，需进一步校验草稿、列表及面板。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A5-bind 升级后先绑定数据仓库再核对旧数据 — 部分

- 提交 [7f8cdd0](https://github.com/Lmin2419/eta-background/commit/7f8cdd0d30e7f7802d32b7e980667d15fffb4637)
- [上轮](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261244051) 已在旧包写入并校验合成数据、覆盖安装成功。读取新版时 CharacterRepository.kt:48 上下文尚未绑定。新驱动只初始化仓库，不补写旧记录，保留角色、会话、任务、服务商并补查引导设置，区分升级后和进程丢失后报告，要求旧 PID 消失。
- 脚本语法与设置键对照通过，真实数据迁移结果尚未取得。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A6-windows 逐页面记录窗口留存并保留所有乱点种子的失败结果 — 部分

- 提交 [c81e636](https://github.com/Lmin2419/eta-background/commit/c81e63655af8249b5f9fea308d386c828a0a2676)
- [d7fa69d 实测](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261243998) 30 轮后窗口从 1 变成 31，PSS 232641→255888 KiB，已有持续留存迹象。留给合并核查 BrowserLiveSurfaceHost.kt 的 Presentation 释放和会话持有，尚未证明是哪个页面。改为每轮逐页面记录类型与计数，前后同为空白宿主，绝对相等断言保留。
- 种子 361 约 182 秒中止，原 grep 未匹配便退出，无法推断原因。每轮保存退出码、时长、脱敏栈并继续后续种子，提前退出仍算失败。bash -n 通过，未记录堆内容，完整压力数据待核。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-events 区分注入被拒和最近任务点击后的系统事件 — 部分

- 提交 [2e2feea](https://github.com/Lmin2419/eta-background/commit/2e2feea65579bfa60a31d0104174b0de8bbee6c3)
- [Shell](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261243987) 第 4、5 步通过，第 6 步两次点击后 task 8 仍在 display 3，主屏对照找不到绿色卡片。旧统计混入点击前事件，改成取差集，保留点击后画面。合成事件验证 task 8 和 18 可区分。
- [Root](https://github.com/Lmin2419/eta-background/actions/runs/51532250468/job/159261243453) 点击返回 IllegalStateException，尚不能确定是注入被拒。增加明确拒绝分类及输入前过渡期检查，获取最新帧，未放宽断言、不重放不确定动作、不动引擎。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A4-browser 向实际浏览器窗口发送返回，按文件收集逐页证据 — 部分

- 提交 [2e50283](https://github.com/Lmin2419/eta-background/commit/2e50283c693528b645efb0dc98278260b8141ccb)
- [页面](https://github.com/Lmin2419/eta-background/actions/runs/51535188447/job/159270745873) 驱动已完成 70 个路由，导出失败是多层 shell 引号导致。改为 run-as 读取白名单文件，按实际路由逐个检查 PNG 头。返回时唯一 finishing=true 是 39 Browser。
- [压力](https://github.com/Lmin2419/eta-background/actions/runs/51535188447/job/159270746036) 每进 Browser 多 1 个 DecorView，30 轮后 31 个。AgentAppRoot.kt:1285 会启动独立 Activity，原驱动清空主界面没有关闭它。改为等真实浏览器获焦、系统返回、确认其销毁且主界面复焦。不能据此归因产品泄漏。已对照报告 70 条路由并通过脚本语法检查，保留结束数量断言。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A5-loss 只对 Actions 一次性模拟器里的调试主进程模拟意外退出 — 部分

- 提交 [4247d9f](https://github.com/Lmin2419/eta-background/commit/4247d9f933ad7592fb82d6296386a1444c29dd74)
- [升级回归](https://github.com/Lmin2419/eta-background/actions/runs/51535188447/job/159270745831) 旧包造数和覆盖安装后核对均为 result=OK，但 am kill 后 PID 未按期改变，不能算进程丢失。改用已校验模拟器、单一 PID、包名且仅同应用 UID 的 run-as 发信号，记录退出、异常重生和重新打开阶段。没有用强停代替。
- bash -n 和 3 条分流断言通过。选择器按 avd.sh 子命令挑选受影响的任务，共享部分变更仍跑全部。还需三种运行中断现场与幽灵通知验证。无越界文件。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A3-bounds 用系统实际屏幕尺寸、全屏高度和收起采样验证浮层 — 部分

- 提交 [e1ff517](https://github.com/Lmin2419/eta-background/commit/e1ff5175487ee4b11fee51927fb44475301e0d41)
- [上轮实测](https://github.com/Lmin2419/eta-background/actions/runs/51537576244/job/159278540987) 普通屏窗口 153×54 → 360×166 → 153×54。全屏退出 900ms 快照仍高 1px，现按状态栏轮询、确认和缩回时间等待，分别要求隐藏至 1px 与恢复原高。记录收起时每次布局的面积，核对单调性、500ms 和外部透点。
- 原 320×640 AVD 被系统限为高 1920，改物理面板 720×1280 并核对三组实际尺寸。原生挖孔无法排两翼时先标记 nativeIsland=false，再独立走用户校正入口，不计入原生识别。清理跨尺寸同名截图，延长录制覆盖首次转译。
- bash -n 通过，无越界。实际收起曲线、岛卡连续性、破坏样本及三种屏幕仍需验证。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A4-exit 让浏览器自己处理返回并确认原窗口已销毁 — 部分

- 提交 [f4f52aa](https://github.com/Lmin2419/eta-background/commit/f4f52aad25df9995e4a3f3a2596534ff4289e94a)
- [逐页](https://github.com/Lmin2419/eta-background/actions/runs/51537576244/job/159278541132) 与 [压力](https://github.com/Lmin2419/eta-background/actions/runs/51537576244/job/159278540980) 均在设备返回键发出后的等待阶段超时，不能推断一定是浏览器泄漏。改用已获取焦点的浏览器自身返回分发器，与宿主巡检同一规则。保留实际销毁、宿主焦点、总窗口数三项断言，分别记录超时位置。无越界。
- 自检检查销毁断言和差异。上轮 70 页完成过路由遍历，但新脚本的全量截图、退出与重复 30 次仍待 Actions 验证。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A6-isolation 隔离离线种子并记录每次乱点的有效时间 — 部分

- 提交 [2b24c75](https://github.com/Lmin2419/eta-background/commit/2b24c75777c8c5d79b4f4abcdac7be3a5d1f4454)
- [实测](https://github.com/Lmin2419/eta-background/actions/runs/51537576244/job/159278540980) 第 1 轮 Home、浏览器、终端结束均为 1 个窗口。第二轮浏览器未确认退出。种子 361 在 95 秒 ADB 掉线，362 还未执行即终止。保留原种子和测试失败，在下一种子开始前检查连接，掉线仅为后续种子从无用户数据快照另起设备。短跑、异常退出、未执行仍红，不重放。
- 乱点限应用内触摸，屏蔽全局按键及应用切换。五分钟由宿主计时。bash -n、10 个种子及超时检查通过，实际矩阵待云端。无越界。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A7-evidence 保存云端基准失败位置和阶段 — 部分

- 提交 [6b876da](https://github.com/Lmin2419/eta-background/commit/6b876dab5039a7bf5d1d1f29a12f76d776ce5fdc)
- [前次](https://github.com/Lmin2419/eta-background/actions/runs/51535188447/job/159270745979) connectedBenchmarkAndroidTest 失败，仅返回已销毁机器的 HTML 路径，不能确认夹具、进程、页面或系统原因。失败时现在收集 JUnit 异常类型、源码位置和预定义阶段，无页面数据，测试仍失败退出。
- bash -n、合成 JUnit 解析并移除任意消息内容通过。没有生成可交付 B 线的实测规则，没有报告性能提升。无越界。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-stage 等五个引擎文件全部就绪再部署 — 部分

- 提交 [da73644](https://github.com/Lmin2419/eta-background/commit/da7364479dfe2b8b0ad95593b073692bd8e15ad6)
- [Shell 冷启动](https://github.com/Lmin2419/eta-background/actions/runs/51539369018/job/159284348887) 实际因缺安装脚本失败。Engine.java:267 在复制文件前就初始化凭据，原 shell 只判断此时序过早的标志。两种身份均改成等五个安装文件，按清单拷贝并复核公开 dex 摘要。保留配对，未改产品或权限。
- Python 语法和 PAYLOAD 五项一致性检查通过。此前 [Root](https://github.com/Lmin2419/eta-background/actions/runs/51537576244/job/159278541024) 与 [Shell](https://github.com/Lmin2419/eta-background/actions/runs/51537576244/job/159278540985) 另有第 4 步 INPUT_REJECTED。更早 Shell 第 6 步只看到 wm_task_moved，未收到 to_front 和接管，主屏对照正常。没有证据表明部署修复能解决后两项，仍留给合并前复验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A3-rebind 在两次独立挖孔用例之间解除旧的测试服务 — 部分

- 提交 [78b781f](https://github.com/Lmin2419/eta-background/commit/78b781faf0985306e8e0edba2f767e0dcc29ce13)
- [API 36 证据](https://github.com/Lmin2419/eta-background/actions/runs/51539484066/job/159284772440) 普通屏和 1768×2208 展开屏均完成全流程。展开屏识别到真实模拟孔，nativeIsland=true，窗口宽 356px，收起时面积 201140 → 58384，500ms 内复位，外部点透、隐藏和旋转均通过。832×2268 已核准实际尺寸，但第三次启动时服务未连接，在 SmokeDriver.kt:323 失败。
- 只对已校验的一次性测试系统，先解除上一用例的服务再开始独立用例。无障碍连接、检测和点击断言全部保留。bash -n 通过，窄外屏需复验。无越界。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A7-hub 采完长对话后先返回首页再进入设置和任务 — 部分

- 提交 [3e2c75b](https://github.com/Lmin2419/eta-background/commit/3e2c75b6f544ac556736d3c602db00915ccbc73c)
- [API 36](https://github.com/Lmin2419/eta-background/actions/runs/51539993659/job/159286446552) 已经过 500 条准备、对话、滚动，ChatBenchmark.kt:92 报 SETTINGS_MISSING。实际 HomeConversationTopBar 返回按钮回首页，PangDrawer 才有设置。改为点真实返回、侧栏、设置、任务，分别校验设置标题和定时任务入口。失败原因只保存枚举。
- 本地 :macrobenchmark:compileBenchmarkKotlin 通过。仍需云端采集与两组比较，未将手写规则当作新生成规则。没有修改 B 线文件。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-dispatch 在实际输入窗口就绪后点按并区分系统拒绝原因 — 部分

- 提交 [7a5dfab](https://github.com/Lmin2419/eta-background/commit/7a5dfabf0b24511c1cfcd6d49c64b10d71be738a)
- [Root 和 Shell](https://github.com/Lmin2419/eta-background/actions/runs/51540805990) 都在 04-input 返回 INPUT_REJECTED，Root 的无障碍检测 VISIBLE_TARGET_WINDOW 已成功。旧夹具在 dumpsys input 完全找不到窗口时也返回 ready。现要求目标屏有可触摸窗口且连续两个采样稳定。拒绝时只保留分组计数，不保存原始日志。若全新色块仍保持初始状态，独立检查 05、06，04 和整个作业仍失败，不重放。
- Python 7 个窗口状态样例通过，覆盖无窗口、错屏、空区域和不可触摸等情况。未修改引擎，尚待系统结果。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A3-anr 单列灵动岛测试中的应用无响应，降低并行录制负载 — 部分

- 提交 [3411f1f](https://github.com/Lmin2419/eta-background/commit/3411f1fc235834aab791774c8040d8f178af9700)
- [普通屏失败录像](https://github.com/Lmin2419/eta-background/actions/runs/51541277652/artifacts/17750148884) appear.png 和 expanded.png 均已有 PANG 无响应系统对话框，首次点击前就存在，故不能判断是展开动作造成。保留之前失败，新增前后 am_anr 分类比较，发现新增事件即失败，不点掉对话框。
- 仅将同步录屏宽高减半，逐步截图与几何仍原分辨率。bash -n 和脱敏样本验证通过，过滤掉第三方事件，仅保留时间和类别。实际 ANR 是否与冷启动负载有关仍未确认。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-layers 区分无输入通道的同名层和实际可触窗口 — 部分

- 提交 [1eab2d4](https://github.com/Lmin2419/eta-background/commit/1eab2d4973e28520d62936622344f64dc7f93766)
- [两组 03-launch](https://github.com/Lmin2419/eta-background/actions/runs/51543048169) Root display 3 和 Shell display 2 都有首帧，但输入窗口检测持续 blocked，尚不能断言哪个系统标记导致。此前碰到首个同名层即退出，无法判断同屏是否另有就绪内容窗口。
- 按 display 和包名检查所有层，仍要求连续两个可触样本并拦截可见 DROP_INPUT。未就绪保留具体受限标记组合、初始帧和系统计数。10 个状态样例通过。未修改引擎或绕过操作权。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A3-cases 分别保存三种尺寸的失败阶段和系统退出分类 — 部分

- 提交 [62187c4](https://github.com/Lmin2419/eta-background/commit/62187c4bffe1393cc810bf718f0ff95f29b78b94)
- [上轮](https://github.com/Lmin2419/eta-background/actions/runs/51543821049) 首个 instrumentation 在加载测试界面前报 Process crashed，已抽看录像，未进入有效交互。仅为几何实验预编译两个测试包，冷启动和 A7 性能路径不动。增加仅含枚举的退出分类。
- 第一个尺寸无响应、断言失败或缺图时保留红灯并继续其余尺寸，不重新执行同一尺寸。bash -n、判定三处失败均令汇总失败、其他套件脚本字节一致。真实原因待系统复验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-single 无障碍已接受点按或长按后不再自动补点 — 部分

- 提交 [d80c72e](https://github.com/Lmin2419/eta-background/commit/d80c72ecccb409b707c802a2291f102b61ecd0c9)
- [Shell 现场](https://github.com/Lmin2419/eta-background/actions/runs/51544904382/artifacts/17752015876) 04-before-click.png 红，04-rejected.png 已绿，说明按钮生效后命令仍报 INPUT_REJECTED。VDriveWorker 在节点接受但树没变时自动注入第二次。加 VDriveAcceptedNodeTest 后先跑旧版，4 条中 3 条失败，点按和长按均额外注入 2 个事件。另一路不确定的失败也会补点。
- 保留外层 ActionEvidence 复核。节点已接受时不重放，回执丢失标明可能执行，明确 NO_NODE 才允许走原坐标路径。手动接管和输入法策略不变。自绘控件接受但无作用时需重新观察，避免重复提交。按 A 线约定更新引擎内部 BUILD 至 20261224-e58-single-dispatch，App 版本未动。
- JDK 25 编译引擎和新增 Java 测试，Robolectric SDK 36 跑 6 个新增及既有就绪、恢复、坐标、焦点测试，共 32/32。嵌入 dex 通过。测试选择覆盖启动、Root、Shell。第 6 步 [Root](https://github.com/Lmin2419/eta-background/actions/runs/51544904382/job/159302596820) 两次仅 wm_task_moved，未切回主屏，本次未声称修复最近任务。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A6-duration 让每个种子跑满五分钟并纳入真实预览窗口 — 部分

- 提交 [032d58e](https://github.com/Lmin2419/eta-background/commit/032d58e622edda0710d8b82b4938930ade2e25eb)
- [上次失败](https://github.com/Lmin2419/eta-background/actions/runs/51539891919/job/159286069790) 的十个种子 361–370 都在 153–219 秒耗尽 6000 个事件，无崩溃记录，但没跑满。调高事件上限，仍用 300 秒实际耗时、退出码和异常记录共同判定，早退失败。首轮浏览器已创建却未获焦点，统一采用页面巡检的本地初始化和应用预编译，保留原 10 秒断言。
- 增加每轮真实 TaskPreviewActivity 挂载、非聚焦、销毁和主窗口复焦检查。只用合成任务，不接模型。前后各取一次堆，在沙盒内删除原始堆，只导出字节数和窗口分类。bash 语法、改动复核通过，编译与长测等 Actions，未判通过。留给合并核对 120 次开关、十个 300 秒及窗口数。
- [A3 独立复验](https://github.com/Lmin2419/eta-background/actions/runs/51546206379/job/159306978596) 已下载核对，1080×2280、1768×2208、832×2268 三组 result=OK，有录屏、拆帧和尺寸。A2 新一轮 shell 因 Gradle 插件解析失败尚未启动，不算引擎通过。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A7-pair 对照随包 Profile 与不预编译的长对话结果 — 完成

- 提交 [f520cf4](https://github.com/Lmin2419/eta-background/commit/f520cf4e42c2fb7bb882bdb3300176ccab15bbac)
- [模拟器实跑](https://github.com/Lmin2419/eta-background/actions/runs/51542882519/job/159295900008) 采集启动、打开对话、设置、任务四条路径，两个模式各量 5 遍。已用两份原始 JSON 验证汇总脚本，并删去一次样本验证会拒收。后续自动输出 comparison.json。
- 无预编译 → 随包规则。冷启动中位 1672.223 → 1593.393 ms，打开 500 条对话首显 1519.773 → 1471.667 ms，滚动 CPU 帧 P50 42.250 → 39.177 ms，打开对话 CPU 帧 P50 41.746 → 64.865 ms（变差）。只可作模拟器相对比较，不能推出每项更快或新采集规则已生效。
- 留给合并及 B 线。[采集产物](https://github.com/Lmin2419/eta-background/actions/runs/51542882519/artifacts/17750999857) 的 collect/ChatBaselineProfile_startupAndHistory-baseline-prof.txt，13786 行，SHA-256 f1c2600822dcc0b4ca4718f8289d2091c0ef7066aa81a0d6b037d7a410e3097a。审核后放 app/src/main/generated/baselineProfiles/baseline-prof.txt 并执行 :app:mergeReleaseArtProfile。A 未改 B 文件。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-control 让最近任务对照等到主屏桌面获焦再打开卡片 — 部分

- 提交 [c9367ac](https://github.com/Lmin2419/eta-background/commit/c9367acbcdec5e7cfb928e5c8ef16ecf701cede0)
- [e58 首轮 Root](https://github.com/Lmin2419/eta-background/actions/runs/51547355359/job/159310747431) 下载核对第 4 步红→绿→蓝及第 5 步主屏蓝色，已真实通过点击、输入和原任务交还。第 6 步仍失败，两次卡片点击分别产生一次 wm_task_moved、零次 wm_task_to_front，task 8 留在 display 4。shell 在插件解析时失败。
- 主屏对照没有保存到卡片，原来 HOME 和 APP_SWITCH 连续发送。两条路径现明确指定模拟器主屏，等 launcher 窗口获焦再打开最近任务，补充打开前、中、对照截图。用模拟命令流验证按键顺序，实测前不认定已解决。不能只因任务移动事件就把用户没有选中的后台 App 拉到前台。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A1-bootstrap 在云端安卓任务构建前核实工具链插件 — 部分

- 提交 [cf3542f](https://github.com/Lmin2419/eta-background/commit/cf3542f997cb768d7c9448adc2a4ab793e090284)
- [shell](https://github.com/Lmin2419/eta-background/actions/runs/51547355359/job/159310747637) 和 [stress](https://github.com/Lmin2419/eta-background/actions/runs/51548455106/job/159314371660) 都在解析 Foojay 1.0.0 时中止。为模拟器作业预备同一插件的四个文件。只信任匹配 G6 清单的 SHA-256，本次运行临时目录只供这两个 group，缺失时使用 HTTPS 官方源。没有增加重试、改业务构建或依赖版本。
- YAML 与脚本语法通过，提取工作流的准备步骤在独立临时目录实跑，四个摘要均匹配。已确认 A5 旧版本也声明相同插件。模拟器只在 GitHub 托管机运行，改及全部模拟器作业，留给合并核对各套结果。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-edge 区分最近任务里居中的后台卡与侧边主屏对照卡 — 部分

- 提交 [40c8187](https://github.com/Lmin2419/eta-background/commit/40c81873645837f90751596325d84755f4ee5867)
- [Root](https://github.com/Lmin2419/eta-background/actions/runs/51549370472/job/159317402500) 与 [shell](https://github.com/Lmin2419/eta-background/actions/runs/51549370472/job/159317402498) 均已进入第 6 步，第 5 步通过，后台卡置前事件仍为零。普通屏对照卡实际在左侧只露出 64/720 px。旧定位按 100 列采样至少要 10 列，实测 9 列、245 个正确色点，所以根本没滑到它。
- 只修正合成主屏对照的横滑方向识别，要求边缘连续色线、面积、下方暗区和 Launcher 语义，滑到中间仍须重新验证完整卡片才能点。复核七张截图，三张侧边、过渡时一张完整卡、其余无命中。保留所有窗口、同任务和置前断言。记录对照系统事件计数。未改引擎或绕过失败。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-pair 用同一个任务对照主屏和虚拟屏的最近任务行为 — 部分

- 提交 [f65a4ce](https://github.com/Lmin2419/eta-background/commit/f65a4cee470535d0addca15a21ef9aac4049d892)
- [上轮 root 和 shell](https://github.com/Lmin2419/eta-background/actions/runs/51551391142) 第一步至第五步通过。两次点击都产生 wm_task_moved，wm_task_to_front 和 e53 接管增量均为 0，任务 8 留在屏 4。另开任务 9 的对照只在左侧露出一窄条，横滑后仍然如此。改成锁定 06 原始证据之后，才显式交还原任务做同卡对照。对照不能改变 06 的结果。只动烟测。
- 核对 Android 16 的 [Task.updateTaskMovement](https://github.com/aosp-mirror/platform_frameworks_base/blob/android16-release/services/core/java/com/android/server/wm/Task.java#L1307-L1313) 与 [TaskDisplayArea.onLeafTaskMoved](https://github.com/aosp-mirror/platform_frameworks_base/blob/android16-release/services/core/java/com/android/server/wm/TaskDisplayArea.java#L445-L474)。同一显示区域最前任务再次置顶时，先有 moved，之后可能因任务 ID 未变而跳过 to_front 和监听回调。只依赖后者的接管不保证触发。不能把一般的 moved 直接当用户接管。按各事件实际字段匹配 task，另记 display 和 toTop。
- 本地 6 条事件正反例、4 张既有 AVD 卡片和桌面截图、6 条 VDriveAcceptedNodeTest 通过。未在本地开机。留给合并核对新报告和不同桌面表现，未放宽接管判断。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。

### A2-A4-A5-A6 核验同卡交还，逐页前台、工具和文本中断及窗口拆除 — 部分

- 提交 [37d3069](https://github.com/Lmin2419/eta-background/commit/37d306977e3c16e1b87055a1744a42e6837a2d7e)
- A2 [API 36 同卡对照](https://github.com/Lmin2419/eta-background/actions/runs/51554795503) 已连续三轮以上在 06 停止。root / shell 都通过 01–05。任务 8 位于后台屏 4 / 3 时点卡片，wm_task_moved 有、wm_task_to_front 无、没有接管。封存原始结果后才交还主屏，同一任务再点有 to_front。排除完全没点到卡片和两种身份都不能输入。Android 16 对同区域已置顶任务的去重是候选解释，尚不能推断真机。此套件只有[截图与日志 root](https://github.com/Lmin2419/eta-background/actions/runs/51554795503/artifacts/17756460212) 和 [shell](https://github.com/Lmin2419/eta-background/actions/runs/51554795503/artifacts/17755369690)，未录视频。三次止损，不继续改接管逻辑。
- A4 [旧 70 页](https://github.com/Lmin2419/eta-background/actions/runs/51549370472/job/159317402420) 有图但前三张重复首页。现在确认应用名、Home、Settings、AppearanceSettings、Terminal 页面文本及返回次数。浏览器检查独立 Activity。旧报告被新断言拒绝，合成正例通过，不能拿正例充实测。未验证全部页面的文字、滚动、面板保持。
- A5 [历史包覆盖](https://github.com/Lmin2419/eta-background/actions/runs/51549370472/job/159317402639) 已过。新增工具执行中、半段回答已提交两组独立检查点。只允许在临时 AVD 对 PID、包名和进程都匹配的调试夹具模拟丢失，重新打开核对两段记录都有且仅有一条中断。未验证手动重试及幽灵通知。
- A6 前次 30 轮 1→31 个窗口均在浏览器阶段增长。旧驱动未确认退出独立 Activity，这次逐次等获得焦点、明确返回、等销毁与宿主重获焦点，按窗口归属记计数。未据此断言产品泄漏或已解决。三套仪器代码按计划第 4 节打包，本地仅 Kotlin 定向编译、Bash 静态、报告断言检查，新增场景看 Actions。
- A7 [第二轮模拟器](https://github.com/Lmin2419/eta-background/actions/runs/51549370472/job/159317402464) 无预编译 → 当前随包。冷启 1305.863 → 1337.466 ms，500 条对话首显 1282.957 → 1244.662 ms，打开 CPU 帧 P50 33.680 → 34.707 ms，滚动 31.857 → 30.336 ms。采得新规则 13934 行，未拿该批规则做对照，不替换生产文件。
- [A6 现场](https://github.com/Lmin2419/eta-background/actions/runs/51549370472/artifacts/17757193224) 十个种子 361–370 各 300 秒，宿主预期结束码 124，未采到 CRASH_OR_ANR。前置检测第一轮 Home、Browser、Terminal 窗口均回到 1 个，原 205 行组合断言未通过。原预览使用空 affinity 加 NEW_TASK，退出后宿主获焦并无保证。新驱动从当前宿主开同一个真实预览，分别记录引用清除、销毁、窗口解绑、焦点，不放宽断言。最后一处调整只做了静态检查，仍需云端执行。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fa) 以最后一轮实际结果为准，取消的轮次不算通过。
