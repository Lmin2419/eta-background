# dsh-bridge 协议 v1

一条 WebSocket 长连接承载全部请求与推送，帧内容都是 UTF-8 JSON。

- 地址：`wss://<你的域名>/v1/ws`（插件本身只监听 `ws://127.0.0.1:7788/v1/ws`，TLS 由服务器上的 Caddy 终止）
- 认证：握手请求头 `Authorization: Bearer <token>`，不对返回 401
- 心跳：服务端默认每 15 秒发一次 WebSocket ping，连续 3 个间隔没收到任何数据就断开；客户端可以用 `client.heartbeat` 调整自己连接的间隔（10–120 秒），后台时放长以省电
- 健康检查：`GET /v1/health` → `{"ok":true,"protocol":1,"version":"0.4.0","runtime":"desktop","dsh":{"version":"0.2.1-rc.2","api":["control","page","projections"]}}`（无需认证，用于确认穿透通了；`version` 是插件版本，`runtime` 为 `desktop` 表示运行在 DSH 桌面版里、`node` 表示独立的 `dsh` 进程；`dsh.api` 是这个 DSH 提供的会话接口，0.2.2 起多出 `events`、`state`、`observeProjections`）
- 兼容：插件 0.4.0 支持 DSH 0.2.1 和 0.2.2。所有会话的投影变化都来自全局 `control()` 流（两种帧格式都认），历史分页优先用 `events`，没有时用 `page`

## 请求 / 响应

客户端发 `{"id":"<任意唯一串>","op":"<操作名>", ...参数}`，服务端回：

```json
{"t":"res","id":"<同一个 id>","ok":true,"data":{...}}
{"t":"res","id":"<同一个 id>","ok":false,"error":{"code":"...","message":"..."}}
```

| op | 参数 | data |
|---|---|---|
| `hello` | – | `{server, protocol, version, host, platform, runtime, dsh:{version, api}, approvals:[Approval], questions:[Question], features}` |
| `client.heartbeat` | `intervalMs` | `{intervalMs}`（实际生效值） |
| `ping` | – | `{now}` |
| `files.complete` | `sessionId, query` | `{items:[{path,kind}]}`；0.6.2 起，握手声明 `file-references` 时可用。仅返回当前会话工作区相对路径，最多 24 项。 |
| `sessions.list` | – | `{sessions:[SessionRow], workspaces:[{id,title,path}]}`（从 0.3.0 起归档会话也返回，带 `archived`） |
| `sessions.search` | `query` | `{items:[{sessionId,snippet}], hasMore}` |
| `sessions.create` | `workspaceId?` 或 `cwd?`、`agentPreset?` | `{sessionId, workspaceMoved?}` |
| `sessions.prompt` | `sessionId`、`text`、`mode?:"queue"\|"steer"`、`requestId?`、`images?:[{mediaType,data(base64),name?}]`、`files?:[{name,data(base64)}]`（0.5.0，经 DSH `fileUploads` 成为原生附件，最多 8 个）、`timeZone?` | `{accepted, requestId}` |
| `attachments.image`（0.5.0） | `ref`（用户消息 `imageRefs` 里的附件引用） | `{mediaType, data(base64)}`，单张上限 8 MB |
| `sessions.cancel` | `sessionId` | `{accepted}` |
| `sessions.rename` | `sessionId`、`title` | `{title, seq}` |
| `sessions.queue` | `sessionId`、`itemId` 或 `requestId`（发送时的请求号，用于刚发出、还不知道条目 id 的消息）、`action:"remove"\|"steer"\|{edit:text}` | `{accepted}`（`steer` 后条目带 `steering:true` 留在队列里，直到下一步被模型取走） |
| `sessions.follow` | `sessionId`、`afterSeq?`、`parentId?`、`mode?` | `{following:true}`，随后推送 `snapshot` 和增量。带 `parentId` 时按子代理地址订阅（`mode` 取自 `sessions.subagents`） |
| `sessions.unfollow` | `sessionId` | `{following:false}` |
| `sessions.older` | `sessionId`、`beforeSeq`、`parentId?`、`mode?` | `{items:[Item], hasMore, cursor}` |
| `sessions.subagents` | `sessionId` | `{children:[Subagent], more}`（最多 60 个，`more` 表示还有更多） |
| `subagents.prompt` | `childSessionId`、`text`、`mode?:"queue"\|"steer"`、`requestId?`、`timeZone?` | `{accepted, requestId}`；只有 `continuable` 子代理能接收，桌面缺少 subagents 服务时返回 `unavailable` |
| `subagents.interrupt` | `childSessionId` | `{accepted}` |
| `models.list` | – | `{default:{provider,model}, groups:[{id,name,models:[{id,name,reasoning?}]}], failures}` |
| `sessions.selectModel` | `sessionId`、`provider`、`model`、`reasoningEffort?` | `{selected}` |
| `sessions.archive` / `sessions.unarchive` / `sessions.pin` / `sessions.unpin` | `sessionId` | `{archived, pinned}`；同时向所有连接推送 `session-flags`。错误码：`busy`（运行中不能归档）、`archived`（已归档不能置顶）、`not-found` |
| `question.answer` | `questionId`、`answers:[{id, selected:[label], custom?}]` | `{accepted}`；回答一个正在等待的提问，未作答的问题按跳过处理 |
| `question.reply` | `sessionId`、`callId`、`answers` | `{accepted}`；回答已转为「稍后回答」的限时提问（`questions` 投影里 `state:"continued"`），需要会话处于活动状态，否则返回 `not-live` |
| `approval.answer` | `approvalId`、`outcome:"allowed-once"\|"rejected"\|"cancelled"` | `{accepted}` |

