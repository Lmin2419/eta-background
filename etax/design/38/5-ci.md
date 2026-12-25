# 第五项 · 云端回归

## 从设置返回

- [71ca288 的 profile](https://github.com/Lmin2419/eta-background/actions/runs/51756252958/job/160000649309) 在 ChatBenchmark.kt:120 等所有 Settings 文本消失时失败。先复核返回路径。EtaLevelHost 管 Home 里面的首页与聊天，RowFlight 需要对应列表行。侧栏进入设置先把 hubDrawerOpen 置 false 再 pushRoute。设置返回钮直连 popRoute，空搜索不拦返回。没有足够证据修改这三处导航。
- [bb539cc 的 pages](https://github.com/Lmin2419/eta-background/actions/runs/51759157844/job/160010085789) 实绘 `pages/page-0-Home.png` 和 `pages/page-1-Settings.png` 均为 720×1280 双栏。首页左侧常驻 Settings 入口，设置页有两个 Settings 标题。AgentAppRoot.kt:1901 和 1911 也分别写了入口和分栏标题，所以全屏查同一个词既能误判进入，又无法判断退出。
- 保留聊天、侧栏、任务和单栏的原始检查。双栏进设置前记同名链接数量和边界，进后要求新增标题与 Default Model 正文。返回要求 Back 及正文均消失、首页按钮恢复，最终所有同名文本与进入前精确一致。日志只补固定失败代号，不输出节点或输入。未重跑云端，未本地编译。
