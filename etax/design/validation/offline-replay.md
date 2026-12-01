# D4 离线回放

首份夹具 `app/src/test/resources/replay/local-plan-protected.json` 是合成本地场景。它记录计划状态、受保护应用被拒绝的结果，以及计划中已完成、跳过的步数。测试会把这些输入交给项目里的 `RoutingToolExecutor`、`ActionSafetyGate` 和 `PlanTool`。它还统计本地执行器被调用的次数，用来发现“已经报告拒绝却仍然执行”的回归。

在仓库根目录运行以下命令。

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*OfflinePolicyReplayTest' --tests '*AgentModelClientLoopTest.offlineReplayChecksPlanResultsAndCompletionReview'
```

夹具可用字段列在测试里。步骤名称和应用标识在测试时本地生成。为真实运行制作回放样本时，只保留可复核的操作类别、步骤状态、数字、布尔值和结果码。第二份合成夹具 `plan-completion-review.json` 驱动本地模型循环，先向真正的计划工具提交空清单，再用补全的清单交卷。回放逐项核对工具事件和复核次数。三份夹具均可离线运行。

第三份 `controlled-live-plan.json` 来自 2026-12-02 的一次受控运行。主机上的 Android 应用代码通过 `AgentModelClient.complete` 运行了完整模型循环。外部模型逐轮选择清单操作，本机执行 `PlanTool.execute`，把真实结果送回下一轮。输入只涉及虚构的 A、B 两项。夹具只保存白名单字段，含操作类别、状态、返回码或步数。两次调用都保留了第一项进行中的状态，回放会验证重复提交仍得到记录中的结果。个人会话、条目文本、工具调用 ID 和模型原始回复均未写入夹具。
