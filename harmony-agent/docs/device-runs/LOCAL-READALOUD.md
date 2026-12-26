# PANG 40 G2/G4：本机离线朗读（未接产品）

## 已实际核对

- 现有 default target 的 SpeechService 同时包含麦克风/录音和文字播报；public OpenHarmony emulator target 明确不支持 Huawei 专有语音接口。没有调用、修改或恢复旧录音链。
- Huawei 官方 [Core Speech Kit 文本转语音 API](https://developer.huawei.com/consumer/cn/doc/HarmonyOS-references/hms-ai-texttospeech/) 和 [开发指南](https://developer.huawei.com/consumer/en/doc/harmonyos-guides/texttospeech-guide/) 明确提供离线模式，限定单次文本长度；[官方回调说明](https://developer.huawei.com/consumer/cn/doc/harmonyos-faqs/faqs-core-speech-2/) 区分合成结束和播报结束，两者时序不固定。参考资料不能代替本机离线验证。
- 当前机器没有 Huawei 真机 SDK、语音资源或真机；原生平台调用未获当前环境安全审查允许，因此没有写入或接入原生适配。不得切换在线模式、外部语音服务、自动下载音色或上传回答作为替代。实际产品、公开 SDK、预览全部保持原有未接入状态。
- 新增纯控制和明确不可用端口。只有前台、实际已揭示的非流式当前回答且明确点击才能启动；不选择提示词、思考、工具或通知文字，不默默截断过长回答。切换、编辑、离页、后台和停止撤销，同一代只允许一个对象；错误与清理无法确认使用固定状态，不自动重试，不传会话/消息 ID。合成完成不当播报完成。纯合成引擎仅存在测试，不发出音频。
- TypeScript check 与新增真实运行的 7/7 纯逻辑测试通过（使用人工合成字符串与 fake engine）。首次本地检查发现测试构造的 assistant 字段错误，改为项目现有 agentMessage 工厂后再次检查通过。没有模拟原生成功、实际声音、设备或权限。

## 后续真实设备验收条件（当前禁止标通过）

1. 先核验官方 Huawei SDK 可编译、设备已有离线语音资源且经授权的离线验证不需要上传内容；无条件不启用。
2. 后续若合法原生接入，必须与现有 target 隔离一致。当前 real HAP 不能直接跨 sourceRoots 解析相对 import；不为此修改构建门槛或让 public SDK 导入 Huawei 专有模块。先真实编译两个独立产品目标。
3. 以人工合成的已完成回答测试明确点击与停止；网络断开时有声才是本机离线复测的一项证据。没有音频则记不可用，不启用网络。
4. 以合成回答测试切会话、编辑、离页、后台、迟到回调及返回前台；确认停止/释放，不自动恢复。录音、权限、识别、持续监听、后台保活均不属于本候选。

G2 与 G4 实际系统朗读仍未完成；不提供入口、不宣称真机验证。
