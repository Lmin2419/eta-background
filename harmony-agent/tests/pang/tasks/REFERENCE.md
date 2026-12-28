# Plan41 D1 — local completed chat records, partial candidate

Android source pinned `bc97071646536047e93e2c1f2ca8a19f68e89816`: `ui/screens/tasks/TasksScreen.kt`, `TaskPresentation.kt`, `ui/model/TaskVisualStatus.kt`, `ui/components/StatusRing.kt`, original resource keys in `RESOURCE_REFERENCES.source`. Android `completedTaskRows` merges actual terminal records, uses actual end-time descending, takes twenty, and presents status ring/title/actual time and duration; row selection opens the existing conversation. Here only **durably stored ordinary chat terminal metadata** is eligible, not the Android phone/desktop task runtime, and no task is started or resumed. The existing active-chat view, queue/Stop behavior, and original scenario 26 remain untouched.

Reference artifact `17910641250`, verified ZIP SHA256 `98427fb229435c0af1fd0104e65a5a53011bde766026db5378d9858a7fa9e883`. Viewed original 822×1792 `page-Tasks.png` SHA `484e8f0d8e3d24e8da4db4279ebf2d307cb609755e4ab505ba810fcb7fd8057f`: original title, segment In progress/Saved/Completed, selected Saved with paw empty state/new-task button and schedule icon. This is **not** a loaded Completed-tab screenshot; row structure is grounded in Kotlin, not falsely called a visual match. No Saved/new task or scheduled fake control in the candidate.

Also viewed `page-ScheduledTasks.png` `f406f30a9307d29f5bfbb9fb735adceeedded26cde02bffa757271be185b1102` (settings and external automation templates), `page-ScheduledTaskDetail.png` `343a51dc581d16a3aeb99f176cf2d1ae428e607fee14ac583d7286c6c3be3c30` (run/schedule/config), `page-ScheduledTaskEditor.png` `0bf5bc4163882854623da243eac9d50baa12ada4a26a79d538e1fa580a606cee` (execution configuration), `capsule-thinking-light.png` `bfaa0e8aba72792ef3a5c3c0e13a958325f282669fdec68295b55d0665ad95ac` (one compact running capsule). Those functions are not implemented by this candidate; do not expose their unavailable routes or pretend execution. Screenshots stay outside the repository.

The new component takes only narrow metadata, never request/reply/error/step/credential content. Production host must supply an authoritative metadata-only read accessor, not clone chat bodies. A missing or malformed snapshot is null, not a claimed empty list. Only actual terminal chat states and persisted valid time are shown. Reopen recovery writes `interrupted.endedAt=now()` which is detection time, not termination; both end-time and duration are unknown for interrupted even when that value is present. Invalid clock ordering leaves duration unknown. Rendering uses original Android resource keys and existing PANG empty art/status colors. On a user tap host must re-read the narrow live list and resolve exact conversation/run/status then navigate only to that existing local conversation; no automatic request or other app. No new route wired, previous shared files untouched. Chat owner has agreed to coordinate a narrow accessor separately; pending actual merge, resource/ArkTS/UI native verification. New three synthetic tests (including actual local conversation persistence and reopen) and four original local task route/runtime tests pass, TypeScript check passes. D1 not completed; no real native visual comparison of the new row has occurred.


D5 follows section 6 of docs/45-HANDOVER.md. The three scheduled pages now have real implementations. Their previously absent routes are checked against all declaration fields, and all three still reject navigation when no scheduler service is installed. Timed model execution requires the app in the foreground. A system reminder can cover the next occurrence while the app is closed. Power management gives no fixed upper bound on notification delay.

## D5 · 定时任务详情

对照安卓 `ScheduledTaskDetailScreen.kt` 和 `k10-ScheduledTaskDetail-{cover,unfolded,dark,font200}.png`。从首页保存一项后，详情使用任务名和铅笔图标。首组显示排期、下次运行和立即试跑。第二组显示实际指令、模型、系统提醒和本端可用能力，下面保留运行记录与删除确认。鸿蒙当前只能在前台运行文字任务，手动试跑不修改排期。界面不承诺后台执行或调用本端没有的工具。

`task48-cancel-invalid-reopen.json` 保留原有 40 步，补保存后立即查看详情、编辑名称并放弃、再查看任务及重开后核对旧名称与指令。预览验证页面重开，安装包专用步骤另外重启进程。安卓 `ScheduledTaskEditorScreen.kt` 第 417、425、479 行分别限制名称 80、指令 8000、Cron 120，`ScheduledTaskRepository.kt` 第 243 行每项保留 100 条运行记录，以上限制与原版一致。

### F11 系统提醒

安卓参考 bc970716 的 `DesktopReminders.kt` 属于电脑端。原版没有本地系统提醒的 120 字上限，鸿蒙 SDK 26 `ReminderRequest.content` 和 `expiredContent` 也未声明该上限。表单、服务和工具描述已一致去掉 120，保留单行、非空和未来时间校验。系统可能拒绝提交，拒绝时保留草稿；不会裁剪内容后重试。单测覆盖 100 组带中文及表情的文本在设置和已获确认的工具路径读回，以及确认期间过期的时间。

