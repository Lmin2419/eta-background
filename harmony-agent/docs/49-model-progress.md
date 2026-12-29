# 49 模型和服务商
- `app/CommunityCatalogStore.kt` 已按安卓分流 HTTP、超时、域名、安全连接、体积、格式、读写及未知错误，保留可用目录和选择，处理重复导入、过期选择、写入重试。缓存和网络按安卓原值校验 16 MiB。
- 首页 → 设置 → 模型服务 → 社区目录，离线更新失败可用本地内容，导入后重开检查；model41 和 model48 两场景本地通过，目录相关单测 21 条通过，类型检查通过。诊断只记阶段、分类和响应码。
- `missing-rows.py` 复扫此文件 9 → 0，详情页和筛选空态另按 `CommunityCatalogScreens.kt` 继续。未计入真机结果。

- `pages/providers/CommunityCatalogScreens.kt` 的状态行显示来源、更新时间与可用数量。无目录时可刷新，搜索无匹配可清空，详情可查看不同模型协议、上下文、思考档和日期，筛选时保留勾选。
- 新增 `model49-catalog-empty` 从首页进入，覆盖服务商空态、模型空态、清除后勾选仍保留和退出重开。model41、model48、model49 三条场景通过，预览树量得搜索框左右各 16dp、上下各 8dp，提供商文字距屏边 32dp。
- `missing-rows.py` 复扫 23 → 0，未改扫描器或豁免。型号与服务商使用预置安卓目录，未请求真实账号。

- `pages/providers/ProviderCustomBodyEditor.kt` 的 JSON 保持原文输入，编辑框按 4–12 行自适应。思考字段检测递归到对象和数组，关闭思考时提示并从实发请求逐层剔除，保留用户配置。
- 首页到服务商的 `model48-custom-body-in-app` 81 步通过，含撤销、无效输入、折叠与重开。两次首次长按超时后原场景完整重跑，未改等待或断言。示例无效输入框高 92dp，边距 20dp。
- `missing-rows.py` 复扫 1 → 0，相关单测 9 条、类型检查通过，未计入真机结果。

- `screens/settings/ModelPresetsScreen.kt` 增加滑动删除、具名确认、取消、改名和底部说明。回复时可以选预设，仅当前运行与已保存轮次精确匹配时更新下轮配置，正在进行的请求、默认模型和历史不改写。
- 首页设置保存、改名、滑动取消、退回重开和回复中改选都通过。原 85 步预设场景保留坐标和断言。手势树中右侧露出 96dp；空态按安卓工作姿态绘制 56dp 双爪。
- `missing-rows.py` 复扫 1 → 0。15 条单测、类型检查和三个预览通过。含第一轮保持原模型、重开第二轮使用新模型，以及原持久化孤立运行行应拒绝改写。

- `ModelPresetsScreen.kt` 云端发现无预设的活动回复也能开空选择器。已仅在保存过预设、运行身份吻合时开放，并在启动读取及每次持久化成功后刷新预设状态。
- 改名框与其他控制器文本输入一样，统一经 TypedText 处理异步回写。保留原活动回复不可切模型断言。
- 复跑 titleModelPicker、typedText、预设、部署和备份相关单测共 60 条通过。已存在的 128 项以上预设重开、编辑与删除断言保留。

- `pages/providers/ProviderConfigDraft.kt` 保留原四类协议，在 Gemini 下按安卓分成 Interactions、GenerateContent 和 Vertex AI。官方端点校验项目和地区，冲突地址、无效 URL 与不兼容模型在发请求前拒绝。配置经保存、重开和安卓备份还原仍生效。
- 新增首页进入的 `model49-vertex-in-app` 走缺少项目、补齐、保存、离开后重开，原 `model48-protocols-in-app` 的协议选择、无效地址、取消和重开断言全保留。两条分别 62、103 步通过。
- `missing-rows.py` 复扫此文件 2 → 0。60 条相关单测及类型检查通过。使用本地传输替身核对端点和请求体，未接入真实云项目。单个模型级不支持的跨协议覆盖仍按原测试拒绝。

- `pages/providers/ProviderConnectionFields.kt` 提供密钥显示和隐藏，离开或更换服务商自动重置。Responses 与 Gemini Interactions 的托管搜索按选择写入对话请求，非对话任务不继承，导入和重开保留开关。
- `model49-hosted-search-in-app` 从首页进入，用空输入框走显隐、选择协议、启用、保存、返回重开和关闭。63 步通过，原 103 步协议场景也通过。80 条相关单测及类型检查通过。
- `missing-rows.py` 此文件 4 → 0。真实外部搜索未联网验证，账号登录及认证方式选择仍跟随 `ProviderAccountControls.kt` 和 `ProviderLoginStore.kt` 单列。

- `pages/providers/ProviderModelsTab.kt` 增加总数与匹配数、空列表、同步结果、单条删除确认，批量操作限筛选后的可见集。模型确认独立落盘，不覆盖其他连接设置，写入失败回退目录。按 Gemini 原生和 Vertex 区分可选档位，关闭档位仍保留 Default，移除输出 256–65536 和远端窗口 1000–10000000 的自定义限制。
- `model49-tab-in-app` 从首页进入空服务、填名称和 ID、新增模型、过滤到无匹配、返回再重开，67 步通过。原 `model41-context-preview` 也通过。两批 74、66 条相关单测和类型检查通过，覆盖 SQLite 以外的配置存储失败回退、密钥隔离和重开。
- `missing-rows.py` 此文件 16 → 0。按原 `foundation.test.ts` 保留远端勾选导入后显式保存，未把测试约束改成自动生效。真实服务返回值未联网验证。

- f727ccdb3 云检任务 162399060808 指出未知 Gemini 模型被投影成强制思考。
- 未知模型没有明确覆盖时仅返回空档位列表，手动配置仍按选择映射到请求。
- `geminiIntegration.test.ts` 等原测试与新增档位回归 39 条通过，推送复跑云检。

- `pages/providers/ModelProviderDetailScreen.kt` 补服务不存在、创建和保存时的启用状态、重置和删除忙态与错误。只读连接测试按普通模型目录和 Vertex 的 countTokens 分开，不把对话或系统提示发给测试请求。
- `model49-detail-in-app` 首页走 Vertex 地址、项目、缺少 API Key 的测试失败和保存。原 `model41-provider-preview` 保存、`model41-provider-dark` 重置及删除全部通过。78 条单测和类型检查通过。
- `missing-rows.py` 此文件 14 → 0。实际 Vertex 成功回包用独立测试传输验证，未使用真实账号。

- `ProviderAccountControls.kt` 和 `ProviderLoginStore.kt` 暂留 18 + 9 项。原版 `ProviderOAuthClient.loginCodex/loginXai` 接入 ChatGPT/Codex 及 Grok 订阅身份，授权启动到登录后调用依赖服务方认可的客户端注册和权限。
- 当前没有可核实的 PANG 鸿蒙客户端注册与授权通道。不能冒用第三方客户端身份登录、交换或复用既有会话，不创建失效入口或伪登录状态。
- 保持 API Key 的配置和报错路径，不在扫描器中豁免上述缺口，转做其它功能。
