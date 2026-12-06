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
| `sessions.create` | `workspaceId?` 或 `cwd?`、`agentPreset?` | `{sessionId}` |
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
| `sessions.fork` | `sessionId`、`atSeq?`（含这一条的事件序号；省略时切在最近一轮结束处）、`increaseTitle?`（默认 true）、`keepModel?`（默认 true） | `{sessionId, title?, model?}`：新会话 id；标题按桌面规则改成「原标题 (n)」，模型沿用原会话。错误码：`fork-unavailable`（切点不存在或还没有完成的轮次）、`not-found`、`unsupported` |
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