`task48-personal-in-app.json` 从首页任务进入，复用正式 `PersonalReminders`，仅将发布、读取和撤销替换为本地内存驱动。覆盖取消新建、无效日期、放弃确认、确认设置、页面重开、放弃撤销、确认撤销与再次重开。原 `FoundationPreview` 未接入此驱动，工具能力断言保持不变。

`tests/device/tasks/task48-personal-device-draft.json` 从安装包首页到同一确认界面，放弃后重启进程，核对没有写入草稿。实际发布使用原 `ScheduledReminder` 和系统授权，不在自动化里操作授权窗口。预览结果不能证明实机权限、后台投递和锁屏提醒。

### D5 第二轮对图

`AgentAppRoot.kt` 第 1912 行将任务页、定时任务列表和详情放在任务工作区，编辑器仍占整页。`AdaptiveWorkspace.kt` 第 32 至 42 行给出两个断点。600 vp 起显示任务列表，840 vp 起另有 80 vp 竖栏。左侧默认宽 312 vp，拖动范围 280 至 360 vp，右侧至少 320 vp。任务线沿用现有 `workspacePaneSizes` 和布局偏好，首页已有的竖栏只保留一份。`task48-workspace.json` 在 840 vp 验证左侧列表、右侧详情、编辑器、竖栏返回聊天和再次打开任务。

四档第一轮对比同一编辑器提交前后的界面树。名称、指令、排期类型和时间输入框在外屏、内屏及深色下各下移 35 px，在双倍字号下各下移 70 px。校验提示改用页面现成的浮层插槽，增加关闭按钮，原有空表单错误和取消检查仍在。

定时任务的日期、Cron、链路、权限、存储和历史失败信息按已知原因匹配三语资源。未知错误不会展示平台的原始内部文本。完成记录始终显示原模型内容，即便文字刚好和旧的报错相同。加载旧记录无需改写用户数据。

## D1、D6 从聊天首页进入任务中心

对照安卓 `TaskPresentation.kt` 的 `completedTaskRows`，按实际结束时间保留最近 20 条。这里的 20 是展示窗口。会话改名为超过 80 个 UTF-16 单元的标题后，旧检查会将整页任务判为不可读取。新回归在同一会话库写入两条不同任务，改名后重新加载并分别选回。另用 10,001 条合成元数据检查排序和重复身份校验。正式仓库本身只向页面交付最近 20 条，无需加载消息正文。

| 从首页开始 | 过程 | 切换会话后再进任务中心 |
| --- | --- | --- |
| `task48-completed-history.json` | 先看空列表，发出 work-48，收到完整回答 | 选中已完成的任务，核对题干、回答及再次生成入口 |
| `task48-capsule-stop.json` | 已收到首段，点胶囊到任务中心，停止当前回复 | 选中未完成任务，保留首段和停止提示，不能出现迟到的尾段或仍在生成的控件 |
| `task48-failed-history.json` | lost-48 模拟模型在发出首段后断流 | 核对失败状态、保留的首段和错误文字，点击重试后再次检查 |

这三个场景在预览与设备计划中共用。预览使用内存模型接口，设备计划使用本机测试服务。两边均走真实聊天控制器、运行登记和任务列表。重启进程为设备专用步骤，预览仅验证切换会话和重开页面。原 26、33 和 `task-history-in-app.json` 分开执行，步骤保持不变。

### 结束回复时的误触与大字号模型选择

在 632 vp 双栏中，停止按钮的一次真实点击坐标为 (822, 855) 像素。旧界面在任务恰好结束时会把“新建定时任务”放到 (816, 766) 至 (1073, 862)，覆盖这次点击。复现时点停止实际进入了新建编辑器。现在从活动任务进入空闲时，不在消失的卡片位置放置其他操作。顶栏仍可进入定时任务。空闲时从首页打开，或再次选择进行中，会显示原有新建入口。停止场景在原步骤中补查快捷入口消失及顶栏操作仍可用。

`task48-switch-model.json` 从首页进入新建定时任务，选择另一个模型后放弃。再从定时任务列表新建，确认模型恢复原值。重新选择后保存，再开任务编辑器核对名称、指令与模型。预览和安装版验收工程都使用相同的两个示例模型。预览实走 47 步，包含三次检查保存按钮的读屏名称和可用状态。另有 3 步用于安装版重启并返回任务中心。指令框高度随字号变化，已选模型用可换行的偏好行显示，模型选项保留原服务和模型标识。

### 周排程与编辑器控件

对照 `ScheduledTaskEditorScreen.kt` 第 334 至 341、366 至 375、435 至 455 行和 `EtaWeekdayPicker.kt`。编辑器采用紧凑标题和对号保存键。每日、工作日、每周、间隔、一次性、Cron 按安卓顺序显示。名称 80、指令 8,000、Cron 120 字的限制与安卓第 417、425、479 行一致。星期使用短标签和完整可读屏名称，窄屏换行，点击最后一个已选日期仍保留原选择。

`task48-weekly.json` 从首页打开任务中心，选择每周，检查七个可操作的星期按钮。尝试清空选择会提示至少保留一天，再改为仅周日并保存。在列表、重开详情后分别检查“每周日 09:00”。重新打开编辑器确认名称、指令和星期控件。Linux 预览器曾在控件树中显示“每周 09:00”，因为同步读资源得到空串。回退标签逐一与简体、繁体、英文资源核对。此场景本地实走 54 步，另有 3 步专供安装版重启，尚未在设备上执行。
