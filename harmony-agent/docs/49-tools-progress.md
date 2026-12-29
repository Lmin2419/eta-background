# 49 · 工具

|安卓源文件|缺口|提交|场景|还差什么|
|---|---|---|---|---|
|screens/skills/SkillShareDialog.kt|2→0|fc34dd665|tools49-skill-share、tools48-skill-link，从首页导入 timer、核对再安装、分享、退出重开、错误链接。独立扫码读回 528 字符，ZIP 内 SKILL.md 和 assets/example.txt 完整。二维码 180dp，按钮 48dp。|设备系统选择分享目标、另存 ZIP/PNG 仍需真机。|
|screens/skills/SkillImportPreview.kt|1→0|588771a6a|tools49-skill-share 53 步、tools48-skill-link 35 步。原包或 PNG/JPEG 二维码先核对后安装，取消、新装、重复、删除均实点。并排 290×48dp，间隔 8dp。|实际文档选择器、图片解码和相机拍出的斜码需设备验证。|
