# PANG 40 A7：本地附件信息预览（候选）

**仅预览，不随消息发送。** 当前 Foundation 聊天没有正式附件发送接线，原 Android/旧 AppRuntime 的整文件路径不属于此次候选。不改变发送、付款、删除等确认，不向模型、聊天草稿、文件工作区或网络传入任何文件信息。

候选仅由真实官方系统 `DocumentViewPicker` 明确单选触发。一次一个直接位于本机用户 Download／Documents 顶层的普通文件；不使用目录选择、相机、图库、任意 URI 输入、云盘 URI或网络地址。按 [文件选择](https://developer.huawei.com/consumer/en/doc/harmonyos-guides/select-user-file/) 和 [文档 URI](https://developer.huawei.com/consumer/en/doc/harmonyOS-guides/user-file-uri-intro/) 的公开接口，对 URI 做窄白名单；官方 [OpenHarmony 7.0 流程声明](https://github.com/openharmony/interface_sdk-js/blob/OpenHarmony-7.0-Release/api/%40ohos.file.fileuri.d.ts) 的 FileUri.name 和 isRemoteUri 也必须符合，异常或未知来源拒绝。文件只读、NOFOLLOW，普通文件且大小为 1–4,000,000 字节；只检查最多 512 个必要前缀字节（更短文件的前缀可能等于全长，但不解码或返回正文），边界前后核对 fd 元数据。前缀清空、FD 通过 finally 关闭。PNG/JPEG/WebP/PDF/TXT/MD/CSV 白名单及原预检保留；“推定类型”来自名称与有限前缀一致性，不是系统已验证 MIME、完整格式有效性或安全扫描。仅返回预览名称/类型/大小，不保留 URI 或正文。

集成候选接口：`PangLocalAttachmentPreview({state:this.state,pickerEnabled:!this.preview,controller:this.controller})`。必须实际 native 当前聊天且选中身份一致；离开、换对话、抽屉/弹层、取消/移除均撤销候选及迟到结果。预览器明确禁用选择器，不模拟文件。真实系统 Picker、平台 URI/FD 行为、安装包以及界面尚待编译/设备验收；独立 TS check 和 11 项纯合成预检/路径测试通过，11 个三语键及引用一致，本机 check:ets 缺 SDK (2)，没有访问实际用户文件。

## 合法环境下的 5 步验证（仅人工合成小文件）

1. 打开当前聊天，点“选择本地附件预览”，确认真实系统文件选择器打开；取消，原消息和草稿不变。
2. 选择一个自己创建的普通小文件（如 Download 或 Documents 顶层的合成 PNG、PDF 或 TXT）。仅出现名称、推定类型和实际大小，以及不随消息发送的说明。
3. 点“移除预览”，确认卡片消失且原文件仍在；没有删除原文件或自动发消息。
4. 重新选择其他合成文件，换对话或离开后返回，确认旧信息不会自动恢复。未知、远端、非白名单、空/超限、明显签名不符的文件拒绝；不能访问未选择文件。
5. 若选择器打不开、URI 形式不符合或系统拒绝，只记录实际现象，不要求额外权限或改系统设置。未接正式附件发送链的情况下，不能叫“发送附件已完成”。
