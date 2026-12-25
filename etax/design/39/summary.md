# 39 · 最终合成交接（真实云测结果）

| 项目 | 状态 | 一句话原因 |
| --- | --- | --- |
| 0 云端 | 部分 | 最终前置实际通过，UTP及三阶段性能基准通过；最近任务接管、压力、泄漏及长测仍红，未满足同一SHA连续3次。 |
| 1 最近任务接管 | 没做 | 只有诊断；root/shell 原06仍失败，用户主动接管可靠信号未证实，不用 moved/restart 猜。 |
| 2 画面与动画 | 部分 | 真实大字设置、首页返回、灵动岛、语音大字与停止触控改善有截图/测试；普通字号语音2项红，十二段八画面三轮及真IME未全验。 |
| 3 DSH | 部分（3.0核心好了） | 最终真实五组Host迁移验证各89/89，旧插件精确恢复定向、限流界面实际通过部分；用户电脑/全部3.1–3.4仍需真实验证。 |
| 4 操作少等 | 部分 | 真实五段计时、复盘阶段条与合成时钟观测有证据；迟到变化不能据无事件误判稳定，未改实时控制或证明等待减半。 |
| 5 真应用 | 部分 | 十个固定APK实际字节及SHA全匹配；40×2合成题有成绩，未安装运行真实外部应用、未做真实40题。 |
| 6 圈一下就问 | 部分 | 真合成圈选与拖动、颜色对比/裁剪基础；真实唤醒源、局部上下文和问答未接，不能上传整屏代替。 |
| 8 成品库 | 部分 | 入口、本地搜索、缩略图及合成2000件网格，最终LibraryScenes39六项全过含窄屏真实触控；网页真实缩略、全部生命周期和继续改仍缺。 |
| 9 对话带走 | 部分 | 纯文字长图三种真实版式、显式本机保存及ChatGPT/Claude只读档案预览已有代码与定向测试；富内容、系统相册实际保存、数据库导入未验或未接。 |
| 11 长对话 | 部分 | 明确原话有界清单和保留原历史的失败保护，原恢复测试10/10；持久移除清单及所有真实工作负载尚未做。 |
| 12 长时间运行 | 部分 | 最终五场景3通过2失败、图片native增长，两个200轮零完整样本；最终压力30轮释放通过但Monkey宿主崩溃，实际长时间/手机续航和回收仍未证。 |
| 7、10、13 | 不做 | 用户明确不做，未加功能。 |

## 基线与交付边界

