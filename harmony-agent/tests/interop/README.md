# 安卓备份双向核对

在 `harmony-agent/` 执行 `npm ci`。使用 JDK 21、Node 24、Bash、curl、sha256sum 和只读的安卓参照仓库 `bc9707164`。

```bash
PANG_REFERENCE=/path/to/steps-ref bash tests/interop/run.sh
```

首次运行从 Maven Central 下载约 188 MiB 的编译器和依赖，校验摘要后缓存在 `dist/android48/lib`。样本、数据库和 Kotlin 编译产物都在临时目录，结束后删除。请只运行脚本内的合成样本。

1. 从安卓源码直接编译 `EtaBackupRepository`、流读写、版本和关系校验、角色卡、图片、模型、数据实体及 Tink 加密实现。JVM 测试替代 Room、应用目录、系统凭据、设置和记忆存储。数据库行按安卓导出器请求分页提供。
2. 用原版 `export` 导出未加密和加密的第 6 版。第 1 至 5 版通过同一份安卓代码里的 `EtaBackupDocument` 序列器生成兼容样本，去掉新版项目及角色信息，再由安卓加密器生成对应加密文件。它们没有使用历史 APK。12 份文件都须通过安卓 `inspect`。
3. 12 份文件分别经鸿蒙流式预检、安装与实库事务替换。关闭数据库后重开，核对每份的 142 条消息、图片引用、模型、会话归档、选中项和记忆。第 6 版同时核对置顶、项目说明、人物、头像及人设。
4. 从重开的鸿蒙会话导出两份第 6 版文件。由原版 `inspect` 和 `import` 读回，检查图片和头像字节、模型选择、项目和角色绑定、各条消息正文、用量与记忆。

这个测试覆盖 Kotlin 和 TypeScript 的文件互通。系统文件选择器、鸿蒙 ASSET、安卓 Room 及两台设备之间的传输仍需用安装包验证。