`SessionRow`：`{id, title|null, updatedAt, running, blank, live, cwd?, parentId?, subagent?, workspaceId?, pinned?, archived?}`。`blank` 是桌面预建的空白「新对话」，桌面侧栏不显示；`archived` 的会话从 0.3.0 起也会返回，由手机放进「已归档」

`Subagent`：`{id, mode:"one-shot"\|"continuable"\|"external"\|"unknown", label?, name?, createdAt, title?, running?, usage?, timing?}`（`usage`/`timing` 结构同下方统计字段；`external` 子代理只有前几项）

## 推送

| t | 字段 | 说明 |
|---|---|---|
| `snapshot` | `sessionId, cursor, hasMore, resumed, running, items, title, model, queue, cwd, live, stats?, usage?, pressure?, subagents?, timing?` | `follow` 后的首屏。`running` 是此刻会话是否在跑（0.7.0 起）。`resumed:true` 时 `items` 只含 `afterSeq` 之后的条目，客户端在原列表后追加；否则整体替换 |
| `item` | `sessionId, item` | 一条持久事件（见下） |
| `live` | `op:"start", sessionId, attemptId, turn, step` | 模型开始输出 |
| `live` | `op:"delta", sessionId, attemptId, deltas:[{index, kind:"text"\|"reasoning"\|"tool", text, id?, name?}]` | 增量文本，约 30ms 合并一次；`text` 是追加内容 |
| `live` | `op:"end", sessionId, attemptId, committed, seq?` | 输出结束；`committed` 时 `seq` 对应的 `assistant` 条目会（或已经）以 `item` 推送，拿到后删掉临时行 |
| `projection` | `sessionId, seq, title?, model?, queue?, stats?, usage?, pressure?, subagents?, timing?` | 标题、模型选择、待处理队列、统计变化 |
| `status` | `sessionId, running` | 运行状态（所有连接都会收到） |
| `session` | `session:SessionRow` | 会话出现或 Agent 上下线 |
| `activity` | `sessionId, updatedAt` | 用户发了新消息 |
| `error` | `sessionId, message` | 轮次外的错误 |
| `approval` | `approval:Approval` | 需要审批 |
| `approval-done` | `approvalId, outcome` | 审批已结束（手机、桌面或超时任一方） |
| `question` | `question:Question` | Agent 提问（`ask_user_question`、计划审阅、提问形式的授权）；手机和桌面同时显示，先答者生效 |
| `question-done` | `questionId, outcome:"answered"\|"timeout"\|"cancelled"` | 提问已结束；`timeout` 表示限时等待结束，问题转为可稍后回答 |
| `turn` | `sessionId, turn, reason, message?, text, time` | 任一普通会话（不含子代理）的一轮结束；`text` 是该轮最后一段回复（最多 600 字），用于完成提醒 |
| `session-flags` | `sessionId, archived, pinned` | 会话被归档、取消归档、置顶或取消置顶 |
| `session-removed` | `sessionId` | 会话在桌面被关闭或删除（0.7.0 起）；之前会先推一条 `status running:false` |
| `workspaces` | `workspaces:[{id,title,path,sessionIds}], archived, pinned` | 电脑上的工作区登记变化（新建、改名、排序、会话归属、归档、置顶），整份替换 |
| `projection`（未订阅的会话） | `sessionId, seq, title` | 任一会话的标题变化（自动生成或改名）推给所有连接，列表随之更新 |
| `follow-error` / `follow-end` | `sessionId, error?` | 订阅失败或结束，客户端应重新 `follow` |

