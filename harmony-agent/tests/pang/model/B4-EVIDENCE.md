# B4 narrow local context preset candidate

Fixed Android bc970716 ProviderModelsTab.kt actually defines the context window presets 128000/200000/256000/512000/1000000. Existing Harmony ProviderConfigDraft omitted 512000; one-value source repair, existing validation and editor unchanged. Existing Compass/Previewer uses the real EtaChoiceChip controls, not original Android dropdown; no original dedicated ModelEditDialog screenshot in artifact17910641250. Source-backed capability gap only. Do not infer arbitrary model-level output override, request header/body, protocol/address override, external catalog fetch, or unproven reasoning/vision capability.

Dedicated test-only PangModelContextPreview uses one disabled synthetic .invalid local profile (Example Model, actual persisted128000), real existing provider detail/model tab/edit dialog and real FoundationController + memory ProfileRepository/DraftRepository; model/secret transport explicitly rejects/counts and no activation. Exact user-like steps: open real existing Models tab → real edit action → actual 512K chip → exact TextInput512000 → existing explicit Confirm → actual staged model row512K → explicit existing Save Configuration → real Back receipt shows durable local512000, disabled/no default/key empty, other model metadata unchanged, all attempts zero; reopen same actual provider/tab/dialog and assert same persisted value, cancel and recheck receipt. Separate pure test already verifies new repo reloading persisted document, no claims of native RDB persistence or device. No new production route/control/UI behavior, no model request, no key, no real device. Existing exact tests retained. Dedicated manifest review pending; if actual Previewer dialog does not expose/render the real control, preserve failure.

## 实际服务商配置

首页进入会话历史、设置、模型、模型提供商。服务商配置页沿用自定义请求头，并增加请求体编辑。模型页的参数对话框现可保存思考能力、上下文、输出长度、协议、同源 HTTPS 路径和模型级请求体。普通服务商可选择三个通用协议与 Gemini GenerateContent。原生 Gemini Interactions 保留现有适配器的档位限制。模型字段优先，协议核心字段不可改。自定义请求体每项上限 16 KiB，在系统 ASSET 中按 UTF-8 拆成每块至多 1024 字节。自定义请求体数量跟随模型目录，读取和写入不再按整家服务商的分块数截断。普通草稿和导出备份不含请求体。更改服务商地址清除请求体和密钥。

providerBody.test.ts 覆盖真实编辑器与存储重载、保存失败回滚、两级请求体、五条协议构造路径和受保护字段。使用内存安全存储替身，没有连接真实服务商。
