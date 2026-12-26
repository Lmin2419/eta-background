# PANG 40 独立闪控球：公开工具链能力核验

**结论：只保留独立源码；未构建 HAP、未签名、未安装、未运行。这不是一次执行失败的构建日志，也没有真实设备结果。** 不修改主包权限、签名、目标或 SDK，不通过其他窗口、模拟接口、改设备能力清单或权限方式替代官方闪控球。

## 实际可核验记录

- 审计起点 `bef86309628c858db5636489fc3c5db4ac41199b`。本目录的独立包名与 PANG 主包不同；配置为 HarmonyOS、phone/tablet、compile SDK 26、兼容 API 20，签名配置为空。唯一既有闪控球声明是 `ohos.permission.USE_FLOAT_BALL`。默认关闭；只有用户手动选择显示、修改固定文字、点击球返回本实验页、关闭。没有网络、设备控制、其它应用内容或自动拉起权限。
- 现有 CI 的 [2e0123 构建记录 51951372260](https://github.com/Lmin2419/eta-background/actions/runs/51951372260)（构建报告 artifact 17913975281）实际记录公开 OpenHarmony SDK API 26.0.0.38-Beta，归档 SHA-256 `130a438cbcddd46a2a5b09ee9925339cddf4cca99223329b860f96a5c72f338f` 已校验；读取真实 SDK 的 default 定义共 232 个 capability，SDK 未修改。那次只构建主工程的独立 emulator 目标，报告未包含完整 default 定义／声明文件，不是本实验构建。
- 同一官方 OpenHarmony-7.0-Release [公开声明](https://github.com/openharmony/interface_sdk-js/blob/OpenHarmony-7.0-Release/api/%40ohos.window.floatingBall.d.ts)（Git blob `567fd603df3ddf8b5e65d0878a5d8e6358ea163e`）和 [ArkUI Kit](https://github.com/openharmony/interface_sdk-js/blob/OpenHarmony-7.0-Release/kits/%40kit.ArkUI.d.ts) 确实包含该 API；但是其接口要求 `SystemCapability.Window.SessionManager`。对应 [官方 default 定义](https://github.com/openharmony/interface_sdk-js/blob/OpenHarmony-7.0-Release/api/device-define/default.json)（blob `6af9836acfe87119f5e752100e124e6d13a5355c`，实际 232 项）没有此项。声明存在、SDK 默认类别能力以及运行设备能力是三回事。当前未取得实际 Huawei 专用 SDK 或合格运行环境，不能把 Oniro 公开目标改为实验的 Huawei phone 目标、声明额外权限或制造编译成功。
- Huawei [API](https://developer.huawei.com/consumer/cn/doc/harmonyos-references/js-apis-floatingball/) 和 [开发指导](https://developer.huawei.com/consumer/cn/doc/HarmonyOS-Guides/floatingball-guide/) 说明首批 API 自 20 起、需真实设备能力、前台启动和合法权限，官方 DevEco 模拟器的支持也不等同 Oniro 支持。[受限权限说明](https://developer.huawei.com/consumer/cn/doc/harmonyos-guides/restricted-permissions/) 将该权限列为 system_basic/system_grant；本地安装规则并非产品发布资格，不能假定普通 PANG 通知用途符合其限定业务场景。自动恢复主窗口权限不属于本实验，未声明。
- 源码中的异步创建后离页／前台丢失与关闭异常处理仍需要合法原生环境验证；不能根据请求返回或仅有 STARTED 回调证明实际显示，也不能假称清理成功。

## 后续边界

本目录原有 [7步自测单](README.md) 仅在已确认合法官方设备与正常编译/安装环境后适用。当前不索取任何账号、证书、私钥或真实设备资料，不要求用户改变安全设置。没有合法编译目标则保留未做；未完成前不提供试验 HAP，不合入主产品。
