# 10.5 · 守着电源键（试用）

仅离线核验过的内容列在下方。vivo X Fold6 没验过。

- 引擎标识升到 `20261227-e63-power-watch`，App 版本不动。用合成的 16/24 字节 input_event 测了短按、长按、双按、音量先按与后按、两个设备、半包、不完整流、失联与丢事件。离线测试通过。按住 450 毫秒触发一次，松手后 400 毫秒内再按视作连按，其他键不留存。
- 新增独立的 `PowerKeyWatch` 入口。只在 shell 用户、当前用户、PANG 为语音服务时启动。按能力打开电源和音量相关输入设备，阻塞等待读取，不接收外部指令。每次触发核验应用和语音服务，读取系统受 DUMP 权限保护的最近一秒可见标记，先收起系统对话框再交给系统唤醒。设备能力解析离线测试、独立 dex 编译和语音服务 Kotlin 定向编译通过。尚未以此证明手机上的命令权限、时序或系统菜单行为。
- `power.sh` 仅允许用户自己的 shell 私有目录，核对 UID、进程名、启动时钟后才停止，关闭时删指定文件。入口脚本随 APK 嵌入，独立于虚拟屏部署。mksh 第一轮在读取启动时钟时多转义了一次，修正后用 mksh、BusyBox ash、sh 和 Toybox flock 跑启停、重复启动、错启动时钟、清理均通过；使用的是主机占位子进程，未替代安卓实测。再次嵌入并逐字节比对脚本通过。
- App 部署只用内置无线调试的 shell 会话。按用户分目录，脚本与 dex 都从 APK 取，校验 UID、文件权限和 SHA-256。同版幂等启动，异版先停再换，启动后另查进程，停止后再查文件。定向 JUnit 3 项通过，覆盖首次安装、损坏、撤回授权、PID 不一致、同版重连、升级、重复关闭。
- 开关状态写在本机不备份目录，缺失或内容异常不能启动。用户关闭先落“只清理”，即使无线调试中断也不允许开机重新拉起。已开启才在开机或覆盖安装时按 Wi-Fi 状态接续，用系统网络回调和单次任务，不常驻轮询。失败仅提醒一次，点击后重试。定向 Kotlin 编译和 JUnit（包含 Robolectric）5 项通过。首次缺本 worktree 的测试 APK，生成资源后重跑已通过。编译使用块 10 已生成的资源类，Manifest 的升级广播接线及三语文案在块 10 汇总分支；本分支未单独跑全量。
- 复核随包内容。用本 worktree 生成的测试 APK 资源包逐字节比对了 `assets/eta-engine/power.sh`、`assets/vdrive.dex`，确认同 dex 内有快捷入口。补上实际触发前的二次授权检查，缺授权、已关闭、等清理或服务无明确回复都不触发；关闭时就算 ADB 断开，下一次长按读到“关”会退出，文件等重连后清理。补丁后重新跑定向 JUnit 5 项、引擎离线测试 2 项和 dex 嵌入，均通过。签名 APK 和真机未验。
- 增加 Robolectric Android 16/17 两个服务回执测试。构建实际 `EtaVoiceInteractionService`，分别核对默认关闭、按用户选择开启、刚出现、一秒后、正在关闭五个结果，断言只有开关和近期可见性两项。最新定向 JUnit 总计 7 项通过。这里是服务单测，模拟器按实体键结果另见块 10。

## 321594c1 云端首轮和权限分支修正

