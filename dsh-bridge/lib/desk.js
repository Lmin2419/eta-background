// Pure helpers for the desk features the phone reaches through the bridge (protocol 1.0.0):
// Host scheduled tasks, the Agent Team board, a Session's per-turn timing ledger and its
// workspace files. They shape DSH values for the phone and validate what the phone sends;
// every DSH call stays in bridge.js.

import { clip, textOf } from './translate.js'

/** Most turns one ledger page returns. */
export const LEDGER_TURNS = 12
/** Most tasks shown from one Team board. */
const MAX_TEAM_TASKS = 256
/** Most entries of one directory listing sent to the phone. */
export const MAX_DIRECTORY_ENTRIES = 1000
/** Most search matches sent to the phone. */
export const MAX_SEARCH_MATCHES = 200

/** @param {unknown} value */
function isObject(value) {
  return typeof value === 'object' && value !== null
}

/** @param {unknown} value */
function num(value) {
  return typeof value === 'number' && Number.isFinite(value) ? value : undefined
}

/** @param {unknown} value */
function str(value) {
  return typeof value === 'string' && value.length > 0 ? value : undefined
}

/**
 * One Host scheduled task as the phone lists it.
 * @param {any} entry - a `ScheduleCatalogEntry`.
 */
export function scheduleItem(entry) {
  const rule = {}
  for (const [key, name] of [['afterSeconds', 'afterSeconds'], ['everySeconds', 'everySeconds']]) {
    if (num(entry?.[key]) !== undefined) rule[name] = entry[key]
  }
  for (const key of ['time', 'timeZone', 'expression', 'rrule']) {
    if (str(entry?.[key]) !== undefined) rule[key] = entry[key]
  }
  if (Array.isArray(entry?.weekdays)) rule.weekdays = entry.weekdays.filter(day => Number.isInteger(day))
  // DSH 0.2.1 reminders have no target: they always go back to the Session they were made in.
  const target = entry?.target ?? (str(entry?.sessionId) ? { kind: 'session', sessionId: entry.sessionId } : {})
  const last = entry?.lastDelivery
  return {
    id: String(entry?.id ?? ''),
    title: clip(String(entry?.title ?? ''), 200).text,
    prompt: clip(String(entry?.prompt ?? ''), 4000).text,
    kind: String(entry?.kind ?? ''),
    // DSH 0.2.1 marks a spent one-shot reminder 'inactive'.
    status: entry?.status === 'paused' || entry?.status === 'ended' ? entry.status : entry?.status === 'inactive' ? 'ended' : 'active',
    scheduledAt: str(entry?.scheduledAt) ?? null,
    ...(str(entry?.createdAt) ? { createdAt: entry.createdAt } : {}),
    ...(str(entry?.updatedAt) ? { updatedAt: entry.updatedAt } : {}),
    ...(entry?.executionActive === true ? { running: true } : {}),
    ...(str(entry?.deliveryFloorEndsAt) ? { floorEndsAt: entry.deliveryFloorEndsAt } : {}),
    rule,
    target: {
      kind: target.kind === 'session' || target.kind === 'new' ? target.kind : 'new_once',
      ...(str(target.sessionId) ? { sessionId: String(target.sessionId) } : {}),
      ...(str(target.create?.cwd) ? { cwd: target.create.cwd } : {}),
      ...(str(target.create?.agentPreset) ? { agentPreset: target.create.agentPreset } : {}),
    },
    ...(isObject(last) ? {
      lastDelivery: {
        deliveredAt: String(last.deliveredAt ?? ''),
        scheduledAt: String(last.scheduledAt ?? ''),
        targetSessionId: String(last.targetSessionId ?? ''),
      },
    } : {}),
  }
}

/**
 * One saved delivery of a task.
 * @param {any} record - a `ScheduleDeliveryRecord`.
 */
export function scheduleDelivery(record) {
  return {
    scheduledAt: String(record?.scheduledAt ?? ''),
    deliveredAt: String(record?.deliveredAt ?? ''),
    messageId: String(record?.messageId ?? ''),
    targetSessionId: String(record?.targetSessionId ?? ''),
    ...(typeof record?.prompt === 'string' ? { prompt: clip(record.prompt, 1000).text } : {}),
  }
}

