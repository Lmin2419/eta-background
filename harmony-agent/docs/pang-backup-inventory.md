# 40 H5 — 只读备份体检（候选，恢复未验收）
固定 Android PANG 参考 bc97071646536047e93e2c1f2ca8a19f68e89816:
- EtaBackupRepository.kt 定义 eta-backup，schema 1…6，包含 provider/models、conversation/messages、contextCheckpoints、memoryMd、roleplay；6 带 conversationGroups/项目与 subagentSettings。Android 流式读取上限 512MiB，本候选只支持更窄的 8MB 普通 JSON 元信息。
- EtaBackupEncryption.kt 固定 ETABACK! 标记；Android 使用独立加密流。Harmony只识别标记，不尝试解密、不请求密码，不能验真伪。ZIP/gzip/7z/RAR 标记不展开，原 H4 聊天导入不改动。
- Harmony 现有 harmony-agent-backup v1 是不同结构；旧 backup.ts/prepareBackup/validateBackup 和 AppRuntime.restoreBackup 未修改。原恢复有 staging+RDB事务，但会替换整个会话库/任务/配置，DB提交后内存 hydration 可能失败，尚未证明完整回滚和恢复迁移兼容，不接写入。

本候选的边界：
- 只在用户明确点击后调用系统选一个自有备份；仅接受 file://docs/ URI、普通文件、只读/NOFOLLOW；先读8字节识别文件外壳，ZIP/加密不继续读取正文。普通JSON≤8,000,000字节，UTF-8 fatal解码，分块读取，文件大小前后核对；不访问其他路径、不写、不恢复、不联网。
- 有限 JSON 深度48、值250000、拒绝普通及转义重复键、部分记录ID/顺序/所有权，未来schema拒绝，旧缺失字段显示未知。Android的角色资产/图片/指令/凭据等不解码、不执行、不显示；Harmony工作区文件名、base64、CRC及旧文件大小约束复用既有纯检查。返回仅固定状态、格式、schema、计数，无正文、文件名、URI、路径、ID、密钥或错误内容。CRC不是签名；此处不是完整原生格式/加密/恢复验证。
- 原生只读组件 PangBackupInventoryScreen 默认 pickerEnabled=false；根在真实产品入口显式开启，Preview保持不可用，不模拟选择器或文件。没有恢复按钮、提交入口、自动导入或覆盖行为。
- 合成测试覆盖双格式计数、真正现有 prepareBackup、CRC和文件名、重复键、版本/深度/大小/引用、加密及压缩标记，未读用户实际备份。真机 Picker URI/权限/取消和所有恢复事务未验证。
