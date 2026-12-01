# D4 离线回放

首份夹具 `app/src/test/resources/replay/local-plan-protected.json` 是合成本地场景。它记录计划状态、受保护应用被拒绝的结果，以及计划中已完成、跳过的步数。测试会把这些输入交给项目里的 `RoutingToolExecutor`、`ActionSafetyGate` 和 `PlanTool`。它还统计本地执行器被调用的次数，用来发现“已经报告拒绝却仍然执行”的回归。

在仓库根目录运行以下命令。

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*OfflinePolicyReplayTest'
```

夹具可用字段列在测试里。步骤名称和应用标识在测试时本地生成。为真实运行制作回放样本时，只保留可复核的操作类别、步骤状态、数字、布尔值和结果码。当前样本覆盖计划与拒绝路径，真实运行的脱敏样本和交卷复核仍待接入。
