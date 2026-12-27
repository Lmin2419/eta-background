# B5 combined picker candidate

Opened fixed Android screenshots panel-model-light/dark/font200 from artifact 17910641250. Fixed Android sources at bc970716: ModelPickerRow in AgentModelPicker.kt, ModelPanel and its threshold 6 in HomeConversationTopBar.kt, EtaEffortSlider.kt. Selected model row 56dp minimum, brand 28dp, two-line label, secondary capability names, check; search only for >6 available models, grouped only when multiple filtered providers, manage models at end. The independent native content uses existing theme resources. Existing actual reasoning-capability resolver decides offered levels; null=inherited remains distinct from actual Default. Slider commits once on end/tap only; stale conversation/profile/model, locked, different efforts and invalid indices rejected. No model send/network is started by this content. Manage models uses existing real providers navigation, or an explicitly supplied root route callback. No public product entry changed. Presets/auto-read not yet implemented; existing visible model picker remains until new shared shell can be proven. Native Android-matching wrapper, real selected state and actual four-theme screenshots have not run; still incomplete. Existing API disallows model switches when active; not weakened.

Actual local tsc and 10/10 combined model-line tests passed, including 4 picker tests (threshold, capabilities, stale/unsupported, exact translations). Android SDK/restool remains absent from local environment, so no native verification claim.

## 首页实际面板

按 bc970716 的 HomeConversationTopBar.ModelPanel，首页的模型按钮现在打开共用的 AgentModelPicker 半屏面板。移除旧版小弹窗和独立思考菜单，保留原预设应用场景的点击、滑动、重开与结果断言。在同一面板提交当前会话思考强度、保存和套用预设、搜索模型，以及进入实际服务商页。系统语音合成已启用时才出现自动朗读开关。列表使用 LazyForEach，搜索阈值为六个可用模型。

新增 model45-picker-in-app.json 从首页保存预设，检查另一模型可选，切换后重新打开面板套用预设，再进入实际服务商列表。已有 model41-picker-* 继续覆盖可编码的档位，model43-preset-* 继续覆盖从设置创建到聊天套用，28-pang-reasoning-unsupported 保留不支持思考时的负断言。
