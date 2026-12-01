# D1 长对话基线

同一套 Compose 对话列表分别装入 500 和 1,200 条合成消息。消息中包含普通文本、Markdown 列表、表格和代码块。测试在对话的前、中、后三处滚动。每个位置预热 12 帧，再测 30 帧。输出保存在 `app/build/reports/eta-stage3/`。

在仓库根目录执行以下 PowerShell 命令。

```powershell
$env:ETA_STAGE3_BASELINE = '1'
.\gradlew.bat :app:testDebugUnitTest --tests '*AgentChatLongConversationTest' --rerun-tasks
```

2026-12-02 在 Windows、Robolectric API 36 的一次本机记录如下。

| 消息数 | 实际滚动帧 | 滚动渲染中位数 | 滚动渲染 P95 | 同时可见条目上限 |
| ---: | ---: | ---: | ---: | ---: |
| 500 | 90 | 7.73 ms | 13.88 ms | 11 |
| 1,200 | 90 | 8.95 ms | 25.55 ms | 11 |

JSON 还记录了从挂载 Compose 到首次绘制可见条目的耗时，以及测试时登记的背景采样源。宿主 JVM 预热和用例顺序会影响首帧。这里的耗时只覆盖 Robolectric 的 CPU 绘制路径。真机冷启动、首帧和滚动掉帧留给 Macrobenchmark 独立测量。
