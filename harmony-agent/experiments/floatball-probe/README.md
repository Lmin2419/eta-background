# PANG 独立闪控球试验源码（未编为 HAP、未安装）

仅支持具备官方能力的 Huawei HarmonyOS 设备 / 官方 DevEco 模拟器；与主工程及 Oniro/OpenHarmony 公共目标隔离。入口默认关闭，手动显示、修改固定文字、用户自己点击球返回本页、关闭；不使用网络、设备调试、屏幕内容或其他应用。单独包名 `com.example.harmonyagent.floatballprobe`，不会覆盖 PANG 原包或其会话。普通 HarmonyOS/default/OpenHarmony/emulator 包不含此权限。签名配置为空，仅由合资格用户在自己的官方 DevEco 环境正常签名。不会请求自动拉起权限。

参考：[华为受限权限](https://developer.huawei.com/consumer/cn/doc/harmonyos-guides/restricted-permissions/)、[闪控球开发指导](https://developer.huawei.com/consumer/cn/doc/HarmonyOS-Guides/floatingball-guide/)、[官方API](https://developer.huawei.com/consumer/cn/doc/harmonyos-references/js-apis-floatingball/)。官方当前说明本地安装可声明该权限而无需开发者中心审批；发布产品需符合受限场景和资格。这里不是对实际安装、授权、调用成功的承诺。不变更签名或绕开系统拒绝。设备报告不支持、系统拒绝或不可见均记录原始现象/错误码，不当作通过。通用 PANG 运行提示不自动符合官方闪控球限定业务，不得因此启用正式产品。

若本地华为 SDK 确认可编译并能正常签名/安装（仅用户自己的设备与资格）：

1. DevEco 打开本目录，选择 floatballProbe product；按自己的正常签名流程 Run，不替换主 PANG。
2. 确认实验页可交互、默认开关关闭，无球。
3. 手动开开关并点击显示；记录系统 STARTED、肉眼是否有 PANG/状态 A；若错误记显示错误码与系统文字。
4. 点改文字；记录是否实际由状态 A 变成 B。
5. 手动回桌面、手动点球；是否真正返回本实验页，点击计数是否增加；不能仅凭 API 返回判断。
6. 点关闭，观察 STOPPED 和球消失；再次关闭不会伪造成功。重启应默认关闭。
7. 若安装/授权不支持，只记录系统返回的真实信息，不要求改变安全设置或签名策略。

当前仅提供独立可审核源码；没有华为 SDK 产品编译或真机截图，D3 未走通。
