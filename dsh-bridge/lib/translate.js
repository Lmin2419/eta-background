// Translate DeepSeek Harness session wire events into the small item vocabulary
// the phone renders. Everything here is pure so it can be unit tested without DSH.

/** Image previews offered per user message. */
const MAX_IMAGE_REFS = 6

export const TOOL_ARGS_LIMIT = 4000
export const TOOL_RESULT_LIMIT = 6000
/** A clipped tool result keeps its head and its tail (where errors and exit markers are). */
const TOOL_RESULT_HEAD = 4500
const TOOL_RESULT_TAIL = 1500
/** Diff hunks forwarded per tool result: per-side text cap, hunk count and total text budget. */
const DIFF_SIDE_LIMIT = 4000
const DIFF_HUNK_LIMIT = 40
const DIFF_TOTAL_LIMIT = 16000
const HIDDEN_USER_SOURCES = /-context$|^instructions?$|^system/
const TRIGGER_TEXT_LIMIT = 4000

/**
 * @param {unknown} value
 * @returns {value is Record<string, any>}
 */
function isObject(value) {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

/**
 * @param {string} text
 * @param {number} limit
 * @returns {{ text: string, truncated?: true }}
 */
export function clip(text, limit) {
  if (text.length <= limit) return { text }
  return { text: text.slice(0, limit), truncated: true }
}

/**
 * Durable image attachment references in a content array (user, tool result or assistant);
 * the phone fetches the bytes with attachments.image.
 * @param {unknown[]} content
 * @returns {Record<string, any>[]}
 */
export function imageRefsOf(content) {
  const refs = []
  for (const block of content) {
    if (refs.length >= MAX_IMAGE_REFS) break
    if (isObject(block) && block.type === 'image' && isObject(block.attachment) && typeof block.attachment.attachmentId === 'string') refs.push(block.attachment)
  }
  return refs
}

/**
 * Join the text blocks of a content array.
 * @param {unknown} content
 * @returns {string}
 */
export function textOf(content) {
  if (typeof content === 'string') return content
  if (!Array.isArray(content)) return ''
  const parts = []
  for (const block of content) {
    if (isObject(block) && block.type === 'text' && typeof block.text === 'string') parts.push(block.text)
  }
  return parts.join('\n')
}

/**
 * @param {unknown} usage
 */
function firstTokenTime(stream) {
  if (!Array.isArray(stream)) return undefined
  let first
  for (const record of stream) {
    if (!isObject(record)) continue
    let time
    if (record.type === 'text-chunks' || record.type === 'reasoning-chunks' || record.type === 'tool-call-chunks') time = record.time0
    else if (record.type === 'chunk' && isObject(record.chunk)
      && (record.chunk.type === 'text-delta' || record.chunk.type === 'reasoning-delta' || record.chunk.type === 'tool-call-delta')) time = record.time
    if (typeof time === 'number' && (first === undefined || time < first)) first = time
  }
  return first
}

function usageOf(usage) {
  if (!isObject(usage)) return undefined
  const out = {}
  if (typeof usage.inputTokens === 'number') out.input = usage.inputTokens
  if (typeof usage.outputTokens === 'number') out.output = usage.outputTokens
  if (typeof usage.totalTokens === 'number') out.total = usage.totalTokens
  if (typeof usage.cacheReadTokens === 'number') out.cacheRead = usage.cacheReadTokens
  if (typeof usage.cacheWriteTokens === 'number') out.cacheWrite = usage.cacheWriteTokens
  if (typeof usage.reasoningTokens === 'number') out.reasoning = usage.reasoningTokens
  return out
}

/** Whether a surface event re-projects earlier history instead of appending new transcript. */
function isReplacement(event) {
  return isObject(event.surfaceOp) && event.surfaceOp.op === 'replace'
}

/**
 * Translate one durable Session wire event.
 * @param {{ type: string, seq: number, time: number, data: any, surfaceOp?: unknown }} event
 * @returns {Record<string, any> | null} one phone item, or null when the event has no transcript meaning.
 */
export function translateEvent(event) {
  if (!isObject(event) || typeof event.type !== 'string') return null
  const base = { seq: event.seq, time: event.time }
  const data = isObject(event.data) ? event.data : {}
  switch (event.type) {
    case 'user/message': {
      if (isReplacement(event)) return null
      const content = Array.isArray(data.content) ? data.content : []
      const source = isObject(data.source) ? data.source : {}
      // Harness-injected context (runtime/time snapshots, instructions) is model-only.
      if (typeof source.kind === 'string' && HIDDEN_USER_SOURCES.test(source.kind)) return null
      const files = []
      let images = 0
      for (const block of content) {
        if (!isObject(block)) continue
        if (block.type === 'image') images++
        if (block.type === 'file') files.push(String(block.attachment?.name ?? 'file'))
      }
      const imageRefs = imageRefsOf(content)
      const kind = typeof source.kind === 'string' ? source.kind : 'unknown'
      if (kind !== 'user' && kind !== 'retry' && kind !== 'unknown') {
        // Runtime-triggered input (subagent results, schedules, team, webhooks): shown as a
        // compact trigger row on the desktop, never as the human's own bubble.
        return {
          k: 'trigger',
          ...base,
          id: String(data.id ?? `t${event.seq}`),
          kind,
          text: clip(textOf(content), TRIGGER_TEXT_LIMIT).text,
          ...(typeof source.summary === 'string' ? { summary: source.summary } : {}),
          ...(typeof source.stopReason === 'string' ? { stopReason: source.stopReason } : {}),
          ...(typeof source.senderSessionId === 'string' ? { sender: source.senderSessionId } : {}),
          ...(typeof source.form === 'string' ? { form: source.form } : {}),
          ...sourceName(source),
        }
      }
      return {
        k: 'user',
        ...base,
        id: String(data.id ?? `u${event.seq}`),
        text: textOf(content),
        images,
        ...(imageRefs.length > 0 ? { imageRefs } : {}),
        files,
        source: typeof source.kind === 'string' ? source.kind : 'unknown',
        ...(typeof source.rpcId === 'string' ? { rpcId: source.rpcId } : {}),
      }
    }
    case 'assistant/message': {
      if (isReplacement(event)) return null
      const message = isObject(data.message) ? data.message : {}
      const blocks = []
      const content = Array.isArray(message.content) ? message.content : []
      // Role-neutral image blocks: no production model writes them yet, so they ride along as refs.
      const imageRefs = imageRefsOf(content)
      for (const block of content) {
        if (!isObject(block)) continue
        if (block.type === 'text' && typeof block.text === 'string') blocks.push({ type: 'text', text: block.text })
        else if (block.type === 'reasoning' && typeof block.text === 'string') blocks.push({ type: 'reasoning', text: block.text })
        else if (block.type === 'tool-call') {
          const name = String(block.name ?? '')
          const raw = String(block.arguments ?? '')
          const { text: args, truncated } = clip(raw, TOOL_ARGS_LIMIT)
          const summary = toolArgsSummary(name, raw)
          blocks.push({
            type: 'tool',
            id: String(block.id),
            name,
            args,
            ...(truncated ? { argsTruncated: true } : {}),
            ...(summary ? { summary } : {}),
          })
        }
      }
      const usage = usageOf(data.usage)
      const source = isObject(message.source) ? message.source : {}
      const firstTokenAt = firstTokenTime(data.stream)
      return {
        k: 'assistant',
        ...base,
        id: String(message.id ?? `a${event.seq}`),
        turn: data.turn,
        step: data.step,
        blocks,
        ...(imageRefs.length > 0 ? { imageRefs } : {}),
        ...(usage ? { usage } : {}),
        ...(typeof source.provider === 'string' && typeof source.model === 'string'
          ? { model: { provider: source.provider, model: source.model } }
          : {}),
        ...(firstTokenAt === undefined ? {} : { firstTokenAt }),
        ...(data.interrupted === true ? { interrupted: true } : {}),
      }
    }
    case 'tool/result': {
      if (isReplacement(event)) return null
      const message = isObject(data.message) ? data.message : {}
      const content = Array.isArray(message.content) ? message.content : []
      const images = content.filter(block => isObject(block) && block.type === 'image').length
      const imageRefs = imageRefsOf(content)
      const full = textOf(content)
      const { text, omitted } = clipMiddle(full, TOOL_RESULT_HEAD, TOOL_RESULT_TAIL)
      const error = isObject(data.error)
        ? { code: String(data.error.code ?? ''), reason: data.error.reason === undefined ? undefined : String(data.error.reason) }
        : undefined
      const meta = resultMeta(data.meta ?? message.meta)
      return {
        k: 'tool_result',
        ...base,
        callId: String(message.toolCallId ?? ''),
        isError: message.isError === true,
        text,
        ...(omitted > 0 ? { truncated: true, omitted, length: full.length } : {}),
        ...(images > 0 ? { images } : {}),
        ...(imageRefs.length > 0 ? { imageRefs } : {}),
        ...(error ? { error } : {}),
        ...exitStatus(full),
        ...(meta ? { meta } : {}),
      }
    }
    case 'turn/start':
      return { k: 'turn_start', ...base, turn: data.turn }
    case 'step/start':
      return { k: 'step_start', ...base, turn: data.turn, step: data.step }
    case 'tool/call':
      return { k: 'tool_call', ...base, callId: String(data.callId ?? ''), name: String(data.name ?? '') }
    case 'turn/end': {
      const reason = isObject(data.reason) ? data.reason : {}
      const item = { k: 'turn_end', ...base, turn: data.turn, reason: String(reason.kind ?? 'unknown') }
      if (isObject(reason.error) && typeof reason.error.message === 'string') item.message = reason.error.message
      if (isObject(reason.reason) && typeof reason.reason.kind === 'string') item.cause = reason.reason.kind
      return item
    }
    case 'llm/retry': {
      const failure = isObject(data.failure) ? data.failure : {}
      return {
        k: 'notice',
        ...base,
        code: 'retry',
        text: String(failure.message ?? ''),
        retry: data.retry,
        maxRetries: data.maxRetries,
        delayMs: data.delayMs,
      }
    }
    case 'compaction/start':
      return { k: 'notice', ...base, code: 'compaction_start', text: '' }
    case 'compaction/summary':
      return { k: 'notice', ...base, code: 'compaction', text: clip(textOf(data.summary), TOOL_RESULT_LIMIT).text }
    case 'session/title':
      return typeof data.title === 'string' ? { k: 'title', ...base, title: data.title } : null
    // A finished turn's changed files; the summary stays on the computer and is read with changes.summary.
    case 'workspace/changes':
      return typeof data.turn === 'number' ? { k: 'changes', ...base, turn: data.turn } : null
    // Slash commands (run on the desktop or from the phone): the line, then its outcome.
    case 'command/run':
      return {
        k: 'notice',
        ...base,
        code: 'command',
        id: String(data.commandId ?? ''),
        text: `/${String(data.name ?? '')}${typeof data.args === 'string' && data.args.trim().length > 0 ? ` ${clip(data.args.trim(), 400).text}` : ''}`,
      }
    case 'command/done':
      return {
        k: 'notice',
        ...base,
        code: 'command_done',
        id: String(data.commandId ?? ''),
        kind: data.kind === 'error' ? 'error' : 'success',
        text: typeof data.text === 'string' ? clip(data.text, 2000).text : '',
      }
    // A top-level workflow run (DSH 0.2.3 `workflow` tool): the desktop folds these four records,
    // keyed by runId, into one "workflow run" node with phases and members. The phone does the same.
    case 'tool-workflow/run-start':
      return typeof data.runId === 'string' || typeof data.runId === 'number'
        ? { k: 'workflow', ...base, op: 'run-start', runId: String(data.runId), name: String(data.name ?? '') }
        : null
    case 'tool-workflow/agent-start':
      return { k: 'workflow', ...base, op: 'agent-start', runId: String(data.runId ?? ''), member: Number(data.seq ?? 0),
        label: String(data.label ?? ''), ...(typeof data.phase === 'string' ? { phase: data.phase } : {}),
        ...(typeof data.childId === 'string' ? { childId: data.childId } : {}) }
    case 'tool-workflow/agent-end':
      return { k: 'workflow', ...base, op: 'agent-end', runId: String(data.runId ?? ''), member: Number(data.seq ?? 0),
        outcome: String(data.outcome ?? 'completed') }
    case 'tool-workflow/run-end':
      return { k: 'workflow', ...base, op: 'run-end', runId: String(data.runId ?? ''), stopReason: String(data.stopReason ?? 'completed') }
    default:
      return null
  }
}

/**
 * Keep the head and the tail of a long text: a failing command prints its error and exit
 * marker last, so a head-only cut would hide exactly what the reader is looking for.
 * @param {string} text @param {number} head @param {number} tail
 * @returns {{ text: string, omitted: number }}
 */
export function clipMiddle(text, head, tail) {
  if (text.length <= head + tail) return { text, omitted: 0 }
  const omitted = text.length - head - tail
  return { text: `${text.slice(0, head)}\n…\n${text.slice(text.length - tail)}`, omitted }
}

/**
 * The exit status a shell tool appends as its last line: `[exit code: N]` or
 * `[killed by signal: S]`. A shell result without either exited with 0, which the
 * phone infers from the tool name.
 * @param {string} text
 */
export function exitStatus(text) {
  const tail = text.slice(-200)
  const code = /(?:^|\n)\[exit code: (-?\d+|null)\]\s*$/u.exec(tail)
  if (code) return code[1] === 'null' ? { exitCode: null } : { exitCode: Number(code[1]) }
  const signal = /(?:^|\n)\[killed by signal: ([A-Za-z0-9]+)\]\s*$/u.exec(tail)
  if (signal) return { signal: signal[1] }
  return {}
}

/**
 * Presentation fields DSH stores with a tool result (`meta`): the applied diff hunks of
 * edit / write / apply_patch, the written path and operation, a patch's stopped flag and
 * web search sources. Hunks share one text budget; `diffsTruncated` says some were cut.
 * @param {unknown} meta
 */
export function resultMeta(meta) {
  if (!isObject(meta)) return undefined
  const out = {}
  if (typeof meta.path === 'string') out.path = clip(meta.path, 1000).text
  if (meta.operation === 'create' || meta.operation === 'update') out.operation = meta.operation
  if (meta.stopped === true) out.stopped = true
  if (Array.isArray(meta.diffs)) {
    const diffs = []
    let budget = DIFF_TOTAL_LIMIT
    let cut = false
    for (const diff of meta.diffs) {
      if (!isObject(diff) || typeof diff.path !== 'string' || typeof diff.newText !== 'string') continue
      if (diffs.length === DIFF_HUNK_LIMIT || budget <= 0) { cut = true; break }
      const oldText = typeof diff.oldText === 'string' ? clip(diff.oldText, Math.min(DIFF_SIDE_LIMIT, budget)) : null
      budget -= oldText?.text.length ?? 0
      const newText = clip(diff.newText, Math.max(0, Math.min(DIFF_SIDE_LIMIT, budget)))
      budget -= newText.text.length
      if (oldText?.truncated || newText.truncated) cut = true
      diffs.push({ path: clip(diff.path, 1000).text, oldText: oldText?.text ?? null, newText: newText.text,
        ...(oldText?.truncated || newText.truncated ? { truncated: true } : {}) })
    }
    out.diffs = diffs
    if (cut) out.diffsTruncated = true
  }
  if (Array.isArray(meta.sources)) {
    const sources = meta.sources.filter(source => isObject(source) && typeof source.url === 'string').slice(0, 8)
      .map(source => ({ url: clip(source.url, 500).text, ...(typeof source.title === 'string' ? { title: clip(source.title, 200).text } : {}) }))
    if (sources.length > 0) out.sources = sources
  }
  return Object.keys(out).length > 0 ? out : undefined
}

/** Short string arguments a tool card is titled with, and their length caps. */
const SUMMARY_STRINGS = {
  description: 400, command: 2000, cmd: 2000, file_path: 1000, path: 1000, pattern: 400, glob: 400, include: 400,
  query: 400, url: 1000, workdir: 1000, cwd: 1000, name: 200, skill: 200, title: 200, subagent_type: 200,
  job_id: 200, jobId: 200, id: 200, schedule_id: 200, text: 400, prompt: 400,
}
const SUMMARY_NUMBERS = ['offset', 'limit', 'timeout', 'timeout_ms', 'line', 'head_limit']
const SUMMARY_FLAGS = ['run_in_background', 'replace_all']

/**
 * Short fields read from a tool call's full arguments before they are clipped, so a large
 * edit or write still has its path and description. Also: the replaced and replacement
 * text of an edit (clipped), a write's line count, the todo list of todo_write and the
 * files an apply_patch touches.
 * @param {string} name @param {string} raw
 */
export function toolArgsSummary(name, raw) {
  let args
  try { args = JSON.parse(raw) } catch { return undefined }
  if (!isObject(args)) return undefined
  const out = {}
  for (const [key, limit] of Object.entries(SUMMARY_STRINGS)) {
    if (typeof args[key] === 'string' && args[key].length > 0) out[key] = clip(args[key], limit).text
  }
  for (const key of SUMMARY_NUMBERS) if (typeof args[key] === 'number') out[key] = args[key]
  for (const key of SUMMARY_FLAGS) if (args[key] === true) out[key] = true
  if (Array.isArray(args.queries)) {
    const queries = args.queries.filter(query => typeof query === 'string').slice(0, 5).map(query => clip(query, 200).text)
    if (queries.length > 0) out.queries = queries
  }
  if (typeof args.old_string === 'string' || typeof args.new_string === 'string') {
    out.edit = {
      oldText: clip(String(args.old_string ?? ''), DIFF_SIDE_LIMIT).text,
      newText: clip(String(args.new_string ?? ''), DIFF_SIDE_LIMIT).text,
    }
  }
  if (typeof args.content === 'string') {
    out.lines = args.content.length === 0 ? 0 : args.content.split('\n').length - (args.content.endsWith('\n') ? 1 : 0)
  }
  if (name === 'todo_write' && Array.isArray(args.todos)) {
    out.todos = args.todos.filter(todo => isObject(todo) && typeof todo.content === 'string').slice(0, 50)
      .map(todo => ({ content: clip(todo.content, 200).text, status: typeof todo.status === 'string' ? todo.status : 'pending' }))
  }
  if (name === 'apply_patch' && typeof args.input === 'string') {
    const files = []
    for (const match of args.input.matchAll(/^\*\*\* (Add|Update|Delete) File: (.+)$/gmu)) {
      if (files.length === 50) break
      files.push({ op: match[1].toLowerCase(), path: clip(match[2].trim(), 1000).text })
    }
    if (files.length > 0) out.files = files
  }
  return Object.keys(out).length > 0 ? out : undefined
}

/**
 * What the desktop names an injected context row by: a skill's name, the instruction
 * files that changed, or the labels of referenced Sessions.
 * @param {Record<string, any>} source
 */
function sourceName(source) {
  const labels = (key, field) => Array.isArray(source[key])
    ? [...new Set(source[key].filter(entry => isObject(entry) && typeof entry[field] === 'string').map(entry => entry[field]))]
    : []
  let names = []
  if (source.kind === 'skill-invocation' && typeof source.name === 'string') names = [source.name]
  else if (source.kind === 'agent-instructions') names = labels('changes', 'path')
  else if (source.kind === 'session-reference') names = labels('references', 'label')
  return names.length > 0 ? { name: clip(names.slice(0, 6).join(', '), 300).text } : {}
}

/**
 * Translate a list of history records (`{ type: 'event', event }`).
 * @param {readonly unknown[]} records
 * @returns {Record<string, any>[]}
 */
export function translateRecords(records) {
  const items = []
  for (const record of records) {
    if (!isObject(record) || record.type !== 'event') continue
    const item = translateEvent(record.event)
    if (item !== null) items.push(item)
  }
  return items
}

/**
 * Extract pending inbox items from the `inbox` projection value.
 * @param {unknown} inbox
 * @returns {{ id: string, text: string, placement: string }[]}
 */
export function inboxItems(inbox) {
  if (!isObject(inbox)) return []
  const out = []
  for (const [target, placement] of [['next-turn', 'queued'], ['next-step', 'steering']]) {
    const list = Array.isArray(inbox[target]) ? inbox[target] : []
    for (const entry of list) {
      if (!isObject(entry)) continue
      const message = isObject(entry.message) ? entry.message : entry
      const rpcId = isObject(message.source) && typeof message.source.rpcId === 'string' ? message.source.rpcId : undefined
      out.push({
        id: String(message.id ?? entry.id ?? ''),
        text: textOf(message.content),
        placement,
        ...(rpcId ? { rpcId } : {}),
      })
    }
  }
  return out
}

/**
 * Accumulates one live assistant attempt into ordered blocks and produces
 * coalesced deltas for the phone.
 */
export class LiveAttempt {
  /** @param {string} attemptId */
  constructor(attemptId) {
    this.attemptId = attemptId
    /** @type {Map<number, { index: number, kind: string, text: string, id?: string, name?: string }>} */
    this.blocks = new Map()
    /** @type {Map<number, { index: number, kind: string, text: string, id?: string, name?: string }>} */
    this.pending = new Map()
  }

  /** @param {number} index @param {string} kind */
  block(index, kind) {
    let block = this.blocks.get(index)
    if (block === undefined) {
      block = { index, kind, text: '' }
      this.blocks.set(index, block)
    }
    return block
  }

  /**
   * @param {number} index
   * @param {string} kind
   * @param {string} text
   * @param {{ id?: string, name?: string }} [extra]
   */
  append(index, kind, text, extra = {}) {
    const block = this.block(index, kind)
    block.text += text
    if (extra.id !== undefined) block.id = extra.id
    if (extra.name !== undefined) block.name = extra.name
    let delta = this.pending.get(index)
    if (delta === undefined) {
      delta = { index, kind, text: '' }
      this.pending.set(index, delta)
    }
    delta.text += text
    if (extra.id !== undefined) delta.id = extra.id
    if (extra.name !== undefined) delta.name = extra.name
  }

  /**
   * Apply one provider-neutral StreamChunk.
   * @param {any} chunk
   */
  applyChunk(chunk) {
    if (!isObject(chunk)) return
    switch (chunk.type) {
      case 'block-start': {
        const kind = chunk.blockType === 'reasoning' ? 'reasoning' : chunk.blockType === 'tool-call' ? 'tool' : 'text'
        this.append(chunk.index, kind, '')
        return
      }
      case 'text-delta':
        this.append(chunk.index, 'text', String(chunk.text ?? ''))
        return
      case 'reasoning-delta':
        this.append(chunk.index, 'reasoning', String(chunk.text ?? ''))
        return
      case 'tool-call-delta':
        this.append(chunk.index, 'tool', String(chunk.argumentsDelta ?? ''), {
          id: chunk.id === undefined ? undefined : String(chunk.id),
          name: chunk.name === undefined ? undefined : String(chunk.name),
        })
        return
      default:
    }
  }

  /**
   * Apply one compact AssistantStreamRecord from a reconnect baseline.
   * @param {any} record
   */
  applyRecord(record) {
    if (!isObject(record)) return
    switch (record.type) {
      case 'text-chunks':
        this.append(record.index, 'text', (record.texts ?? []).join(''))
        return
      case 'reasoning-chunks':
        this.append(record.index, 'reasoning', (record.texts ?? []).join(''))
        return
      case 'tool-call-chunks':
        this.append(record.index, 'tool', (record.args ?? []).join(''), {
          id: record.id === undefined ? undefined : String(record.id),
          name: record.name === undefined ? undefined : String(record.name),
        })
        return
      case 'chunk':
        this.applyChunk(record.chunk)
        return
      default:
    }
  }

  /** @returns {object[]} coalesced deltas since the previous drain */
  drain() {
    const out = [...this.pending.values()].sort((a, b) => a.index - b.index)
    this.pending.clear()
    return out
  }

  /** @returns {object[]} complete accumulated blocks */
  snapshot() {
    return [...this.blocks.values()].sort((a, b) => a.index - b.index).map(block => ({ ...block }))
  }
}

/**
 * Normalize one Session list summary row.
 * @param {any} summary
 * @param {Map<string, { id: string, title: string }>} [workspaceBySession]
 */
export function sessionRow(summary, workspaceBySession) {
  const values = isObject(summary?.projections?.values) ? summary.projections.values : {}
  const workspace = workspaceBySession?.get(String(summary.sessionId))
  return {
    id: String(summary.sessionId),
    title: typeof values.title === 'string' ? values.title : null,
    updatedAt: summary.updatedAt,
    running: summary.running === true,
    blank: summary.blank === true,
    live: summary.agentAvailable === true,
    ...(summary.cwd ? { cwd: summary.cwd } : {}),
    ...(summary.parentSessionId ? { parentId: summary.parentSessionId } : {}),
    ...(summary.origin === 'subagent' ? { subagent: true } : {}),
    ...(workspace ? { workspaceId: workspace.id } : {}),
  }
}
