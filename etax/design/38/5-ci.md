# 第五项 · 云端回归

## 从设置返回

- [71ca288 的 profile](https://github.com/Lmin2419/eta-background/actions/runs/51756252958/job/160000649309) 在 ChatBenchmark.kt:120 等所有 Settings 文本消失时失败。先复核返回路径。EtaLevelHost 管 Home 里面的首页与聊天，RowFlight 需要对应列表行。侧栏进入设置先把 hubDrawerOpen 置 false 再 pushRoute。设置返回钮直连 popRoute，空搜索不拦返回。没有足够证据修改这三处导航。
- [bb539cc 的 pages](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085789) 实绘 `pages/page-0-Home.png` 和 `pages/page-1-Settings.png` 均为 720×1280 双栏。首页左侧常驻 Settings 入口，设置页有两个 Settings 标题。AgentAppRoot.kt:1901 和 1911 也分别写了入口和分栏标题，所以全屏查同一个词既能误判进入，又无法判断退出。
- 保留聊天、侧栏、任务和单栏的原始检查。双栏进设置前记同名链接数量和边界，进后要求新增标题与 Default Model 正文。返回要求 Back 及正文均消失、首页按钮恢复，最终所有同名文本与进入前精确一致。日志只补固定失败代号，不输出节点或输入。未重跑云端，未本地编译。

## 06 最近任务的回调分流

- [bb539cc 的 root](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085679) 两次点同一任务 8，系统各记一条 wm_task_moved，均为原屏 4、top=1。两次都没有 wm_task_to_front、换屏、任务重建或移除。接管 0→0、忽略 2→2，主屏仍无该任务。失败取证后，主屏对照点同一任务同时有 moved 和 to_front，状态保留。[71ca288 的 shell](https://github.com/Lmin2419/eta-background/actions/runs/51756252958/job/160000648389) 在屏 3 一致。
- Android 16 的 [Task.updateTaskMovement](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-16.0.0_r1/services/core/java/com/android/server/wm/Task.java#1308) 先写 moved。[TaskDisplayArea.onLeafTaskMoved](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-16.0.0_r1/services/core/java/com/android/server/wm/TaskDisplayArea.java#465) 发现同一屏上回置顶的还是该任务则提前返回，后面的 to_front 和通知一起被跳过。主屏对照先回桌面会改变该屏的上回置顶任务，隐藏屏没有这一步。
- [从最近任务提起已有窗口](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-16.0.0_r1/services/core/java/com/android/server/wm/ActivityTaskSupervisor.java#2906) 还会走 [ActivityStarter](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-16.0.0_r1/services/core/java/com/android/server/wm/ActivityStarter.java#1633) 的 restart 通知。普通新 Intent 投给顶层也能走此分支，单凭它接管会误把后台内容挪上主屏。
- 在已有监听器分开记当前任务的 raise 和 restart，后者限同一后台屏，只记任务号、屏号、主屏桌面或最近任务类型和布尔量。逐次点击比较两种回调计数。接管路径未接入 restart。仍要求本次产生新接管记录、原任务到主屏、原画面状态保留。
- 用假日志核对同名数字前缀、错屏、普通 restart、raise、忙时忽略、真实接管分别计数，额外文本和非法类型未入回执。未编译，尚未取得新回调云端证据，06 未通过。

## shell 作业取插件时的 429

- [bb539cc 的 shell](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085720) 在 Build debug 解析 classpath 时访问 Maven Central 的 KSP 2.3.15 标记 POM，HEAD 返回 429，后续仓库禁用。尚未启动模拟器，不能把这次失败计入 06 的样本。
- 模拟器的 pluginManagement 已经有相同 KSP 组镜像，buildscript 的同一镜像却只允许 Kotlin。给 buildscript 也纳入 com.google.devtools.ksp，原有仓库、版本、验证规则都保留。该 POM 在镜像 HEAD 200，GET 的 SHA-256 与 gradle/verification-metadata.xml:336 完全一致。YAML 和步骤 bash -n 检查通过。镜像也可能限流，待新云端结果确认。

## pages 中断取证

- [71ca288](https://github.com/Lmin2419/eta-background/actions/runs/51756252958/job/160000649252) 的 page=2 是 AppearanceSettings，08:44:36 已报 ready 和 back=2 finishing=false，约 29 秒后 shell 退出 255，无 instrumentation 最终结果。该处在下一次 resumePageHost 前后，日志不足以确认应用崩溃、卡死或传输断开。bb539cc 的同一路径跑过 70 页和 69 个返回。
- 仅在该命令管道失败时留两端退出码、模拟器进程存活、传输状态、该测试包近期 ANR/崩溃/终止事件时间和固定类别。不给原始系统日志，不重试，原样返回失败码。后续所有页面、前台、返回、文件和图像断言不变。
- bash -n 及临时 Bash 桩测试通过。成功不写诊断，退出 255、9、23 各自保真。另测传输超时、非法状态、其它包同名前缀及附带私文均未漏出原文。未操作设备。

## 06 追加云测取证

- [Android 16 启动最近任务](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-16.0.0_r1/services/core/java/com/android/server/wm/ActivityTaskSupervisor.java#2858) 在系统最近任务调用的常规路径先提起主屏 Home 根任务，再提起目标。用现有 AVD 的事件记录核对同一系统线程、相邻且间隔不超过 100 ms 的两次新置顶。这个时间只用于分类取证。
- [Launcher3 的 TaskView](https://android.googlesource.com/platform/packages/apps/Launcher3/+/refs/tags/android-16.0.0_r1/quickstep/src/com/android/quickstep/views/TaskView.kt#1383) 在静态卡片调用成功后打印精确任务号。仅在一次性模拟器按当前桌面 UID、TaskView 标签、指定任务号的完整固定消息对比点击前后次数，主屏对照也测。镜像可能关闭调试日志或不走静态卡，零次数不能反推没有点中。
- 只增加 smoke/run.py 取证。报告不导出桌面包名、UID、窗口或日志原文。引擎不读系统日志，接管三项原断言照旧。临时假数据验证正确顺序、错线程、错屏、过时、相似任务号、重复旧记录与来源未知，两个新信号都出现但未接管时接管计数仍为零。等待真实云测，未认作 06 通过。

## stress 断线后的副本路径

- [bb539cc 的 stress](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010086152) 完成 30 轮窗口循环，第一个 Monkey 种子 361 在 62 秒退出 255。09:10:31 UTC 宿主明确报 emulator 进程段错误。362 至 370 全部离线，十轮均未达要求。未能确定模拟器段错误的起因。
- 脚本建立快照后会把 work-avd 中的 .ini 复制进缓存。之前换目录按缓存路径前缀替换，遇到 .ini 已指向 work-avd 时，新机仍可能指向刚退出的旧目录。没有启动日志能证明这就是九次离线的唯一原因。
- 仅将每个新副本的 .ini 绑定到本副本的绝对路径，清除该副本里的锁。GPU、快照方式、种子、超时、失败退出和断言原样保留。bash -n 通过。临时目录模拟首次复制、快照回拷旧路径、恢复复制，确认工作机和缓存锁仍在，副本无锁，已有目录和软链不被覆盖。未操作设备。

## 04033a6 完整终态（2026-12-25 10:52:53 UTC）

两条指定工作流均已结束。Etax 失败：实际合并 XML 4391 项，4385 通过、6 跳过、0 失败/错误，Lint 两项新增（UnusedResources、UseKtx），待恢复合成验证。模拟器 5 成功、4 失败：select、profile、overlay、recovery、launch 成功；root、shell、pages、stress 失败。root/shell 原接管断言未通过，pages 首次 local web 失败，均不可写成通过。

实际下载 [stress 17842434944](https://github.com/Lmin2419/eta-background/actions/runs/51768472841/artifacts/17842434944) 并读原文件：30 轮预览关闭全数 released/destroyed/detached/hostFocused=true，instrumentation result=OK；seed 361 `rc=124 elapsed=300`，达到原时长/退出码条件。seed 362 `rc=255 elapsed=44 disconnected`，seed 363–370 全部 UNEXECUTED: offline，整体 stress 失败。不能凭这些证据确定离线源于产品或模拟器基础设施，保留原断言。不得用 30 轮通过抵消 Monkey 失败。profile 已完成但只比较已有 bundled 与 none，未测新规则。

## 5015c425 第二批实际终态与第三批验证
- [Etax 51773906892](https://github.com/Lmin2419/eta-background/actions/runs/51773906892) 失败: 4392 total/4386 pass/6 skip/0 error/failure，实际 XML 复算；978 warnings/1 unexpected：`R.string.web_tools_overview_builtin_note` 确认无引用，UseKtx 已不再出现新增差异。第三批只删除三语旧资源而非更改基线。
- [Android 51773906829](https://github.com/Lmin2419/eta-background/actions/runs/51773906829) 失败：6 success（select、recovery、launch、profile、overlay、pages），3 failure（root 依赖403、shell 06失败、stress）。[pages](https://github.com/Lmin2419/eta-background/actions/runs/51773906829/job/160057601830) `localWeb=script,dialog-cancel,header,rotation,return` 测试成功但实际首屏黑、横屏采样未稳定，另外保留视觉缺口。root [160057601668](https://github.com/Lmin2419/eta-background/actions/runs/51773906829/job/160057601668) 未跑到设备；shell [160057601722](https://github.com/Lmin2419/eta-background/actions/runs/51773906829/job/160057601722) 两次 takeover=0→0、restart 1→2→3，保持原接管断言未通过。profile 既有 bundled vs none，冷启动1358.77→1397.97 ms、滑动中位23.97→20.48/P90 31.91→25.45；并非新规则或真实手机以及500/1200同机新旧对照。实际读 [stress 17846285512](https://github.com/Lmin2419/eta-background/actions/runs/51773906829/artifacts/17846285512)：30轮预览关闭全部释放回执通过，seed361 56秒 rc255 disconnect，362–370 全部未运行，整个 job失败。未证明是应用导致断线。
- 第三批验证 Etax [51780638734](https://github.com/Lmin2419/eta-background/actions/runs/51780638734) 第一次 unit2 配置阶段 KSP POM Maven HEAD 429，3936 最低量门槛保持，汇总正确拒绝不全报告。正常重跑失败任务后最终 [160091620372](https://github.com/Lmin2419/eta-background/actions/runs/51780638734/job/160091620372) 成功，第二次尝试实际核对三分区 [unit0](https://github.com/Lmin2419/eta-background/actions/runs/51780638734/artifacts/17847486812)、[unit1](https://github.com/Lmin2419/eta-background/actions/runs/51780638734/artifacts/17846852161)、[unit2](https://github.com/Lmin2419/eta-background/actions/runs/51780638734/artifacts/17848066917) 的765份 XML：4405 总数、4399 通过、6 跳过、0 failure/error，无跨分区重复；页面巡检11/11、977 warnings 0 unexpected、三语0错，[Debug APK](https://github.com/Lmin2419/eta-background/actions/runs/51780638734/artifacts/17847341615) 40,915,145 字节，签名/发布作业跳过；性能独立工作流 [51780638882](https://github.com/Lmin2419/eta-background/actions/runs/51780638882) 同样成功并验证十轮完整原始记录，见 history.md。两份验证 harness 不进入正式 all；加严的稳定本地网页测试需要最终 Android 云端复测。
