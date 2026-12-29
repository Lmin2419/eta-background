# 49 · 工具

|安卓源文件|缺口|提交|场景|还差什么|
|---|---|---|---|---|
|screens/skills/SkillShareDialog.kt|2→0|fc34dd665|tools49-skill-share、tools48-skill-link，从首页导入 timer、核对再安装、分享、退出重开、错误链接。独立扫码读回 528 字符，ZIP 内 SKILL.md 和 assets/example.txt 完整。二维码 180dp，按钮 48dp。|设备系统选择分享目标、另存 ZIP/PNG 仍需真机。|
|screens/skills/SkillImportPreview.kt|1→0|588771a6a|tools49-skill-share 53 步、tools48-skill-link 35 步。原包或 PNG/JPEG 二维码先核对后安装，取消、新装、重复、删除均实点。并排 290×48dp，间隔 8dp。|实际文档选择器、图片解码和相机拍出的斜码需设备验证。|
|screens/skills/AgentSkillsScreen.kt|7→0|961db3e65|tools49-skill-share 68 步、tools48-skill-link 35 步；tools44-bundled-skills-in-app 和 tools48-skills-restart 重开，34 项单测。内置原包 ZIP、恢复旧内置技能、菜单说明、替换取消和删除确认。|DeviceModeScreensTest.sharedSkillImport 的日程提醒，measure-skills49.py 三种样例 40 个位置和高度差均小于 2dp。200% 为本地 Previewer 字号注入。AgentSkillsStore 的各类失败另行处理。|
|app/AgentSkillsStore.kt|25→0|07478d920|tools49-skill-share 75 步，tools48-skill-link 35 步，171 项工具单测。安装预览可选启用，明确确认后才生效，程序调用仍默认关。写失败且回读无法确认时锁定写入和执行，重载成功后解除。|恢复分支用存储故障注入测试。系统选择器与实际磁盘故障需设备验证。|
|screens/mcp/McpServerHostScreen.kt|26→0（9 项实现、17 项受限或不适用）|9c8b43ae4|tools49-basic-tier 37 步，tools48-mcp-confirm 37 步、tools48-mcp-invalid-port 44 步。MCP 定向 79 项通过。开关影响列表与调用，重新开放需确认；连接配置只按用户操作写入本机剪贴板。|只允许回环只读时间和状态。局域网缺入站网卡核验，手机操作、Root、外部凭据读取等不做，其余工具按已有逐项 private 测试不对外开放。见 missing-rows-ok.txt。|
|screens/mcp/McpServerCallsScreen.kt|2→0|601276793|tools49-host-calls 和 tools45-local-mcp 各 17 步。80 项定向单测，覆盖客户端名称、结果、耗时和脱敏。|预览验证空记录与返回服务，实际调用记录用本地端口测试。|
|screens/mcp/McpOAuthControls.kt|8→0（7 项实现，1 项受限）|75b276327|tools49-oauth-scope 47 步、tools48-mcp-add 66 步，82 项单测。显式 scope、生效范围、查找授权方式、等待浏览器、失效及重新授权。|原生公共客户端只用 PKCE，Client Secret 不适用。浏览器回调、续期和重开用受控服务端，尚无外部提供方真机回调。|
|screens/mcp/McpServersScreen.kt|7→0（高级设置提示已在上一笔）|3cbc09413|tools49-server-groups 28 步，tools48-mcp-add 66 步、tools48-mcp-client-restart 84 步，83 项定向单测。列表开关服务后返回可读到实时状态。|HTTPS 未认证 401 且声明 Bearer 才提示浏览器授权。启用数超过 64 使用现有的查找再调用。真实提供方授权仍需设备。|
|screens/subagent/SubagentSettingsScreen.kt|9→0|本行所在提交|tools49-subagent-model、shell48-subagent-choices、tools48-subagents-restart、tools45-subagents 共 187 步通过。7 项定向测试含实际请求体。|搜索、无结果、模型停用与重启、派生模式、并行和步数菜单。保留从备份读入的非预设有效值。真机重启待验。|
