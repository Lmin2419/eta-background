
### G1 共用编译缓存，单测与巡检各分三片 — 部分

- 提交 [e6cca7d](https://github.com/Lmin2419/eta-background/commit/e6cca7db9780312b43d0029a9440f9cee52c149e)
- 从起点分支历史工件 17597906046、17742287869 提取 628 类、11 组耗时。用 Gradle 自带 Groovy 实跑分配，历史单测合计 561.08 秒，三片 187.03 / 187.03 / 187.02，巡检合计 1095.67 秒，三片 370.02 / 363.63 / 362.02。更正最慢一组是 detailsWithLocalContent 313.09 秒。这是历史成本分配，墙钟时间未验证。
- 新类按类名散列，巡检按当前测试方法分，Lint 独立。测试合并脚本用三组夹具验证正常、少测、缺片，保留失败报告。YAML 解析通过，核对从 build 到文件末尾与起点逐字相同。追加 B7 的 KSP 参数，未变更版本。
- 目标 15 分钟及 quick 需云端验证。当前下限 3931 / 11，合并其他线时要再加新增条数。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G2 推进角色导入测试的虚拟主线程时钟 — 部分

- 提交 [62baccb](https://github.com/Lmin2419/eta-background/commit/62baccb9a2a4830b6bdf8624182d1e03ddf29160)
- CharacterImportPreviewTest 原本已有条件检查，idle() 只消费已到期回调。改为按帧推进虚拟时钟并向真实 IO 线程让出执行权，原 20 秒硬上限、断言不变。这是可疑点，未证实为历史超时的唯一原因。
- flakes.py 为独立 20 次复现实验保留每份 XML，任何一轮失败则实验失败。通过 Python 语法检查。未拿到前后各 20 次的真实数据，不声称消除偶发失败。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G3 按需覆盖率与五处边界回归 — 部分

- 提交 [fe18ac7](https://github.com/Lmin2419/eta-background/commit/fe18ac7b9b8469094fc57e36c1f3c5e1b9c4cbef)
- app 模块启用 -PcoverageReport :app:koverXmlReportDebug，默认不插桩，不设门槛。coverage.py 支持读取 Kover XML。inventory.md 列了源码与同路径测试行数差前 20，静态行数不能替代实测覆盖率。
- 新 CommercialBoundaryTest 覆盖子代理截断、图片类型、手机整数边界、终端滚动和角色分块，单测汇总下限升到 3936。脚本实跑生成 20 行。编译、覆盖率实测及变异验证待完成。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G4 引入限定规则的 detekt 和异常分类 — 部分

- 提交 [2711c2b](https://github.com/Lmin2419/eta-background/commit/2711c2b824ed91e4bf13bbf947a678aa6b638b7f)
- detekt 1.23.8 命令行使用固定 SHA-256，在 1040 个文件实际生成基线，现有 13 个指纹。CI 针对新增问题保留文件行号。review.py 识别直接遗弃的文件流，正反例通过。
- 337 处匿名 catch 的首轮启发式分类为特定异常回退 214、宽泛回退 72、重新抛错 50、空块 1。分类不是逐条人工审核。未将所有异常吞咽都改为抛出，以免破坏既有降级。依赖类型解析的协程规则尚未覆盖全部调用。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G5 检查 Lint 分类、行号和重复新增 — 部分

- 提交 [f74ab45](https://github.com/Lmin2419/eta-background/commit/f74ab4558a386cb33a34829072c11e903a0e902a)
- 新增 lint_delta.py，按规则和出现次数比较文件、消息、源码指纹，只允许手动生成无错误的基线。四个夹具验证原有警告可过、纯行号移动可过、同一处新增重复会失败、升级为错误会失败。
- :app:lintDebug 尚在运行，未将旧验证目录的报告当成本版。实际基线及 CI 接线等当前报告生成再补。G4 带基线第二次实跑通过。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G6-1 okhttp 5.5.1 — 部分

- 提交 [37b316a](https://github.com/Lmin2419/eta-background/commit/37b316aba687ad47f882baaa81ec3d49e8e5c862)
- 对应 #7，收紧旧版证书信任，不变更业务 TLS 或固定证书逻辑。已读取 Dependabot 更新说明，核对 Maven Central 的 POM 和版本目录 TOML 解析。尚未完成该单独提交的全量、巡检与图像对比。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G6-2 intellijMarkdown 0.7.18 — 部分

- 提交 [51c6fa8](https://github.com/Lmin2419/eta-background/commit/51c6fa850a299c69ec50e9f76fda4b4d57d1c5c7)
- 对应 #2，修长文本解析时间及未闭合注释异常，缩进列表语义可能影响渲染，应重点比对。已读取 Dependabot 更新说明，核对 Maven Central 的 POM 和版本目录 TOML 解析。尚未完成该单独提交的全量、巡检与图像对比。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G6-3 kotlinx-serialization 1.12.0 — 部分

- 提交 [02d7f60](https://github.com/Lmin2419/eta-background/commit/02d7f60c9575706b157d34e0dcfa65d74fdf53a9)
- 对应 #5，含序列化器稳定化与 Proguard 规则修正。跳过旧版 Kotlin 2.4.21 和 Gradle 9.8.2。#3 整组涉及签名和发布所用 Actions，不整包覆盖。已读取 Dependabot 更新说明，核对 Maven Central 的 POM 和版本目录 TOML 解析。尚未完成该单独提交的全量、巡检与图像对比。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G7 按同构建类型记录 APK 体积 — 部分

- 提交 [b4c5b7e](https://github.com/Lmin2419/eta-background/commit/b4c5b7ebfe2fbe0a7c2f642c632c20ecc0d86c16)
- 独立 Debug job 用 apkanalyzer 按包记录 DEX，统计压缩后原生库、资源、字体、资产和 ZIP 开销。仅传账单。与同分支上次同类型比，增加 300000 字节标注。保留签名及发布原文。
- 合成 ZIP 实测增加 300092 字节触发提示，字体计入独立组。尚无相同类型历史账单与可删除项实际节省量，没有删除功能或字体。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G8 在隔离源码副本运行四类变异 — 部分

- 提交 [7f540cc](https://github.com/Lmin2419/eta-background/commit/7f540ccbdeefe5881ca6e5b787dccdbce5c55d42)
- mutations.py 从 git archive HEAD 生成临时树，先跑原版，再逐个改时间线读取、计划链边界、屏幕像素判断、备份修订关联。保留每次测试状态并还原。编译失败、无结果、普通环境异常都不当作检出。ActionSafetyGate 不改。
- 自检四个变异位置各有唯一匹配且产生不同源码。尚未完成四轮编译执行，检出率未知，不能据此声称测试足够。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G5-fix 按实际 Linux 报告拦截新增 Lint 项 — 部分

- 提交 [c09bd38](https://github.com/Lmin2419/eta-background/commit/c09bd38408da3de51abe05c620019241cb1d7519)
- [云端报告](https://github.com/Lmin2419/eta-background/actions/runs/51530158709/job/159257974165) 1017 条警告、0 错误，按类别列在 etax/tools/ci36/lint-inventory.md，StaticFieldLeak 等业务层位置留给合并。没有静默关闭规则，未修改 ABI 和业务层。
- 用原报告及迁到 Windows 路径的副本各自比对，均 0 新增，复制一个已有警告准确报出 1 个新增。校验 YAML 和构建发布段逐字相同。上次汇总任务缺少 Android 命令行测试环境，单独修复。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G1-fix 单独准备引擎回归所需的三个 Shell 工具 — 部分

- 提交 [39ecfbf](https://github.com/Lmin2419/eta-background/commit/39ecfbff002a411175f943951f2316858e8d6ab2)
- [7a1a65e](https://github.com/Lmin2419/eta-background/actions/runs/51530158709) 三个单测分片 3936 项、巡检 11 组，汇总无漏计和跨片重复，Lint 通过。汇总机没有 mksh 导致 15 个引擎测试中 14 个报错。最慢分片光装 Shell 就用时 305 秒。把原命令和依赖并列于共享编译，失败仍阻断 check。YAML 和签名发布段逐字对照通过。
- 此轮未达到 15 分钟。Debug 账单 39641881 B，dex 31498292、字体 1482000、原生库 1698177、资源 2971268。未经 release 缩减不能用作正式包大小。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G6-4 锁定依赖及元数据的 SHA-256 — 部分

- 提交 [cf6e0f0](https://github.com/Lmin2419/eta-background/commit/cf6e0f0cb682a116eae1ed227eb14d0fa45c5fb9)
- Gradle 生成的依赖清单与实际缓存逐件比对，含插件、KSP、Kover、Linux / Windows / macOS 的 AAPT2。共 599 个组件、1324 份文件，开启元数据检查，没有忽略项。旧依赖不放行，回退组件需同步回退相应锁定项。
- XML 与摘要格式逐个校验，配置阶段严格离线 dry-run 通过。本地测试变体跨项目解析中有 5 个变体匹配提示，完整构建和其他平台仍待验证。没有动版本号、签名或发布条件。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G6-5 补齐冷缓存解析时读取的父 POM 和 BOM — 部分

- 提交 [3b81480](https://github.com/Lmin2419/eta-background/commit/3b814802f3f4389220eef83fe5f292c9b644245b)
- [冷缓存](https://github.com/Lmin2419/eta-background/actions/runs/51533937086/job/159266754532) 在配置阶段报告 Guava 33.4.0-jre 父 POM 和 coroutines 1.8.0 BOM 未登记。复查同类依赖，补 7 个 POM，全部从 Maven Central 下载与实际缓存逐字节比对一致。共 606 组件 1331 文件，不添加旧二进制或通配豁免。
- [独立引擎回归](https://github.com/Lmin2419/eta-background/actions/runs/51533937086/job/159266755118) 通过，编译与分片待新一轮核验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G4-source 为 detekt 使用同摘要的 Central 镜像 — 部分

- 提交 [182cacc](https://github.com/Lmin2419/eta-background/commit/182cacccdd05ac762673212d8046ff9acae143a3)
- [上一次运行](https://github.com/Lmin2419/eta-background/actions/runs/51534324880/job/159270803558) detekt 下载收到 HTTP 429，同机 Gradle 未解析到 foojay。前者用 Google 托管的 Central 镜像加原地址备用，下载后仍按原 SHA-256 校验。实取镜像 JAR 校验一致且 bash -n 通过。Gradle 插件下载单独处理。
- 严格依赖检查下的共享编译与引擎回归已通过。本地在隔离副本上使用三项升级依赖的 assembleDebug 成功，不能代替全部分片通过。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G1-plugin 分片共用本次已校验的工具链插件 — 部分

- 提交 [61f00f9](https://github.com/Lmin2419/eta-background/commit/61f00f9b6c06287abc221660de8bba2fffff2b90)
- [上轮 Lint](https://github.com/Lmin2419/eta-background/actions/runs/51534324880/job/159270803558) 在 Settings 初始化时找不到 Foojay 插件。同一次编译已成功解析。仅复制此插件和标记的 POM、module 与 jar，SHA-256 与清单一致才纳入本次共享目录。原始 Gradle 源保留，Debug 体积任务也复用编译。
- 本地从缓存识别并核对四份文件，未上传用户目录。YAML 与原签名发布段对照通过，待 Actions 验证。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G1-cold 在首次编译前准备已锁定的插件 — 部分

- 提交 [95bfb09](https://github.com/Lmin2419/eta-background/commit/95bfb095a4188c73e4bb01bf568704b83568b75f)
- [8bd45e0](https://github.com/Lmin2419/eta-background/actions/runs/51536195773/job/159274096972) 共享编译在创建缓存之前便未能解析工具链。改到 Gradle 初始化之前：本地没有已锁定内容时只向官方插件库读取对应文件，验证后写入临时目录。CI 初始化脚本为 Maven Central 插件依赖配置镜像，生产构建不使用该脚本。
- 空缓存从官方渠道取得 4 个文件，逐个验证并与已用缓存的原件逐字节比较一致。未加入凭据、未关闭校验。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G8-results 在四个隔离副本验证故意改坏的代码 — 完成

- 提交 [6c99a08](https://github.com/Lmin2419/eta-background/commit/6c99a08f696498303ec0a13400f8593942714624)
- JDK 25、Kotlin 2.5、JUnit 4.13.2，沿用 G 的编译产物并核对 4 个源文件。用脚本中的 apply_case 分别编译到临时目录，每次只在测试进程前置一个变异。Robolectric 本地默认 SDK 36，JDK 先完成自身校验初始化。首次环境缺默认 SDK 37 且初始化次序错误的结果已排除，干净基线 43/43 通过。以下为实际独立运行结果，非全套 Gradle 重建。未改产品文件。

|位置|变异|失败 / 运行|结果|
|---|---|---|---|
|ActionTimeline|返回空列表|2 / 2|操作序列断言命中|
|ScheduledTaskChains|最大步数边界提前 1|1 / 6|合法链被拒|
|ScreenPicture|格子判断反转|3 / 11|识别变化与点击断言命中|
|EtaBackupValidation|删掉修订所属会话登记|1 / 24|正常往返抛 EtaBackupException|

- 4/4 被现有测试抓到，无存活项。修正脚本对备份失败的分类，仅匹配实际测试名、异常类及验证器栈帧。4 条判别正反检查通过。无越界。留给合并时再完整跑归档重建模式。
- [此前全量](https://github.com/Lmin2419/eta-background/actions/runs/51536553166) 07:30:58Z 至 07:45:19Z，14 分 21 秒，单测 3936、巡检 11，签名和发布跳过。G2 单独的 importedCardsStartWithTheirOwnDefaultGreeting 本机重载下发生过 1 次超时，隔离后手动建立新 JUnit 实例连跑 20 次，20/20 通过。尚未完成 CI 全量连续 20 轮。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G6-benchmark 补齐可选性能模块的严格依赖校验 — 部分

- 提交 [453d958](https://github.com/Lmin2419/eta-background/commit/453d9587a98daa51f18d66ca7888578acaa0be95)
- [前一轮](https://github.com/Lmin2419/eta-background/actions/runs/51540141356) 三片单测、三片巡检、Lint 和体积账单全绿。复核 A7 时发现启用 eta.benchmark 后还需要另一组依赖。仅增补 210 个 SHA-256，旧 1331 项逐一比对未改变，未扩充信任范围。
- 在独立副本解析 benchmark 的编译和运行配置，新增项逐个核对 Gradle 缓存文件字节。移除写入参数，严格离线重跑解析 24 和 43 个文件，0 缺失。未启动模拟器，未动宏基准源码。首次校验值来自解析到的依赖，未独立核对厂商签名。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G2-isolation 角色导入的每条用例使用独立 Room 数据库 — 部分

- 提交 [cf7ab6e](https://github.com/Lmin2419/eta-background/commit/cf7ab6e5d767033482b970b193058563785eddf3)
- 上一轮 [分片、巡检和 Lint 全过](https://github.com/Lmin2419/eta-background/actions/runs/51542698897)。本机重载下曾在确认角色导入后等待 importedCharacterId 超时，原测试在共享 eta.db 上删除、重建，与仓库的测试隔离要求冲突。改为 TestDatabaseRule 单独创建并关闭每个测试库，原断言、20 秒上限和协程取消保持不变。仅涉及 G2 指定的测试文件，无业务改动。
- JDK 25 重新编译测试类，Robolectric 单 JVM 内独立运行 importedCardsStartWithTheirOwnDefaultGreeting 20 次，20/20 通过。不能据此确认历史超时全由锁库造成，未将单例重复视同分片全套前后各 20 遍。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G1-network 给 Gradle 首次下载留足网络等待时间 — 部分

- 提交 [c3f3a64](https://github.com/Lmin2419/eta-background/commit/c3f3a64461bcb28a53903a36235ad9ca95952cff)
- [size_report](https://github.com/Lmin2419/eta-background/actions/runs/51545443016/job/159307456161) 在下载 Gradle 9.9.3 时精确触发 10000ms 网络超时，任务还没开始编译。只把 wrapper 的连接和读取超时提高到 60s，正常下载不额外等待。
- 逐字比对其余属性及 build 起的整个工作流，保持 0 次重试、分发地址校验、签名和发布条件。分片、Lint、报告仍须全部通过，此改动不能保证网络可达或 15 分钟时限。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G3-proof 核验五个边界测试并记录 Kover 未覆盖行排名 — 部分

- 提交 [3ce1ddc](https://github.com/Lmin2419/eta-background/commit/3ce1ddcbf0aaafb3822ade79bef494f1da959060)
- CommercialBoundaryTest 原样运行 5/5 通过。在工作树外将 5 处源码分别改坏并单独装入测试类路径。子代理截断代理对、忽略 JPEG 字节、电话整数上限加一、未测量就滚动、角色分段切断代理对，每个副本都只触发对应的一条断言，5/5 检出。mutations.py 收入这些变异，含 G8 共核对 9 个唯一位置。
- 本地广域插桩用了 40 分 38 秒，3894 条，21 失败、5 跳过。错误包含 Robolectric MavenArtifactFetcher、Java 提供者初始化失败和 ADB 用例断言。保留失败，利用已生成的二进制数据离线生成 13 MiB XML，未再次执行用例。[未覆盖行数前 20](../../tools/ci36/coverage-sample.md) 是不完整样本。不要用它认定全量通过。
- 框架插桩还报 AndroidX Window 扩展类缺失。应用源码的 1040 个 Kotlin 与 11 个 Java 文件分别归 io.github.mangi 和 com.eta，现仅插桩这两组。27 条同一对照用例两种插桩 27/27，单次耗时 71.552 → 63.166 秒。Gradle 任务图及脚本编译通过。正常构建仍默认关，留给合并复跑完整覆盖率。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G2-trials 在独立云端作业中做角色导入修复前后各二十次对照 — 部分

- 提交 [293e81e](https://github.com/Lmin2419/eta-background/commit/293e81e96c88391942f504640543a41e96b30196)
- 仅本次 G2-trials 记录提交触发两台隔离的云端机器。对照组只取起点原测试并核对 SHA-256，修订组用当前测试，两者沿用本提交同一产品代码。每组 20 次独立整类执行，每次 20 条用例。保存各轮 XML，有一轮报错、缺失、重复或跳过即记失败，不冲掉正常三片回归结果。此实验覆盖已知不稳定类，不能替代全套 20 轮。
- 用真实 20 条 XML 及缺失、重复、非零退出码四种输入验证，YAML 解析和发布脚本逐字比对通过。模拟器及正式包不参与。前后实跑数字以当前提交 character_trials 两个作业为准，不预写零失败。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。

### G2-audit 核对角色导入二十轮的逐项结果与方法清单 — 部分

- 提交 [531c82b](https://github.com/Lmin2419/eta-background/commit/531c82b95d0f79c37d2890a58f891331f9f991a5)
- [对照实验](https://github.com/Lmin2419/eta-background/actions/runs/51550711073) 两组各 20 份 XML，各 400 条。旧版第 16 轮 qrCapacityOffersAFullLinkOrAFileAtLargeFont 用时 20.361 秒，等角色库可点击超时，399/400 通过。修改组 400/400 通过，均无跳过。实验总状态失败，因为旧版对照触发了故障。常规回归 3936 条、巡检 11 组、Lint、引擎和体积检查成功。实验并行占用两台机器，整轮约 22 分钟。不能据此证明唯一根因或全套连续 20 轮通过。
- flakes.py 逐项比对检出版本的测试名，防止被同数目的其他用例替换。对照组工件 17754606716、实验组 17755335361 实跑复核，另测替换方法、缺 XML、跨轮重复、非零退出，全部正确拦截。无越界，不更改原断言。留给合并按相同方法扩大复现范围。
- 本包自检通过 12 项接线、三语与 diff 检查。[分支 CI](https://github.com/Lmin2419/eta-background/actions?query=branch%3Acodex36%2Fg) 以最后一轮实际结果为准，取消的轮次不算通过。
