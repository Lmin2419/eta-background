# 40 H3: 本地 Markdown 导出（现有路径加固候选）
- 当前真实入口仍是会话侧栏长按指定记录 → 导出，明确确认该记录后打开系统 DocumentViewPicker.save。真实 FoundationHost 注入系统服务；Preview 不提供该服务，因此只能验证入口显示不可用，不假装 Picker 或保存成功。
- 现有 ConversationMarkdownExporter 从显式选中的本地会话完整快照生成 Markdown（不只当前可见窗口）；内存中先完成 UTF-8 编码与 8 MiB 上限检查。没有新增写入、后台任务、权限、网络、分享或上传。图片只计数、路径引用仍按既有文本导出，不是图片/公式/长图渲染。
- 仅接收 Picker 返回的一条本地 Documents .md URI；取消（空 URI 数组）不打开文件。只用 READ_WRITE/NOFOLLOW 打开，禁止 CREATE/TRUNC，首字节写前同一 FD 的 stat 确认为普通空文件，非空或状态未知立即拒绝。逐块检查实际写入字节数、fsync、再次确认同一 FD 精确长度后关闭；关闭也必须成功才报告保存。失败不自动重试或删除未知路径，可能留下空文件或半截，明确提示检查。
- 公开 API 的 Picker 默认预创建空文件；autoCreateEmptyFile=false 是 API 23+ 且需设备能力。当前目标 API20，公开 fileIo OpenMode 无 EXCL。不能把空文件断言当作原子独占创建：Picker 的具体重名处理、跨进程并发更改、URI 设备支持仍需真机检查。应用自身不截断非空文件，不声称绝对无竞态。
- 官方参考：[用户文件保存](https://developer.huawei.com/consumer/en/doc/harmonyos-guides/save-user-file/)、[DocumentViewPicker 参数](https://developer.huawei.com/consumer/en/doc/doccenter-references/api/js-apis-file-picker)、[fileIo open、stat(FD)、isFile、fsync](https://developer.huawei.com/consumer/en/doc/harmonyos-references/js-apis-file-fs/)。
- 新增纯端口测试验证非空/非普通文件拒绝、取消、多 URI、完整写、长度不符、fsync失败、明确状态和原快照；保留所有原导出文本测试。真实原生系统 Picker 尚未执行，H3 未完成验收。
