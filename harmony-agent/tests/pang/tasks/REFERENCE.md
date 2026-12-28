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