`Approval`：`{id, sessionId, toolName, callId?, reason?, displayReason?:{en, zh?}, createdAt}`

队列条目：`{id, text, steering, rpcId?, ...}`

`Question`：`{id, sessionId, callId?, timed, createdAt, questions:[{id, question, detail?, header?, options:[{label, description?}], multiSelect, intent?}]}`。`intent.kind` 为 `plan-review` 时 `detail` 是待审阅的计划（Markdown），`intent.approve` 是批准选项；为 `approval` 时 `intent.approve`/`reject`/`always?` 是三个操作对应的选项

统计字段（直接转发 DSH 投影，字段名不变）：

| 字段 | DSH 投影 | 内容 |
|---|---|---|
| `stats` | `sessionStats` | `{turns, steps, llmMs, toolMs, ttftMs, ttftSteps, decodeMs, decodeTokens}` |
| `usage` | `tokenUsage` | `{uncachedInputTokens, outputTokens, cacheReadTokens, cacheWriteTokens}`；缓存命中率 = cacheRead ÷ (uncached + cacheRead + cacheWrite) |
| `pressure` | `contextPressure` | `{pressureTokens, projectedTokens, contextWindow}` |
| `subagents` | `subagentCatalog` | `[{id, mode, label, name, createdAt}]` |
| `timing` | `subagentTiming` | `{settledMs, active?:{since, through}, lastTurnCompleted?}` |
| `questions` | `userQuestions` | `{active:[{callId, state:"open"\|"continued", questions}]}`：仍可回答的限时提问 |

## 条目 Item

所有条目都带 `seq`（会话内单调递增）和 `time`（毫秒）。

| k | 字段 |
|---|---|
| `user` | `id, text, images, files:[name], source:"user"\|"retry", rpcId?` |
| `trigger` | `id, kind, text, summary?, stopReason?, sender?`：非用户输入的消息（子代理结束、代理间消息、定时任务、目标、团队、webhook 等），`text` 截断到 4000 字 |
| `assistant` | `id, turn, step, blocks:[{type:"reasoning"\|"text",text} \| {type:"tool",id,name,args}], model?:{provider,model}, firstTokenAt?, usage?:{input,output,total,cacheRead,cacheWrite,reasoning}, interrupted?` |
| `tool_result` | `callId, isError, text, truncated?, images?, error?:{code,reason}` |
| `turn_start` | `turn` |
| `step_start` | `turn, step` |
| `tool_call` | `callId, name`（用于计算工具耗时） |
| `turn_end` | `turn, reason:"completed"\|"aborted"\|"error"\|..., message?, cause?` |
| `notice` | `code:"retry"\|"compaction_start"\|"compaction", text, ...` |
| `workflow` | `op:"run-start"\|"agent-start"\|"agent-end"\|"run-end", runId, name?, member?, label?, phase?, childId?, outcome?, stopReason?`：「运行工作流」的进度（0.7.1 起），见下文 |
| `title` | `title` |

DSH 注入给模型的上下文消息（`runtime-context`、`time-context` 等）不推送。

## 0.5.0 增补

