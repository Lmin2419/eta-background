# 49 · 工具

|安卓源文件|缺口|提交|场景|还差什么|
|---|---|---|---|---|
|screens/skills/SkillShareDialog.kt|2→0|fc34dd665|tools49-skill-share、tools48-skill-link，从首页导入 timer、核对再安装、分享、退出重开、错误链接。独立扫码读回 528 字符，ZIP 内 SKILL.md 和 assets/example.txt 完整。二维码 180dp，按钮 48dp。|设备系统选择分享目标、另存 ZIP/PNG 仍需真机。|
|screens/skills/SkillImportPreview.kt|1→0|588771a6a|tools49-skill-share 53 步、tools48-skill-link 35 步。原包或 PNG/JPEG 二维码先核对后安装，取消、新装、重复、删除均实点。并排 290×48dp，间隔 8dp。|实际文档选择器、图片解码和相机拍出的斜码需设备验证。|
|screens/skills/AgentSkillsScreen.kt|7→0|961db3e65|tools49-skill-share 68 步、tools48-skill-link 35 步；tools44-bundled-skills-in-app 和 tools48-skills-restart 重开，34 项单测。内置原包 ZIP、恢复旧内置技能、菜单说明、替换取消和删除确认。|DeviceModeScreensTest.sharedSkillImport 的日程提醒，measure-skills49.py 三种样例 40 个位置和高度差均小于 2dp。200% 为本地 Previewer 字号注入。AgentSkillsStore 的各类失败另行处理。|
|app/AgentSkillsStore.kt|25→0|本行所在提交|tools49-skill-share 75 步，tools48-skill-link 35 步，171 项工具单测。安装预览可选启用，明确确认后才生效，程序调用仍默认关。写失败且回读无法确认时锁定写入和执行，重载成功后解除。|恢复分支用存储故障注入测试。系统选择器与实际磁盘故障需设备验证。|
