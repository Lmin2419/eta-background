# 43.8.4 运行与无障碍服务

从合成点 `29420711` 起，两个服务各保留自身的生命周期和并发协调。运行服务从 2304 行降到 1994 行，无障碍服务从 2834 行降到 2270 行。每个独立职责单独提交，有自己的测试。

| 组件 | 负责什么 | 回归场景 |
| --- | --- | --- |
| [RuntimeResults](../../../app/src/main/kotlin/io/github/mangi/eta/agent/runtime/RuntimeResults.kt) | 提交运行终态、归档，通过原消息协议交付结果和重连事件 | [重连时先历史、再确认、再实时事件，找不到运行时拒绝附着](../../../app/src/test/kotlin/io/github/mangi/eta/agent/runtime/RuntimeResultsTest.kt) |
| [AccessibilityScreenshotCapture](../../../app/src/main/kotlin/io/github/mangi/eta/agent/accessibility/AccessibilityScreenshotCapture.kt) | 排除窗口、请求截图、合并图层和回收迟到的位图 | [有排除要求时无法辨认的应用窗口阻断截图，活动入口窗口仍须排除，提交回调均仅一次](../../../app/src/test/kotlin/io/github/mangi/eta/agent/accessibility/AccessibilityScreenshotCaptureTest.kt) |
| [ScrollTargetPolicy](../../../app/src/main/kotlin/io/github/mangi/eta/agent/accessibility/ScrollTargetPolicy.kt) | 根据节点可见范围和动作能力挑选滚动目标与系统动作 | [横向翻页器内选纵向列表，显式方向动作优先，通用动作带正确方向](../../../app/src/test/kotlin/io/github/mangi/eta/agent/accessibility/ScrollTargetPolicyTest.kt) |

服务仍在分发消息之前检查发送方并处理被拒请求的描述符。结果的提交顺序、队列、销毁时机和查询的归属检查不变。截图线程池仍跨重连共享，限流状态仍按服务隔离。

保留浮窗和运行切换的协同代码。它们共同读写当前显示的运行、暂停状态、输入焦点及多个窗口的生命周期。单独移出窗口创建函数会暴露这些可变状态。无障碍的节点校验、滚动动作执行和回执仍共享服务的节点读取线程、动作锁和事件序列，选目标的组件不参与输入派发。

本地通过 `git diff --check`、`etax/check_hooks.sh` 和三语检查。无障碍拆出的两项和对应测试用本地 Kotlin 编译器及 Android SDK 做了独立编译检查，服务入口、日志与安全依赖用替身隔离。随后直接加载合成版构建产物，新增六条 Robolectric 用例全部通过。同进程还重复运行了三轮预览窗口七项测试，总计 27 项通过。合成后的页面逐像素和设备回归另记。