/** `HH:mm` or `HH:mm:ss` as the `HH:mm:ss` DSH accepts; undefined when it is not a time. @param {unknown} value */
function clockTime(value) {
  if (typeof value !== 'string') return undefined
  const match = /^(\d{1,2}):(\d{2})(?::(\d{2}))?$/.exec(value.trim())
  if (match === null) return undefined
  const [hours, minutes, seconds] = [Number(match[1]), Number(match[2]), Number(match[3] ?? 0)]
  if (hours > 23 || minutes > 59 || seconds > 59) return undefined
  const pad = (/** @type {number} */ n) => String(n).padStart(2, '0')
  return `${pad(hours)}:${pad(minutes)}:${pad(seconds)}`
}

/**
 * The phone's timing as a DSH `ScheduleTiming`, or an error message.
 * @param {any} input - `{ kind, time?, timeZone?, weekdays?, everySeconds?, afterSeconds?, at?, expression? }`.
 * @returns {{ timing: any } | { error: string }}
 */
export function scheduleTiming(input) {
  if (!isObject(input)) return { error: 'timing is required' }
  const zone = str(input.timeZone)
  switch (input.kind) {
    case 'daily':
    case 'weekly': {
      const time = clockTime(input.time)
      if (time === undefined) return { error: 'time must be HH:mm' }
      if (zone === undefined) return { error: 'timeZone is required' }
      if (input.kind === 'daily') return { timing: { kind: 'daily', daily: { time, time_zone: zone } } }
      const weekdays = Array.isArray(input.weekdays)
        ? [...new Set(input.weekdays.filter(day => Number.isInteger(day) && day >= 1 && day <= 7))].sort((a, b) => a - b)
        : []
      if (weekdays.length === 0) return { error: 'pick at least one weekday' }
      return { timing: { kind: 'weekly', weekly: { time, time_zone: zone, weekdays } } }
    }
    case 'every': {
      const seconds = num(input.everySeconds)
      if (seconds === undefined || !Number.isInteger(seconds) || seconds < 60) return { error: 'the interval must be at least one minute' }
      return { timing: { kind: 'every', every_seconds: seconds } }
    }
    case 'after': {
      const seconds = num(input.afterSeconds)
      if (seconds === undefined || !Number.isInteger(seconds) || seconds < 1) return { error: 'afterSeconds must be a positive integer' }
      return { timing: { kind: 'after', after_seconds: seconds } }
    }
    case 'at': {
      const at = str(input.at)
      if (at === undefined || Number.isNaN(Date.parse(at))) return { error: 'at must be an ISO date and time' }
      return { timing: { kind: 'at', at } }
    }
    case 'cron': {
      const expression = str(input.expression)?.trim()
      if (expression === undefined || expression.split(/\s+/).length !== 5) return { error: 'cron needs five fields' }
      if (zone === undefined) return { error: 'timeZone is required' }
      return { timing: { kind: 'cron', cron: { expression, time_zone: zone } } }
    }
    default:
      return { error: `unknown timing ${JSON.stringify(input.kind)}` }
  }
}

/**
 * The phone's delivery destination as a DSH `ScheduleTargetRequest`; undefined keeps the default
 * (one new Session at the first delivery, reused after).
 * @param {any} input - `{ kind: 'session', sessionId } | { kind: 'new' | 'new_once', cwd?, agentPreset? }`.
 */
export function scheduleTarget(input) {
  if (!isObject(input)) return undefined
  if (input.kind === 'session' && str(input.sessionId)) return { kind: 'session', sessionId: input.sessionId }
  if (input.kind !== 'new' && input.kind !== 'new_once') return undefined
  const create = {
    ...(str(input.cwd) ? { cwd: input.cwd } : {}),
    ...(str(input.agentPreset) ? { agentPreset: input.agentPreset } : {}),
  }
  return { kind: input.kind, ...(Object.keys(create).length > 0 ? { create } : {}) }
}

/**
 * The Team board as the phone renders it, from the root Session's `agentTeam` projection.
 * @param {any} value - `{ enabled, tasks, failure? }`.
 */
