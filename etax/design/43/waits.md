# 43.8.3 等条件与测试替身

`app/src/test` 中直接调用 Thread.sleep 的地方从 95 处减到 0。没有改测试名。九份空日志实现合成 NoopLogger，三份历史压缩与回退的模型替身共用 FixtureProvider，三个只检查写入的语音替身共用 RecordingAudioOutput。模拟失败、写入后阻塞或带特殊能力的实现保留。

- 控件、任务、读写、通知和预览等各自的结果，等待期间推进 Robolectric 主线程或面板。统一用单调时钟计算上限。没完成时让出 CPU，完成后立即停止。页面遍历保留连续六次稳定且至少 120 毫秒的条件，防止后台仓库还没返回就开始检查。
- 三次并行读取用同一个门闩互相确认已经进入，终端等到命令输出才停止或写入，慢节点等主线程完成 21 次回调。后台压缩等前台确实进入等待再放行。取消用例等后端进入 screen_wait，再取消对应任务。
- 流式帧间隔、暂停超过超时、观察有效期和语音首包时间本身就是测试输入。保留真实时间边界，断开、取消或收到结果时及时响应。模拟手机在耗时场景共用任务的取消控制器。
- 新增等待工具回归，覆盖已就绪、到期、逐帧满足和中断。接线校验、差异空白检查通过。测试总耗时需要在相同负载下重跑整套才能确认。

[等待工具](../../../app/src/test/kotlin/io/github/mangi/eta/testing/ConditionWait.kt) · [等待回归](../../../app/src/test/kotlin/io/github/mangi/eta/testing/ConditionWaitTest.kt) · [并行读取](../../../app/src/test/kotlin/io/github/mangi/eta/agent/model/AgentModelClientLoopTest.kt)
