# 49 · 语音图片

| 安卓文件 | 缺口 | 提交 | 首页场景 | 范围与后续 |
| --- | --- | --- | --- | --- |
| AgentChatFileAttachments.kt / EtaSheet.kt | 第 3 节三处固定高度 → 0 | 1e456e7d0 | 选中文字、首页附件、引用和文档翻页 | 短菜单随内容收合，长图和翻页保留大页。原生预览 105 步、19 项测试和云检 52477579783 通过。其余聊天条目归聊天组。 |
| MiuixScaffoldPage.kt 短页滚动 | 标题折叠 | cce3c88df 后修复 | media49-probe-in-app | 预留高度仍会回弹。原因是标题收起时同步缩小滚动容器的顶部留白，短页被推回原位。离开顶部后保留展开时高度。原滑动保持 822×1792、0.44、1.2 秒，新增回顶和再次上滑，原生预览三次手势均生效。 |
| SpeechAsrProviderFields.kt | 8 → 0 | 4cb2927ca、10142a8f3 | media49-asr-providers-in-app | MiMo 语种、OpenAI 模型与语言、DeepSeek 专用或内置账号密钥。接通录音请求及加密分段存储。覆盖缺密钥、无效网址、切换和重开，27 项测试通过。安卓无展开图，按源码对比 17 项控件位置、宽高与间距，最大偏差 0.2dp。云检 52484245351 发现预览清单严格全等断言未追加新用例，已补第 7 项和场景内容断言，云检 52485884437 全绿。网络使用模拟回包，真机拾音和实际云端账号待验。 |
| SpeechTtsProviderFields.kt | 8 → 0 | 28b6042f9 | media49-tts-providers-in-app、media48-voice-read-in-app、media45-speech-settings | Gemini、MiniMax、MiMo、DeepSeek、OpenAI 各自保留服务、密钥、音色与参数，接入试听和对话朗读。保留系统播报开关。云检 52490187898 和 40 项测试通过，原生预览 265 步，连接字段按安卓源码测 22 项，最大偏差 0.2dp。云服务使用模拟回包，真机播放与账号待验。SSE 按安卓每 500 字符一段，当前完整收到一段后播放，段内流式播放待补。音色目录另项。 |
| SpeechAccountVoiceSheet.kt | 7 → 0 | b131db78d | media49-account-voices-in-app | 直接用正在编辑的 Gemini、MiniMax 连接获取音色，支持刷新、分类、名称和描述搜索、分页去重、撤销及选用。切换后重新加载，空结果、鉴权失败均有重试。18 项测试、109 步原生预览及连接页回归通过。按安卓源码核对 19 项位置和高度，修正了弹层宽度、搜索框及列表行高。预览使用模拟数据，实际账号待设备验证。 |
| SpeechVoiceFields.kt、SpeechConnectionFields.kt（播报） | 11 → 0、6 → 0 | 8cdf36b5a | media49-voice-presets-in-app、media49-account-voices-in-app、media49-tts-providers-in-app | 按安卓目录加入 75 个预设、两代豆包内置音色迁移和手填 ID 保留，接入千问、豆包两种鉴权、独立密钥保存和播报。切换服务后说明、账户音色、试听反馈同步更新。42 项测试、295 步预览、100 项几何核对通过。上一项云检 52494821363 通过。云服务使用模拟回包，实际账号和真机播放待验。 |
| SpeechVoiceFields.kt 反馈 | 界面本地化 | f859e7e7f | check-ui-language.cjs、voiceCatalog49.test.ts | 云检 52500933064 发现 4 个 MiMo 中文音色 ID 直接在页面判定。统一从协议目录引用固定 ID，所有语言的可见名称与说明继续从资源读取。原检查与音色测试通过。 |
| SpeechSettingsStore.kt | 1 → 0 | 41a722ca5 | media49-speech-recovery-in-app、media48-oss-fields-in-app | 加密凭据损坏时可重试、取消，或确认后重新填写。恢复前再次验证原记录，阻止覆盖已恢复或被其他页面更新的配置。写入失败保留原指针，模型服务凭据不动。32 项测试、98 步预览和类型检查通过。预览使用模拟损坏的系统存储，真机加密服务待验。现有 media48-voice-read-in-app 第 38–49 步明确要求未保存返回时放弃语速草稿，因此设置仍保留手动保存。 |
| SpeechSettingsFields.kt | 2 → 0 | 199b014de | media49-realtime-in-app、media49-asr-providers-in-app、media48-oss-fields-in-app | 千问实时与豆包流式识别已接入服务菜单、连接、自定义模型、语言、计费资源与停顿选项，按账号分开保存。前台按手势才开麦，服务器断句只可结束连续对话，普通听写和按住说话仍由用户结束。41 项断言与 87 步首页预览通过，模拟 WebSocket、gzip 帧和断流，真实账号与真机音频待验。凭据恢复云检 52503982920 通过。 |
| SpeechSettingsFields.kt 反馈 | 原作出处 | 9f2a2002d | componentContracts.test.ts | 云检 52509395094 指出输入栏 import 在来源注释前。恢复首行原作出处，保留版权、测试和所有功能。 |
| SpeechRecognitionScreen.kt 反馈 | 两处生成项和滚动 | bba84a6b4 后的修复 | port:eta:check、media49-probe-in-app | 云检 52514690841 发现重新生成两条旧语音文字被覆盖，以及 896dp 外屏偶尔未滚动。补入媒体翻译源清单并重新生成，原生成校验通过。系统识别的反馈区域按两行诊断预留高度，避免保存后控件位移，保留原屏幕、手势及变化断言。 |
| SpeechModelFields.kt | 4 → 0 | b95a32c61 | media49-models-in-app、media49-voice-presets-in-app、media49-tts-providers-in-app | 识别与播报预设、手动 ID、豆包分支和千问实时模型，换预设会清理自定义覆盖并核对音色组。千问整篇单会话输出 24kHz PCM，收到第一帧后失败不重读。四项协议与音频断言、52 步选择预览、原有音色预览通过。播报菜单在并跑时两次未响应，独占同一编译产物后原 105 步通过。在线播放待真机。 |
| SpeechRecognitionScreen.kt、SpeechControls.kt | 33 → 0、2 → 0 | 本行所在提交 | media49-probe-in-app、media49-asr-providers-in-app、media49-realtime-in-app | 系统识别检测、报告复制、识别测试和智能纠错已接入。模型纠错禁用工具，超时、内容不可信或模型失败时保留原文。45 项测试通过，检测场景到第 40 步、识别服务和实时配置回归通过。按安卓截图校准前 3 张卡片，起点误差 ≤ 0.5dp。预览没有识别服务，说明比安卓多一行，测试行显示原因。CoreSpeechKit 无触发下载、安卓语音输入对话框和固定第三方组件的接口，逐项写明 6 条差异。真机录音和识别服务待验。 |