从 `claude/deepseek-mobile-sync-j54ub0` 的 `eef13d3e593eff21a11c601d1ac0a5eff300cece` 启动；用户追加的远端最新 `29da7099f11c573e19556dd25734920f6a14e4d1`（仅39方案）已经真实合入。只在 codex39/* 开分支、小步正常提交，依计划合成；未合 main、开 PR、强推或发 Release，App版本、三份README、AGENTS、数据库版本、依赖、确认与原有测试不放宽。图片不提交仓库。最终合成实际受测代码SHA和真实运行结果见末尾；不以合成前通过代替最终结果，本文件不把红灯写成绿灯。

## 已核对的合成与真实云端证据（最终合成前）

- 第四轮候选 `b4d2cab73fec8caab98bf1089663fb6204919abe` [Etax 51821608486](https://github.com/Lmin2419/eta-background/actions/runs/51821608486)：编译、Debug、引擎、5组DSH每组89/89及 Lint分片通过；XML 4516 =4508通过、6原有跳过、2失败、0 error。两失败为 LibraryScenes39Test窄屏两变体的触控高度（不再是文字溢出），普通浅深、filter、2000网格通过。实际每个文字42×31px、一行、实际与语义同结果，无overflow/ellipsis；PNG六筛选完整，仍不能用图像抵消真实触控断言。最后候选只修物理目标尺寸，保原44dp断言与暗/浅/窄范围；若最后失败继续如实标红，不再盲改。Lint XML 962 Warning+11 Hint/0 error，仅外部动态 `kotlinx-serialization-json` 1.12→1.13 提示，不改依赖/基线。三页巡检分片和页面汇总实际成功；最终Etax整体因两项失败及动态Lint提示红。
- 第三轮 `d27bea36` [Etax 51818596302](https://github.com/Lmin2419/eta-background/actions/runs/51818596302)：4511=4501通过+6跳过+4库文字布局失败；旧 AgentContextRecoveryTest10/10, PreferenceLargeValue39Test三配置3/3实际原图改进；三巡检/编译通过，原硬Lint和detekt问题已解决。第四轮普通宽度布局通过，不能把QA3以前的失败擦掉。
- 3.0 独立 `9c87a2b` [Etax 51816759367](https://github.com/Lmin2419/eta-background/actions/runs/51816759367)：真实DSH早期/当前0.2.1-rc.2、0.3.0-rc.4/rc.5、latest/next 五组各88/88，旧真实工作区已创建ID不重复，精确匹配现有工作区才挂接，否则保持未分组；Android 4422=4416通过+6跳过、0失败，DesktopCreate39Test7/7。第四轮的89/89包含后续精确fork文案+既有兼容修复。普通错误不当成功，详见3.md。Desktop limit提示旧图丢失，第四轮真实图已恢复明确稍后重试/核对DSH提示，手动重试不变。
- 0 第三次 `2746214` [Etax 51815514256](https://github.com/Lmin2419/eta-background/actions/runs/51815514256) 4415=4409通过+6跳过/0失败，三个不同SHA都未因下载限流失败，动态警告依然按原规则红。真实 [Android 51815514233](https://github.com/Lmin2419/eta-background/actions/runs/51815514233)：前置当前及历史包解析/编译均成功；启动5次冷启动、Pages(70页69次返回，横竖同JS marker)、Overlay三个尺寸原500ms门槛、Recovery五次通过。Root/Shell 06真实两个 taps moved1/no to_front，takeover0→0，restart增；对照主屏to_front1恢复，不能认定系统实际用户意图。Profile 仅缺已固定32.5.3 UTP离线工件，benchmark未执行，现已针对真实配置窄补，未改变校验。Stress 30/30 释放，十种子仅361通过，362中途宿主SIGSEGV，363–370未执行；7次新机KVM不可用0补机，旧断言保持红。详细数字/原始报告见0.md；没有取消健康工作流、不混淆宿主故障和已证实产品故障。

## 画面证据与剩余调整

旧版 `e74c41d1c16530d0879e5f38a257595120418e79` 正常成功 Etax 51798105886，是 eef13/29da 最后UI产品祖先，两者仅CI/文档差异。对照原始来源、尺寸、逐文件SHA、测试版本在私有交付图包，2600同名同尺寸真实候选、2322字节相同、278像素差异不是自动判改善。QA2 有68种×37原生帧（虚拟16ms），慢放80ms，不是真机屏幕帧率；四族四模式代表逐帧抽样实际查看，未逐一看全2516帧。精选原图和真实变体，不用设计稿冒充。QA3/4的新画面经过实际看图，只有有同fixture才作前后，缺旧版的标无，绝不伪造。

- QA4 首页200%返回旧双编辑框在003/006/009不再同在，单框回到首页；006页头/内容交叉尚不等于系统键盘/返回手势连续。黑岛1/5实际完整，设置250和411大字号值完整；语音6/9帧裁字和停止按钮两白凹口仍实际存在，最终候选只调整首问容纳高度与voice单轮廓，不动录音/即时停止和发送确认；待实际查看。
- 成品库 Gallery默认：真实摘要数值、深色层次、占位紧凑、全局搜索无关设置空图移除；备选 Timeline 更连续但表小字、Focus首图大，仍保留真实浅深图；最终触控物理尺寸待实测，不能以视觉代替。未验证真正网页安全缩略和独立分享/重新编辑/完整生命周期。
- 圈选360/250深色原图与 resize 真图手柄清晰、角点拖动更易辨认；仅本应用合成棋盘，无真实唤醒、外部截图、模型请求或发送。真实路径必须确保同一来源与用户明确确认，否则不接线。
- 长图 ARTICLE默认全幅圆角问句，Compact右置窄问句，Folio标题居中/缩进纵线，真实三版样式已明显不同，页脚本仓原品牌脚印；仍是纯文字，表格竖线原文、公式/图像/图表未真实渲染。长图仅用户明确选段/预览后显式本机存相册；失败/取消只清本次创建的URI，实际系统相册保存与旋转待真机。进口只读元数据，不实际导入、执行或上传。
- 复盘五段计时图实际浅深窄屏可读，但颜色图例映射可再明确；备份入口原图邻近图标重复待磨；完整 A 十二段、B 八画面各三版三轮、C36逐项未全完成，未证明的格子留空或写明原因，不声称完成C表。

## 数字边界及真机重点

- 4.2固定合成时钟17组全部保存在4.md，真实JVM6/6；非中断16组假时钟中位180ms/P95 480ms，7组返回后仍有合成未来事件；1s显式等待不是同义替代。原实时控制、工具动作链及确认不改，不能声称真实操作快一半。
- 5.1官方十APK实际字节及SHA全部匹配428208982 bytes，逐项见5.md，已全删除，零安装/执行/上传。合成普通40/40、扰动20完成+20正确停止，非真实应用操作成绩；真实40题、坐标全屏、训练和归因仍未做。
- 12 原30轮压力实际 used17,621,424→16,302,896B (-7.48%), PSS175490→167733KB(-4.42%), native19,455,920→24,090,880B(+23.82%), hprof62,209,451→63,460,291B(+2.01%)；只能说本轮有测量、有增长项，不能证明长期不泄漏。新leak五场景及独立200每种 small/large(Synthetic1000会话/单段2000消息) 测的是本应用组件语义可见时间/主进程数据，隔离网页进程不计，不能称真机全天/电池/真实帧率。
- 真机优先检查：Fold7、一加、小米最近任务切回且不误抢主屏；首页输入/回退/预测手势和IME/表情/外内屏分屏不双框或跳；三星悬浮窗/岛/语音大字和切换中Stop立即可用；真实电脑旧/新插件搬家工作区新建/分支一次即可打开，未发送草稿不自动发，限流和路径详情脱敏；手动圈选唤醒尚未接真实来源；长图系统相册明确点击、失败取消、旋转和微信真实清晰度；一整天实际后台内存耗电、微信淘宝实际等待及原确认。未验证项不可猜结果。



## 最终精确代码验证结果（不是候选分支）

- 实际受测代码 `862f3fa70e7e597d0d7256924a7490804346d0fe`，树 `6d2589dae8e01c203d88f2ef97c819bbb1ea4fa3`。本结果整理后若最终分支提交号改变，仅本 summary.md 文档补记，与测试过的产品/测试/流程代码相同。
- [最终 Etax Build 51824274423](https://github.com/Lmin2419/eta-background/actions/runs/51824274423) 整体实际 failure。应用、单测代码编译、Debug、引擎、三巡检+页面汇总通过。三个原始Junit工件17864163287/17864421281/17864490693 实际SHA/CRC核对，1057+1383+2078=4518，4510通过、6原有跳过、2失败、0 error。LibraryScenes39 6/6（含两项窄屏物理触控）、PreferenceLargeValue39 3/3；两失败 VoiceFrames39Test.light/dark 第6帧 hasVisualOverflow。原浅深384×584图整句可见，XML缺实际溢出宽高，不能判误报；两失败序列只到think006，之后布局/viewport/Stop阶段相关断言未执行。cover/font200完整帧及切换中真实Stop触控共三项通过，200%真实两行不再拦腰裁，009单居中轮廓，016停止块。保原断言，不再盲重跑。
- 最终五组DSH（0.2.1-rc.2、0.3.0-rc.4、0.3.0-rc.5、latest、next）每一组89/89实际通过，0失败0跳过，三项真实host测试皆通过：原拒绝挂接只留一个已建会话、搬迁打开未分组不重复创建、精确已有目录目标挂接。旧插件恢复解析/手机定向与限流提示有测试与实图，不等于用户电脑已实测。没有重新创建/自动发送。
- 最终 Lint artifact17864551181 SHA256 426efe5c9fe711292a2c7cafb4e8ad2d5775604cbcceea6899d55832cea7c5c7、CRC核对；962 Warning、11 Hint、0 Error，唯一新增 0de5585b69348e79349dc842 `GradleDependency` 上游serialization-json 1.12→1.13 版本建议。原基线与最终blob同19e76ebb8c8492ce7e5e56c29aa5b20800221cc8，未改版本/基线。签名/Release按用户约束 skipped。
- [最终 Android 51824274476](https://github.com/Lmin2419/eta-background/actions/runs/51824274476)：producer160218166985 actual success，真实current/benchmark依赖预热1m21/27s，准确UTP配置及offline本地fixture5s通过、已有JAR/POM hash核验通过；Debug5m21/AndroidTest Kotlin31s，benchmark6m06/44s，旧恢复包resolve52s/Debug5m/AndroidTest22s成功。实际11组矩阵全部启动（原8+独立leak39+两固定endurance）。整体结果：整体 failure，11矩阵全部结束，5通过（launch/pages/recovery/overlay/profile）、6失败（root/shell/stress/leak39/endurance39-small/endurance39-large）；没有取消仍正常运行的工作流或重跑原断言。

| 最终 Android 矩阵 | 实际结果 | 证据 |
| --- | --- | --- |
| launch | 通过 | 5次冷启动均Status OK/主界面；TotalTime6185/11153/8666/6265/6707ms，artifact17864918609，云机器非真手机。 |
| pages | 通过 | 70页面/69返回、100页预览292ms，实际横竖图1768×2208/2208×1768，Weekly report Version2、Save/Close、Monday12 appointments以及JS marker VIEW38-1798222939336一致，无ERR；脚本/导航取消/顶栏/旋转/返回OK，artifact17865357323。 |
| overlay | 通过 | 1080×2280/1768×2208/832×2268 firstShrink404/484/275ms，3× settled500=true,taps1，结果OK；blank UPdispatch→changed draw31/7/16ms，capsule dispatch→draw callback22/23/12ms，dispatch→external shrink387/454/263ms。恢复/旋转真实几何日志；这不是显示器第一可见变化或帧率，不能证明前次偶发超时根因。artifact17864924065。 |
| recovery | 通过 | old/current offline compile、真实 process loss confirmed、lossTool/lossText checkpoint 及5个OK，预期中断 writer CODE0后 lossVerify OK，artifact17865223260；不等价真机7类全部验收。 |
| profile | 通过 | UTP准确配置校验后实际profile-collect/none/bundled三次连接基准10m53/2m26/2m16均成功，artifact17865851825，真实 collect规则14016行，none/bundled两个JSON每项5迭代。 |
| root | 失败 | 原06最近任务tap两次 moved1/front0、takeover0→0/restart1→2→3、e53 timeout；对照原主屏front1并恢复。artifact17864789728。 |
| shell | 失败 | 同root原06不变的严格失败，control launcher1/front1，artifact17863939632。没有可靠用户意图信号，不猜接管。 |
| leak39 | 失败（3场景有真实测量） | browser/preview/image各7观测点（热身10+60轮，0,10…60）；conversation 0点12s合成会话语义未render，assistant0点且日志仅退出非零无有效样本，overlay未测。artifact17865820077。 |
| endurance39-small | 失败 | 实际48s IllegalStateException/CODE0，0个完整轮，missing1…200，artifact17865246902；无可报告时延/内存。 |
| endurance39-large | 失败 | 实际53s IllegalStateException/CODE0，0个完整轮，missing1…200，artifact17865390588；不知道具体断言/阶段，不猜因。 |
| stress | 失败（30轮预览释放通过） | artifact17865009853（SHA256 d4929bd241091fec289473e68fe6a435fa1859017825fa73f673f12b7205735a，43文件CRC核对）。30/30四布尔 released/destroyed/detached/hostFocused=true、resultOK/-1；150窗口采样首尾1，仅browser-open为2。Monkey seed361唯一启动，rc255 elapsed57秒断线；宿主PID9957真实SIGSEGV exit139。362未执行，363–370仅针对未启动种子的8次补机尝试全exit1，日志明确硬件加速/KVM不可用；0补机启动/通过，10种子0 pass、1中断、9未执行，整组失败；未证实App崩溃，不重跑。 |

### 最终性能数字与限制
- profile 同一最终应用 none→既有 bundled：cold initial display1665.563→1583.252ms；long open initial display1521.503→1584.578ms、CPUframe median112.972→110.879ms / P90 937.058→1032.341ms，尾部退步；scroll CPU median35.161→33.56/P90 45.213→43.801ms，heap max median21557→19695KiB，RSS anon92712→81024、file116660→123536KiB。不是新采集规则的实际对测、不是旧/新App对比，也不能宣称手机帧率。
- leak39真实末30轮 Java/native/PSS：browser +36,848B/-12,000B/+185KiB；preview -41,008B/-59,088B/-203KiB；image +40,960B/+8,521,104B/+8,548KiB，native第0→60轮29,942,992→70,143,136B(+40.20MB)，40→60轮70,088,688→70,143,136B趋缓但不等于无泄漏；实际测得窗口1，browser/preview退休activity/view0，image未测这些引用。conversation固定fixture IllegalStateException（seeded conversation did not render），不等价产品所有会话打不开；assistant0点失败原因未定位。两个200轮均0完整样本，任何时延/内存/续航不得虚填，旧应力和Monkey断言仍保留。 
- 最终 stress 前后 hprof 62,545,070→57,807,377B (-7.57%)，Java used17,871,504→12,128,944B(-32.13%)，PSS167,806→170,191KiB(+1.42%)，native19,900,224→23,353,840B(+17.35%)。宿主初boot RSS3,347,988KB，MemAvailable9,966,300→13,212,960KB，SwiftShader无硬件VRAM数值，不能据此断言内存不足或无泄漏；Monkey实际0 pass/1中断/9未执行。

### 实际图包
- `eta39-screens.zip`：42,130,457B，SHA256 a28d709b89338cf3e327dfcf3e8d1f2f5a900d37e5f6902c3be2df8851e04faa，已向用户的私聊交付可打开的原文件。正式862f3fa Etax真实61静态场景、65动画序列2345原帧（63完整37帧、两段普通字号失败只7帧），余4缺失后续序列仅明确旧候选参考，不伪拼；所有源 artifact/尺寸/SHA/XML 独立索引，index.html翻图、逐帧/80ms慢放。同fixture旧版对照有匹配才并列，新界面无之前图明确标注，不把模拟时钟作手机录屏。
- `eta39-android-screens.zip`：534,766B，SHA256 53254cdca360dd88ee2bd6791c5243df4a3ffd500e2982d3069ca3211e84a7ae，最终Android六个正式工件22原PNG均实际目视/校验，LocalWeb横竖/三种悬浮尺寸恢复旋转、接管失败对照、启动与恢复；非最终Etax主包替换，图不进仓库。真实代表图中832展开颈偏长、1768左上黑胶囊略大/横屏很小，仍有真机观感缺口。图包不代表完成每段三轮。

### 交付结论
实际通过的部分留在最终分支；未解决的测试和入口留明确证据，不删除、不放宽、不补造。没有完成的 1、4.2–4.4、5真实40题、6真实唤醒问答、8所有生命周期/继续改、9完整导入/富图、11持久删清单、12真实设备全天性能等留下一轮审核。仅主代码阶段经过真实CI，不把用户电脑或手机表现预先承诺。

## 合入 2026122601 时的审核（2026-12-26）

- 从 `0d001a56` 快进合入，读过相对 `29da7099` 的产品代码改动。
- **长对话压缩会一直失败**：原话清单超过 2000 字或原文 15% 时原来直接报「压不下去」，长对话从此每次都失败。改成按预算少留几条：先留要求和改口，再留新近的，整句留或不留。
- **成品库每次都全库重扫**：打开一次、写一次库就把所有对话读一遍。改成按更新时间、条数、末位和正文总长比对，只扫有变化的。
- **搬对话只能看不能搬**：接上真正的写入（`ExternalChatImporter`），能勾选、有进度、重复不多出一份、单段读不出来只跳过它；带图消息里的文字也读。
- **长图把 Markdown 符号原样画出**：新增 `LongImageText`，标题、粗体、列表、引用、代码、表格都排好；宽 1080。
- **语音 2 项失败是测试误报**：`GetTextLayoutResult` 按最大宽度重建布局，单行气泡比它窄，`hasVisualOverflow` 就是真。改成逐行量文字是否超出气泡，仍然查高度和省略号。
- Lint 那条 `GradleDependency` 原来以 `NewerVersionAvailable` 记在清单里，同一个指纹换了规则名，补进清单。
- 插件升到 1.1.2。
- 没有动：最近任务接管、圈一下就问的入口、网页缩略图、真实应用 40 题、长时间运行。
