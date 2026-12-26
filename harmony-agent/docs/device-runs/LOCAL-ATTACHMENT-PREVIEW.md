# PANG 40 A7：本地附件信息预览（候选）

**仅预览，不随消息发送。** 当前 Foundation 聊天没有正式附件发送接线，原 Android/旧 AppRuntime 的整文件路径不属于此次候选。不改变发送、付款、删除等确认，不向模型、聊天草稿、文件工作区或网络传入任何文件信息。

候选仅由真实官方系统 `DocumentViewPicker` 明确单选触发。一次一个直接位于本机用户 Download／Documents 顶层的普通文件；不使用目录选择、相机、图库、任意 URI 输入、云盘 URI或网络地址。按 [文件选择](https://developer.huawei.com/consumer/en/doc/harmonyos-guides/select-user-file/) 和 [文档 URI](https://developer.huawei.com/consumer/en/doc/harmonyOS-guides/user-file-uri-intro/) 的公开接口，对 URI 做窄白名单；官方 [OpenHarmony 7.0 流程声明](https://github.com/openharmony/interface_sdk-js/blob/OpenHarmony-7.0-Release/api/%40ohos.file.fileuri.d.ts) 的 FileUri.name 和 isRemoteUri 也必须符合，异常或未知来源拒绝。选定的确切 URI 必须同时通过官方只读 LOCAL access 检查；若该 API 不接受选取 URI，则拒绝，不转成路径、不回退。fd 还必须报告仅本地 location、普通文件且大小为 1–4,000,000 字节。一次从新 fd 零位置读取最多 512 字节，短读即拒绝（更短文件的前缀可能等于全长，但不解码或返回正文），前后核对位置/大小/修改及可证正 uint64 bigint inode（缺失或异常拒绝）；前缀清空，FD 确认关闭成功后才产生候选。关闭不确认则拒绝、本进程不再打开其他预览文件，不重试旧 FD。PNG/JPEG/WebP/PDF/TXT/MD/CSV 白名单及原预检保留；“推定类型”来自名称与有限前缀一致性，不是系统已验证 MIME、完整格式有效性或安全扫描。仅返回预览名称/类型/大小，不保留 URI 或正文。

集成候选接口：`PangLocalAttachmentPreview({state:this.state,pickerEnabled:!this.preview,rowHasRoom:经过实际行宽检查,controller:this.controller})`，根另在实际 EntryAbility 的前后台回调接 `PangLocalAttachmentPreviewRuntime.foregroundChanged(true/false)`；默认两者均 false、无真实前台或行宽不够就不显示。候选仅放原输入框同一行最左，固定圆角 24 图形、48 最小触控、可见“仅预览”小标签；打开本应用短说明/实际选择/元数据/关闭面板，不画成已附加消息。正常首页或普通 Preview 完全没有灰占位；专门 page `pages/PangLocalAttachmentPreviewFixture` 仅显示真实禁用控件与环境说明，不在产品 main_pages。原系统选择器可能临时使 app 后台，仅保留明确用户正在选取的代号；真实前台回调未到或身份改变即拒绝结果，不在后台读文件；已接受元数据切后台/离页/换对话/抽屉弹层即清理。真实系统 Picker、关闭 FD、平台 URI 行为及 UI 尚待验；独立 TS check 和 17 项合成预检/路径/句柄测试通过，三语资源一致。本机 check:ets 缺 SDK (2)；场景46专用 fixture 与46b普通FoundationPreview文本独立，根需要仅在现有预览构建脚本加入该额外测试页（不得加入产品）。未运行真实选择器，不计A7完成。

## 合法环境下的 5 步验证（仅人工合成小文件）

1. 在实际已启用且已确认真实前台的当前聊天，点击输入栏“＋ 仅预览”，先查看本应用本地说明，明确点“选择本地附件预览”后才确认系统选择器打开；取消，原消息和草稿不变。
2. 选择一个自己创建的普通小文件（如 Download 或 Documents 顶层的合成 PNG、PDF 或 TXT）。仅出现名称、推定类型和实际大小，以及不随消息发送的说明。
3. 点“移除预览”，确认卡片消失且原文件仍在；没有删除原文件或自动发消息。
4. 重新选择其他合成文件，换对话或离开后返回，确认旧信息不会自动恢复。未知、远端、非白名单、空/超限、明显签名不符的文件拒绝；不能访问未选择文件。
5. 若选择器打不开、URI 形式不符合或系统拒绝，只记录实际现象，不要求额外权限或改系统设置。未接正式附件发送链的情况下，不能叫“发送附件已完成”。
