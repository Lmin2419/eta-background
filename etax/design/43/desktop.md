# 电脑会话

## 1.4 顶部提示

标题栏、完成提示和运行提示放进同一列。整列避开上方和两侧的挖孔，标题栏再补状态栏剩余高度。消息列表沿用整栏实测高度扣去渐隐带的留白。没有改动通知、任务筛选或跳转逻辑。

用 Kotlin PSI 扫了主工程的 Box、BoxWithConstraints 和把可组合参数放进它们的 40 个封装，筛出多条语句及由 CompositionLocalProvider 传递内容的调用点再看。ChatScrollEdge 有两处，手机首页自己竖排，电脑会话页是本次复现点。其他候选中，角标、输入框占位、转场、浮层有意重叠。EtaPreferenceRow 的尾部是 Row。EtaScrollEdgeListScope.item 虽用 Box 包内容，当前没有调用者，普通 LazyColumn.item 不经此封装。静态检查无法替代块 4 的实测。

[DesktopChatInsetsTest](../../../app/src/test/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopChatInsetsTest.kt) 用正在运行和刚完成的两个任务，向实际电脑会话组件派发状态栏 0、24、40、56dp × 无孔、顶部居中孔、顶部左孔、左侧孔。检查标题、两条提示、第一条消息的上下边界和点掉完成提示后收回的留白。截图存放在构建报告 eta-stage3 目录，真机没验过。
