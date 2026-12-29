# 模型第二遍核对

## pages/providers/ProviderConnectionFields.kt 与 components/EtaFormField.kt

- 从首页进设置和模型提供商，打开新建或已有服务。补齐名称、地址、Vertex 项目及地区的清空按钮。地址可换行显示，去掉输入中的换行符，换服务时走原有密钥和请求头清除逻辑。六种协议直接显示实际推理路径，无效地址不显示路径也不能保存。
- 对照 Android 同内容详情在浅色、深色、外屏、内屏和 200% 字体的五组图，以及新建页。名字和密钥按 1.3 倍阈值切行。账号登录相关 27 项不做、不豁免。鸿蒙还保留 HTTP 与会话密钥开关，表单纵向位置有差异，尚未达到全页 2dp。
- f044a2aee 云检 52566119694 全绿。新代码 SDK 预览编译、11 条单测和六组截图通过，扫描无本文件缺口。新增首页场景 model50-connection-in-app 在本机已检查清空、非法地址、禁止保存、预览请求路径，第 35 步保存时 SDK 鼠标回执超时，页面已显示保存后的详情，重开步骤仍需实跑。

## pages/providers/ModelProviderDetailScreen.kt、ProviderConnectionFields.kt 与 ProviderCustomBodyEditor.kt

- 正式首页进入已有服务的配置和模型页签，支持点击与按住横向划动，松手才切换，取消不变。请求体放回独立分组，展开、校验、折叠、保存、关闭重开仍走同一份草稿。允许 HTTP 的开关移到偏好与策略，不改安全默认值。
- 云检 162665630400 第 45 步实测名称输入框从横坐标 321 到 654 像素，清空按钮从 670 到 758，未遮挡。点中部后实际读回 fixture crea xted，说明在光标处插入正确。保留原点击、输入、结果和时限，追加核实原值及键盘 End 再做末尾追加。按安卓 EtaIconButton 的 48dp 将清空和密钥显示从 44dp 和 40dp 改为 48dp，Vertex 两行也按 42/58 分栏，大字切换上下排布。
- 本地模型 99 条测试通过，初版页签和请求体两条原生脚本通过。新增连接页测试的保存动作在本机两次超时，失败快照能看到保存后的标题和两页签，仍按未通过处理。布局调整后的原生预览、云检和真机重开待验。

## app/CommunityCatalogStore.kt 与 pages/providers/CommunityCatalogScreens.kt

- 首页依次打开设置、模型提供商、社区目录。读取顺序是本机缓存、包内目录，刷新成功后写回。损坏的时间戳不能阻止重新加载，刷新报错保留现有目录。选择模型后可取消或提交，提交失败保留选择。
- 修正系统网络请求创建失败和释放异常的处理，空响应和缺少响应头显示格式错误。取消请求只释放一次，迟到结果不能覆盖下一次刷新。保留安卓 16 MiB 的目录大小检查。
- 实际 NetworkKit、资源和数据库适配器用模拟系统接口做首次打开、拒绝、损坏、取消和重开检查，连同目录与导入逻辑共 18 项通过。model48-catalog-in-app 覆盖首页导入和重开，最新预览及设备上的真实资源、断网重试待验。

## 详情页与公共开关对照

- 安卓详情标题图宽 53.5dp，鸿蒙 58dp。200% 字体两边分别为 91.5dp 和 116dp。按安卓小标题调整了缩放曲线、居中高度和返回箭头。编辑连接时，隐藏的上级服务商列表原先每次键入都会重建，改用系统提供的非活动页面冻结，返回时再刷新。
- 浅色和深色的对照图还显示深色开关滑块几乎不可见。公共开关使用安卓 EtaCouiSwitch 的白色滑块、绿色开启轨道和随主题变化的关闭轨道。仍使用原生 Toggle，保留点击区域、禁用判断和开关回调。
- 原 model41-provider-preview 包含明确光标定位后的 57 步已通过，模型目录导入并重开 66 步通过。初版连接测试云端 162665630390 通过，当前分支的新版仍需复测。开关、列表和标题核对 11 项以及资源打包检查通过，调后截图和真机触控未验。

