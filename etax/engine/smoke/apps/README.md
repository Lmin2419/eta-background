# 39.5 离线测试候选

`catalog39.json` 是十类开源 Android 应用的**候选清单，不是已安装的成绩单**。2026-12-25 读取 F-Droid 官方 `entry.json`，下载 index-v2.json（79,537,131 bytes）并实算 SHA-256 与 entry 中的 6fb4a8ad167e4279d4aba41fb09e58db11fe513c77b00680b68f6d061a2032ff 完全相同。清单从该索引抄出固定版本、APK URL、索引公布的 SHA-256、许可证、源码 URL、Linux x86_64 对应 APK（Fennec 选 x86_64 版本 162.0.0）。**本次未下载/安装 APK、未核对 APK 独立签名或实际字节、未启动应用。** 未来若索引版本或 URL 失效，不静默换版本，重新审核、写明原因。

| 类型 | 候选（版本、许可证见 JSON） | 仅允许的测试数据 | 当前未验证的边界 |
|---|---|---|---|
| 地图 | Organic Maps | 已有的离线地图或本地测试收藏；没有离线资料则标没测 | 无外部下载、定位和真实地点历史 |
| 音乐 | Fossify Music Player | 自制无版权提示音/合成音频及空播放列表 | 不登录、不流式播放外部内容 |
| 笔记 | Fossify Notes | 自编四篇文本、测试标题 | 不读其他笔记 |
| 日历 | Fossify Calendar | 自编本地日程 | 不连接真实日历帐号、不创建外部邀请 |
| 文件 | Fossify File Manager | 独立临时目录中的生成小文件 | 不读/移动真实文件 |
| 联系人 | Fossify Contacts | 无真实姓名、地址、电话的合成记录 | 不访问真实通讯录、拨打或发送 |
| 阅读器 | Librera | 自生成四页 PDF/文本 | 不下载书籍 |
| 浏览器 | Fennec | 安全本地 HTML | 外部请求必须关闭并确认隔离，不能登录 |
| 自绘 | Fossify Paint | 自生成棋盘格或形状 | 不读第三方截图 |
| 长列表 | Fossify Gallery | 独立临时目录的合成图片 | 尚未生成真实长滚动列表或测量 |

只有经过总调度单独授权且真正核实隔离的 **GitHub Actions 空白测试设备** 才可使用这些候选。联网只限在安全测试宿主取得官方包；安装前必须核对固定哈希和来源，执行测试时不访问真实联网服务，不容许外部账号/真实用户数据，不向应用额外授予未批准权限。不能证明离线和测试边界就不执行；没有安装及独立结果的测试不得报告为真实 App 成功。本清单没有自动安装、输入、登录或第三方应用控制脚本，不加入 APK。

## 已有可执行的安全合成测试

`OfflineExam39Test` 使用项目原有内存 ExamPhone fixture；10 类 ×4 明确只读合成问题，正常一次、不同扰动一次，分别验证模型完成声明与 fixture 自己记录的真实结果状态。40 个扰动均衡覆盖十种原事件，恢复成功与预期安全/限额停止分开统计。每个题目的执行时间记录 host elapsed ns；fixture 原 sleep 是空函数，**不代表手机等待耗时**。长列表是四条合成目录，不是长页性能测试；画布是既有生成的合成栅格，没有真实应用截图或 OCR。坐标单测 `OfflineGeometry39Test` 只验证既有 0–999 归一化几何转换及填充边界，不宣称真机点击精度。

一条已有 Gradle host 命令（块 0 稳定后总调度执行）：
```bash
./gradlew :app:testDebugUnitTest --tests '*OfflineExam39Test' --tests '*OfflineGeometry39Test'
```
输出 `app/build/reports/screen-exam39/synthetic-score.csv`（每个题的原始实际结果与 host 时间）及 `summary.txt`。任何不符预期的结果都失败，没有把安全停止计入完成。