- 用户消息条目可带 `imageRefs:[ref]`（最多 6 个），手机用 `attachments.image` 按需取图。
- `hello` 与 `/v1/health` 增加 `tunnel:{state, message?, since}`；状态变化推送 `{t:"tunnel", state, message?, since}`。
- `features` 增加 `image-preview`、`files`、`tunnel`。

## 0.6.0 增补

| op | 参数 | data |
|---|---|---|
| `sessions.fork` | `sessionId`、`atSeq?`（含这一条的事件序号；省略时切在最近一轮结束处）、`increaseTitle?`（默认 true）、`keepModel?`（默认 true） | `{sessionId, title?, model?, workspaceMoved?}`：新会话 id；标题按桌面规则改成「原标题 (n)」，模型沿用原会话。错误码：`fork-unavailable`（切点不存在或还没有完成的轮次）、`not-found`、`unsupported` |
| `sessions.retry` | `sessionId`、`requestId?` | `{accepted, requestId}`：上一轮出错时让 DSH 接着做（空消息续跑）。错误码：`not-retryable`（没有出错的轮次或已有新输入）、`unsupported`（DSH 不接受空消息，0.2.2-rc.1 及更早） |
| `commands.list` | `sessionId` | `{commands:[{name, description, hint?}]}`：桌面输入框里的斜杠命令（最多 200 个）。没有命令服务时 `unavailable` |
| `commands.run` | `sessionId`、`line`（以 `/` 开头的整行） | `{commandId, kind:"success"\|"error", text?}`：在电脑上执行，不发给模型，最多等 5 分钟。未知命令 `unknown-command` |

- 分支切点与桌面「分支」按钮相同：一轮的 `turn_end` 序号。手机的「重新回答」「编辑重发」切在那一轮的 `turn_start` 之前（`turn_start.seq - 1`），再在新会话里发消息。
- 新增推送条目：`command/run` → `{k:"notice", code:"command", id, text:"/name args"}`；`command/done` → `{k:"notice", code:"command_done", id, kind, text}`，两条用 `id` 配对。
- `hello.features` 增加 `fork`（DSH 有 `sessionController.fork` 时）、`retry`、`commands`（DSH 有命令服务时）。

## 0.6.1 增补

- `sessions.older` 与 `snapshot` 多了 `firstSeq`：这一页（首屏）最早一条原始记录的序号，含不推送给手机的上下文事件。手机拿它当下一页的 `beforeSeq`；一页里全是隐藏事件时也能继续往前翻。没有记录时为 `null`。

## 0.7.0 增补（DSH 0.2.3）

- `snapshot` 多了 `running`：打开或重连会话时，插件先问一次 `state()`，再加上快照里是否有正在输出的回复。手机离开期间任务已经结束、错过了 `status` 推送时，首屏就能说清楚已经停了，不再一直显示运行条。
- 一轮结束（`turn/end`）约 400ms 后插件再问一次 `state()`；会话确实空闲、且最近没有宣布过空闲时补推一条 `status running:false`。DSH 偶尔不发或晚发状态事件时，手机也能收到停止信号；同一会话不会重复推送。
- 新推送 `session-removed`：DSH 0.2.3 关闭或删除会话时发出 `api-session/removed`，插件转成 `status running:false` 加 `session-removed`。
- DSH 0.2.3 把模型目录从 `sessionController.modelCatalog` 挪到了 `modelController.catalog()`。插件两处都认；都没有时 `models.list` 返回 `unavailable`。
- `hello.features` 增加 `snapshot-running`、`session-removed`。
- 仍兼容 DSH 0.2.1、0.2.2。

## 0.7.1 增补（DSH 0.2.3 工作流）

- 新条目 `workflow`，来自 DSH 的 `tool-workflow/*` 日志事件，桌面版据此在对话里画出「工作流 · N 个成员」节点：
  - `run-start`：`runId, name`，一次工作流开始；节点就放在这条的位置。
  - `agent-start`：`runId, member, label, phase?, childId?`。`member` 是成员在这次运行里的序号；`phase` 缺省与空字符串是两个不同的阶段；`childId` 是成员的子会话，也会出现在快照的 `subagents` 里。
  - `agent-end`：`runId, member, outcome:"completed"|"cancelled"|"failed"`。
  - `run-end`：`runId, stopReason:"completed"|"cancelled"|"error"`。