## ProviderConfigDraft.kt 与系统安全存储

- 在已有提供商内，API Key 可选只留本次会话或本机安全保存。首次没有记录、系统拒绝、读回空内容或损坏文本都不能当作已经取到密钥，回到配置页重新填写。空标识不会调用读写或清除操作。
- 校验 UTF-8 失败时按读取失败处理，失败不修改原配置。尚未写入就被拒绝的过大内容也清空临时字节。系统 ASSET 只接受单条最多 1024 字节，未改平台约束。
- 系统适配器加上请求体、协议、预设和云端语音的 31 项检查通过。98-pang-home-secure-profile 的配置、读失败、关闭和重开此前在预览器走通，真实密钥库锁定或拒绝仍需设备。

## 按 49-GAPS 的文件查入口与保存

本表是安卓回调和鸿蒙接线核查。脚本列用于复现，并不代表所有真机路径已验。

| 安卓源文件 | 首页内操作 | 重开与错误 |
| --- | --- | --- |
| pages/providers/CommunityCatalogScreens.kt | 设置 → 模型提供商 → 社区目录，搜索、按协议筛选、选模型、导入或取消 | model48-catalog-in-app 导入并重开 66 步通过。model49-catalog-empty 覆盖无结果 |
| pages/providers/ProviderAccountControls.kt | 暂不做订阅登录 | 18 项留在原缺口中 |
| pages/providers/ProviderModelsTab.kt | 打开已有服务的模型页，搜索、全选、设当前、增改删、确认删除、设置视觉与推理 | providerModelsTab49、model49-tab-in-app。服务配置草稿和模型列表确认分别保存。重复标识和错误窗口不能提交 |
| pages/providers/ModelProviderDetailScreen.kt | 新建、测试、保存、删除与恢复内置服务，配置和模型切换 | providerDetailTitle、providerDeployment49 和 model41-provider-preview。失败不改持久标题，重开分辨草稿与已保存值 |
| app/CommunityCatalogStore.kt | 先载本地，显示缓存来源，手动更新与重新导入 | catalogStore49 和 catalogPlatform50 验证写缓存失败、拒绝、来迟的响应、恢复已有目录，见上方 |
| pages/providers/ProviderLoginStore.kt | 暂不做订阅登录 | 9 项留在原缺口中，账号登录合计 27 项不豁免 |
| voice/SpeechAsrProviderFields.kt | 语音设置内识别引擎、地址和验证 | 语音模块负责；本轮仅随安全存储检查 cloudSpeech，未实测录音 |
| voice/SpeechTtsProviderFields.kt | 语音设置内朗读引擎、地址和试听 | 语音模块负责；未实测音量、输出设备或授权 |
| pages/providers/ProviderConnectionFields.kt | 协议、名称、地址、密钥可见性、Vertex 项目和地区，清空并校验 | endpointPreview50、model50-connection-in-app 和 model49-vertex-in-app。换服务清除旧凭据，错误地址不能提交 |
| pages/providers/ProviderConfigDraft.kt | 服务商名称和要求字段、请求头、协议特性及保存 | providerDeployment49、providerBody 和 modelStoragePlatform50 核对提交、回退和重开，见上方 |
| pages/providers/ProviderCustomBodyEditor.kt | 展开、编辑 JSON、显示错误、还原和清空 | providerBody 验证真正生成请求、冷启动和写入失败回滚。model48-custom-body-in-app 的 81 步原生脚本已过，含错误折叠和重开 |
| screens/settings/ModelPresetsScreen.kt | 模型面板保存预设，设置页改名、确认删除和套用 | modelPresetManagement、modelPresetApply。固定数据库文档串行写入，不存凭据。服务失效不偷偷迁移到同名模型，正式仓库使用不截断列表的读取实现 |

## 短外屏与实际滚动