export function teamItem(value) {
  if (!isObject(value)) return null
  const tasks = Array.isArray(value.tasks) ? value.tasks : []
  return {
    enabled: value.enabled === true,
    tasks: tasks.filter(task => isObject(task) && task.status !== 'deleted').slice(0, MAX_TEAM_TASKS).map(task => ({
      id: String(task.id ?? ''),
      subject: clip(String(task.subject ?? ''), 300).text,
      description: clip(String(task.description ?? ''), 2000).text,
      status: task.status === 'in_progress' || task.status === 'completed' ? task.status : 'pending',
      ...(str(task.ownerName) ? { owner: task.ownerName } : {}),
      blockedBy: Array.isArray(task.blockedBy) ? task.blockedBy.map(String) : [],
      ready: task.ready === true,
    })),
    ...(str(value.failure) ? { failure: clip(value.failure, 500).text } : {}),
  }
}

/** The DSH `contextBreakdown` projection as plain numbers. @param {any} value */
export function breakdownItem(value) {
  if (!isObject(value)) return null
  return {
    system: num(value.systemTokens) ?? 0,
    tools: num(value.toolsTokens) ?? 0,
    messages: num(value.messageTokens) ?? 0,
  }
}

/**
 * Time of the first model token in one compact assistant stream, the rule the desktop
 * statistics use: a non-empty text, reasoning or tool-call delta.
 * @param {unknown} stream
 * @returns {number | undefined}
 */
export function firstTokenTime(stream) {
  if (!Array.isArray(stream)) return undefined
  for (const record of stream) {
    if (!isObject(record)) continue
    if (record.type === 'chunk') {
      const chunk = record.chunk ?? {}
      const token = (chunk.type === 'text-delta' || chunk.type === 'reasoning-delta') ? chunk.text !== ''
        : chunk.type === 'tool-call-delta' ? (chunk.argumentsDelta !== '' || chunk.name !== undefined) : false
      if (token && num(record.time) !== undefined) return record.time
      continue
    }
    const start = num(record.time0)
    if (start === undefined) continue
    if (record.type === 'tool-call-chunks' && record.name !== undefined) return start
    const texts = Array.isArray(record.texts) ? record.texts : []
    const dt = Array.isArray(record.dt) ? record.dt : []
    let time = start
    for (let i = 0; i < texts.length; i++) {
      if (i > 0) time += num(dt[i - 1]) ?? num(dt[i]) ?? 0
      if (texts[i] !== '') return time
    }
  }
  return undefined
}

/** The turn number of a `turn/start` event, whose payload is the number itself or `{ turn }`. @param {any} data */
function turnOf(data) {
  return typeof data === 'number' ? data : num(data?.turn)
}

/** The prompt of a `[SCHEDULE REMINDER]` message (its `reminder_prompt_json` line). @param {string} text */
function reminderPrompt(text) {
  const line = /^reminder_prompt_json: (.+)$/m.exec(text)?.[1]
  if (line === undefined) return undefined
  try {
    const value = JSON.parse(line)
    return typeof value === 'string' ? value : undefined
  } catch {
    return undefined
  }
}

/**
 * Per-turn timing and token figures from a page of Session event records, the rows of the
 * desktop Statistics tab. Turns whose `turn/start` is not in the page are left out, so a page
 * cut inside a turn never reports half of it.
 * @param {ReadonlyArray<any>} records - `{ event: { seq, type, time, data } }` in log order.
 */