- 没有 `run-end` 而所在那一轮以 `interrupted` / `forked` 结束时，客户端把这次运行算作「已中断」，和桌面版一致。先到的成员事件要等对应的 `run-start` 到了再显示。
- `hello.features` 增加 `workflow-run`。

## 0.8.0 增补（工具详情、整轮改动、推荐卡）

| op | 参数 | data |
|---|---|---|
| `tools.result` | `sessionId`（或子代理地址）、`seq`（`tool_result` 条目的序号） | `{text, truncated?}`：从日志里读回这条结果的全文（最多 20 万字）。没有这条时 `not-found` |
| `changes.summary` | `sessionId`、`seq`（`changes` 条目的序号） | `{available:false}`，或 `{available:true, turn, total, added, deleted, files:[{path, display, added, deleted, binary?, oversized?}]}`（最多 200 个文件）。DSH 只在电脑上开着这个会话时保留，手机拿不到就退回各工具自己的改动行 |
| `changes.diff` | `sessionId`、`seq`、`index`（`files` 里的序号） | `{available, kind, path, display, before?, after?, coarse?, hunks:[{oldStart, oldLines, newStart, newLines, lines}], truncated?}`；共 3000 行、每行 1000 字封顶 |
| `actionCards.act` | `sessionId`、`cardId`、`verb`（`dismiss` 或这类卡自己的动作，如 `enable`） | `{status:"settled"\|"refused"\|..., reason?, phase?}` |

- `assistant` 的工具块多了 `summary`：从参数里抽出的 `command`、`description`、`file_path`、`run_in_background`、`todos` 等字段（各自截断），参数被截断时手机也能出标题。
- `tool_result` 多了：`exitCode`（`null` 表示没拿到）或 `signal`（命令行工具结果末尾的退出标记）；截断时保留开头 4500 字和结尾 1500 字，`omitted` 是中间省略的字数、`length` 是全文长度；`meta`：`{operation?, diffs?:[{path, oldText, newText}], diffsTruncated?, sources?}`（改文件工具的改动、网页搜索来源）。
- 新条目 `changes`：`{k:"changes", turn}`，DSH 记下一轮改了哪些文件（`workspace/changes`），详情用 `changes.summary` 取。
- 投影 `cards`（DSH `actionCards`）：`[{cardId, turn, action, title, brief, phase?}]`，最多 50 张。卡片是 DSH 的推荐卡（标题、说明、忽略和这类卡自己的动作），不是「发一句话」的按钮。
- `hello.features` 增加 `tool-meta`、`tool-result`、`changes`（有 `workspaceChanges` 时）、`action-cards`（有 `actionCards` 时）。

## 0.9.0 增补（会话控制、图片、已读同步）

| op | 参数 | data |
|---|---|---|
| `permissions.catalog` | — | `{options:[{value, name, description?}], defaultPreset}`：电脑上可选的权限预设（只读、工作区可写、完全访问，以及自定义的） |
| `permissions.set` | `sessionId`、`preset` | `{currentValue}`；DSH 拒绝时 `refused`（带原因） |
| `plan.set` | `sessionId`、`active` | 等同在电脑上执行 `/plan` 或 `/plan off`，返回同 `commands.run` |
| `goal.act` | `sessionId`、`action:"create"\|"edit"\|"pause"\|"resume"\|"complete"\|"clear"`、`objective?`（create / edit 必填） | `{goal}`（清除后为 `null`）。没有目标时 `not-found`，DSH 拒绝（如轮数用完）时 `refused` |
| `jobs.list` | `sessionId` | `{jobs:[Job]}` |
| `jobs.output` | `sessionId`、`jobId`、`from?` | `{text, next, gap, job}`：从 `from`（默认最后 64KB）读输出，`next` 是下次的起点；`gap` 表示前面有内容没读到（被丢弃或没从头读） |
| `jobs.kill` | `sessionId`、`jobId` | `{result:"requested"\|"already-finished"}` |
| `presets.list` | — | `{presets:[{id, name, description?, isDefault, broken?}]}`：新建会话可选的 Agent 预设；`sessions.create` 可带 `agentPreset` |
| `reading.mark` | `sessionId`、`action?:"read"\|"unread"\|"acknowledge"`（默认 `read`）、`throughTurn?` | `{ok:true}`。`read` 清掉手动未读并把已读位置推到最近完成的一轮；`acknowledge` 只推已读位置（手机正开着这个会话）；`unread` 是手动标未读。会话不存在时 `not-found` |

