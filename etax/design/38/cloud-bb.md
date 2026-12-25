# bb539cc 云端回执

只核对 codex38/all 的 `bb539cc455a8afbec165d0ccb15f885f37ffc759`，2026-12-25 08:58:27 UTC 触发，两个工作流都已结束。后续本地修订未计入。

## [Etax Build 51759157828](https://github.com/Lmin2419/eta-background/actions/runs/51759157828) 成功

- 17 个作业成功，4 个按工作流条件跳过（角色试验、完整试验、签名 APK、发布）。共享编译、引擎、五组 DSH、体积、Lint、三组单测、三组页面巡检及两组合并检查通过。
- [引擎](https://github.com/Lmin2419/eta-background/actions/runs/51759157828/job/160010142621) 15 项 Python 测试均通过。DSH 五组 latest、next、0.2.1-rc.2、0.3.0-rc.4、0.3.0-rc.5 各 79 项全通过。debug-size/size.json 报调试 APK 40,708,869 字节，未打签名发布包。
- [合并作业 160015823959](https://github.com/Lmin2419/eta-background/actions/runs/51759157828/job/160015823959) 输出 `unit 4340 []`、`996 warnings, 0 unexpected`。下载三份单测产物并逐份读取 JUnit XML。4340 个用例中 **4334 通过、6 跳过、0 失败、0 错误**。三个分片分别为 1007、1321、2012 项，含 2、1、3 项跳过。跳过的是 DesktopBridgeClientE2ETest 两项、ScreenOperatorLiveTest 一项、AdbHostInteropTest 三项。未将跳过算作通过。
- [页面巡检 160016416095](https://github.com/Lmin2419/eta-background/actions/runs/51759157828/job/160016416095) 输出 `crawl 11 []`，另核对 page-crawl.zip，11 个用例均通过，没有跳过。

## [Eta disposable Android 51759157844](https://github.com/Lmin2419/eta-background/actions/runs/51759157844) 失败

- 5 个作业成功，4 个作业失败，无跳过或取消。select 选择了全部 8 套，模拟器 4 套成功，4 套失败。
- [launch](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085790) 五次 COLD，TotalTime 依次为 5363、9888、6384、5861、4806 ms，中位数 5861 ms。这里只是模拟器的调试包启动结果。
- [overlay](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085730) 的 1080×2280、1768×2208、832×2268 三组分别记录展开、收起、恢复、旋转及转回，均为 settled500=true 和 result=OK。三组前后 ANR 清单均空。
- [recovery](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085717) 从旧版升级后验证成功，强制终止进程后冷启成功。lossTool、lossText 两项主动中断后，lossVerify、verify 均为 OK。仅能证明已测的两处。
- pages [160010085789](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085789) 有 70 张页面图、69 个返回、4 页前台内容校验，100 页文档在 API 36 预览 173 ms，日志为 `image=false scan=true`。
- [root 160010085679](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085679) 01 至 05 通过，隐藏屏与主屏分别核对 10 项查找并恢复输入。06-recents 两次点击 task 8 都只有 `wm_task_moved` 到原屏 4 顶层，无 `wm_task_to_front`，接管 0→0、忽略 2→2。等待本次点击产生新 e53 事件超时。之前两次忙时忽略属于接管试验前。主屏对照能令同一张卡同时出现 moved 和 to_front，不能据此给 06 算通过。Android 16 TaskDisplayArea.onLeafTaskMoved 会在同屏仍是上个置顶任务时去重，和此处日志一致。
- [shell 160010085720](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085720) 在 Build debug 阶段配置 classpath 失败。Maven Central 对 KSP 2.3.15 插件 POM 的 HEAD 返回 429，另有 57 个同因错误。这次没有跑到 06。上一轮 [71ca288 的 shell 160000648389](https://github.com/Lmin2419/eta-background/actions/runs/51756252958/job/160000648389) 跑到 06 后在原屏 3 同样两次只记录 moved。
- [profile 160010085795](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085795) 在收集基线时抛出 `IllegalStateException ChatBenchmark.kt:120 ChatBenchmark.kt:93`，没有 none / bundled 可比数据。实际的双栏页面图（页 0 与 1）显示首页左栏常驻 Settings 链接。返回后等待全窗口不再有任何 Settings 文本的条件错误。后续 5-ci 的 f8350b3 改为核对新增标题、正文及原有首页链接位置，尚未云测。
- [stress 160010086152](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010086152) 最后于 09:38 UTC 失败。先跑的 30 轮页面循环在 09:09:28 报 OK。逐行核对 [回执](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/artifacts/17840505832)，浏览器 30 次打开均为 2 窗，预览关闭均有释放回执，循环前后都只有 1 窗。PSS 172988→174654 KB，native 19624624→24077616 B，不能据此保证长期内存稳定。
- 随后的 Monkey 361 只跑了 62 / 300 秒，返回 255，设备断开。09:10:31.3709529 的宿主日志明确指出 emulator 进程 10173 发生 Segmentation fault (core dumped)。这不能证明应用崩溃，触发该崩溃的具体原因未知。362 至 370 每个产物都是 UNEXECUTED: offline。全程 0 / 10 完整，未拿前半的 OK 抵消后半失败。脚本回拷快照时 .ini 可保留 work-avd 绝对路径，恢复时原替换只能识别缓存路径，无法保证切换到新副本。旧产物没有恢复机启动日志，不能断言九次离线只由这个问题引起。
