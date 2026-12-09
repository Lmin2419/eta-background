# 24 · 交给 Codex：按苹果设计规范重做界面（2026-12-08）

这份是任务书。**方案和所有定稿值在 [`23-apple-hig-redesign.md`](23-apple-hig-redesign.md)**，本文只讲怎么做、按什么顺序、怎么验收、做完怎么交。

用户的意思：这一轮的大头全部由你（Codex）做完，做完后用户会让 Claude 审核和收尾。**不要停下来问问题**：方案没写到的地方，按第 5 节的规则自己定，记下来，接着做。

---

## 0. 先读（按顺序）

1. `AGENTS.md`（仓库根）。
2. `etax/design/18-codex-handoff.md`：
   - **第 0.1 节（安全与隐私）全部照旧，违反要回滚**；
   - 第 0.3 节（流程）；
   - 第 1 节（构建命令、CI、测试踩过的坑、版本说明格式）。
   - 第 0.2 节的界面规矩已被 23 号方案取代，以 23 号为准。
3. `etax/design/23-apple-hig-redesign.md` 全文。重点：
   - 第 4–7 节：改什么；
   - 第 8 节：逐页；
   - 第 9 节：系统层面；
   - **第 19 节：定稿值，和前文有出入时以第 19 节为准**；
   - 第 15 节：分期；
   - 第 16 节：18 个决定已全部定了，按加粗的选项做。