- `Job`：`{id, kind, label, status:"running"\|"stopping"\|"completed"\|"killed"\|"failed", progress?, detail?, exitCode?, startedAt, finishedAt?, outputBytes}`，最多 50 个。
- 快照和投影多了：`permission:{currentValue}`、`plan:{active, pending}`（`active && pending` 是正在退出，`!active && pending` 是正在进入）、`goal:{id, revision, objective, phase:"active"\|"paused"\|"blocked"\|"complete", blockedReason?, maxRounds, rounds, updatedAt?} | null`、`preset`（Agent 预设 id）。快照另带 `jobs:[Job]`。
- 新推送 `{t:"jobs", sessionId, jobs}`：正在看的会话后台任务有变化时（200ms 合并一次）发整张名单；输出不推，按需用 `jobs.output` 取。
- `tool_result` 和 `assistant` 条目可带 `imageRefs:[ref]`（最多 6 个），和用户消息一样用 `attachments.image` 取图。`tool_result.images` 仍是总张数。
- 已读同步（DSH 0.2.3 web / 桌面应用的 `sessionStatus`，和桌面侧栏的未读标记是同一份）：`hello.reading` 是 `[{sessionId, unread, manual, failed, completedTurn}]`（还没拿到时为 `null`）；变化推 `{t:"reading", baseline?, items}`，`baseline:true` 时是整份替换。`unread` = 手动标了未读，或有一轮在最后一次已读之后才结束。DSH 只在内存里记，电脑上的 DSH 重启后清空。
- `hello.features` 增加 `permissions`、`goal`、`jobs`、`presets`、`plan`、`reading`（各自对应的服务存在时）。

## 1.0.0 增补（定时任务、团队看板、文件、上下文明细、耗时账本）

协议号仍是 1；手机按 `hello.features` 判断有没有这些能力。

| op | 参数 | data |
|---|---|---|
| `schedule.list` | — | `{items:[Schedule], newSessionIntervalSeconds?}`：电脑上的全部定时任务（桌面「自动化」页那份），最多 500 个 |
| `schedule.history` | `scheduleId`、`before?`（上一页的 `nextBefore`） | `{records:[{scheduledAt, deliveredAt, messageId, targetSessionId, prompt?}], pruned, nextBefore?}`，每页 30 条；`pruned` 表示更早的记录已被清理 |
| `schedule.run` | `scheduleId` | `{item:Schedule}`：立刻执行一次；正在执行时 `busy` |
| `schedule.create` | `title`、`prompt`、`timing:Timing`、`target?:Target` | `{item:Schedule}` |
| `schedule.edit` | `scheduleId`、`patch:{title?, prompt?, timing?, target?, active?}`、`expectedUpdatedAt?` | `{item:Schedule}`；`active:false` 暂停、`true` 恢复。电脑上已改过（`updatedAt` 对不上）时 `conflict` |
| `schedule.delete` | `scheduleId`、`expectedUpdatedAt?` | `{deleted:true}` |
| `team.set` | `sessionId`、`enabled` | `{enabled}`：开关这个会话的 Agent Team（同桌面模型菜单里的开关）；DSH 拒绝时 `refused` |
| `stats.turns` | `sessionId`（或子代理地址）、`beforeSeq?` | `{turns:[Turn], hasMore, nextBefore?}`：最多 12 轮，新的在前；翻页把 `nextBefore` 作为下一次的 `beforeSeq` |
| `workspace.list` | `sessionId`、`path`（相对工作区根，空串是根） | `{path, entries:[{name, type:"directory"\|"file"\|"other", size?}], truncated}`：文件夹在前，最多 1000 项 |
| `workspace.read` | `sessionId`、`path`、`offset?`（起始行，从 1 起） | `{path, text, offset, lines, eof, bytes?, truncated?}`：一次最多 2000 行、40 万字；二进制文件 `binary` |
| `workspace.bytes` | `sessionId`、`path` | `{path, bytes, data}`：整个文件的 base64（图片、PDF 预览用），超过 8MB 时 `too-large` |
| `workspace.search` | `sessionId`、`query` | `{matches:[{path, type}], truncated}`：按文件名搜，遵守 `.gitignore`、不含隐藏文件，最多 200 条 |

