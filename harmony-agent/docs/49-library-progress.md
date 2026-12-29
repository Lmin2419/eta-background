# 49 · 角色、项目、记忆

| 安卓文件 | 缺口 | 提交 | 首页场景 | 范围与后续 |
| --- | --- | --- | --- | --- |
| CharacterWorldbookEditor.kt | 30 → 0 | 2d3db954d、9379214d4 | library49-worldbook-in-app、原有角色场景 | 编辑、次级词、禁用、滑删、触发与递归、快照、双路径备份恢复。原生预览 89 + 79 步、53 项功能断言通过。安卓无展开截图，按源码量了表单和卡片，公共行高另修。真机重启待验。云检 52479442666 的独立校验器无法解析 $book，改用受控属性回传编辑状态。输入后新增完整值断言，新预览 91 步，云检 52481922725 全绿。 |
| ProjectEditorSheet.kt | 28 → 0（23 条平台差异逐条说明） | fb338ac5a | library49-project-folder-in-app、library48-project-reopen-in-app | 主动选择目录、读权限留存与撤销、每轮重读 AGENTS.md / CLAUDE.md、附件从目录选取，无凭据导出。原生预览使用目录夹具；云检 52485099669 全绿。系统授权与重启仍待设备。 |
| ProjectEmptyChatState.kt | 1 → 0 | b6f24491c | library49-project-empty-in-app | 新对话显示项目名、目录、协作说明识别结果和失权提示，编辑取消返回原会话，文件按钮直接打开所选目录的附件选择器。云检 52486507935 通过，原生预览走到第 55 步，39 项测试通过。按 41 号不提供 Linux 终端，系统选择器授权与重启仍待设备。 |
| ProjectsHubTab.kt | 1 → 0 | 629c0dc3c | library49-project-folder-in-app、project-compose-in-app-preview、project-order-in-app-preview | 恢复项目说明空态、项目目录与数量、最近对话时间、展开与归档管理。云检 52488620482 和项目相关 21 项测试通过，原生预览对照源码 33 项位置与高度均在 2dp 内。 |
| DirectoryBrowserDialog.kt | 6 → 0（4 条平台差异逐条说明） | cc5f96e24 | library49-project-folder-in-app、library49-project-empty-in-app | 重新选择从当前已授权目录开始。对未授权目录，空列表和授权确认由系统选择器显示；无 Android Linux、Root 两种浏览路径。已跑目录、取消、失效、清除与重开流程，真实权限弹窗待设备。云检 52490256437 首次 npm 断流，原版本重跑全绿。 |
| EtaControls.kt / EtaButton.kt / EtaPreferenceStyle.kt | 公共行高 | ee3ff03e1 | 世界书、项目、设置首页和分类、搜索、外观、语音设置 | 双行设置项按 62dp 起排，按钮高至少 44dp，命中范围至少 48dp。世界书原生预览量 48 项，项目量 46 项，均在 2dp 内。内容换行后行高随字扩展。云检 52494097891 通过。 |
| SubagentActivitySheet.kt | 18 → 0 | bceca3b7a | library49-subagent-in-app、tools48-subagents-restart | 对话开启分身后展示排队、思考与工具过程、实时输出、汇报、耗时、缓存用量和单独停止。按每轮工具消息保存脱敏快照，重开还原，旧数据保留兼容显示。45 项测试、原生新场景 109 步和原有设置场景通过。曾在 FIT_CONTENT 内对自身设置百分比上限导致滚动区高度归零，现按窗口正高度计算，并核对展开和取消截图。模拟模型，设备重启待验。云检 52495438421 通过。 |
| CharacterEditorScreen.kt | 16 → 0 | 3f3f3c3e2 | library49-character-editor-in-app、library49-worldbook-in-app | 编辑角色描述、开场白、备用开场、标签、历史后的指令和制作者字段，保留原卡陌生字段。当前轮指令不写入历史，新会话开场作为助手消息进入下一次请求与备份。相关 22 项测试和 7 个预览场景 556 步通过，表单量 51 项，世界书量 48 项，均在 2dp 内。保存后已回到表单检查，真机重启待验。 |
| CharacterHero.kt | 5 → 0 | 4a905a360 | library49-character-hero-in-app、library49-character-editor-in-app、library48-character-notes-in-app、character-original-layout-preview | 从角色详情换头像、收藏，按人设展开展示描述和开场，左右翻页与阅读全文，以当前开场创建对话并从历史重开。头像改动曾令背景撑满滚动区，已改为内容测量后绘制。三张开场截图量 105 项均在 2dp 内，相关测试 8 项和 4 个场景 344 步通过。图片使用预览样本，系统照片选择器仍需真机。 |
| CharacterEditorScreen.kt 反馈 | TypedText | 5c98a9c4a | tests/typedText.test.ts、library49-character-editor-in-app | 云检 52498059610 的输入框保护检查指出备用开场直接绑定父级草稿。每个开场和全文字段都通过 TypedText 抵御迟到的旧值，删除行时一起移动输入历史。未修改测试或检查规则。 |
| CharacterCardImportMessages.kt | 12 → 0 | 本行所在提交 | cardImport49.test.ts、qrReader49.test.ts、library49-character-import-in-app | 导入 V2/V3 JSON、PNG、角色链接与分享二维码。验证卡片、版本、校验和、完整链接和大小，保留收藏、未知字段、原图，写入失败回滚。支持离线读取原始无损二维码和四个正向旋转，暂不修复透视或受损图。34 项测试通过。系统文件选择和真机图像解码待验。 |
| CharacterImportDialog.kt | 11 → 0 | 本行所在提交 | library49-character-import-in-app、character-in-app-preview、character-favorite-in-app-preview | 显示制作者、说明全文、兼容性与同名提示。取消不入库，重复确认分别保留，重开后用导入的开场白聊天。三个场景共 229 步预览通过，预览注入已解码 JSON。修复共用对话框按钮未平分整行的问题，75 项原生布局测量在 2dp 内。上条云检 52499386241 通过。 |