4. 参考技能（可选，但建议装）：[dickwu/apple-design-skill](https://github.com/dickwu/apple-design-skill)。仓库里有 `.codex-plugin/` 和 `AGENTS.md`，可以直接给 Codex 用。23 号文里的 `xxx.md › 小节` 引用就是它 `references/hig/` 下的文件，拿不准时翻原文。

## 1. 分支与提交

- **从 `claude/deepseek-mobile-sync-j54ub0` 的最新提交拉新分支 `etax-hig-redesign`**。
  - `main` 比它落后 102 个提交，**不要从 `main` 开始**。
  - `etax-*` 分支推送后 CI 会自动签名出 APK（只出 artifact，不发 Release）。
- 只在 `etax-hig-redesign` 上提交、推送：
  - 不开 PR、不合 `main`、不发 Release、不 force-push；
  - 不往 `claude/deepseek-mobile-sync-j54ub0` 推。
- **每一期一个版本**：
  - `app/build.gradle.kts` 的 `versionCode` 用「当天日期 + 两位序号」，只能递增，必须大于已用的 `2026120802`：2026-12-08 当天接着用 `2026120803`，之后的日期从 `01` 起（例如 `2026120901`）。
  - 写更新说明：`etax/README.md` 顶部加一条，带 `<a id="release-<versionCode>"></a>`；`README.md`、`README_EN.md` 的「最新测试版本」。
  - 在 23 号文第 20 节的进度表里填一行。
- 提交信息写清是第几期、做了什么。一期可以拆成多个提交，但一期结束时必须是绿的（CI 通过）。
- CI 同一分支会取消正在跑的旧 run：推送后等这次的 run 跑完，再推下一批，别连着推把 APK 构建取消掉。

## 2. 硬规矩（本轮特有，加在 18 号第 0.1 节之上）

1. **不碰业务逻辑**：
   - 运行时（`agent/`）、引擎（`etax/engine/`）、电脑桥（`dsh-bridge/`）、数据存储格式都不动；
   - 唯一例外是第 9 节要改的通知文案和小组件布局。
   - 改界面不许改功能：每个入口、每个操作改完都还在，只是位置、样子变了。23 号第 8 节说「挪到某处」的，原入口删掉，新入口必须能用。
2. **不用任何苹果素材**：不打包 SF Pro、SF Symbols、苹果的图片或图标；图标按 23 号第 19.4 节，用 Material Symbols Rounded（Apache 2.0）。
3. **只用 Miuix 0.9.5**（`gradle/libs.versions.toml` 里的版本）。不加回 COUI，不引入 Material3 组件库做界面。
   - Miuix 有的直接用（23 号 5.4 节列了 10 个）；
   - 没有的自己写，放 `ui/components/`，名字用 `Eta` 前缀。
4. **三语**：新文案三种语言（`values/`、`values-b+zh+Hans/`、`values-b+zh+Hant/`），用 `etax/tools/addstr.py`；删掉的设置项把三语字符串一起删，CI 的「未引用文案」检查会报。
5. **不关、不跳过测试**：
   - 改了界面导致旧测试断言失败，就按新设计改断言，并在提交信息里说明；
   - 不许 `@Ignore`，不许删测试凑绿。
   - 已知偶发：`Stage9SubagentSettingsTest` 第 127 行（等 DataStore 写盘超时，CI 慢时会挂）。挂了先重跑；同一期里挂两次以上，就把它的等待改稳（看界面状态，不在主线程等存储，见 18 号 1.4 节），不要删。
6. **不降性能**：玻璃、模糊沿用现有的按需录制（`EtaDemandSceneBackdrop`、`demandPageRecording`），新的玻璃元素要用 `trackRenderSource` 登记。
7. **APK 大小**：图标只转用到的，不加字体文件。每期 APK 比上一期大超过 1 MB 要在说明里写原因。

## 3. 任务包（按顺序做，一期一个版本）

分期就是 23 号第 15 节的 7 期。每期写了：做什么、看哪节、验收。验收里的测试都要在 CI 上过。

### 第 1 期 · 无障碍与令牌

- **做**：
  - 字号令牌（23 号 19.1）；64 处写死 `.sp` 换成令牌；
  - 颜色（19.2）：`groupedCanvas`、`switchOn`、经典深色三层、主色、危险色、`textQuiet` 只给禁用态；写死的十六进制收进令牌；
  - 高对比度（`UiModeManager.getContrast()` > 0 时描边 ≥ 3:1、玻璃不透明、次级文字用主文字色）；
  - 读屏标题（`EtaPreferenceGroupTitle`、页面大标题、弹窗标题加 `heading()`）；
  - 约 20 处小于 44dp 的可点元素补到 44；
  - 角标 11；
  - 32 处写死时长的动画收进 `EtaMotion` 并听 `reduceMotion`。
- **看**：23 号 2.1、4.1、4.2、4.4、10、19.1、19.2、19.5。
- **验收**：
  - **扩展 `EtaContrastTest`**：遍历四套主题 × 深浅色共 8 套（`AppearanceThemePreset.colors(dark)`）；底色加上 `groupedCanvas`；文字色加上 `accent`、`dangerText`；全部 ≥ 4.5。注意：纯 JVM 测试不能碰 `android.graphics`（18 号 1.4 节）。
  - **新增 `TouchTargetAuditTest`**：用现有截图测试的页面（首页、对话、设置、外观、任务、电脑会话），遍历所有可点的语义节点，宽高都 ≥ 44dp。
  - **`FontAuditTest`**：按 19.1 改表；加一条「`ui/` 源码里除了 `ui/theme/` 不许出现 `数字.sp`」（Markdown 数学公式那处 `1.sp` 可以列白名单）。
  - 新增读屏标题检查：设置页、外观页的分组小标题节点带 `Heading`。
  - 四套主题浅 / 深 / 200% 字号截图（CI 的 `device-mode-screens`）没有截断、重叠。

### 第 2 期 · 控件

- **做**：23 号 5.2 节控件表 + 5.4 节替换表的第 1–7、10–14、17、18 条。
  - 按钮四种；开关 iOS 绿；弹出按钮行（替掉三种下拉）；分段控件；打勾行（替掉单选）；复选按用途换；行内日期时间（替掉 `DatePickerDialog` 和小窗滚轮）；步进器；
  - 表单行内输入 `EtaFormField`；91 个输入框全部指定键盘类型和回车键；搜索框带「取消」；
  - 32 个空状态都给下一步按钮；能算进度的转圈改进度条；按压效果统一（去掉 `Sink`、ripple）；
  - 换图标库（19.4）；角标。
- **看**：23 号 5.1–5.2、5.4、19.3、19.4。
- **验收**：
  - **新增 `LegacyControlAuditTest`**（扫源码文本）：`app/src/main` 里不许再出现以下引用：
    - 旧封装 `EtaChoiceChip`、`EtaRadioButtonPreference`、`EtaCheckboxPreference`、`EtaWindowSpinnerPreference`；
    - 安卓控件 `DatePickerDialog`、`RadioButton(`；
    - 安卓图标：`import androidx.compose.material.icons`（Material 图标库）、`PressFeedbackType.Sink`。
  - 每个新控件一张浅 / 深截图（放 `ui-component-previews`）。
  - `material-icons-extended` 依赖删掉后能编译。

### 第 3 期 · 导航外壳

- **做**：
  - 统一玻璃底栏（`GlassNavigationBar`），右端搜索圆钮（`trailingAction`）直接打开全局搜索并聚焦；
  - 下滚收成小胶囊（自己加）；
  - 首页顶行去掉搜索；
  - 大标题顶栏：34 → 收起 17，按钮进同一个玻璃胶囊，「‹」返回圆钮，超过两个收进「…」；
  - 滚动边缘效果（顶、底各一条模糊 + 渐隐）；
  - iOS 式推入返回（19.5），首页 ↔ 对话也走这个；
  - 宽屏 ≥ 840dp 侧边栏；
  - 折叠屏：加 `androidx.window` 依赖，读 `FoldingFeature`，半折时上看下输，按钮不放在折痕上；
  - 列表左滑（对话列表、模型预设、记忆、世界书、共享文件夹）。
  - 删掉四套主题各自的底栏样式（19 号第 2 节「导航样式」「对话页顶栏」两行作废）。
- **看**：23 号 6、9（折叠屏一行）、13、19.3、19.5。
- **验收**：
  - `MainHubScreensTest`、`ThemeBrowseFlowsTest` 按新设计改；四套主题首页、对话页截图底栏和顶栏一样，只有颜色不同；
  - 读屏能用自定义操作切底栏（已有，别弄丢）。

### 第 4 期 · 弹层

- **做**：
  - 约 100 处弹窗按 23 号 5.3 节归成四类：警告框 / 操作菜单 / 底部面板 / 整页。底部面板用 `GlassBottomSheet`，自己补半屏 / 全屏两档和半屏时四角圆（19.3）。超过 4 个输入框的改整页。
  - `EtaSheet` 的调用逐个归类，不要整体换皮。
  - 提示条 103 处：能原地反馈的改原地（按钮变「✓ 已复制」等），其余改顶部玻璃小胶囊（19.3、19.5）；界面里剩下的系统 `Toast` 也换掉（后台服务里看不到界面时的保留）。
  - 删除对话改「最近删除」：不弹框，顶部小胶囊带「撤销」；「全部对话」里加「最近删除」入口，保留 30 天，到期自动清。这是唯一要动数据的地方：用软删除标记，不改已有表结构的含义，写迁移测试。
  - 长按菜单加预览（被按的东西浮起）。
  - 警告框文案按 23 号第 11 节第 3 条改。
- **看**：23 号 5.3、5.4 第 8、9、20 条、11。
- **验收**：
  - `CouiOverlaysDeviceModeTest` 改成覆盖四类各一个；
  - 在 23 号第 20 节附一张清单：每个弹窗原来在哪、归到哪类；
  - 「最近删除」恢复后消息、附件都在（加测试）。

### 第 5 期 · 对话页

- **做**：23 号第 7 节整张表：
  - 顶栏（标题 + 模型名一行 +「…」）；
  - 输入区（「+」圆钮、玻璃胶囊、主色圆形发送 / 语音）；上下文圆环挪到顶栏模型名旁；
  - 工作过程摘要行；来源、子代理改底部面板；统计小字换颜色；
  - 查找（19.6）；多选编辑模式；长按预览；「选择文字」改全屏面板（19.6）；
  - 实体键盘快捷键（23 号第 9 节最后一行）；
  - 电脑会话页（`DesktopChatScreen`）跟着一起改。
- **看**：23 号 7、9、19.6。
- **验收**：对话页四套主题浅 / 深 / 200% 截图；键盘快捷键测试（回车发送、Shift + 回车换行）。

### 第 6 期 · 各页与设置

- **做**：
  - 23 号第 8 节逐页（约 70 个页面文件）；
  - 设置目录重排（12.1）；外观页精简到约 8 项（12.2，删掉的设置项连同三语字符串一起删，旧存储字段保留读取不生效）；
  - 设置搜索合进设置页顶上的搜索框；
  - 「我」页按 8.1 改；
  - 「对话标题生成」等任务相关选项挪到用的地方。
- **看**：23 号 8、12。
- **验收**：
  - `AppearanceColorsScreensTest` 按新外观页改；
  - 设置搜索仍能搜到每一项（含挪走的）；
  - 第 8 节每页一张截图拼成长图放 artifact。

### 第 7 期 · 系统层面与文案

- **做**：
  - 通知文案精简（23 号第 9 节，锁屏不显示敏感内容）；
  - 小组件加小、中两种尺寸；
  - 光晕收成「运行流光：开 / 关」，**删掉摄像头开孔光圈和顶栏发光标记**（`CameraRingSettingsScreen` 整页删，相关存储字段保留读取不生效）；
  - 两条情境小提示（第一次进电脑会话、第一次开定时任务）；
  - 术语表（11）三语替换；
  - 英文按钮、菜单、标题统一 Title Case；
  - 全 App「确定」类按钮改成具体动词。
- **看**：23 号 9、11。
- **验收**：
  - `check_translations.py` 通过；
  - 通知截图（运行中、需要处理、完成）；
  - 小组件两种尺寸截图。

## 4. 每期结束前的自检

```bash
bash etax/check_hooks.sh
bash etax/embed_engine.sh
./gradlew :app:compileDebugKotlin
./gradlew :app:testDebugUnitTest      # 全量
./gradlew :app:lintDebug
python3 etax/tools/check_translations.py
```

然后推送，等 CI 绿、APK artifact 出来，再写更新说明、填进度表。

## 5. 方案没写到的情况怎么定

按顺序套：

1. 23 号第 19 节有值的用第 19 节；
2. 23 号其他节写了的照做；
3. 都没写：iOS 26 系统自带的 App（设置、信息、提醒事项、文件）里同类界面怎么做就怎么做；
4. 和 Android 系统行为冲突的（返回手势、权限、分享、通知、输入法），保留 Android 的。

定了以后在 23 号第 20 节「和方案不一样的地方」那列写一句，接着做，**不要停下来等回复**。

## 6. 全部做完后交什么

1. 23 号第 20 节进度表填满 7 行。
2. 在本文末尾「交付记录」写：
   - 每期的 versionCode、最后一个提交、APK 的 CI run 链接；
   - 没做完的项和原因；
   - 和方案不一样的地方（汇总）；
   - 已知问题、需要用户在真机上看的地方。
3. 给用户一段话：最新 APK 在哪个 run 下载、这一轮改了什么（5 行以内）。

## 交付记录（Codex 填）

| 期 | versionCode | 构建与最后的验收提交 | 签名 APK（Actions） |
| --- | --- | --- | --- |
| 1 | 2026120901 | [构建 78fc448](https://github.com/Lmin2419/eta-background/commit/78fc44850780223596d28cdf1a6b76e957c432c6) · [验收 e54fabc](https://github.com/Lmin2419/eta-background/commit/e54fabcdbd62d3fde7419b78d39d2a0f5e5013d0) | [运行 48148310768](https://github.com/Lmin2419/eta-background/actions/runs/48148310768) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48148310768/artifacts/16210074204) · 13,215,381 B |
| 2 | 2026120902 | [构建 1fbd2ec](https://github.com/Lmin2419/eta-background/commit/1fbd2ecd244ebebd206fe427288391481b379a1c) · [验收 831320d](https://github.com/Lmin2419/eta-background/commit/831320d24a23d8deccd0b0933a0cffae59539f63) | [运行 48168667214](https://github.com/Lmin2419/eta-background/actions/runs/48168667214) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48168667214/artifacts/16222468283) · 13,138,149 B |
| 3 | 2026120903 | [构建 102c3ac](https://github.com/Lmin2419/eta-background/commit/102c3ac809de19ef7fa8c4930cd795015738b4fc) · [验收 1d43e28](https://github.com/Lmin2419/eta-background/commit/1d43e28cb9dbf180a43883f6ac40a141009c7d47) | [运行 48174091011](https://github.com/Lmin2419/eta-background/actions/runs/48174091011) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48174091011/artifacts/16226723318) · 13,125,589 B |
| 4 | 2026120904 | [构建 1cf89ed](https://github.com/Lmin2419/eta-background/commit/1cf89edba5b6866dc688ca9bd30268e36b078076) · [验收 17a777c](https://github.com/Lmin2419/eta-background/commit/17a777cabade8845e2b12f53c8d2c6f8a9ef721a) | [运行 48185590801](https://github.com/Lmin2419/eta-background/actions/runs/48185590801) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48185590801/artifacts/16231028843) · 13,169,653 B |
| 5 | 2026120905 | [构建 616db00](https://github.com/Lmin2419/eta-background/commit/616db00c9527de962e26436a98c4c913b89c8ba6) · [验收 12a2d48](https://github.com/Lmin2419/eta-background/commit/12a2d4810d584487f96951aace29ff5820b76c25) | [运行 48194719298](https://github.com/Lmin2419/eta-background/actions/runs/48194719298) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48194719298/artifacts/16236145387) · 13,172,473 B |
| 6 | 2026120906 | [构建 256b264](https://github.com/Lmin2419/eta-background/commit/256b2648f6c858edd32fff4a0fb5a973b250b985) · [验收 41b9854](https://github.com/Lmin2419/eta-background/commit/41b9854f75889957b65c56266d1d9a54cd961963) | [运行 48214723933](https://github.com/Lmin2419/eta-background/actions/runs/48214723933) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48214723933/artifacts/16243144738) · 13,163,433 B |
| 7 | 2026120907 | [构建 a7a6bdf](https://github.com/Lmin2419/eta-background/commit/a7a6bdf190b15f458c43c075d743ee5219e1880c) · [验收 d6ed462](https://github.com/Lmin2419/eta-background/commit/d6ed4629100922b92ab061e2141fa9eb521cf21d) | [运行 48221777689](https://github.com/Lmin2419/eta-background/actions/runs/48221777689) · [APK](https://github.com/Lmin2419/eta-background/actions/runs/48221777689/artifacts/16248019966) · 13,154,773 B |

以上提交对应签名二进制；各期验收说明在构建完成后另行提交。第 23 号第 20 节列出逐期范围和全部弹层调用。

**和方案不同的地方**

- 第 1 期：第 1 期先停用摄像头光圈预览动画，整页移除属第 7 期。
- 第 2 期：保留 Android 输入法的回车语义；本地 Windows 的平台差异另记于版本说明。
- 第 3 期：保留 Android 系统返回手势；玻璃不可用时使用实色控件。
- 第 4 期：打开或保存时清理过期记录；不为清理单独启动后台服务。
- 第 5 期：输入法正在组字时保留回车；文字选择使用系统手柄和编辑菜单。
- 第 6 期：旧偏好仍可读取；删去的界面选项不再覆盖系统设置。
- 第 7 期：小组件随系统分配大小适配；通知保留 Android 模板和用户已设定的渠道偏好，公开版本隐藏会话、定时任务和后台命令的正文。

**验证边界与真机复核**

- Windows 机器已按期运行全量；本地不能复现 Linux/Android 的 POSIX 文件、终端和 FileProvider 语义，未把本地失败算作通过。逐期数量见版本说明；没有关闭测试。
- CI 截图使用 Robolectric。ADB 未列出设备，未取得真机录屏。请在真机分别核对：玻璃叠在长列表上的帧率、半折时输入栏相对折痕的位置、系统返回手势、中文输入法组字时的回车，以及锁屏通知在系统隐私设置下的显示。
- 页面图集中不含用户自己的模型、配对电脑、终端工作区或系统授权数据；依赖这些数据的页面使用空状态或仓库测试样例。

**尚无实测证据的项目**：未录制实体手机视频，未在折叠屏、锁屏或外接键盘真机上验收。CI 截图、设备模式与按键测试不能替代这些结果。