- `scheduleId`：定时任务的 id。不用 `id`，因为 `id` 是请求编号。
- `Schedule`：`{id, title, prompt, kind:"daily"|"weekly"|"every"|"after"|"at"|"cron"|"rrule", status:"active"|"paused"|"ended", scheduledAt:下次时间|null, createdAt?, updatedAt?, running?, floorEndsAt?, rule:{time?, timeZone?, weekdays?, everySeconds?, afterSeconds?, expression?, rrule?}, target:{kind:"session"|"new"|"new_once", sessionId?, cwd?, agentPreset?}, lastDelivery?:{deliveredAt, scheduledAt, targetSessionId}}`。`floorEndsAt` 是「新会话」目标两次投递之间的最短间隔（`newSessionIntervalSeconds`）到期的时间。
- `Timing`（手机发）：`{kind:"daily", time:"HH:mm", timeZone}`、`{kind:"weekly", time, timeZone, weekdays:[1..7]}`（1 是周一）、`{kind:"every", everySeconds}`（至少 60）、`{kind:"after", afterSeconds}`、`{kind:"at", at:ISO 时间}`、`{kind:"cron", expression:五段, timeZone}`。格式不对或 DSH 校验不过时 `invalid`（带原因）。
- `Target`（手机发）：`{kind:"session", sessionId}`（投到已有会话，会话已归档时 `archived`）、`{kind:"new_once", cwd?, agentPreset?}`（第一次投递时新建一个会话，以后都投到它；不带 `target` 时也是这样）、`{kind:"new", cwd?, agentPreset?}`（每次新建会话）。
- `Turn`：`{turn, seq, startedAt, endedAt|null, prompt, scheduled?, steps, llmMs, toolMs, toolCalls, ttftMs, ttftSteps, decodeMs, decodeTokens, inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens, peakContext}`。口径同桌面「统计」页：`llmMs` 是每步从开始到模型消息的时长之和，`ttftMs` 是各步首个 token 时间之和（除以 `ttftSteps` 得平均），`decodeTokens / decodeMs` 是输出速度，`toolMs` 按调用 id 把工具调用和结果配对求和，`peakContext` 是这一轮单次请求的最大输入 token。`prompt` 取用户发的那句；定时任务开的轮次 `scheduled:true`，`prompt` 是任务的提示词。
- 新推送 `{t:"schedule"}`：电脑上的定时任务有变化时（250ms 合并一次）发，手机收到后重新 `schedule.list`。
- 快照和投影多了：`breakdown:{system, tools, messages} | null`（当前上下文里系统提示、工具定义、消息各占多少 token），`team:{enabled, tasks:[{id, subject, description, status:"pending"|"in_progress"|"completed", owner?, blockedBy:[id], ready}], failure?} | null`（Agent Team 看板，已删除的任务不发，最多 256 个）。
- 文件操作只在会话自己的工作区里：路径里有 `..` 或 NUL 时 `bad-request`；文件不存在 `not-found`，不是文件夹或越出工作区 `refused`。
- `hello.features` 增加 `schedule`（有定时任务服务时）、`team`、`browse`（有工作区文件服务时）、`ledger`（能翻会话日志时）、`context-breakdown`。

## 1.0.1 增补（DSH 0.2.1 兼容）

