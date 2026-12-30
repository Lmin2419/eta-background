# 49 · 安卓有、鸿蒙还没用到的文字

由 `scripts/eta-port/missing-rows.py` 生成，不要手改。每一条多半对应一行设置、一个按钮、一种状态或一句提示。

| 组 | 安卓文件 | 没用到 |
| --- | --- | --- |
| 电脑 | 0 | 0 |
| 任务和定时 | 0 | 0 |
| 模型和服务商 | 2 | 27 |
| 角色、项目、记忆 | 0 | 0 |
| 语音和图片 | 0 | 0 |
| 备份和诊断 | 0 | 0 |
| 聊天 | 0 | 0 |
| 外壳和设置 | 0 | 0 |
| 手机操作（不归你） | 10 | 237 |
| 系统不给做的 | 17 | 373 |

## 电脑

## 任务和定时

## 模型和服务商

### `pages/providers/ProviderAccountControls.kt` · 缺 18 / 用到 21

- `provider_i18n_account_title` %1$s 账号
- `provider_i18n_login_loading` 正在读取登录状态…
- `provider_i18n_login_saving` 正在保存配置…
- `provider_i18n_login_disconnecting` 正在退出登录…
- `provider_i18n_login_preparing` 正在准备授权…
- `provider_i18n_login_browser_prompt` 请在浏览器中完成授权
- `provider_i18n_login_syncing_models` 登录成功，正在拉取最新模型…
- `provider_i18n_login_chatgpt_hint` 使用 ChatGPT 账号登录 Codex
- `provider_i18n_login_grok_hint` 登录后使用 Grok 订阅额度
- `provider_i18n_login_reauth` 请重新登录
- `provider_i18n_login_plan_disabled` 账号尚未授予模型调用权限
- `provider_i18n_logged_in_codex` 已登录 Codex
- `provider_i18n_logged_in_grok` 已登录 Grok
- `provider_i18n_sign_in_with` 使用 %1$s 登录
- `provider_i18n_manage_usage` 管理用量
- `provider_i18n_sign_out` 退出登录
- `provider_i18n_no_browser` 未找到可用浏览器
- `provider_i18n_cannot_open_browser` 无法打开浏览器，请检查系统设置

### `pages/providers/ProviderLoginStore.kt` · 缺 9 / 用到 9

- `provider_i18n_login_interrupted` 登录已中断，请重试
- `provider_i18n_logout_unconfirmed` 已退出登录，远端撤销未确认
- `provider_i18n_logout_done` 已退出登录
- `provider_i18n_login_sync_failed` 已登录，模型同步失败，请在模型页重新拉取
- `provider_i18n_login_load_failed` 无法读取登录状态，请重试
- `provider_i18n_logout_failed` 退出登录失败，请重试
- `provider_i18n_login_failed` 登录失败，请重试
- `provider_i18n_connection_missing` 服务商连接不存在
- `provider_i18n_auth_mode_changed` 服务商登录方式已变更，请重新拉取模型

## 角色、项目、记忆

## 语音和图片

## 备份和诊断

## 聊天

## 外壳和设置
