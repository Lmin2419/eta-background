# 49 · 语音图片

| 安卓文件 | 缺口 | 提交 | 首页场景 | 范围与后续 |
| --- | --- | --- | --- | --- |
| AgentChatFileAttachments.kt / EtaSheet.kt | 第 3 节三处固定高度 → 0 | 1e456e7d0 | 选中文字、首页附件、引用和文档翻页 | 短菜单随内容收合，长图和翻页保留大页。原生预览 105 步、19 项测试和云检 52477579783 通过。其余聊天条目归聊天组。 |
| SpeechAsrProviderFields.kt | 8 → 0 | 4cb2927ca、10142a8f3 | media49-asr-providers-in-app | MiMo 语种、OpenAI 模型与语言、DeepSeek 专用或内置账号密钥。接通录音请求及加密分段存储。覆盖缺密钥、无效网址、切换和重开，27 项测试通过。安卓无展开图，按源码对比 17 项控件位置、宽高与间距，最大偏差 0.2dp。云检 52484245351 发现预览清单严格全等断言未追加新用例，已补第 7 项和场景内容断言，云检 52485884437 全绿。网络使用模拟回包，真机拾音和实际云端账号待验。 |
| SpeechTtsProviderFields.kt | 8 → 0 | 本行所在提交 | media49-tts-providers-in-app、media48-voice-read-in-app、media45-speech-settings | Gemini、MiniMax、MiMo、DeepSeek、OpenAI 各自保留服务、密钥、音色与参数，接入试听和对话朗读。保留系统播报开关。40 项测试通过，原生预览 265 步，连接字段按安卓源码测 22 项，最大偏差 0.2dp。云服务使用模拟回包，真机播放与账号待验。SSE 按安卓每 500 字符一段，当前完整收到一段后播放，段内流式播放待补。音色目录另项。 |