- `hello.features` 增加 `schedule-reminders`：DSH 0.2.1 的定时任务是绑在会话上的「提醒」。这时 `schedule.create` 只接受 `target:{kind:"session", sessionId}`（否则 `unsupported`），`schedule.run` 和 `schedule.edit` 里的 `active`、`target` 都是 `unsupported`；已经结束的提醒 `status:"ended"`，改它时 `refused`。`Schedule.target` 固定是 `{kind:"session", sessionId}`，没有 `updatedAt`。
- `browse`：DSH 0.2.1 的工作区文件服务没有 `scopeOf`，插件按会话头里的 `cwd`（没有时用沙箱根目录）自己确定工作区；`workspace.search` 没有搜索服务时改用 `@` 文件索引（按名字排序的整个工作区，不带 `size`）。
- `ledger`：DSH 没有 `events` 时改用 `page`，读到这个手机正在跟随的会话最新一条事件为止；没跟随时 `unavailable`。

## 1.1.0 增补（子代理还在跑）

DSH 的后台子代理不挡父会话：父会话派出子代理后这一轮就结束，Agent 变成空闲，子代理在后台继续跑，跑完把结果作为一条消息交回父会话，父会话再跑一轮。电脑上这段时间子代理目录一直在转，手机只看父会话自己的 `running` 就会以为做完了。

- `status` 推送多一个 `subagentsRunning`：这个会话还在干活的直属子代理数（子代理自己在跑，或者它的子代理在跑）。为 0 时不带这个字段。`running` 仍只表示会话自己的 Agent，手机的输入框和停止按钮跟它走；列表转圈、未读、提醒按 `running || subagentsRunning > 0` 算。
- 子代理开始、停下、被 DSH 收掉（`session-removed`）时，插件也给它的父会话（以及更上层）重发一条 `status`，带上新的计数。
- `snapshot` 多 `subagentsRunning`：打开会话时按子代理目录逐个读一次状态，插件晚于子代理启动、或者某条状态推送丢了，都以这次读到的为准；读失败不当作已停。
- `SessionRow` 多 `subagentsRunning`（`sessions.list` 按列表里各子代理会话的状态算，同样纠正插件自己的记录）。
- `turn` 推送多 `subagentsRunning`：这一轮结束时还有子代理在跑，任务没做完，手机不弹「已完成」。
- `sessions.subagents` 里，自己空闲但下面还有子代理在跑的子代理也算 `running:true`，并带 `subagentsRunning`。
- `hello.features` 增加 `subagents-running`。

## 1.1.1 修正（分支不是子代理）

`SessionRow.parentId` 有两种来源：子代理（同时带 `subagent:true`）和电脑上「分支」出来的会话（`sessions.fork`，只带 `parentId`，指向分出它的会话）。1.1.0 的 `sessions.list` 把带 `parentId` 的行都当成子代理算进上级的 `subagentsRunning`，分支在跑时它上游的会话一路都被推成运行中。1.1.1 起只有 `subagent:true` 的行参与计数；分支是独立会话，手机照常列出（2026121803 起）。

## 1.1.2 增补（工作区搬了位置）

`workspaceMoved`：仅 DSH `session/workspace-attach-failed` 且 `details.sessionId` 为确切已建会话编号时返回 `{from?, to?, attachedWorkspaceId?}`。这表示会话已创建或分支已创建，不重试；路径等值并唯一的现存工作区才会尝试挂入，失败保持未分组。不创建、改名或删除工作区。手机打开该会话并提示，不自动发送之前待发内容。

## 1.1.3 增补（转接鸿蒙调试通道）

`GET /v1/hdc?to=<IP>[:端口]`，WebSocket，带同一个 `Authorization: Bearer` 令牌。插件连上手机的 hdc 调试端口后才答应升级，之后二进制帧里就是原样的 hdc 字节，一条 WebSocket 对应一条 hdc 连接，任何一边断开另一边也断。hdc 的登录（App 的公钥、手机上的信任弹窗）在 App 和手机之间进行，插件不参与。

- `to` 只收私有网段（`10/8`、`172.16/12`、`192.168/16`），端口 1024 以上。不带端口时，插件按 hdc 的局域网发现协议（UDP 8710）问手机。
- 成功 `101`，响应头 `X-Hdc-Port` 是实际连上的端口。
- 失败：`422` 地址不对；`424` 电脑连不到手机；`428` 手机没有回答端口；`429` 已经有 4 条在转接。更早的插件没有这个路径，回 `404`。
- 第一段数据不是以 `HW` 开头（不是 hdc）时直接断开。
- `hello.features` 增加 `hdc-relay`。
