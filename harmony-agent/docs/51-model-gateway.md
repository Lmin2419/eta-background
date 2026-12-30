# ProviderModelsTab.kt、ApiProtocol.kt 与 ProviderConnectionProfile.kt

- 首页 → 设置 → 模型 → 提供商 → 模型列表 → 编辑模型参数。选 Messages、Responses、Chat 或 Gemini 后，在模型地址下预览实际 POST 路径。跟随提供商时清空地址，取消保留原值。自建 Gemini GenerateContent 服务也能分模型选择协议。内置 Google、Interactions 与 Vertex 沿用服务自己的协议，保留同一 HTTPS 来源校验。
- 先复现自建 GenerateContent 修改无效、错误来源仍可点确认，再补保存、重开和改回跟随。预览、服务、目录、回滚、模型上限及部署测试合计 29 项通过，严格类型检查通过，missing-rows.py 中此安卓文件无缺项。
- model51-model-overrides 共 126 步，分别查输出填零、取消、保存 132101、打开思考、协议菜单、真实请求路径提示、重开、跟随与取消。已列入安装包计划，预览和安装包实跑待核。仅查看路径不发送请求。

## 单模型协议第 59 步的确认按钮

- 云检 52701312130 与联调 overlay51p 都在原第 59 步停住。ModelResponsesPath 页面的文本节点可见，外层确认按钮禁用。示例模型没有上下文大小，ProviderModelsTab.kt 第 138 至 148 行要求正整数，modelContextPreset.test.ts 也要求空值无效。
- 编辑页给上下文标题补三语必填标记，保留原来的常用值和手填说明。取消与保存两次都先选 512K，取消后仍需重新选，保存后列表和两次重进须显示 512K、512000。无须修改示例模型、校验或存储。
- 原 126 步逐条按原序比对无变化，新加 13 步，共 139 步，预览 111 步。重新生成安装包计划已包含本场景，交互和重启结果待新包验证。
