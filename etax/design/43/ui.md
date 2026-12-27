# 43.8.4 聊天和导航

以 `codex43/all` 的 `29420711` 为起点，先加测试，再分别拆聊天和路由。

## 聊天

`AgentChatBody.kt` 从 1,720 行变成 796 行，仍负责对话区、编辑区、键盘和浏览器的相对位置，以及多选时的底栏。把同时依赖列表测量、拖动状态和 Compose 帧时钟的部分留在同一个组件，避免再引入一套状态同步。

| 文件 | 职责 | 回归测试 |
| --- | --- | --- |
| AgentConversationMessages.kt | 显示可见的消息，处理历史分页、选中和滚动 | AgentChatKeyboardInsetTest、AgentChatLongConversationTest、PendingReplyIndicatorTest |
| ChatTimeline.kt | 将消息归成稳定的列表条目，识别最终回答 | AgentChatTimelineEntriesTest、AgentChatFinalResultTest、TurnProcessFoldTest |
| ChatBottomFollow.kt | 根据拖动状态、末尾距离和帧间隔计算滚动量 | AgentChatScrollPolicyTest |

## 导航

`AgentAppRoot.kt` 从 2,141 行变成 1,789 行。按原顺序注册 61 个入口，其中 33 个移到下列文件。路由参数、当前页检查、侧滑方向和页面转场沿用原值。

- `DesktopRoutes.kt` 连接电脑会话、子会话、定时和桥接设置。
- `CharacterRoutes.kt` 处理角色库中的加载、编辑和跳转，开始故事时由根组件重置导航栈。
- `PermissionRoutes.kt` 分派权限与系统增强动作，运行时权限结果继续由根组件接收。
- `SettingsRoutes.kt` 注册助手、语音、外观、备份等设置，Linux 环境和共享目录单独注册。
- `ProviderRoutes.kt` 管理模型服务商、社区目录和 MCP 服务的入口。

首页、搜索恢复、分栏、共享草稿、返回栈和系统启动请求共用根组件中的可变状态。继续拆会把这些状态分散到页面间，暂留原处。

## 验证

[ChatAndRouteRenderingTest](../../../app/src/test/kotlin/io/github/mangi/eta/ui/app/ChatAndRouteRenderingTest.kt) 用实际入口打开角色、权限、语音、Linux 环境和模型服务商。另从电脑定时页点进桥接设置，再点返回，核对回到了原来的离线状态。对话样例中用户问题和最终回答都要保留，已收起的思考原文不应出现在读屏树中。

本地用 Kotlin 编译器和 Compose 插件单独编译受影响的代码及测试，复用块 1 的其余依赖，9 个测试类共 58 项通过。除表中用例外还包括 HomeBackRulesTest 和上述渲染测试。覆盖普通会话、500 条和 1,200 条消息，检查列表翻页、键盘开合和退出次序。

首次对照中，角色列表的标题先出现，数据库读完后卡片才淡入，截到了两帧不同的透明度。测试改为等新增卡片出现并走完淡入。用合并分支的应用类与资源，替换拆分前后对应的类，分别重跑渲染测试，各 3 项通过。Android 36、411 × 896 mdpi、Robolectric 原生绘制，5 个设置或列表页、电脑定时、桥接设置、返回后的电脑定时和一轮已结束的对话，共 9 对 PNG 逐字节相同。截图可从测试输出的 `build/reports/eta-stage3` 取。这组对照只覆盖指定静态画面，未在实机比较过渡动画。
