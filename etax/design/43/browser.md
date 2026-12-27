# 浏览器首屏复测

保持检查器和采样范围不变，重新跑了浏览器首屏的 180 个样本，原有遮挡和正文裁切均未再出现。实际 TalkBack 和输入法还没验证。

原报告中，166 个样本共有 168 条告警。162 条遮挡来自空白输入框与同级占位文字使用同一位置，合并后的读屏树里连续出现了两次地址提示。另有 6 条正文裁切，出现在 200% 字号的 250 × 220 中文和 360 × 300 英文窗口，末行均少了 9 像素。有两例同时出现两类告警。

占位文字现在放进输入框，保留可以测量的文字，读屏只由输入框提供这个标签。扣掉挖孔等安全边距后，布局宽度不足 320dp 时将前进与刷新或停止放入更多菜单，输入时才为提交按钮留位置。短窗口优先显示标题和说明，省去装饰图标，内容过长时可滚动。

复用了合成分支的编译结果，单独编译页面并运行矩阵。另加的 250 × 220 输入回归已编译，运行时出现失败标记，执行环境随后离线，尚未拿到失败行。矩阵结果不包含这项交互验证。

[浏览器页面](../../../app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/AgentBrowserScreen.kt) · [地址栏](../../../app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/BrowserAddressBar.kt) · [页面和配置](../../../app/src/test/kotlin/io/github/mangi/eta/ui/app/ScreenMatrixTest.kt) · [检查函数](../../../app/src/test/kotlin/io/github/mangi/eta/ui/app/ScreenAudit.kt)