- [安卓 16](https://github.com/Lmin2419/eta-background/actions/runs/52019606100/job/160848719897) 和 [安卓 17](https://github.com/Lmin2419/eta-background/actions/runs/52019606100/job/160848720118) 的 presses.jsonl（工件 17942568006、17942168310）都显示长按 0/30，窗口数全为零。短按各 30/30，杀进程后各 2/2，清理后残留各为 0。空闲 1800.216 秒和 1800.164 秒，CPU 均增加 0 ticks，模拟电池读数不变。以上只属于修订前的模拟器，不能推断真机功耗。
- 核查 AOSP 的 [Shell 清单](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/packages/Shell/AndroidManifest.xml)、[接口权限](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/core/java/com/android/internal/app/IVoiceInteractionManagerService.aidl)和[命令回执](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/voiceinteraction/java/com/android/server/voiceinteraction/VoiceInteractionManagerServiceShellCommand.java)。系统 shell 申请了收起菜单的权限，未申请 ACCESS_VOICE_INTERACTION_SERVICE。命令捕获权限拒绝时，向标准输出写异常并返回 1；成功可为空，回调失败时也可能返回 0。首轮没有留命令回执，未证明就是这条路径。
- 原实现丢掉非零回执，现仅在明确拒绝这一项权限或明确不支持 show 时，重新核对当前用户、默认助理、语音服务、开关和一秒去重，经公开 ACTION_ASSIST 进入 PANG。超时、失败回调、返回 false 和不明结果均不重试。原锁屏流程保留，不申请系统权限。新增分支测试后，守键测试 3 项与 e63 dex 编译通过，等待新云端实测。

## 启动时的证据

[be428957 安卓 17](https://github.com/Lmin2419/eta-background/actions/runs/52029515732/job/160879713164) 在第一次启动时非零退出。启动前授权为开，近期窗口为空，系统可收起菜单。清理后文件和进程为零。没有进入长按，故不能认定为 show 命令权限问题，也没有得到脚本实际退出码。现只允许启动阶段的只读身份查询无应答时再读一次，有明确不匹配立即退出。真实按键的唤起动作不重试。启动失败只借用未发布的进程临时文件传固定枚举，读完删除，脚本返回 81 用户、82 语音服务、83 默认助理、84 设备能力查询、85 无可读电源来源、86 初始化异常。没有写入按键、命令原文、组件或异常。云端收集退出码，非零照样失败。21 项脚本测试、3 组离线回归及 dex 重编译通过，三种 shell 验了 83、清理和后续启停。

## 合成 7f44628b 的真实按键结果

| 核对项 | [安卓 17](https://github.com/Lmin2419/eta-background/actions/runs/52044329868/job/160929463105) | [安卓 16](https://github.com/Lmin2419/eta-background/actions/runs/52044329868/job/160929464019) |
| --- | --- | --- |
| 系统菜单值 1、默认未开启、主动开启后单实例 | 通过，UID 2000 | 通过，UID 2000 |
| 长按 30 次 | 30 次唯一窗口，中位 2421.5ms，首次 5244ms | 前三次 9348ms、没有窗口且屏幕熄灭、2753ms，此后模拟器进程崩溃 |
| 短按 30 次 | 30 次亮灭均正确，0 误唤起 | 未执行 |
| 空闲半小时 | 1800.272s，100Hz，增量 0 tick，模拟电池 100% 到 100%，电荷计数 10000 不变 | 未执行 |
| 进程终止后再短按两次 | 正常熄屏、亮屏 | 未执行 |
| 重新启用、关闭、查残留 | 进程 0、文件 0 | 宿主退出，清理没验完 |

两组的测试进程都通过读回确认了默认助理和语音服务。安卓 17 第 1 和 30 次后的系统记录都含请求和直接命令权限拒绝信号。实际看到的窗口是完整唤起路径的结果，不能声称系统 shell 有直接命令权限。数值来自两份 presses.jsonl 和宿主 exit.txt。安卓 16 的模拟器宿主退出 139，不能将中断之后没有采到的数据当作零。上一版安卓 17 也有一次首按迟到，本版单次完整跑过仍需真机验证。模拟电量不代表实际耗电。

没有在 vivo 上试过读取输入设备、实际弹出的电源菜单、重启后 Wi-Fi 自动重接、双击相机和紧急按键。没有在任何真机试长按强制重启。