export function foldTurns(records) {
  /** @type {Map<number, any>} */
  const rows = new Map()
  /** @type {{ turn: number, step: number, start: number, first?: number } | null} */
  let open = null
  /** @type {Map<string, { turn: number, time: number }>} */
  const calls = new Map()
  /** @type {any} */
  let current = null
  for (const record of records) {
    const event = record?.event
    if (!isObject(event)) continue
    const time = num(event.time) ?? 0
    const data = event.data ?? {}
    switch (event.type) {
      case 'turn/start': {
        const turn = turnOf(data)
        if (turn === undefined) break
        current = {
          turn, seq: num(event.seq) ?? 0, startedAt: time, endedAt: null, prompt: '', steps: 0,
          llmMs: 0, toolMs: 0, toolCalls: 0, ttftMs: 0, ttftSteps: 0, decodeMs: 0, decodeTokens: 0,
          inputTokens: 0, outputTokens: 0, cacheReadTokens: 0, cacheWriteTokens: 0, peakContext: 0,
        }
        rows.set(turn, current)
        break
      }
      case 'user/message': {
        // The event data is the message itself; only what the user (or a scheduled task) sent names the turn.
        const message = data.message ?? data
        const kind = message.source?.kind
        if (current === null || current.prompt !== '' || (kind !== 'user' && kind !== 'schedule')) break
        const text = textOf(message.content).trim()
        if (kind === 'schedule') {
          // Change notices share the kind; only the delivery itself carries a prompt.
          const prompt = reminderPrompt(text)
          if (prompt === undefined) break
          current.scheduled = true
          current.prompt = clip(prompt, 160).text
        } else {
          current.prompt = clip(text, 160).text
        }
        break
      }
      case 'step/start':
        open = { turn: num(data.turn) ?? current?.turn ?? -1, step: num(data.step) ?? -1, start: time }
        break
      case 'assistant/attempt': {
        if (open !== null && open.first === undefined && open.turn === data.turn && open.step === data.step) {
          open.first = firstTokenTime(data.stream)
        }
        break
      }
      case 'assistant/message': {
        const row = rows.get(num(data.turn) ?? -1) ?? current
        const usage = data.usage ?? {}
        if (row !== null && row !== undefined) {
          row.inputTokens += num(usage.inputTokens) ?? 0
          row.outputTokens += num(usage.outputTokens) ?? 0
          row.cacheReadTokens += num(usage.cacheReadTokens) ?? 0
          row.cacheWriteTokens += num(usage.cacheWriteTokens) ?? 0
          row.peakContext = Math.max(row.peakContext, num(usage.inputTokens) ?? 0)
        }
        if (open === null || open.turn !== data.turn || open.step !== data.step || row === null || row === undefined) break
        row.llmMs += Math.max(0, time - open.start)
        const first = open.first ?? firstTokenTime(data.stream)
        if (first !== undefined) {
          row.ttftMs += Math.max(0, first - open.start)
          row.ttftSteps += 1
          if (num(usage.outputTokens) !== undefined) {
            row.decodeMs += Math.max(0, time - first)
            row.decodeTokens += usage.outputTokens
          }
        }
        open = null
        break
      }
      case 'tool/call': {
        const callId = str(data.callId)
        if (callId !== undefined && current !== null) {
          calls.set(callId, { turn: current.turn, time })
          current.toolCalls += 1
        }
        break
      }
      case 'tool/result': {
        const callId = str(data.message?.source?.callId)
        const call = callId === undefined ? undefined : calls.get(callId)
        if (call === undefined) break
        calls.delete(/** @type {string} */ (callId))
        const row = rows.get(call.turn)
        if (row !== undefined) row.toolMs += Math.max(0, time - call.time)
        break
      }
      case 'step/end': {
        const row = rows.get(num(data.turn) ?? -1)
        if (row !== undefined) row.steps += 1
        open = null
        break
      }
      case 'turn/end': {
        const row = rows.get(num(data.turn) ?? turnOf(data) ?? -1) ?? current
        if (row !== null && row !== undefined) row.endedAt = time
        break
      }
      default:
    }
  }
  return [...rows.values()].sort((a, b) => b.turn - a.turn)
}

/**
 * One directory as the phone lists it: folders first, then files, each by name.
 * @param {any} listing - a `WorkspaceDirectoryListing`.
 */
export function directoryItem(listing) {
  const entries = Array.isArray(listing?.entries) ? listing.entries : []
  const rank = (/** @type {any} */ entry) => entry.type === 'directory' ? 0 : entry.type === 'file' ? 1 : 2
  const sorted = entries.filter(entry => str(entry?.name) !== undefined)
    .map(entry => ({
      name: String(entry.name),
      type: entry.type === 'directory' || entry.type === 'file' ? entry.type : 'other',
      ...(num(entry.size) !== undefined ? { size: entry.size } : {}),
    }))
    .sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }))
  return {
    path: String(listing?.path ?? ''),
    entries: sorted.slice(0, MAX_DIRECTORY_ENTRIES),
    truncated: listing?.truncated === true || sorted.length > MAX_DIRECTORY_ENTRIES,
  }
}

/** A path the phone sent, relative to the workspace root: no `..` segments, no NUL. @param {unknown} value */
export function workspacePath(value) {
  if (value === undefined || value === null || value === '') return ''
  if (typeof value !== 'string' || value.includes('\0')) return undefined
  const parts = value.replace(/\\/g, '/').split('/').filter(part => part.length > 0 && part !== '.')
  if (parts.some(part => part === '..')) return undefined
  return parts.join('/')
}