- b323da9cd 云检 52575040871 的 TypeScript、ArkTS、HAP 和第 1、2、3、5 片预览通过。第 3 片含 model49-vertex-in-app 和 model50-connection-in-app 的 63 步连接设置。独立运行时曾在长地址输入后鼠标事件无响应，打开编辑时阻止底层列表跟着每个键重排，保留原输入和时限。
- 第 4 片 model41-provider-list-dark-cover 的 600×714 像素、320dpi 短外屏第 31 步未见通用。滚动前工具行底边 712px，滚动后权限行起于 629px，通用仍在下方。750×1140 的可见性场景通过。
- 同步联调版 c5ea0ebd3 在这两个场景已有的上滑动作。保留原窗口、初始不可见断言、第一次滚动、通用行可见断言和 10 秒时限。真机在第二次上滑后还核对目标行位置。等待重跑。

## 第二次详情页复拍

- 模型 74535be2e 的本地 Previewer 已重拍服务列表、详情、新建和 5 种窗口。详情标题浅深色均为安卓 53.5×15.5dp、鸿蒙 54.5×15.5dp，200% 字号分别为 91.5×27dp 和 92×26.5dp，深色开关的白色滑块已可见。300×357dp 返回设置的补充滚动已在本机跑过，750×1140 像素场景和现有服务往返也通过。
- 780dp 内屏少了安卓 MiuixScaffold 的左右各 8dp 留白，200% 页签高度还差 6.5dp。现用安卓分栏宽度和页签留白，标题、输入框与列表共用大字曲线。登录相关的认证行未做，鸿蒙的本机安全保存开关仍保留。不能把整个表单计为 2dp 内通过。
- 74535be2e 云端 ArkTS 162695788345 在解析顶层带参数的组件修饰器时崩溃。独立检查器和测试未改。743169bb3 恢复普通组件声明，连同上述调整在 API 26 检查 0 错误、7 条 SDK 回归通过，另 18 条单测通过。本机高负载下 model50-connection 和 model49-detail 在长文本输入后仍有指针响应超时，须以最新云端结果复核。

## 模型设置大字和展开屏

- 6c0467e80 本机实拍 411dp 浅色和 780dp 内屏。标题、两页签、连接标题、名称、协议五行共用范围最大差 1.5dp。780dp 的分组起点从 33dp 移至 41dp。大字页签高度已从 49.5dp 调至安卓同样的 56dp。
- 双倍字连接标题仍宽 4.5dp，下面的名称和输入框比安卓高约 7dp。再按 13sp 说明字的非线性曲线和叠放时的留白调整。标题与间距 3 组测试通过，待复拍。未借大字修改普通字号的输入区高度。
- model49-detail-in-app 与短外屏返回通用本机均成功，model50-connection-in-app 的第 35 步鼠标释放在本机超时。接收管道在临时副本上做过等价拆包对比，不能解决该问题，未修改正式脚本。

## 重启后再查详情、下一轮预设

- 详情的缺项目、缺 API Key 两处仍按原条件报错。model49-detail-in-app 从首页侧栏进入设置，保存后退出，在设备上重启，重新核实服务名、协议、地址、项目和 global 区域，再点一次连接检查。未配置密钥时不发起请求。
- 对照安卓 EtaCouiOverlays.kt 的预设名输入框，补上清空和键盘完成动作。model49-next-turn-preset 清空后确认保存禁用、取消无残留，再建预设，在回复中应用，停止后另开对话，设备重启后从历史打开原记录，检查所选模型和预设。model41-presets-in-app 另查重命名、左滑、取消删除和管理页重启。
- 模拟器外的预览复跑两条分别 61、69 步通过，预设单测 16 条通过。设备重启的步骤尚未装包实测。e2709bf04 云检全绿。该版 411dp 大字复拍，连接标题宽差 0.5dp，名称与输入框边缘最大差 1.5dp。另一次本地高负载复测出现模型地址输入少末字和鼠标无响应，保留失败记录。账号登录 27 项未动。
