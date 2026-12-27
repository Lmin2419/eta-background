import { createDesktopSession, recoverWorkspaceAttach, workspaceMainDirectory } from './session-create.js'
// Phone connection handling: request/response ops, Session follows with live
// assistant streaming, global Session list updates, and tool approvals.
// `host` is the narrow slice of DSH services the bridge uses, so tests can fake it.

import { readFile, stat } from 'node:fs/promises'
import { randomUUID } from 'node:crypto'
import { hostname, platform } from 'node:os'
import { posix, win32 } from 'node:path'
import {
  LiveAttempt, clip, inboxItems, sessionRow, textOf, translateEvent, translateRecords,
} from './translate.js'
import {
  LEDGER_TURNS, MAX_SEARCH_MATCHES, breakdownItem, directoryItem, foldTurns, scheduleDelivery, scheduleItem,
  scheduleTarget, scheduleTiming, teamItem, workspacePath,
} from './desk.js'

const MAX_FILES = 8
const MAX_PREVIEW_BYTES = 8 * 1024 * 1024
// Slash commands can run long (a manual /compact summarises the whole history).
const COMMAND_TIMEOUT_MS = 5 * 60_000
const MAX_COMMANDS = 200
const MAX_CHANGED_FILES = 200
const MAX_DIFF_LINES = 3000
const MAX_DIFF_LINE_CHARS = 1000
const MAX_FULL_RESULT_CHARS = 200_000
const MAX_JOB_OUTPUT = 64 * 1024
const MAX_JOBS = 50
const JOBS_PUSH_MS = 200
const GOAL_ACTIONS = new Set(['create', 'edit', 'pause', 'resume', 'complete', 'clear'])
const SCHEDULE_PUSH_MS = 250
const MAX_SCHEDULES = 500
// A workspace file the phone previews as bytes (images, PDF); larger files stay on the computer.
const MAX_FILE_BYTES = 8 * 1024 * 1024
const MAX_FILE_LINES = 2000
const MAX_FILE_TEXT_CHARS = 400_000
// One ledger page reads at most this many messages back from its cursor.
const LEDGER_WINDOW = { maxMessages: 1200, turnWindow: { minMessages: 1, minTurns: LEDGER_TURNS } }

/** @param {string} path */
function mediaTypeOf(path) {
  const ext = path.toLowerCase().split('.').pop()
  return ext === 'png' ? 'image/png' : ext === 'webp' ? 'image/webp' : ext === 'gif' ? 'image/gif' : 'image/jpeg'
}

export const PROTOCOL_VERSION = 1
const DELTA_FLUSH_MS = 30
const BACKPRESSURE_BYTES = 1 << 20
const OP_TIMEOUT_MS = 30_000
const FOLLOW_WINDOW = { maxMessages: 200, turnWindow: { minMessages: 30, minTurns: 2 } }
const OLDER_WINDOW = { maxMessages: 200, turnWindow: { minMessages: 40, minTurns: 2 } }
const APPROVAL_OUTCOMES = new Set(['allowed-once', 'rejected', 'cancelled'])
const MAX_SUBAGENTS = 60
// Subagents can delegate again; a lineage walk stops after this many levels.
const MAX_LINEAGE = 16
const TURN_TEXT_LIMIT = 600
const HEARTBEAT_MIN_MS = 10_000
const HEARTBEAT_MAX_MS = 120_000
const WORKSPACE_PUSH_MS = 150
// How long a request only the phone can answer survives with no phone connected.
const PHONE_GRACE_MS = 5 * 60_000
// After a turn ends, the Agent's running state is read again this much later; a
// Session that is idle by then is announced idle even if its status event was lost.
const STATUS_SETTLE_MS = 400

/** Which process hosts the plugin: the DSH Desktop app (Electron) or a Node `dsh` command. */
export const RUNTIME = typeof process.versions.electron === 'string' ? 'desktop' : 'node'

/**
 * @typedef {object} BridgeHost
 * @property {any} controller - DSH `sessionController` service.
 * @property {any} [fileReferences] - Host path completion for the addressed session.
 * @property {any} [workspaces] - DSH `workspaceRegistry` service.
 * @property {any} [subagents] - DSH `subagents` runtime (optional).
 * @property {any} [userQuestions] - DSH `userQuestions` service (optional).
 * @property {any} [commands] - DSH `commands` runtime (optional): slash commands from the phone.
 * @property {(sessionId: string) => any} [agentOf] - live root Agent of a Session, when one exists.
 * @property {(sessionId: string) => any} [sessionOf] - live Session, when one is loaded.
 * @property {any} [models] - DSH `modelController` service (0.2.3 moved the model catalog there).
 * @property {any} [workspaceChanges] - DSH `workspaceChanges` service (optional): per-turn changed files.
 * @property {any} [actionCards] - DSH `actionCards` service (optional): actions on recommendation cards.
 * @property {any} [schedule] - DSH `schedule` service (optional): Host scheduled tasks.
 * @property {any} [agentTeams] - DSH `agentTeams` service (optional): Agent Teams mode.
 * @property {any} [workspaceFiles] - DSH `workspaceFiles` service (optional): read-only workspace browsing.
 * @property {string | null} [dshVersion] - version of the DSH runtime hosting the plugin, when it can be read.
 * @property {number} [phoneGraceMs] - test override for the phone-only grace period.
 * @property {{ info: Function, warn: Function, error: Function }} logger
 * @property {string} version - bridge package version.
 */

class BridgeError extends Error {
  /** @param {string} code @param {string} message */
  constructor(code, message) {
    super(message)
    this.code = code
  }
}

/** @param {unknown} value @param {string} name */
function requireString(value, name) {
  if (typeof value !== 'string' || value.length === 0) throw new BridgeError('bad-request', `${name} is required`)
  return value
}

/** @param {unknown} error */
function errorPayload(error) {
  if (error instanceof BridgeError) return { code: error.code, message: error.message }
  const code = typeof error?.code === 'string' ? error.code : 'internal'
  const message = error instanceof Error ? error.message : String(error)
  return { code, message }
}

export class Bridge {
  /** @param {BridgeHost} host */
  constructor(host) {
    this.host = host
    /** @type {Set<Client>} */
    this.clients = new Set()
    /** @type {Map<string, any>} */
    this.approvals = new Map()
    /** @type {Map<string, any>} */
    this.questions = new Map()
    /** Last assistant text per Session, reported with the turn's end. @type {Map<string, string>} */
    this.lastText = new Map()
    /** @type {ReturnType<typeof setTimeout> | null} */
    this.workspaceTimer = null
    /** @type {ReturnType<typeof setTimeout> | null} */
    this.scheduleTimer = null
    /** @type {ReturnType<typeof setTimeout> | null} */
    this.graceTimer = null
    /** Follows by Session, fed from the host-wide projection stream. @type {Map<string, Set<Follow>>} */
    this.followers = new Map()
    /** Last running state announced per Session, so a settle check only speaks up on a change. @type {Map<string, boolean>} */
    this.announced = new Map()
    /** Parent Session of each subagent child seen running. @type {Map<string, string>} */
    this.parentOf = new Map()
    /**
     * Per parent Session, the direct subagent children still at work (their own Agent or one
     * of their own children running). A parent whose turn ended while children work in the
     * background is idle to DSH but not done: the desktop keeps their spinners turning.
     * @type {Map<string, Set<string>>}
     */
    this.busyChildren = new Map()
    /** Pending settle checks after a turn end. @type {Set<ReturnType<typeof setTimeout>>} */
    this.settleTimers = new Set()
    /** Host reading records (DSH sessionStatus), shared with the desktop's unread marks. @type {Map<string, any>} */
    this.reading = new Map()
    this.readingReady = false
    this.disposed = false
  }

  /**
   * Follow the host's shared reading records (DSH 0.2.3 `sessionStatus`): the same unread
   * marks the desktop sidebar shows. Restarts after a closed stream until stopped.
   * @param {any} service
   * @returns {() => void} stop
   */
  startReadingFeed(service) {
    if (typeof service?.follow !== 'function') return () => {}
    const abort = new AbortController()
    const run = async () => {
      while (!abort.signal.aborted && !this.disposed) {
        try {
          for await (const frame of service.follow(abort.signal)) {
            if (frame?.type === 'baseline') {
              this.reading.clear()
              for (const state of Array.isArray(frame.items) ? frame.items : []) if (state?.sessionId) this.reading.set(String(state.sessionId), state)
              this.readingReady = true
              if (this.clients.size > 0) this.broadcast({ t: 'reading', baseline: true, items: this.readingItems() })
            } else if (frame?.type === 'changed' && frame.state?.sessionId) {
              this.reading.set(String(frame.state.sessionId), frame.state)
              if (this.clients.size > 0) this.broadcast({ t: 'reading', items: [readingItem(frame.state)] })
            }
          }
        } catch (error) {
          if (abort.signal.aborted) break
          this.host.logger.warn(`dsh-bridge: reading feed: ${error?.message ?? error}`)
        }
        this.readingReady = false
        if (abort.signal.aborted) break
        await new Promise(resolve => setTimeout(resolve, 2000))
      }
    }
    void run()
    return () => {
      abort.abort()
      this.readingReady = false
      this.reading.clear()
    }
  }

  /** @returns {object[] | null} every known reading record, or null before the first baseline */
  readingItems() {
    return this.readingReady ? [...this.reading.values()].map(readingItem) : null
  }

  /**
   * Which optional `sessionController` methods this DSH has. DSH 0.2.2 added
   * `events`, `state` and `observeProjections`; the bridge works without them.
   */
  hostApi() {
    const controller = this.host.controller ?? {}
    return ['control', 'page', 'events', 'state', 'observeProjections', 'projections', 'search']
      .filter(name => typeof controller[name] === 'function')
  }

  /**
   * Follow the host-wide projection stream, the one projection feed every DSH
   * version has. It carries queue, title, usage and stats changes of every live
   * Session; the loop restarts if the stream ends while the bridge is running.
   * @returns {() => void} stop
   */
  startProjectionFeed() {
    const controller = this.host.controller
    if (typeof controller?.control !== 'function') {
      this.host.logger.warn('dsh-bridge: this DSH has no sessionController.control(); queue and title changes will not reach the phone live')
      return () => {}
    }
    const abort = new AbortController()
    const run = async () => {
      let delay = 500
      while (!abort.signal.aborted) {
        try {
          for await (const frame of controller.control(abort.signal)) {
            delay = 500
            if (frame?.type === 'projection') this.onProjectionChanged(String(frame.sessionId), projectionChanges(frame), frame.seq)
          }
        } catch (error) {
          if (!abort.signal.aborted) this.host.logger.warn(`dsh-bridge: projection feed ended: ${error}`)
        }
        if (abort.signal.aborted) return
        await new Promise((resolve) => {
          const timer = setTimeout(resolve, delay)
          timer.unref?.()
          abort.signal.addEventListener('abort', () => { clearTimeout(timer); resolve(undefined) }, { once: true })
        })
        delay = Math.min(delay * 2, 10_000)
      }
    }
    void run()
    return () => abort.abort()
  }

  /**
   * Adopt one authenticated WebSocket connection.
   * @param {import('./ws.js').WsConnection} conn
   */
  attach(conn) {
    const client = new Client(this, conn)
    this.clients.add(client)
    if (this.graceTimer !== null) clearTimeout(this.graceTimer)
    this.graceTimer = null
    conn.on('close', () => {
      this.clients.delete(client)
      client.dispose()
      if (this.clients.size === 0 && !this.disposed) this.startGrace()
    })
    return client
  }

  /**
   * The last phone left. Requests the desktop already declined wait for it to
   * come back; if it does not, they settle the way DSH would have settled them
   * without a phone, so an Agent is never left waiting on nobody.
   */
  startGrace() {
    if (this.graceTimer !== null) clearTimeout(this.graceTimer)
    this.graceTimer = setTimeout(() => {
      this.graceTimer = null
      if (this.clients.size === 0) this.releasePhoneOnly()
    }, this.host.phoneGraceMs ?? PHONE_GRACE_MS)
    this.graceTimer.unref?.()
  }

  releasePhoneOnly() {
    for (const pending of [...this.approvals.values(), ...this.questions.values()]) pending.release()
  }

  /** @param {object} message */
  broadcast(message) {
    const text = JSON.stringify(message)
    for (const client of this.clients) client.conn.sendText(text)
  }

  // ---- Host event hooks -------------------------------------------------

  /** The Host task set changed (`schedule/changed`): phones with the task page open read it again. */
  onScheduleChanged() {
    if (this.clients.size === 0 || this.scheduleTimer !== null) return
    this.scheduleTimer = setTimeout(() => {
      this.scheduleTimer = null
      if (this.clients.size > 0) this.broadcast({ t: 'schedule' })
    }, SCHEDULE_PUSH_MS)
    this.scheduleTimer.unref?.()
  }

  /** @param {any} summary */
  onSessionAdded(summary) {
    if (this.clients.size === 0) return
    try {
      this.broadcast({ t: 'session', session: sessionRow(summary, this.workspaceIndex()) })
    } catch (error) {
      this.host.logger.warn(`dsh-bridge: session row failed: ${error}`)
    }
    // The registry may record the new Session's workspace just after this event.
    this.onWorkspacesChanged()
  }

  /**
   * One Session's projection changes from the host-wide feed. Clients following
   * the Session get every mirrored key; a new title (generated or renamed on the
   * desktop) also goes to every other phone so its Session list stays current.
   * @param {string} sessionId
   * @param {ReadonlyArray<{ key: string, val: unknown }>} changes
   * @param {number} seq
   */
  onProjectionChanged(sessionId, changes, seq) {
    if (changes.length === 0 || this.clients.size === 0) return
    const following = new Set()
    for (const follow of this.followers.get(sessionId) ?? []) {
      following.add(follow.client)
      follow.acceptProjection({ seq, changes })
    }
    const title = changes.find(change => change.key === 'title' && typeof change.val === 'string')
    if (title === undefined || this.isSubagent(sessionId)) return
    const text = JSON.stringify({ t: 'projection', sessionId, seq, title: title.val })
    for (const client of this.clients) if (!following.has(client)) client.conn.sendText(text)
  }

  /** @param {string} sessionId */
  isSubagent(sessionId) {
    try {
      return this.host.sessionOf?.(sessionId)?.header?.origin === 'subagent'
    } catch {
      return false
    }
  }

  /**
   * Whether a Session is running right now: `state()` where DSH has it, else the live Agent.
   * @param {string} sessionId @param {AbortSignal} signal
   */
  async isRunning(sessionId, signal) {
    return (await this.readRunning(sessionId, signal)) === true
  }

  /**
   * Like {@link isRunning}, but `undefined` when the state could not be read, so a failed
   * read never counts as a Session going idle.
   * @param {string} sessionId @param {AbortSignal} signal
   * @returns {Promise<boolean | undefined>}
   */
  async readRunning(sessionId, signal) {
    const controller = this.host.controller
    if (typeof controller.state === 'function') {
      try {
        return (await controller.state({ sessionId }, signal))?.running === true
      } catch {
        return undefined
      }
    }
    try {
      return this.host.agentOf?.(sessionId)?.status === 'running'
    } catch {
      return undefined
    }
  }

  /**
   * Workspaces, their Session membership, and the archive and pin sets, in the
   * desktop sidebar's order.
   */
  workspaceState() {
    const registry = this.host.workspaces
    if (registry === undefined) return { workspaces: [], archived: [], pinned: [] }
    return {
      workspaces: registry.list().map(workspace => ({
        id: String(workspace.id),
        title: workspace.title,
        path: workspaceMainDirectory(registry, workspace),
        sessionIds: [...workspace.sessionIds].map(String),
      })),
      archived: [...(registry.archivedSessionIds ?? [])].map(String),
      pinned: [...(registry.pinnedSessionIds ?? [])].map(String),
    }
  }

  /**
   * The workspace registry changed (workspace created, renamed, reordered or
   * removed; a Session joined one; something was archived or pinned on the
   * desktop). Bursts collapse into one push of the whole, small state.
   */
  onWorkspacesChanged() {
    if (this.disposed || this.clients.size === 0 || this.workspaceTimer !== null) return
    this.workspaceTimer = setTimeout(() => {
      this.workspaceTimer = null
      if (this.clients.size === 0) return
      try {
        this.broadcast({ t: 'workspaces', ...this.workspaceState() })
      } catch (error) {
        this.host.logger.warn(`dsh-bridge: workspace push failed: ${error}`)
      }
    }, WORKSPACE_PUSH_MS)
    this.workspaceTimer.unref?.()
  }

  /** @param {string} sessionId @param {boolean} running */
  onStatus(sessionId, running) {
    const id = String(sessionId)
    // Read the lineage while the child is alive: a disposed child's header may be gone.
    this.parentIdOf(id)
    this.announced.set(id, running === true)
    if (this.clients.size > 0) this.broadcast(this.statusFrame(id))
    this.propagate(id)
  }

  /**
   * The parent Session of a subagent child, remembered once seen.
   * @param {string} sessionId
   * @returns {string | undefined}
   */
  parentIdOf(sessionId) {
    const known = this.parentOf.get(sessionId)
    if (known !== undefined) return known
    try {
      const header = this.host.sessionOf?.(sessionId)?.header
      if (header?.origin !== 'subagent' || header.parentSession == null) return undefined
      const parent = String(header.parentSession)
      if (parent === sessionId) return undefined
      this.parentOf.set(sessionId, parent)
      return parent
    } catch {
      return undefined
    }
  }

  /** How many direct subagent children of a Session are at work. @param {string} sessionId */
  subagentsRunning(sessionId) {
    return this.busyChildren.get(sessionId)?.size ?? 0
  }

  /** Whether a Session or a subagent below it is running. @param {string} sessionId */
  busy(sessionId) {
    return this.announced.get(sessionId) === true || this.subagentsRunning(sessionId) > 0
  }

  /**
   * One Session's status push. `running` stays the Session's own Agent (the phone's
   * composer and stop button follow it); `subagentsRunning` counts children still at work.
   * @param {string} sessionId
   */
  statusFrame(sessionId) {
    const subagents = this.subagentsRunning(sessionId)
    return { t: 'status', sessionId, running: this.announced.get(sessionId) === true, ...(subagents > 0 ? { subagentsRunning: subagents } : {}) }
  }

  /**
   * A child's own state changed: carry it into its parent's count of children at work,
   * and further up while a whole branch starts or stops. A parent whose count changed is
   * announced again with its own `running` unchanged.
   * @param {string} childId
   */
  propagate(childId) {
    let child = childId
    for (let depth = 0; depth < MAX_LINEAGE; depth++) {
      const parent = this.parentIdOf(child)
      if (parent === undefined) return
      const wasBusy = this.busy(parent)
      const working = this.busyChildren.get(parent) ?? new Set()
      const before = working.size
      if (this.busy(child)) working.add(child)
      else working.delete(child)
      if (working.size > 0) this.busyChildren.set(parent, working)
      else this.busyChildren.delete(parent)
      if (working.size === before) return
      if (this.clients.size > 0 && !this.disposed) this.broadcast(this.statusFrame(parent))
      if (wasBusy === this.busy(parent)) return
      child = parent
    }
  }

  /**
   * Children of one Session at work right now. Each child in the parent's subagent catalog
   * is read fresh and the bridge's own record is corrected both ways: a bridge started after
   * the children did never saw them start, and a lost idle event must not keep a parent
   * spinning forever.
   * @param {string} sessionId
   * @param {unknown} catalog - the parent's `subagentCatalog` projection, when at hand
   * @param {AbortSignal} signal
   */
  async countRunningSubagents(sessionId, catalog, signal) {
    const entries = Array.isArray(catalog) ? catalog.slice(0, MAX_SUBAGENTS) : []
    const reads = await Promise.all(entries.map(async (entry) => {
      if (entry === null || typeof entry !== 'object' || entry.id == null || entry.mode === 'external') return null
      const id = String(entry.id)
      if (id === sessionId) return null
      return { id, running: await this.readRunning(id, signal) }
    }))
    for (const read of reads) {
      if (read === null) continue
      if (!this.parentOf.has(read.id)) this.parentOf.set(read.id, sessionId)
      if (read.running === undefined || this.announced.get(read.id) === read.running) continue
      this.announced.set(read.id, read.running)
      this.propagate(read.id)
    }
    return this.subagentsRunning(sessionId)
  }

  /**
   * Session list rows: DSH lists subagent children with their parent and their own running
   * state. The bridge's record follows the list (both ways, as in
   * {@link countRunningSubagents}), and each parent row says how many children are at work.
   * A branch (`sessions.fork`, the desktop's 分支) also names the Session it came from, but
   * it is a conversation of its own: its work never keeps the Sessions above it busy.
   * @param {Array<{ id: string, running: boolean, parentId?: string, subagent?: boolean, subagentsRunning?: number }>} rows
   */
  markRunningSubagents(rows) {
    for (const row of rows) {
      if (row.subagent !== true || row.parentId === undefined || row.parentId === row.id) continue
      if (!this.parentOf.has(row.id)) this.parentOf.set(row.id, row.parentId)
      if (this.announced.get(row.id) === row.running) continue
      this.announced.set(row.id, row.running)
      this.propagate(row.id)
    }
    for (const row of rows) {
      const working = this.subagentsRunning(row.id)
      if (working > 0) row.subagentsRunning = working
    }
  }

  /**
   * A turn ended. Read the Agent's state again shortly after and announce an
   * idle Session as idle, unless that was already the last word: a status event
   * dropped anywhere between DSH and the phone must not leave a finished task
   * showing as running.
   * @param {string} sessionId
   */
  settleStatus(sessionId) {
    if (this.disposed) return
    const timer = setTimeout(async () => {
      this.settleTimers.delete(timer)
      if (this.disposed || this.clients.size === 0) return
      const running = await this.isRunning(sessionId, AbortSignal.timeout(OP_TIMEOUT_MS))
      if (running || this.disposed) return
      if (this.announced.get(sessionId) === false) return
      this.announced.set(sessionId, false)
      this.broadcast(this.statusFrame(sessionId))
      this.propagate(sessionId)
    }, STATUS_SETTLE_MS)
    timer.unref?.()
    this.settleTimers.add(timer)
  }

  /**
   * DSH disposed a Session (deleted, or a subagent child that finished). A
   * disposed Session runs nothing, and its Agent never reports going idle.
   * @param {string} sessionId
   */
  onSessionRemoved(sessionId) {
    const id = String(sessionId)
    this.parentIdOf(id)
    this.announced.delete(id)
    this.busyChildren.delete(id)
    this.lastText.delete(id)
    // A finished child leaves its parent's count of children at work.
    this.propagate(id)
    this.parentOf.delete(id)
    for (const [child, parent] of this.parentOf) if (parent === id) this.parentOf.delete(child)
    if (this.clients.size === 0) return
    this.broadcast({ t: 'status', sessionId: id, running: false })
    this.broadcast({ t: 'session-removed', sessionId: id })
  }

  /** @param {string} sessionId @param {number} updatedAt */
  onActivity(sessionId, updatedAt) {
    if (this.clients.size > 0) this.broadcast({ t: 'activity', sessionId: String(sessionId), updatedAt })
  }

  /** Relay tunnel state changed (frpc connected, failed, restarted). */
  onTunnelChanged(state) {
    if (this.clients.size > 0) this.broadcast({ t: 'tunnel', ...state })
  }

  /** @param {string} sessionId @param {string} message */
  onSessionError(sessionId, message) {
    if (this.clients.size > 0) this.broadcast({ t: 'error', sessionId: String(sessionId), message })
  }

  /**
   * Global `session/event` hook: remembers each ordinary Session's latest
   * assistant text and announces every finished turn, so the phone can remind
   * the user without following the Session.
   * @param {any} session
   * @param {any} event
   */
  onSessionEvent(session, event) {
    const sessionId = String(session?.id ?? session?.header?.id ?? '')
    if (sessionId.length === 0) return
    if (event?.type === 'turn/end') this.settleStatus(sessionId)
    if (session?.header?.origin === 'subagent') return
    if (event?.type === 'assistant/message') {
      const text = textOf(event.data?.message?.content).trim()
      if (text.length > 0) this.lastText.set(sessionId, text)
      return
    }
    if (event?.type === 'turn/start') {
      this.lastText.delete(sessionId)
      return
    }
    if (event?.type !== 'turn/end') return
    const text = this.lastText.get(sessionId) ?? ''
    this.lastText.delete(sessionId)
    if (this.clients.size === 0) return
    const end = translateEvent(event)
    if (end === null || end.k !== 'turn_end') return
    // A turn that left subagents working in the background is not the end of the task:
    // the parent takes their results in a later turn. The phone holds its "done" reminder.
    const subagents = this.subagentsRunning(sessionId)
    this.broadcast({
      t: 'turn',
      sessionId,
      ...(subagents > 0 ? { subagentsRunning: subagents } : {}),
      turn: end.turn,
      reason: end.reason,
      ...(typeof end.message === 'string' ? { message: clip(end.message, TURN_TEXT_LIMIT).text } : {}),
      text: text.length > TURN_TEXT_LIMIT ? text.slice(-TURN_TEXT_LIMIT) : text,
      time: end.time,
    })
  }

  /**
   * `approval/request` waterfall listener. The request goes to the phone and to
   * the next answerer (the desktop UI) at the same time; the first answer wins
   * and the other side's prompt is withdrawn. It is tracked even while no phone
   * is connected, so a phone that connects later can still answer it.
   * @param {any} request
   * @param {() => Promise<string>} next
   * @returns {Promise<string>}
   */
  async requestApproval(request, next) {
    const sessionId = String(request.agent?.session?.id ?? request.agent?.id ?? '')
    const id = randomUUID()
    const entry = {
      id,
      sessionId,
      toolName: String(request.toolName ?? ''),
      ...(request.callId === undefined ? {} : { callId: String(request.callId) }),
      ...(request.reason === undefined ? {} : { reason: String(request.reason) }),
      ...(request.displayReason === undefined ? {} : { displayReason: request.displayReason }),
      createdAt: Date.now(),
    }
    // DSH answers 'unavailable' when no desktop UI can ask (window closed, headless):
    // with a phone connected that is the phone's question to answer, not a refusal.
    const race = this.raceWithDesktop(request, next, 'cancelled', () => true, value => value === 'unavailable')
    this.approvals.set(id, { entry, resolve: race.answer, release: race.release })
    this.broadcast({ t: 'approval', approval: entry })
    let outcome = 'cancelled'
    try {
      outcome = await race.result
      return outcome
    } finally {
      this.finishApproval(id, outcome)
    }
  }

  /**
   * Run one interaction against both the phone and the downstream answerer.
   * The downstream gets a signal this bridge aborts when the phone answers
   * first. A downstream failure falls back to the phone while one is connected
   * and is rethrown otherwise, so DSH behaves as without the bridge.
   * @template T
   * @param {any} request - waterfall payload; its `signal` is replaced.
   * @param {() => Promise<T>} next - downstream answerer.
   * @param {T} cancelled - value the phone side settles with when the request is aborted.
   * @param {(error: unknown) => boolean} [fallBack] - whether a downstream failure may wait for the phone.
   * @param {(value: T) => boolean} [declined] - whether a downstream value means "nobody there to ask".
   * @returns {{ answer: (value: T) => void, result: Promise<T>, release: () => void }}
   *   `release` settles a request that is waiting on the phone alone with the desktop's own outcome.
   */
  raceWithDesktop(request, next, cancelled, fallBack = () => true, declined = () => false) {
    /** @type {(value: T) => void} */
    let answer = () => {}
    /** @type {(error: unknown) => void} */
    let fail = () => {}
    const phone = new Promise((resolve, reject) => { answer = resolve; fail = reject })
    /** The desktop's outcome once it declined and only the phone can still answer. @type {{ value: T } | { error: unknown } | null} */
    let declinedWith = null
    const original = request.signal
    const onAbort = () => {
      if (cancelled === undefined) fail(original?.reason ?? new Error('aborted'))
      else answer(cancelled)
    }
    original?.addEventListener?.('abort', onAbort, { once: true })
    if (original?.aborted) onAbort()

    const withdraw = new AbortController()
    try {
      const combined = original === undefined ? withdraw.signal : AbortSignal.any([original, withdraw.signal])
      Object.defineProperty(request, 'signal', { value: combined, configurable: true, enumerable: true, writable: true })
    } catch {
      // Frozen request: the desktop still answers, its prompt just cannot be withdrawn.
    }
    const downstream = Promise.resolve().then(() => next())
    downstream.catch(() => {})
    const result = (
      Promise.race([
        phone.then(value => ({ from: 'phone', value }), error => ({ from: 'phone', error })),
        downstream.then(value => ({ from: 'desktop', value }), error => ({ from: 'desktop', error })),
      ]).then((winner) => {
        const phoneCanAnswer = !this.disposed && this.clients.size > 0
        if (winner.from === 'desktop' && 'error' in winner) {
          if (!phoneCanAnswer || !fallBack(winner.error)) throw winner.error
          declinedWith = { error: winner.error }
          return phone
        }
        if ('error' in winner) throw winner.error
        if (winner.from === 'desktop' && phoneCanAnswer && declined(winner.value)) {
          declinedWith = { value: winner.value }
          return phone
        }
        return winner.value
      })
    ).finally(() => {
      original?.removeEventListener?.('abort', onAbort)
      withdraw.abort(new Error('dsh-bridge: answered elsewhere'))
    })
    const release = () => {
      if (declinedWith === null) return
      if ('error' in declinedWith) fail(declinedWith.error)
      else answer(declinedWith.value)
    }
    return { answer, result, release }
  }

  /**
   * `user-questions/request` waterfall listener: `ask_user_question` calls,
   * plan reviews and question-shaped approvals reach the phone the same way
   * approvals do. Only a missing desktop answerer (`NO_PROVIDER`) waits for the
   * phone; a desktop countdown that ends (`ASK_TIMED_OUT`) is passed through so
   * DSH turns the call into a continued question.
   * @param {any} request
   * @param {() => Promise<any>} next
   */
  async requestQuestion(request, next) {
    const sessionId = String(request.agent?.session?.id ?? request.agent?.id ?? '')
    const id = randomUUID()
    const entry = {
      id,
      sessionId,
      ...(request.wait?.callId === undefined ? {} : { callId: String(request.wait.callId) }),
      timed: request.wait?.timed === true,
      questions: questionItems(request.questions),
      createdAt: Date.now(),
    }
    const race = this.raceWithDesktop(request, next, undefined, error => error?.code === 'NO_PROVIDER')
    this.questions.set(id, { entry, resolve: race.answer, release: race.release })
    this.broadcast({ t: 'question', question: entry })
    let outcome = 'cancelled'
    try {
      const answer = await race.result
      outcome = 'answered'
      return answer
    } catch (error) {
      if (error?.code === 'ASK_TIMED_OUT') outcome = 'timeout'
      throw error
    } finally {
      this.finishQuestion(id, outcome)
    }
  }

  /** @param {string} id @param {any} answers */
  answerQuestion(id, answers) {
    const pending = this.questions.get(id)
    if (pending === undefined) return false
    pending.resolve({ answers: answerItems(answers, pending.entry.questions) })
    return true
  }

  /** @param {string} id @param {string} outcome */
  finishQuestion(id, outcome) {
    if (!this.questions.delete(id)) return
    this.broadcast({ t: 'question-done', questionId: id, outcome })
  }

  pendingQuestions() {
    return [...this.questions.values()].map(pending => pending.entry)
  }

  /** @param {string} id @param {string} outcome */
  answerApproval(id, outcome) {
    if (!APPROVAL_OUTCOMES.has(outcome)) throw new BridgeError('bad-request', 'invalid approval outcome')
    const pending = this.approvals.get(id)
    if (pending === undefined) return false
    pending.resolve(outcome)
    return true
  }

  /** @param {string} id @param {string} outcome */
  finishApproval(id, outcome) {
    if (!this.approvals.delete(id)) return
    this.broadcast({ t: 'approval-done', approvalId: id, outcome })
  }

  pendingApprovals() {
    return [...this.approvals.values()].map(pending => pending.entry)
  }

  // ---- Helpers ----------------------------------------------------------

  workspaceIndex() {
    const index = new Map()
    const registry = this.host.workspaces
    if (registry === undefined) return index
    for (const workspace of registry.list()) {
      for (const sessionId of workspace.sessionIds) index.set(String(sessionId), { id: String(workspace.id), title: workspace.title })
    }
    return index
  }

  dispose() {
    this.disposed = true
    if (this.workspaceTimer !== null) clearTimeout(this.workspaceTimer)
    this.workspaceTimer = null
    if (this.graceTimer !== null) clearTimeout(this.graceTimer)
    this.graceTimer = null
    for (const timer of this.settleTimers) clearTimeout(timer)
    this.settleTimers.clear()
    for (const client of this.clients) client.conn.close(1001, 'bridge stopping')
    this.clients.clear()
    // Turning the plugin off must not answer for the user: a request the desktop is
    // still showing stays with the desktop, and one only the phone could answer
    // settles the way DSH would have settled it without a phone.
    this.releasePhoneOnly()
  }
}

class Client {
  /**
   * @param {Bridge} bridge
   * @param {import('./ws.js').WsConnection} conn
   */
  constructor(bridge, conn) {
    this.bridge = bridge
    this.conn = conn
    this.lifetime = new AbortController()
    /** @type {Map<string, Follow>} */
    this.follows = new Map()
    conn.on('message', text => { void this.onMessage(text) })
  }

  get host() {
    return this.bridge.host
  }

  /** @param {object} message */
  send(message) {
    this.conn.sendText(JSON.stringify(message))
  }

  dispose() {
    this.lifetime.abort()
    for (const follow of this.follows.values()) follow.stop()
    this.follows.clear()
  }

  opSignal() {
    return AbortSignal.any([this.lifetime.signal, AbortSignal.timeout(OP_TIMEOUT_MS)])
  }

  /** @param {string} text */
  async onMessage(text) {
    let message
    try {
      message = JSON.parse(text)
    } catch {
      this.send({ t: 'res', id: null, ok: false, error: { code: 'bad-json', message: 'invalid JSON' } })
      return
    }
    const id = message?.id ?? null
    try {
      const data = await this.dispatch(message)
      this.send({ t: 'res', id, ok: true, data: data ?? null })
    } catch (error) {
      if (!(error instanceof BridgeError)) this.host.logger.warn(`dsh-bridge: op ${message?.op} failed: ${error?.stack ?? error}`)
      this.send({ t: 'res', id, ok: false, error: errorPayload(error) })
    }
  }

  /** @param {any} m */
  async dispatch(m) {
    const controller = this.host.controller
    switch (m?.op) {
      case 'ping':
        return { now: Date.now() }
      case 'hello':
        return {
          server: 'dsh-bridge',
          protocol: PROTOCOL_VERSION,
          version: this.host.version,
          host: hostname(),
          platform: platform(),
          runtime: RUNTIME,
          dsh: { version: this.host.dshVersion ?? null, api: this.bridge.hostApi() },
          approvals: this.bridge.pendingApprovals(),
          questions: this.bridge.pendingQuestions(),
          features: ['archive', 'pin', 'questions', 'turns', 'heartbeat', 'titles', 'workspaces', 'queue-by-request', 'image-preview', 'files', 'tunnel',
            ...(typeof controller.fork === 'function' ? ['fork'] : []), 'retry', 'snapshot-running', 'subagents-running', 'session-removed', 'workflow-run',
            ...(typeof this.host.fileReferences?.list === 'function' ? ['file-references'] : []),
            ...(this.host.commands === undefined ? [] : ['commands']),
            'tool-meta', 'tool-result',
            ...(typeof this.host.workspaceChanges?.summary === 'function' ? ['changes'] : []),
            ...(typeof this.host.actionCards?.act === 'function' ? ['action-cards'] : []),
            ...(typeof this.host.permissionPresets?.catalog === 'function' ? ['permissions'] : []),
            ...(typeof this.host.goals?.get === 'function' ? ['goal'] : []),
            ...(typeof this.host.jobs?.list === 'function' ? ['jobs'] : []),
            ...(typeof this.host.agentPresets?.remoteExportList === 'function' ? ['presets'] : []),
            ...(this.host.commands === undefined ? [] : ['plan']),
            ...(typeof this.host.sessionStatus?.mark === 'function' ? ['reading'] : []),
            ...(typeof this.host.schedule?.catalog === 'function' ? ['schedule'] : []),
            // DSH 0.2.1: reminders bound to one Session (no run-now, pause or new-Session target).
            ...(legacySchedule(this.host.schedule) ? ['schedule-reminders'] : []),
            ...(typeof this.host.agentTeams?.setEnabled === 'function' ? ['team'] : []),
            ...(this.canBrowse() ? ['browse'] : []),
            ...(typeof controller.events === 'function' || typeof controller.page === 'function' ? ['ledger'] : []),
            'context-breakdown'],
          tunnel: this.host.tunnel?.() ?? null,
          reading: this.bridge.readingItems(),
        }
      case 'reading.mark':
        return this.markReading(m)
      case 'client.heartbeat': {
        const interval = Number(m.intervalMs)
        if (!Number.isFinite(interval)) throw new BridgeError('bad-request', 'intervalMs is required')
        this.conn.heartbeatMs = Math.min(HEARTBEAT_MAX_MS, Math.max(HEARTBEAT_MIN_MS, Math.round(interval)))
        return { intervalMs: this.conn.heartbeatMs }
      }
      case 'sessions.list':
        return this.listSessions()
      case 'sessions.search': {
        const result = await controller.search({ query: requireString(m.query, 'query') }, this.opSignal())
        return { items: result.items.map(item => ({ sessionId: String(item.sessionId), snippet: item.snippet })), hasMore: result.hasMore }
      }
      case 'sessions.create':
        return createDesktopSession(controller, m, this.host.workspaces)
      case 'sessions.prompt':
        return this.prompt(m)
      case 'sessions.fork':
        return this.fork(m)
      case 'sessions.retry':
        return this.retry(m)
      case 'files.complete':
        return this.completeFiles(requireString(m.sessionId, 'sessionId'), m.query)
      case 'commands.list':
        return this.listCommands(requireString(m.sessionId, 'sessionId'))
      case 'commands.run':
        return this.runCommand(requireString(m.sessionId, 'sessionId'), requireString(m.line, 'line'))
      case 'attachments.image':
        return this.attachmentImage(m)
      case 'sessions.cancel':
        await controller.cancel({ sessionId: requireString(m.sessionId, 'sessionId') })
        return { accepted: true }
      case 'sessions.rename':
        return controller.rename({ sessionId: requireString(m.sessionId, 'sessionId'), title: requireString(m.title, 'title') })
      case 'sessions.queue': {
        const sessionId = requireString(m.sessionId, 'sessionId')
        const action = queueAction(m.action)
        // The phone can act on a message it just sent before it learns the queue item's id.
        const itemId = typeof m.itemId === 'string' && m.itemId.length > 0
          ? m.itemId
          : await this.queueItemOf(sessionId, requireString(m.requestId, 'itemId or requestId'))
        if (itemId === undefined) throw new BridgeError('not-queued', 'the message is no longer waiting in the queue')
        try {
          await controller.updateQueue({ sessionId, itemId, action })
        } catch (error) {
          if (String(error?.code ?? '').includes('queue-item-not-found')) {
            throw new BridgeError('not-queued', 'the message is no longer waiting in the queue')
          }
          throw error
        }
        return { accepted: true, itemId }
      }
      case 'sessions.follow':
        this.follow(requireString(m.sessionId, 'sessionId'), typeof m.afterSeq === 'number' ? m.afterSeq : undefined, addressOf(m))
        return { following: true }
      case 'sessions.unfollow': {
        const sessionId = requireString(m.sessionId, 'sessionId')
        this.follows.get(sessionId)?.stop()
        this.follows.delete(sessionId)
        return { following: false }
      }
      case 'sessions.older': {
        const sessionId = requireString(m.sessionId, 'sessionId')
        if (typeof m.beforeSeq !== 'number') throw new BridgeError('bad-request', 'beforeSeq is required')
        const request = { address: addressOf(m), beforeSeq: m.beforeSeq, ...OLDER_WINDOW }
        // DSH 0.2.2 pages with `events`; earlier versions with `page`, which needs the
        // log cut of the follow's opening snapshot.
        const page = typeof controller.events === 'function'
          ? await controller.events(request, this.opSignal())
          : await controller.page({ ...request, throughSeq: this.follows.get(sessionId)?.openingCursor ?? m.beforeSeq }, this.opSignal())
        // firstSeq：这一页最早一条原始记录（含不推送给手机的上下文事件）。手机拿它当下一页的 beforeSeq，
        // 一页里全是隐藏事件时也能继续往前翻，不会原地打转。
        return { items: translateRecords(page.records), hasMore: page.hasMore === true, cursor: page.cursor ?? null,
          firstSeq: firstRecordSeq(page.records) }
      }
      case 'models.list':
        return modelCatalog(await this.readModelCatalog())
      case 'sessions.selectModel': {
        const request = {
          sessionId: requireString(m.sessionId, 'sessionId'),
          provider: requireString(m.provider, 'provider'),
          model: requireString(m.model, 'model'),
          ...(typeof m.reasoningEffort === 'string' ? { reasoningEffort: m.reasoningEffort } : {}),
        }
        const result = await controller.selectModel(request)
        return { selected: result.selected }
      }
      case 'sessions.subagents':
        return this.subagentDirectory(requireString(m.sessionId, 'sessionId'))
      case 'subagents.prompt': {
        const runtime = this.host.subagents
        if (runtime === undefined) throw new BridgeError('unavailable', 'subagents are not available in this DSH profile')
        const content = []
        if (typeof m.text === 'string' && m.text.trim().length > 0) content.push({ type: 'text', text: m.text })
        const request = {
          requestId: typeof m.requestId === 'string' && m.requestId.length > 0 ? m.requestId : randomUUID(),
          childSessionId: requireString(m.childSessionId, 'childSessionId'),
          delivery: m.mode === 'steer' ? 'steer' : 'queue',
          content,
          ...(typeof m.timeZone === 'string' ? { clientTimeZone: m.timeZone } : {}),
        }
        await runtime.prompt(request, this.opSignal())
        return { accepted: true, requestId: request.requestId }
      }
      case 'subagents.interrupt': {
        const runtime = this.host.subagents
        if (runtime === undefined) throw new BridgeError('unavailable', 'subagents are not available in this DSH profile')
        return runtime.interruptByUser(requireString(m.childSessionId, 'childSessionId'))
      }
      case 'sessions.archive':
      case 'sessions.unarchive':
      case 'sessions.pin':
      case 'sessions.unpin':
        return this.updateSessionFlag(m.op, requireString(m.sessionId, 'sessionId'))
      case 'question.answer': {
        const accepted = this.bridge.answerQuestion(requireString(m.questionId, 'questionId'), m.answers)
        return { accepted }
      }
      case 'question.reply':
        return this.replyToQuestion(requireString(m.sessionId, 'sessionId'), requireString(m.callId, 'callId'), m.answers)
      case 'approval.answer':
        return { accepted: this.bridge.answerApproval(requireString(m.approvalId, 'approvalId'), requireString(m.outcome, 'outcome')) }
      case 'changes.summary':
        return this.changesSummary(requireString(m.sessionId, 'sessionId'), requireSeq(m.seq))
      case 'changes.diff':
        return this.changesDiff(requireString(m.sessionId, 'sessionId'), requireSeq(m.seq), requireSeq(m.index, 'index'))
      case 'tools.result':
        return this.toolResult(m)
      case 'actionCards.act':
        return this.actOnCard(requireString(m.sessionId, 'sessionId'), requireString(m.cardId, 'cardId'), requireString(m.verb, 'verb'))
      case 'permissions.catalog':
        return this.permissionCatalog()
      case 'permissions.set':
        return this.setPermission(requireString(m.sessionId, 'sessionId'), requireString(m.preset, 'preset'))
      case 'plan.set':
        return this.runCommand(requireString(m.sessionId, 'sessionId'), m.active === true ? '/plan' : '/plan off')
      case 'goal.act':
        return this.actOnGoal(requireString(m.sessionId, 'sessionId'), requireString(m.action, 'action'), m.objective)
      case 'jobs.list':
        return { jobs: this.jobRows(requireString(m.sessionId, 'sessionId')) }
      case 'jobs.output':
        return this.jobOutput(requireString(m.sessionId, 'sessionId'), requireString(m.jobId, 'jobId'), m.from)
      case 'jobs.kill':
        return this.killJob(requireString(m.sessionId, 'sessionId'), requireString(m.jobId, 'jobId'))
      case 'presets.list':
        return this.presetRoster()
      case 'schedule.list':
        return this.scheduleList()
      case 'schedule.history':
        return this.scheduleHistory(requireString(m.scheduleId, 'scheduleId'), m.before)
      case 'schedule.run':
        return this.scheduleRun(requireString(m.scheduleId, 'scheduleId'))
      case 'schedule.create':
        return this.scheduleCreate(m)
      case 'schedule.edit':
        return this.scheduleEdit(m)
      case 'schedule.delete':
        return this.scheduleDelete(requireString(m.scheduleId, 'scheduleId'), m.expectedUpdatedAt)
      case 'team.set':
        return this.setTeam(requireString(m.sessionId, 'sessionId'), m.enabled === true)
      case 'stats.turns':
        return this.ledger(m)
      case 'workspace.list':
        return this.listDirectory(requireString(m.sessionId, 'sessionId'), m.path)
      case 'workspace.read':
        return this.readWorkspaceText(requireString(m.sessionId, 'sessionId'), m.path, m.offset)
      case 'workspace.bytes':
        return this.readWorkspaceBytes(requireString(m.sessionId, 'sessionId'), m.path)
      case 'workspace.search':
        return this.searchWorkspace(requireString(m.sessionId, 'sessionId'), requireString(m.query, 'query'))
      default:
        throw new BridgeError('unknown-op', `unknown op ${JSON.stringify(m?.op)}`)
    }
  }

  /**
   * The routable model catalog: `sessionController.modelCatalog()` up to DSH
   * 0.2.2, `modelController.catalog()` from 0.2.3.
   */
  async readModelCatalog() {
    const controller = this.host.controller
    if (typeof controller.modelCatalog === 'function') return controller.modelCatalog()
    const models = this.host.models
    if (typeof models?.catalog === 'function') return models.catalog()
    throw new BridgeError('unavailable', 'this DSH does not expose its model catalog')
  }

  async listSessions() {
    const { items } = await this.host.controller.list({}, this.opSignal())
    const registry = this.host.workspaces
    const archived = new Set((registry?.archivedSessionIds ?? []).map(String))
    const pinned = new Set((registry?.pinnedSessionIds ?? []).map(String))
    const index = this.bridge.workspaceIndex()
    const sessions = []
    for (const summary of items) {
      const id = String(summary.sessionId)
      const row = sessionRow(summary, index)
      if (archived.has(id)) row.archived = true
      else if (pinned.has(id)) row.pinned = true
      sessions.push(row)
    }
    this.bridge.markRunningSubagents(sessions)
    const workspaces = registry === undefined ? [] : registry.list().map(workspace => ({
      id: String(workspace.id),
      title: workspace.title,
      path: workspaceMainDirectory(registry, workspace),
    }))
    return { sessions, workspaces }
  }

  /**
   * Archive, unarchive, pin or unpin through the workspace registry, the same
   * registry-global sets the desktop sidebar uses.
   * @param {string} op
   * @param {string} sessionId
   */
  async updateSessionFlag(op, sessionId) {
    const registry = this.host.workspaces
    if (registry === undefined) throw new BridgeError('unavailable', 'the workspace registry is not available')
    try {
      if (op === 'sessions.archive') await registry.archiveSession(sessionId)
      else if (op === 'sessions.unarchive') await registry.unarchiveSession(sessionId)
      else if (op === 'sessions.pin') await registry.pinSession(sessionId)
      else await registry.unpinSession(sessionId)
    } catch (error) {
      const name = error?.constructor?.name ?? ''
      if (name === 'WorkspaceActiveSessionError') throw new BridgeError('busy', 'the session is still running')
      if (name === 'WorkspaceUnknownSessionError') throw new BridgeError('not-found', 'the session no longer exists')
      if (name === 'WorkspaceArchivedSessionPinError') throw new BridgeError('archived', 'an archived session cannot be pinned')
      throw error
    }
    const archived = (registry.archivedSessionIds ?? []).map(String).includes(sessionId)
    const pinned = !archived && (registry.pinnedSessionIds ?? []).map(String).includes(sessionId)
    this.bridge.broadcast({ t: 'session-flags', sessionId, archived, pinned })
    return { archived, pinned }
  }

  /**
   * Answer a continued question (its foreground wait already ended): DSH steers
   * the answer into the live root agent as a reply message.
   * @param {string} sessionId @param {string} callId @param {any} answers
   */
  async replyToQuestion(sessionId, callId, answers) {
    const service = this.host.userQuestions
    if (service === undefined) throw new BridgeError('unavailable', 'questions are not available in this DSH profile')
    const agent = this.host.agentOf?.(sessionId)
    if (agent === undefined || agent === null) throw new BridgeError('not-live', 'the session is not active; answer it on the computer')
    const projections = await this.host.controller.projections({ sessionId }, this.opSignal())
    const active = projections?.values?.userQuestions?.active ?? []
    const question = active.find(item => String(item.callId) === callId)
    if (question === undefined) return { accepted: false }
    const accepted = service.answer(agent, callId, { answers: answerItems(answers, questionItems(question.questions)) })
    return { accepted: accepted === true }
  }

  /**
   * Find the queued message a phone request created, by the request id DSH
   * records on the message.
   * @param {string} sessionId @param {string} requestId
   * @returns {Promise<string | undefined>}
   */
  async queueItemOf(sessionId, requestId) {
    const projections = await this.host.controller.projections({ sessionId }, this.opSignal())
    return inboxItems(projections?.values?.inbox).find(item => item.rpcId === requestId)?.id
  }

  /**
   * Bytes of one stored image attachment, for the phone's message preview.
   * @param {any} m
   */
  /**
   * Mark a Session read or unread in the host's shared reading records, like the desktop
   * sidebar. `acknowledge` advances the read position without clearing a manual unread mark
   * (the phone has the Session open); `read` also clears it (the phone opened the Session).
   * @param {any} m
   */
  async markReading(m) {
    const service = this.host.sessionStatus
    if (typeof service?.mark !== 'function') throw new BridgeError('unsupported', 'shared reading state is not available on this DSH')
    const sessionId = requireString(m.sessionId, 'sessionId')
    const action = m.action === 'unread' || m.action === 'acknowledge' ? m.action : 'read'
    const known = Number(this.bridge.reading.get(sessionId)?.completedTurn ?? 0)
    const throughTurn = Number.isInteger(m.throughTurn) && m.throughTurn >= 0 ? m.throughTurn : known
    try {
      await service.mark(sessionId, action === 'unread' ? { type: 'unread' } : { type: action, throughTurn })
    } catch (error) {
      const code = error?.code ?? error?.name
      throw new BridgeError(String(code).includes('not-found') ? 'not-found' : 'refused', errorText(error))
    }
    return { ok: true }
  }

  async attachmentImage(m) {
    const ref = m.ref
    if (!ref || typeof ref !== 'object' || typeof ref.attachmentId !== 'string') throw new BridgeError('bad-request', 'ref is required')
    const attachments = this.host.attachments
    if (!attachments || typeof attachments.imageHostPath !== 'function') throw new BridgeError('unsupported', 'image previews are not available on this DSH')
    let path
    try { path = attachments.imageHostPath(ref) } catch (error) { throw new BridgeError('not-found', String(error?.message ?? error)) }
    if (typeof path !== 'string' || path.length === 0) throw new BridgeError('unsupported', 'image previews are not available on this DSH')
    const info = await stat(path).catch(() => { throw new BridgeError('not-found', 'image file is gone') })
    if (info.size > MAX_PREVIEW_BYTES) throw new BridgeError('too-large', 'image is too large to preview')
    const data = (await readFile(path)).toString('base64')
    return { mediaType: typeof ref.mediaType === 'string' ? ref.mediaType : mediaTypeOf(path), data }
  }

  /**
   * Branch a Session the way the desktop's branch button does: an exact event
   * cut (`atSeq`, inclusive; omitted = the latest completed turn), the child
   * titled "<title> (n)", and the source's model kept so the branch answers
   * with the same model.
   * @param {any} m
   */
  async fork(m) {
    const controller = this.host.controller
    if (typeof controller.fork !== 'function') throw new BridgeError('unsupported', 'this DSH cannot branch sessions')
    const sessionId = requireString(m.sessionId, 'sessionId')
    const request = { sessionId }
    if (m.atSeq !== undefined) {
      if (!Number.isSafeInteger(m.atSeq) || m.atSeq < 0) throw new BridgeError('bad-request', 'atSeq must be a non-negative integer')
      request.atSeq = m.atSeq
    }
    let created
    try {
      created = await controller.fork(request)
    } catch (error) {
      const recovered = await recoverWorkspaceAttach(error, this.host.workspaces)
      if (recovered) return recovered
      const code = String(error?.code ?? '')
      if (code === 'session/fork-unavailable') throw new BridgeError('fork-unavailable', String(error?.message ?? 'nothing to branch from'))
      if (code === 'session/not-found') throw new BridgeError('not-found', 'the session no longer exists')
      throw error
    }
    const childId = String(created.sessionId)
    const signal = this.opSignal()
    let title
    if (m.increaseTitle !== false) {
      try {
        const { items } = await controller.list({}, signal)
        const titleOf = item => item?.projections?.values?.title
        const source = titleOf(items.find(item => String(item.sessionId) === sessionId))
        if (typeof source === 'string' && source.trim().length > 0) {
          const taken = new Set(items.map(titleOf).filter(value => typeof value === 'string'))
          title = increasedForkTitle(source, taken)
          await controller.rename({ sessionId: childId, title })
        }
      } catch (error) {
        this.host.logger.warn(`dsh-bridge: branch title failed: ${error}`)
        title = undefined
      }
    }
    let model
    if (m.keepModel !== false && typeof controller.projections === 'function' && typeof controller.selectModel === 'function') {
      try {
        const selection = (await controller.projections({ sessionId }, signal))?.values?.modelSelection
        if (typeof selection?.provider === 'string' && typeof selection?.model === 'string') {
          await controller.selectModel({
            sessionId: childId,
            provider: selection.provider,
            model: selection.model,
            ...(typeof selection.reasoningEffort === 'string' ? { reasoningEffort: selection.reasoningEffort } : {}),
          })
          model = selection
        }
      } catch (error) {
        this.host.logger.warn(`dsh-bridge: branch model failed: ${error}`)
      }
    }
    return { sessionId: childId, ...(title === undefined ? {} : { title }), ...(model === undefined ? {} : { model }) }
  }

  /**
   * Continue a Session whose last turn failed, the desktop's own retry: an
   * empty prompt that DSH accepts only for a failed, idle Session.
   * @param {any} m
   */
  async retry(m) {
    const request = {
      requestId: typeof m.requestId === 'string' && m.requestId.length > 0 ? m.requestId : randomUUID(),
      sessionId: requireString(m.sessionId, 'sessionId'),
      mode: 'queue',
      content: [],
    }
    try {
      await this.host.controller.prompt(request, this.opSignal())
    } catch (error) {
      const code = String(error?.code ?? '')
      if (code === 'session/agent-busy') throw new BridgeError('not-retryable', 'there is no failed turn to retry, or new input is waiting')
      // DSH before the continuation command (0.2.2-rc.1 and earlier) rejects an empty prompt.
      if (code === 'gateway/bad-request') throw new BridgeError('unsupported', 'this DSH cannot continue a failed turn; send the message again')
      throw error
    }
    return { accepted: true, requestId: request.requestId }
  }

  /**
   * The live root Agent of an ordinary Session, resuming it when needed.
   * @param {string} sessionId
   */
  async agentFor(sessionId) {
    const controller = this.host.controller
    if (typeof controller.resolveAgent === 'function') {
      const resolved = await controller.resolveAgent(sessionId)
      if (resolved?.agent) return resolved.agent
      const reason = resolved?.error?.code ?? resolved?.error?.kind ?? 'unavailable'
      throw new BridgeError('not-found', `session ${sessionId} cannot be opened (${reason})`)
    }
    const agent = this.host.agentOf?.(sessionId)
    if (agent === undefined || agent === null) throw new BridgeError('not-live', 'open the session on the computer once, then try again')
    return agent
  }

  /**
   * The changed files of one finished turn (`workspace/changes` at [seq]). DSH keeps the
   * summary only while the Session is open on the computer; `available: false` tells the
   * phone to fall back to the file tools' own diffs.
   * @param {string} sessionId @param {number} seq
   */
  async changesSummary(sessionId, seq) {
    const changes = this.host.workspaceChanges
    if (typeof changes?.summary !== 'function') throw new BridgeError('unavailable', 'this DSH does not record workspace changes')
    const summary = changes.summary(sessionId, seq)
    if (summary === undefined || summary === null) return { available: false }
    const files = Array.isArray(summary.files) ? summary.files.slice(0, MAX_CHANGED_FILES) : []
    return {
      available: true,
      turn: summary.turn,
      total: Number(summary.total ?? files.length),
      added: Number(summary.added ?? 0),
      deleted: Number(summary.deleted ?? 0),
      files: files.map(file => ({
        path: String(file.path ?? ''),
        display: String(file.display ?? file.path ?? ''),
        added: Number(file.added ?? 0),
        deleted: Number(file.deleted ?? 0),
        ...(file.binary === true ? { binary: true } : {}),
        ...(file.oversized === true ? { oversized: true } : {}),
      })),
    }
  }

  /** One listed file's comparison, as unified-diff hunks (capped). @param {string} sessionId @param {number} seq @param {number} index */
  async changesDiff(sessionId, seq, index) {
    const changes = this.host.workspaceChanges
    if (typeof changes?.diff !== 'function') throw new BridgeError('unavailable', 'this DSH does not record workspace changes')
    const diff = await changes.diff(sessionId, seq, index, this.opSignal())
    if (diff === undefined || diff === null) return { available: false }
    const base = { available: true, kind: String(diff.kind ?? 'text'), path: String(diff.path ?? ''), display: String(diff.display ?? diff.path ?? '') }
    if (diff.kind !== 'text') return base
    let budget = MAX_DIFF_LINES
    const hunks = []
    for (const hunk of Array.isArray(diff.hunks) ? diff.hunks : []) {
      if (budget <= 0) break
      const lines = (Array.isArray(hunk.lines) ? hunk.lines : []).slice(0, budget).map(line => clip(String(line), MAX_DIFF_LINE_CHARS).text)
      budget -= lines.length
      hunks.push({ oldStart: hunk.oldStart, oldLines: hunk.oldLines, newStart: hunk.newStart, newLines: hunk.newLines, lines })
    }
    return { ...base, before: diff.before !== false, after: diff.after !== false, coarse: diff.coarse === true, hunks,
      ...(budget <= 0 ? { truncated: true } : {}) }
  }

  /**
   * The full text of one tool result the follow stream clipped, read back from the log by
   * its event sequence number.
   * @param {any} m
   */
  async toolResult(m) {
    const seq = requireSeq(m.seq)
    const controller = this.host.controller
    const request = { address: addressOf(m), beforeSeq: seq + 1, maxMessages: 1 }
    const page = typeof controller.events === 'function'
      ? await controller.events(request, this.opSignal())
      : await controller.page({ ...request, throughSeq: seq }, this.opSignal())
    const record = (page.records ?? []).find(entry => entry?.event?.seq === seq && entry.event.type === 'tool/result')
    if (record === undefined) throw new BridgeError('not-found', `no tool result at ${seq}`)
    const message = record.event.data?.message ?? {}
    const { text, truncated } = clip(textOf(message.content), MAX_FULL_RESULT_CHARS)
    return { text, ...(truncated ? { truncated: true } : {}) }
  }

  /**
   * A user action on an action card (`dismiss`, or a verb of the card's kind such as
   * `enable`), as the desktop card's buttons do.
   * @param {string} sessionId @param {string} cardId @param {string} verb
   */
  async actOnCard(sessionId, cardId, verb) {
    const cards = this.host.actionCards
    if (typeof cards?.act !== 'function') throw new BridgeError('unavailable', 'action cards are not available in this DSH profile')
    const agent = await this.agentFor(sessionId)
    const result = await cards.act(agent, cardId, verb)
    return {
      status: String(result?.status ?? 'refused'),
      ...(typeof result?.reason === 'string' ? { reason: result.reason } : {}),
      ...(result?.decision ? { phase: String(result.decision.phase ?? '') } : {}),
    }
  }

  /** The process-level permission presets the phone can switch between. */
  permissionCatalog() {
    const presets = this.host.permissionPresets
    if (typeof presets?.catalog !== 'function') throw new BridgeError('unavailable', 'this DSH has no permission presets')
    const catalog = presets.catalog()
    return {
      options: presetOptions(catalog?.options),
      defaultPreset: typeof catalog?.defaultPreset === 'string' ? catalog.defaultPreset : null,
    }
  }

  /**
   * Switch one Session's permission preset. The switch writes to the live log, so the
   * Session is opened first.
   * @param {string} sessionId @param {string} preset
   */
  async setPermission(sessionId, preset) {
    const presets = this.host.permissionPresets
    if (typeof presets?.catalog !== 'function') throw new BridgeError('unavailable', 'this DSH has no permission presets')
    const agent = await this.agentFor(sessionId)
    try {
      // The `set` Remote is `setPreset(request)`; the in-process `set(session, name)` is the fallback.
      if (typeof presets.setPreset === 'function') {
        return { currentValue: String(presets.setPreset({ sessionId, preset })?.currentValue ?? preset) }
      }
      presets.set(agent.session, preset)
      return { currentValue: String(presets.current?.(agent.session) ?? preset) }
    } catch (error) {
      throw new BridgeError('refused', errorText(error))
    }
  }

  /**
   * Act on the Session's goal: create or edit it with an objective, or pause, resume,
   * complete or clear the current one against its latest revision.
   * @param {string} sessionId @param {string} action @param {unknown} objective
   */
  async actOnGoal(sessionId, action, objective) {
    const goals = this.host.goals
    if (typeof goals?.get !== 'function') throw new BridgeError('unavailable', 'this DSH has no session goals')
    if (!GOAL_ACTIONS.has(action)) throw new BridgeError('bad-request', `unknown goal action ${JSON.stringify(action)}`)
    const agent = await this.agentFor(sessionId)
    const text = typeof objective === 'string' ? objective.trim() : ''
    if ((action === 'create' || action === 'edit') && text.length === 0) throw new BridgeError('bad-request', 'objective is required')
    try {
      if (action === 'create') return { goal: goalItem(goals.create(agent, { objective: text })) }
      const current = goals.get(agent)
      if (current === undefined || current === null) throw new BridgeError('not-found', 'this session has no goal')
      const ref = { id: current.id, revision: current.revision }
      if (action === 'clear') {
        goals.clear(agent, ref)
        return { goal: null }
      }
      const view = action === 'edit' ? goals.edit(agent, ref, { objective: text }) : goals[action](agent, ref)
      return { goal: goalItem(view) }
    } catch (error) {
      if (error instanceof BridgeError) throw error
      throw new BridgeError('refused', errorText(error))
    }
  }

  /** Background jobs this Session can see, newest last. @param {string} sessionId */
  jobRows(sessionId) {
    const jobs = this.host.jobs
    if (typeof jobs?.list !== 'function') throw new BridgeError('unavailable', 'this DSH has no background jobs')
    return jobItems(jobs.list(sessionId))
  }

  /**
   * Retained output of one job from [from] (default: the last [MAX_JOB_OUTPUT] bytes).
   * Reading does not move the model's own cursor.
   * @param {string} sessionId @param {string} jobId @param {unknown} from
   */
  jobOutput(sessionId, jobId, from) {
    const jobs = this.host.jobs
    if (typeof jobs?.readAt !== 'function') throw new BridgeError('unavailable', 'this DSH has no background jobs')
    try {
      const view = jobs.get(jobId, sessionId)
      const total = Number(view?.output?.total ?? 0)
      const earliest = Number(view?.output?.earliest ?? 0)
      const start = Number.isInteger(from) && from >= 0 ? from : Math.max(earliest, total - MAX_JOB_OUTPUT)
      const read = jobs.readAt(jobId, start, sessionId)
      let text = (read?.chunks ?? []).map(chunk => String(chunk?.text ?? '')).join('')
      let gap = read?.lossy === true || (read?.chunks ?? []).some(chunk => chunk?.gapBefore === true) ||
        (!Number.isInteger(from) && start > 0)
      if (text.length > MAX_JOB_OUTPUT) {
        text = text.slice(text.length - MAX_JOB_OUTPUT)
        gap = true
      }
      return { text, next: Number(read?.next ?? total), gap, job: jobItems([view])[0] ?? null }
    } catch (error) {
      throw new BridgeError('not-found', errorText(error))
    }
  }

  /** @param {string} sessionId @param {string} jobId */
  killJob(sessionId, jobId) {
    const jobs = this.host.jobs
    if (typeof jobs?.kill !== 'function') throw new BridgeError('unavailable', 'this DSH has no background jobs')
    try {
      return { result: jobs.kill(jobId, sessionId, 'stopped from the phone') }
    } catch (error) {
      throw new BridgeError('not-found', errorText(error))
    }
  }

  // ---- Host scheduled tasks ----------------------------------------------

  scheduleService() {
    const schedule = this.host.schedule
    if (typeof schedule?.catalog !== 'function') throw new BridgeError('unavailable', 'scheduled tasks are not available in this DSH profile')
    return schedule
  }

  /** Every Host task, active first, as the desktop Automation page lists them. */
  async scheduleList() {
    // DSH 0.2.1 lists `{ ...record, sessionId, status: 'active' | 'inactive' }`; scheduleItem reads both shapes.
    const entries = await this.scheduleService().catalog()
    const items = (Array.isArray(entries) ? entries : []).slice(0, MAX_SCHEDULES).map(scheduleItem)
    let newSessionIntervalSeconds
    try { newSessionIntervalSeconds = this.host.schedule.deliveryLimits?.().newSessionIntervalSeconds } catch { /* older DSH */ }
    return { items, ...(typeof newSessionIntervalSeconds === 'number' ? { newSessionIntervalSeconds } : {}) }
  }

  /** @param {string} id @param {unknown} before */
  async scheduleHistory(id, before) {
    const schedule = this.scheduleService()
    const request = { id, limit: 30, ...(typeof before === 'string' && before.length > 0 ? { before } : {}) }
    // DSH 0.2.1 addresses a reminder by its Session too.
    if (legacySchedule(schedule)) {
      const entry = await this.legacyEntry(id)
      if (entry === undefined) throw new BridgeError('not-found', 'the task no longer exists')
      request.sessionId = entry.sessionId
    }
    const result = typeof schedule.remoteHistory === 'function' ? await schedule.remoteHistory(request) : await schedule.history(request)
    if (result?.code === 'schedule_not_found') throw new BridgeError('not-found', 'the task no longer exists')
    if (result?.code === 'delivery_cursor_not_found') return { records: [], pruned: false }
    return {
      records: (Array.isArray(result?.records) ? result.records : []).map(scheduleDelivery),
      pruned: result?.earlierRecordsPruned === true,
      ...(typeof result?.nextBefore === 'string' ? { nextBefore: result.nextBefore } : {}),
    }
  }

  /** @param {string} id */
  async scheduleRun(id) {
    if (legacySchedule(this.host.schedule)) throw new BridgeError('unsupported', 'this DSH cannot run a reminder now; update DSH to 0.2.2 or later')
    const result = await scheduleCall(() => this.scheduleService().run({ id }, this.opSignal()))
    return scheduleOutcome(result)
  }

  /** @param {any} m */
  async scheduleCreate(m) {
    const schedule = this.scheduleService()
    const title = requireString(typeof m.title === 'string' ? m.title.trim() : m.title, 'title')
    const prompt = requireString(typeof m.prompt === 'string' ? m.prompt.trim() : m.prompt, 'prompt')
    const parsed = scheduleTiming(m.timing)
    if ('error' in parsed) throw new BridgeError('invalid', parsed.error)
    const target = scheduleTarget(m.target)
    if (legacySchedule(schedule)) return this.legacyCreate(schedule, { title, prompt, timing: parsed.timing, target })
    const request = { title, prompt, timing: parsed.timing, ...(target === undefined ? {} : { target }) }
    const create = typeof schedule.remoteCreate === 'function' ? schedule.remoteCreate.bind(schedule) : (/** @type {any} */ r, /** @type {AbortSignal} */ s) => schedule.create(r, undefined, s)
    const entry = await scheduleCall(() => create(request, this.opSignal()))
    return { item: scheduleItem(entry) }
  }

  /**
   * Change one task: title, prompt, timing, destination or paused state, as one write.
   * @param {any} m - `{ scheduleId, patch: { title?, prompt?, timing?, target?, active? }, expectedUpdatedAt? }`.
   */
  async scheduleEdit(m) {
    const id = requireString(m.scheduleId, 'scheduleId')
    const input = m.patch ?? {}
    const patch = {}
    if (typeof input.title === 'string') patch.title = input.title.trim()
    if (typeof input.prompt === 'string') patch.prompt = input.prompt.trim()
    if (typeof input.active === 'boolean') patch.active = input.active
    if (input.timing !== undefined) {
      const parsed = scheduleTiming(input.timing)
      if ('error' in parsed) throw new BridgeError('invalid', parsed.error)
      patch.timing = parsed.timing
    }
    const target = scheduleTarget(input.target)
    if (target !== undefined) patch.target = target
    if (Object.keys(patch).length === 0) throw new BridgeError('bad-request', 'nothing to change')
    if (legacySchedule(this.host.schedule)) return this.legacyUpdate(id, patch)
    return this.editSchedule({ id, action: 'update', patch, ...expected(m.expectedUpdatedAt) })
  }

  /** @param {string} id @param {unknown} expectedUpdatedAt */
  async scheduleDelete(id, expectedUpdatedAt) {
    if (legacySchedule(this.host.schedule)) return this.legacyDelete(id)
    return this.editSchedule({ id, action: 'delete', ...expected(expectedUpdatedAt) })
  }

  // DSH 0.2.1 reminders: each belongs to the Session it was made in and is addressed through it.

  /** The catalog row of one reminder, or undefined. @param {string} id */
  async legacyEntry(id) {
    const entries = await this.scheduleService().catalog()
    return (Array.isArray(entries) ? entries : []).find(entry => entry?.id === id)
  }

  /** @param {any} schedule @param {{ title: string, prompt: string, timing: any, target: any }} input */
  async legacyCreate(schedule, { title, prompt, timing, target }) {
    if (target?.kind !== 'session' || typeof target.sessionId !== 'string') {
      throw new BridgeError('unsupported', 'this DSH delivers a reminder only into an existing session; pick one')
    }
    const { kind: _kind, ...selector } = timing
    const record = await scheduleCall(() => schedule.create(target.sessionId, { title, prompt, ...selector }, this.opSignal()))
    return { item: scheduleItem({ ...record, sessionId: target.sessionId, status: 'active' }) }
  }

  /** @param {string} id @param {any} patch */
  async legacyUpdate(id, patch) {
    if (patch.active !== undefined) throw new BridgeError('unsupported', 'this DSH cannot pause a reminder; delete it instead')
    if (patch.target !== undefined) throw new BridgeError('unsupported', 'this DSH cannot move a reminder to another session')
    if (patch.timing?.kind === 'after') throw new BridgeError('unsupported', 'this DSH cannot change a reminder to a delay')
    const entry = await this.legacyEntry(id)
    if (entry === undefined) throw new BridgeError('not-found', 'the task no longer exists')
    if (entry.status !== 'active') throw new BridgeError('refused', 'the reminder has ended')
    const { sessionId, status: _status, lastDelivery: _last, ...record } = entry
    const request = {
      sessionId, id, expected: record,
      ...(patch.title !== undefined ? { title: patch.title } : {}),
      ...(patch.prompt !== undefined ? { prompt: patch.prompt } : {}),
      ...(patch.timing !== undefined ? { change: patch.timing } : {}),
    }
    const result = await scheduleCall(() => this.scheduleService().update(request, this.opSignal()))
    if (result?.code === 'schedule_ended') throw new BridgeError('refused', 'the reminder has ended')
    if (typeof result?.code === 'string' && result.code !== 'schedule_not_found' && result.code !== 'schedule_conflict') {
      throw new BridgeError('invalid', String(result.message ?? result.code))
    }
    if (result?.code !== undefined) return scheduleOutcome(result)
    return { item: scheduleItem({ ...(result?.record ?? record), sessionId, status: 'active' }) }
  }

  /** @param {string} id */
  async legacyDelete(id) {
    const entry = await this.legacyEntry(id)
    if (entry === undefined) throw new BridgeError('not-found', 'the task no longer exists')
    const result = await scheduleCall(() => this.scheduleService().delete({ sessionId: entry.sessionId, id }, this.opSignal()))
    if (result?.code === 'schedule_not_found') throw new BridgeError('not-found', 'the task no longer exists')
    return { deleted: true }
  }

  /** @param {any} request */
  async editSchedule(request) {
    const schedule = this.scheduleService()
    const edit = typeof schedule.remoteEdit === 'function' ? schedule.remoteEdit.bind(schedule) : (/** @type {any} */ r, /** @type {AbortSignal} */ s) => schedule.edit(r, undefined, s)
    const result = await scheduleCall(() => edit(request, this.opSignal()))
    if (result?.deleted === true) return { deleted: true }
    return scheduleOutcome(result)
  }

  // ---- Agent Team ---------------------------------------------------------

  /** Turn Agent Teams on or off for a root Session, as the desktop model menu does. @param {string} sessionId @param {boolean} enabled */
  async setTeam(sessionId, enabled) {
    const teams = this.host.agentTeams
    if (typeof teams?.setEnabled !== 'function') throw new BridgeError('unavailable', 'Agent Teams are not available in this DSH profile')
    const agent = await this.agentFor(sessionId)
    try {
      await teams.setEnabled(agent, enabled, this.opSignal())
    } catch (error) {
      throw new BridgeError('refused', error instanceof Error ? error.message : String(error))
    }
    return { enabled }
  }

  // ---- Per-turn ledger ----------------------------------------------------

  /**
   * Timing and token figures of up to LEDGER_TURNS turns, newest first, read back from the
   * log before `beforeSeq` (the end of the log when omitted).
   * @param {any} m
   */
  async ledger(m) {
    const controller = this.host.controller
    const request = { address: addressOf(m), ...LEDGER_WINDOW, ...(typeof m.beforeSeq === 'number' ? { beforeSeq: m.beforeSeq } : {}) }
    let page
    if (typeof controller.events === 'function') page = await controller.events(request, this.opSignal())
    else if (typeof controller.page === 'function') {
      // DSH 0.2.1 pages with `page`, which needs a log cut no later than the end of the log:
      // the followed Session's latest event.
      const cursor = this.follows.get(requireString(m.sessionId, 'sessionId'))?.cursor
      if (typeof cursor !== 'number' || cursor < 0) throw new BridgeError('unavailable', 'open the session first')
      page = await controller.page({ ...request, throughSeq: cursor }, this.opSignal())
    } else throw new BridgeError('unavailable', 'this DSH cannot page Session events')
    const records = Array.isArray(page?.records) ? page.records : []
    const turns = foldTurns(records)
    // A page that begins inside a turn leaves that turn out, so the next page ends where the
    // earliest whole turn starts; a page with no whole turn moves on past its first event.
    const firstSeq = records.length > 0 ? records[0]?.event?.seq : undefined
    const nextBefore = turns.length > 0 ? turns[turns.length - 1].seq : firstSeq
    const hasMore = page?.hasMore === true && typeof nextBefore === 'number'
    return { turns, hasMore, ...(hasMore ? { nextBefore } : {}) }
  }

  // ---- Workspace files ----------------------------------------------------

  /** @param {string} sessionId */
  async workspaceScope(sessionId, path = '') {
    const files = this.host.workspaceFiles
    if (!this.canBrowse()) throw new BridgeError('unavailable', 'workspace files are not available in this DSH profile')
    // DSH 0.2.1 has no `scopeOf`; the plugin resolves the Session's workspace root itself.
    const scope = typeof files.scopeOf === 'function'
      ? await files.scopeOf(sessionId, this.opSignal())
      : await this.host.workspaceScopeOf(sessionId)
    if (scope === undefined || scope === null) throw new BridgeError('not-found', `session ${sessionId} has no workspace`)
    // 0.2/0.3 take a relative path ('.' for the root). 0.4 binds the Session to a host
    // and an absolute directory. Never take either from the phone, even for remote Sessions.
    if (!Array.isArray(scope.roots)) return { files, scope, location: path || '.' }
    const root = scope.roots[0]
    if (scope.roots.length !== 1 || !root?.rootDir || !root.host ||
        !(root.host.kind === 'local' || (root.host.kind === 'exec-host' && root.host.id))) {
      throw new BridgeError('unavailable', 'the session has no unique workspace root')
    }
    const paths = root.rootDir.startsWith('/') ? posix : win32
    if (!paths.isAbsolute(root.rootDir)) throw new BridgeError('unavailable', 'the workspace root is invalid')
    const location = {
      path: path ? paths.join(root.rootDir, path) : root.rootDir,
      ...(root.host.kind === 'exec-host' ? { hostId: root.host.id } : {}),
    }
    return { files, scope, location }
  }

  /** @param {string} sessionId @param {unknown} rawPath */
  async listDirectory(sessionId, rawPath) {
    const path = checkedPath(rawPath)
    const { files, scope, location } = await this.workspaceScope(sessionId, path)
    const listing = await fileCall(() => files.list(scope, location, this.opSignal()))
    const item = directoryItem(listing)
    return { ...item, path: item.path === '.' ? '' : item.path }
  }

  /** One page of a UTF-8 text file. @param {string} sessionId @param {unknown} rawPath @param {unknown} offset */
  async readWorkspaceText(sessionId, rawPath, offset) {
    const path = checkedPath(rawPath, true)
    const { files, scope, location } = await this.workspaceScope(sessionId, path)
    const range = { offset: Number.isInteger(offset) && Number(offset) > 0 ? Number(offset) : 1, limit: MAX_FILE_LINES }
    const page = await fileCall(() => files.read(scope, location, range, this.opSignal()))
    const { text, truncated } = clip(String(page?.text ?? ''), MAX_FILE_TEXT_CHARS)
    return {
      path, text, offset: Number(page?.offset ?? range.offset), lines: Number(page?.lines ?? 0),
      eof: page?.eof === true && truncated !== true, ...(typeof page?.bytes === 'number' ? { bytes: page.bytes } : {}),
      ...(truncated ? { truncated: true } : {}),
    }
  }

  /** A whole file's bytes for a preview (images, PDF), capped. @param {string} sessionId @param {unknown} rawPath */
  async readWorkspaceBytes(sessionId, rawPath) {
    const path = checkedPath(rawPath, true)
    const { files, scope, location } = await this.workspaceScope(sessionId, path)
    const info = await fileCall(() => files.stat(scope, location, this.opSignal()))
    if (typeof info?.bytes === 'number' && info.bytes > MAX_FILE_BYTES) throw new BridgeError('too-large', `the file is ${info.bytes} bytes; open it on the computer`)
    const read = await fileCall(() => files.readBytes(scope, location, {}, this.opSignal()))
    const data = read?.data instanceof Uint8Array ? read.data : new Uint8Array(0)
    if (data.byteLength > MAX_FILE_BYTES) throw new BridgeError('too-large', 'open the file on the computer')
    return { path, bytes: data.byteLength, data: Buffer.from(data.buffer, data.byteOffset, data.byteLength).toString('base64') }
  }

  /** @param {string} sessionId @param {string} query */
  async searchWorkspace(sessionId, query) {
    const { files, scope, location } = await this.workspaceScope(sessionId)
    if (typeof files.search !== 'function') return this.searchByReferences(sessionId, query)
    const request = { query, excludedPaths: [], includeHidden: false, respectGitignore: true }
    const result = await fileCall(() => typeof location === 'string'
      ? files.search(scope, request, this.opSignal())
      : files.search(scope, location, request, this.opSignal()))
    const matches = Array.isArray(result?.matches) ? result.matches : []
    return {
      matches: matches.slice(0, MAX_SEARCH_MATCHES).map(match => ({ path: String(match.path ?? ''), type: match.type === 'directory' ? 'directory' : match.type === 'file' ? 'file' : 'other' })),
      truncated: result?.truncated === true || result?.incomplete === true || matches.length > MAX_SEARCH_MATCHES,
    }
  }

  /** Whether the phone can browse a Session's workspace with this DSH. */
  canBrowse() {
    const files = this.host.workspaceFiles
    return typeof files?.list === 'function' && (typeof files.scopeOf === 'function' || typeof this.host.workspaceScopeOf === 'function')
  }

  /**
   * DSH 0.2.1 has no workspace search; its `@` file index ranks the whole workspace by name.
   * @param {string} sessionId @param {string} query
   */
  async searchByReferences(sessionId, query) {
    const references = this.host.fileReferences
    if (typeof references?.list !== 'function') throw new BridgeError('unsupported', 'this DSH cannot search the workspace')
    const needle = query.trim().replace(/^\/+/u, '')
    if (workspacePath(needle) === undefined) return { matches: [], truncated: false }
    const agent = await this.agentFor(sessionId)
    const found = await references.list(agent, needle, this.opSignal())
    const matches = []
    let more = false
    for (const row of Array.isArray(found) ? found : []) {
      if (row?.kind !== 'file' && row?.kind !== 'directory') continue
      const path = workspacePath(typeof row.path === 'string' ? row.path.replace(/\/+$/u, '') : undefined)
      if (path === undefined || path === '') continue
      if (matches.length === MAX_SEARCH_MATCHES) { more = true; break }
      matches.push({ path, type: row.kind })
    }
    return { matches, truncated: more }
  }

  /** Agent presets a new Session can start with. */
  async presetRoster() {
    const registry = this.host.agentPresets
    if (typeof registry?.remoteExportList !== 'function') throw new BridgeError('unavailable', 'this DSH has no agent presets')
    const roster = await registry.remoteExportList()
    const presets = (Array.isArray(roster?.presets) ? roster.presets : []).filter(row => typeof row?.id === 'string').map(row => ({
      id: row.id,
      name: typeof row.name === 'string' && row.name.length > 0 ? row.name : row.id,
      ...(typeof row.description === 'string' ? { description: clip(row.description, 400).text } : {}),
      isDefault: row.isDefault === true,
      ...(typeof row.broken === 'string' ? { broken: clip(row.broken, 400).text } : {}),
    }))
    return { presets }
  }

  /** Path candidates come exclusively from the addressed session's host provider. */
  async completeFiles(sessionId, query) {
    const provider = this.host.fileReferences
    if (typeof provider?.list !== 'function') throw new BridgeError('unavailable', 'file references are unavailable')
    const relative = value => typeof value === 'string' && value.length <= 1024 &&
      !/[\x00-\x1f\x7f"\\]/u.test(value) && !/^(?:\/|[A-Za-z]:|~)/u.test(value) && !value.split('/').includes('..')
    if (!relative(query)) throw new BridgeError('bad-request', 'expected a workspace-relative query')
    const agent = await this.agentFor(sessionId)
    const paths = await provider.list(agent, query, this.opSignal())
    const items = []
    for (const entry of paths ?? []) {
      if (!relative(entry?.path) || !entry.path || !['file', 'directory'].includes(entry.kind)) continue
      items.push({ path: entry.path, kind: entry.kind })
      if (items.length === 24) break
    }
    return { items }
  }

  /** Slash commands the Session's Agent offers (the desktop composer's list). @param {string} sessionId */
  async listCommands(sessionId) {
    const runtime = this.host.commands
    if (runtime === undefined) throw new BridgeError('unavailable', 'commands are not available in this DSH profile')
    const agent = await this.agentFor(sessionId)
    const commands = [...(runtime.list(agent) ?? [])].slice(0, MAX_COMMANDS).map(command => ({
      name: String(command.name),
      description: String(command.description ?? ''),
      ...(typeof command.input?.hint === 'string' ? { hint: command.input.hint } : {}),
    }))
    return { commands }
  }

  /**
   * Run one slash-command line without sending it to the model, as the
   * desktop composer does. Its `command/run` and `command/done` events reach
   * followers as notices.
   * @param {string} sessionId @param {string} line
   */
  async runCommand(sessionId, line) {
    const runtime = this.host.commands
    if (runtime === undefined) throw new BridgeError('unavailable', 'commands are not available in this DSH profile')
    if (!line.trimStart().startsWith('/')) throw new BridgeError('bad-request', 'a command line starts with /')
    const agent = await this.agentFor(sessionId)
    const signal = AbortSignal.any([this.lifetime.signal, AbortSignal.timeout(COMMAND_TIMEOUT_MS)])
    const execution = await runtime.execute(agent, line.trim(), [], signal)
    if (execution === undefined || execution === null) throw new BridgeError('unknown-command', `unknown command ${line.trim().split(/\s+/)[0]}`)
    const result = execution.result ?? {}
    return {
      commandId: String(execution.commandId ?? ''),
      kind: result.kind === 'error' ? 'error' : 'success',
      ...(typeof result.text === 'string' ? { text: clip(result.text, 4000).text } : {}),
    }
  }

  /** @param {any} m */
  async prompt(m) {
    const sessionId = requireString(m.sessionId, 'sessionId')
    const content = []
    if (typeof m.text === 'string' && m.text.trim().length > 0) content.push({ type: 'text', text: m.text })
    if (Array.isArray(m.images)) {
      for (const image of m.images) {
        if (typeof image?.data !== 'string' || typeof image?.mediaType !== 'string') continue
        content.push({ type: 'image', mediaType: image.mediaType, data: image.data, ...(typeof image.name === 'string' ? { name: image.name } : {}) })
      }
    }
    if (Array.isArray(m.files) && m.files.length > 0) {
      const uploads = this.host.fileUploads
      if (!uploads || typeof uploads.upload !== 'function') throw new BridgeError('unsupported', 'this DSH cannot receive files from the phone')
      const agent = this.host.agentOf(sessionId) ?? (typeof uploads.resolveAgent === 'function' ? await uploads.resolveAgent(sessionId) : undefined)
      if (!agent) throw new BridgeError('not-found', `session ${sessionId} is not attached`)
      for (const file of m.files.slice(0, MAX_FILES)) {
        if (typeof file?.data !== 'string' || file.data.length === 0) continue
        const staged = await uploads.upload(agent, { data: file.data, ...(typeof file.name === 'string' ? { name: file.name } : {}) }, this.opSignal())
        content.push({ type: 'file', receiptId: staged.receiptId })
      }
    }
    const request = {
      requestId: typeof m.requestId === 'string' && m.requestId.length > 0 ? m.requestId : randomUUID(),
      sessionId,
      mode: m.mode === 'steer' ? 'steer' : 'queue',
      content,
      ...(typeof m.timeZone === 'string' ? { clientTimeZone: m.timeZone } : {}),
    }
    await this.host.controller.prompt(request, this.opSignal())
    return { accepted: true, requestId: request.requestId }
  }

  /**
   * Direct subagent children of one Session with their status, usage and timing,
   * the same facts the desktop header directory shows.
   * @param {string} sessionId
   */
  async subagentDirectory(sessionId) {
    const controller = this.host.controller
    const signal = this.opSignal()
    const parent = await controller.projections({ sessionId }, signal)
    const catalog = Array.isArray(parent?.values?.subagentCatalog) ? parent.values.subagentCatalog : []
    const children = await Promise.all(catalog.slice(0, MAX_SUBAGENTS).map(async (entry) => {
      const id = String(entry.id)
      const row = { id, mode: String(entry.mode ?? 'unknown'), createdAt: entry.createdAt ?? 0 }
      if (typeof entry.label === 'string') row.label = entry.label
      if (typeof entry.name === 'string') row.name = entry.name
      if (row.mode === 'external') return row
      const [projections, running] = await Promise.all([
        controller.projections({ sessionId: id }, signal).catch(() => null),
        this.bridge.readRunning(id, signal),
      ])
      const values = projections?.values ?? {}
      if (typeof values.title === 'string') row.title = values.title
      if (values.tokenUsage) row.usage = values.tokenUsage
      if (values.subagentTiming) row.timing = values.subagentTiming
      row.running = running === true
      return { row, running }
    }))
    // Fresh reads also correct the bridge's record of children at work (see countRunningSubagents);
    // a child whose own children still work counts as running, as on the desktop.
    const rows = children.map((child) => {
      if (!('row' in child)) return child
      const { row, running } = child
      if (!this.bridge.parentOf.has(row.id)) this.bridge.parentOf.set(row.id, sessionId)
      if (running !== undefined && this.bridge.announced.get(row.id) !== running) {
        this.bridge.announced.set(row.id, running)
        this.bridge.propagate(row.id)
      }
      const below = this.bridge.subagentsRunning(row.id)
      if (below > 0) {
        row.running = true
        row.subagentsRunning = below
      }
      return row
    })
    return { children: rows, more: catalog.length > MAX_SUBAGENTS }
  }

  /** @param {string} sessionId @param {number | undefined} afterSeq */
  follow(sessionId, afterSeq, address) {
    this.follows.get(sessionId)?.stop()
    const follow = new Follow(this, sessionId, address)
    this.follows.set(sessionId, follow)
    void follow.run(afterSeq).catch((error) => {
      if (follow.stopped) return
      this.send({ t: 'follow-error', sessionId, error: errorPayload(error) })
      if (this.follows.get(sessionId) === follow) this.follows.delete(sessionId)
    })
  }
}

class Follow {
  /** @param {Client} client @param {string} sessionId */
  constructor(client, sessionId, address = { kind: 'session', sessionId }) {
    this.client = client
    this.sessionId = sessionId
    this.address = address
    this.abort = new AbortController()
    this.signal = AbortSignal.any([client.lifetime.signal, this.abort.signal])
    /** @type {LiveAttempt | null} */
    this.live = null
    this.flushTimer = null
    this.cursor = -1
    this.snapshotCursor = -1
    /** Log cut of the opening snapshot; older DSH versions page history against it. */
    this.openingCursor = undefined
    this.stopped = false
    /** @type {any[] | null} projection frames waiting for the snapshot cursor */
    this.heldProjections = []
    this.jobsTimer = null
    this.disposeJobs = null
  }

  /** Background jobs of a top-level Session, or null when the host has none. */
  jobRows() {
    const jobs = this.client.host.jobs
    if (this.address.kind !== 'session' || typeof jobs?.list !== 'function') return null
    try {
      return jobItems(jobs.list(this.sessionId))
    } catch (error) {
      this.client.host.logger?.debug?.(`dsh-bridge: jobs of ${this.sessionId}: ${error instanceof Error ? error.message : String(error)}`)
      return null
    }
  }

  /** Job lifecycle changes reach the phone as one coalesced roster. */
  watchJobs() {
    const jobs = this.client.host.jobs
    if (this.address.kind !== 'session' || typeof jobs?.events?.subscribe !== 'function') return
    this.disposeJobs = jobs.events.subscribe({ owner: this.sessionId }, event => {
      if (event?.type === 'output' || this.stopped || this.jobsTimer !== null) return
      this.jobsTimer = setTimeout(() => {
        this.jobsTimer = null
        const rows = this.jobRows()
        if (rows !== null) this.send({ t: 'jobs', sessionId: this.sessionId, jobs: rows })
      }, JOBS_PUSH_MS)
    })
  }

  stop() {
    this.stopped = true
    const followers = this.client.bridge.followers
    const set = followers.get(this.sessionId)
    if (set !== undefined) {
      set.delete(this)
      if (set.size === 0) followers.delete(this.sessionId)
    }
    this.abort.abort()
    if (this.flushTimer !== null) clearTimeout(this.flushTimer)
    this.flushTimer = null
    if (this.jobsTimer !== null) clearTimeout(this.jobsTimer)
    this.jobsTimer = null
    this.disposeJobs?.()
    this.disposeJobs = null
  }

  /** @param {object} message */
  send(message) {
    if (!this.stopped) this.client.send(message)
  }

  /** @param {number | undefined} afterSeq */
  async run(afterSeq) {
    const controller = this.client.host.controller
    // Projection changes arrive from the bridge's host-wide feed; they are held
    // until the snapshot fixes the cut they are compared against.
    const followers = this.client.bridge.followers
    if (!followers.has(this.sessionId)) followers.set(this.sessionId, new Set())
    followers.get(this.sessionId).add(this)
    this.watchJobs()
    const frames = controller.follow({
      address: this.address,
      assistantStream: true,
      ...FOLLOW_WINDOW,
    }, this.signal)
    for await (const frame of frames) {
      if (this.stopped) return
      switch (frame.type) {
        case 'snapshot': {
          // The opening snapshot states whether the Session is running now, so a phone that
          // missed the status change while it was away does not keep showing a finished task as running.
          const bridge = this.client.bridge
          const [running, subagents] = await Promise.all([
            bridge.isRunning(this.sessionId, this.signal),
            bridge.countRunningSubagents(this.sessionId, frame.projections?.values?.subagentCatalog, this.signal).catch(() => bridge.subagentsRunning(this.sessionId)),
          ])
          if (this.stopped) return
          this.onSnapshot(frame, afterSeq, running, subagents)
          break
        }
        case 'event': {
          this.flush()
          if (typeof frame.event?.seq === 'number') this.cursor = Math.max(this.cursor, frame.event.seq)
          const item = translateEvent(frame.event)
          if (item !== null) this.send({ t: 'item', sessionId: this.sessionId, item })
          break
        }
        case 'assistant-stream':
          this.onAssistantFrame(frame.frame)
          break
        default:
      }
    }
    if (!this.stopped) this.send({ t: 'follow-end', sessionId: this.sessionId })
  }

  /** @param {any} frame @param {number | undefined} afterSeq @param {boolean} running @param {number} subagents */
  onSnapshot(frame, afterSeq, running = false, subagents = 0) {
    const records = Array.isArray(frame.records) ? frame.records : []
    let items = translateRecords(records)
    let resumed = false
    if (afterSeq !== undefined && afterSeq <= frame.cursor) {
      const firstSeq = records.length > 0 ? records[0]?.event?.seq : undefined
      if (records.length === 0 ? afterSeq === frame.cursor : typeof firstSeq === 'number' && firstSeq <= afterSeq + 1) {
        items = items.filter(item => item.seq > afterSeq)
        resumed = true
      }
    }
    this.cursor = frame.cursor
    this.openingCursor = frame.cursor
    this.snapshotCursor = typeof frame.projections?.asOfSeq === 'number' ? frame.projections.asOfSeq : frame.cursor
    const values = frame.projections?.values ?? {}
    const active = frame.assistantStream?.activeAttempt
    this.live = null
    let live = null
    if (active !== undefined && active !== null) {
      this.live = new LiveAttempt(String(active.attemptId))
      for (const record of active.stream ?? []) this.live.applyRecord(record)
      this.live.drain()
      live = { attemptId: this.live.attemptId, turn: active.turn, step: active.step, blocks: this.live.snapshot() }
    }
    this.send({
      t: 'snapshot',
      sessionId: this.sessionId,
      cursor: frame.cursor,
      hasMore: frame.hasMore === true,
      firstSeq: firstRecordSeq(records),
      resumed,
      items,
      title: typeof values.title === 'string' ? values.title : null,
      model: values.modelSelection ?? null,
      ...extraProjections(values),
      jobs: this.jobRows(),
      queue: inboxItems(values.inbox),
      cwd: frame.header?.cwd ?? null,
      live,
      // An attempt still streaming means the Agent is running, whatever the state read said a moment earlier.
      running: running || live !== null,
      ...(subagents > 0 ? { subagentsRunning: subagents } : {}),
    })
    const held = this.heldProjections ?? []
    this.heldProjections = null
    for (const projection of held) this.onProjection(projection)
  }

  /** @param {any} frame */
  onAssistantFrame(frame) {
    if (frame === null || typeof frame !== 'object') return
    switch (frame.type) {
      case 'start':
        this.flush()
        this.live = new LiveAttempt(String(frame.attemptId))
        this.send({ t: 'live', op: 'start', sessionId: this.sessionId, attemptId: this.live.attemptId, turn: frame.turn, step: frame.step })
        break
      case 'chunk':
        if (this.live === null || this.live.attemptId !== String(frame.attemptId)) return
        this.live.applyChunk(frame.chunk)
        this.scheduleFlush()
        break
      case 'end': {
        if (this.live === null || this.live.attemptId !== String(frame.attemptId)) return
        this.flush()
        const outcome = frame.outcome ?? {}
        this.send({
          t: 'live',
          op: 'end',
          sessionId: this.sessionId,
          attemptId: this.live.attemptId,
          committed: outcome.kind === 'committed',
          ...(typeof outcome.seq === 'number' ? { seq: outcome.seq } : {}),
        })
        this.live = null
        break
      }
      default:
    }
  }

  scheduleFlush() {
    if (this.flushTimer !== null) return
    this.flushTimer = setTimeout(() => {
      this.flushTimer = null
      // A slow link coalesces deltas instead of queueing frames.
      if (this.client.conn.bufferedAmount > BACKPRESSURE_BYTES) {
        this.scheduleFlush()
        return
      }
      this.flush()
    }, DELTA_FLUSH_MS)
  }

  flush() {
    if (this.flushTimer !== null) {
      clearTimeout(this.flushTimer)
      this.flushTimer = null
    }
    if (this.live === null) return
    const deltas = this.live.drain()
    if (deltas.length === 0) return
    this.send({ t: 'live', op: 'delta', sessionId: this.sessionId, attemptId: this.live.attemptId, deltas })
  }

  /**
   * One projection change of this Session from the host-wide feed.
   * @param {{ seq: number, changes: ReadonlyArray<{ key: string, val: unknown }> }} frame
   */
  acceptProjection(frame) {
    if (this.stopped) return
    if (this.heldProjections !== null) this.heldProjections.push(frame)
    else this.onProjection(frame)
  }

  /** @param {any} frame */
  onProjection(frame) {
    // Changes at or before the snapshot cut are already in the snapshot values.
    if (typeof frame.seq === 'number' && frame.seq <= this.snapshotCursor) return
    const update = { t: 'projection', sessionId: this.sessionId, seq: frame.seq }
    let changed = false
    for (const change of frame.changes ?? []) {
      if (change.key === 'title') { update.title = change.val; changed = true }
      if (change.key === 'modelSelection') { update.model = change.val; changed = true }
      if (change.key === 'inbox') { update.queue = inboxItems(change.val); changed = true }
      const extra = EXTRA_PROJECTIONS[change.key]
      if (extra !== undefined) { update[extra] = projectionValue(change.key, change.val); changed = true }
    }
    if (changed) this.send(update)
  }
}

/**
 * Changes of one control-stream projection frame. DSH 0.2.2 sends every key an
 * event changed as `changes: [{ key, val }]`; earlier versions send one
 * `{ key, value }` per frame.
 * @param {any} frame
 * @returns {Array<{ key: string, val: unknown }>}
 */
export function projectionChanges(frame) {
  if (Array.isArray(frame?.changes)) return frame.changes.filter(change => typeof change?.key === 'string')
  if (typeof frame?.key === 'string') return [{ key: frame.key, val: frame.value }]
  return []
}

/** Projection keys mirrored to the phone under shorter names. */
const EXTRA_PROJECTIONS = {
  sessionStats: 'stats',
  tokenUsage: 'usage',
  contextPressure: 'pressure',
  subagentCatalog: 'subagents',
  subagentTiming: 'timing',
  userQuestions: 'questions',
  actionCards: 'cards',
  permissions: 'permission',
  plan: 'plan',
  goal: 'goal',
  agentPreset: 'preset',
  contextBreakdown: 'breakdown',
  agentTeam: 'team',
}

/** @param {string} key @param {any} value */
function projectionValue(key, value) {
  if (value === undefined || value === null) return null
  if (key === 'actionCards') return actionCardItems(value)
  if (key === 'contextBreakdown') return breakdownItem(value)
  if (key === 'agentTeam') return teamItem(value)
  if (key === 'goal') return goalItem(value)
  if (key === 'permissions') return typeof value.currentValue === 'string' ? { currentValue: value.currentValue } : null
  if (key === 'plan') return { active: value.active === true, pending: value.pending === true }
  if (key === 'userQuestions') {
    const active = Array.isArray(value.active) ? value.active : []
    return {
      active: active.map(item => ({
        callId: String(item.callId),
        state: item.state === 'continued' ? 'continued' : 'open',
        questions: questionItems(item.questions),
      })),
    }
  }
  return value
}

/**
 * Action cards as the phone renders them: the proposal's title and brief with the latest
 * decision's phase. Kind-specific details stay on the computer.
 * @param {any} view
 */
export function actionCardItems(view) {
  const proposals = view?.proposals !== null && typeof view?.proposals === 'object' ? Object.values(view.proposals) : []
  const decisions = view?.decisions !== null && typeof view?.decisions === 'object' ? view.decisions : {}
  return proposals.filter(card => typeof card?.cardId === 'string').slice(-50).map(card => {
    const decision = Object.hasOwn(decisions, card.cardId) ? decisions[card.cardId] : undefined
    return {
      cardId: card.cardId,
      turn: card.turn,
      action: String(card.action ?? ''),
      title: clip(String(card.title ?? ''), 200).text,
      brief: clip(String(card.brief ?? ''), 1000).text,
      ...(typeof decision?.phase === 'string' ? { phase: decision.phase } : {}),
    }
  })
}

/**
 * The goal as the phone renders it, from either the `goal` projection value
 * (`{ goal, roundsStarted, ... }`) or a service view (the snapshot fields at top level).
 * @param {any} value
 */
/**
 * One Session's shared reading state for the phone: unread is a manual mark or a turn that
 * finished after the last read position (the desktop sidebar's rule).
 * @param {any} state
 */
export function readingItem(state) {
  const completedTurn = Number(state?.completedTurn ?? 0)
  const readTurn = Number(state?.readTurn ?? 0)
  const manual = state?.manualUnread === true
  return {
    sessionId: String(state?.sessionId ?? ''),
    unread: manual || completedTurn > readTurn,
    manual,
    failed: state?.failed === true,
    completedTurn,
  }
}

export function goalItem(value) {
  if (value === undefined || value === null) return null
  const goal = value.goal !== null && typeof value.goal === 'object' ? value.goal : value
  if (typeof goal.id !== 'string' || typeof goal.objective !== 'string') return null
  return {
    id: goal.id,
    revision: Number(goal.revision ?? 0),
    objective: clip(goal.objective, 4000).text,
    phase: String(goal.phase ?? 'active'),
    ...(goal.blockedReason?.message ? { blockedReason: clip(String(goal.blockedReason.message), 1000).text } : {}),
    maxRounds: Number(goal.maxGoalRounds ?? 0),
    rounds: Number(value.roundsStarted ?? 0),
    ...(typeof value.updatedAt === 'number' ? { updatedAt: value.updatedAt } : {}),
  }
}

/** @param {any} options */
export function presetOptions(options) {
  return (Array.isArray(options) ? options : []).filter(option => typeof option?.value === 'string').map(option => ({
    value: option.value,
    name: typeof option.name === 'string' && option.name.length > 0 ? option.name : option.value,
    ...(typeof option.description === 'string' ? { description: clip(option.description, 400).text } : {}),
  }))
}

/**
 * Jobs as the phone lists them: label, status, live progress line and exit facts.
 * @param {any} views
 */
export function jobItems(views) {
  return (Array.isArray(views) ? views : []).filter(job => typeof job?.id === 'string').slice(-MAX_JOBS).map(job => ({
    id: job.id,
    kind: String(job.kind ?? ''),
    label: clip(String(job.label ?? job.id), 300).text,
    status: String(job.status ?? 'running'),
    ...(typeof job.progress === 'string' ? { progress: clip(job.progress, 200).text } : {}),
    ...(typeof job.detail === 'string' ? { detail: clip(job.detail, 400).text } : {}),
    ...(typeof job.exitCode === 'number' ? { exitCode: job.exitCode } : {}),
    startedAt: Number(job.startedAt ?? 0),
    ...(typeof job.finishedAt === 'number' ? { finishedAt: job.finishedAt } : {}),
    outputBytes: Number(job.output?.total ?? 0),
  }))
}

/** @param {unknown} error */
function errorText(error) {
  const message = error instanceof Error ? error.message : String(error)
  return message.length > 0 ? message.slice(0, 500) : 'refused'
}

/** @param {Record<string, any>} values */
function extraProjections(values) {
  const out = {}
  for (const [key, name] of Object.entries(EXTRA_PROJECTIONS)) out[name] = projectionValue(key, values[key])
  return out
}

/**
 * Questions as the phone renders them: text, options, multi-select and the
 * plan-review / approval presentation intents.
 * @param {any} questions
 */
export function questionItems(questions) {
  if (!Array.isArray(questions)) return []
  return questions.filter(item => item !== null && typeof item === 'object' && typeof item.id === 'string').map(item => ({
    id: item.id,
    question: String(item.question ?? ''),
    ...(typeof item.detail === 'string' ? { detail: clip(item.detail, 20_000).text } : {}),
    ...(typeof item.header === 'string' ? { header: item.header } : {}),
    options: Array.isArray(item.options)
      ? item.options.filter(option => typeof option?.label === 'string').map(option => ({
        label: option.label,
        ...(typeof option.description === 'string' ? { description: option.description } : {}),
      }))
      : [],
    multiSelect: item.multiSelect === true,
    ...(item.intent !== null && typeof item.intent === 'object' && typeof item.intent.kind === 'string'
      ? { intent: { ...item.intent, ...(item.intent.callId === undefined ? {} : { callId: String(item.intent.callId) }) } }
      : {}),
  }))
}

/**
 * Normalise a phone answer into DSH's batch: one entry per asked question, in
 * question order; an unanswered question is sent as skipped.
 * @param {any} answers
 * @param {ReadonlyArray<{ id: string, options?: ReadonlyArray<{ label: string }>, multiSelect?: boolean }>} questions
 */
export function answerItems(answers, questions) {
  const byId = new Map()
  for (const answer of Array.isArray(answers) ? answers : []) {
    if (typeof answer?.id === 'string' && !byId.has(answer.id)) byId.set(answer.id, answer)
  }
  return questions.map((question) => {
    const answer = byId.get(question.id)
    const labels = new Set((question.options ?? []).map(option => option.label))
    let selected = Array.isArray(answer?.selected) ? answer.selected.filter(label => typeof label === 'string' && labels.has(label)) : []
    if (question.multiSelect !== true) selected = selected.slice(0, 1)
    const custom = typeof answer?.custom === 'string' && answer.custom.trim().length > 0 ? answer.custom.trim() : undefined
    // A single-select custom answer replaces the choice, as in the desktop form.
    if (custom !== undefined && question.multiSelect !== true) selected = []
    return { id: question.id, selected, ...(custom === undefined ? {} : { custom }) }
  })
}

/** Seq of the oldest raw history record (hidden context events included), or null for an empty page. */
function firstRecordSeq(records) {
  for (const record of Array.isArray(records) ? records : []) {
    if (typeof record?.event?.seq === 'number') return record.event.seq
  }
  return null
}

/** DSH 0.2.1 Schedule input failures (`ScheduleInputError.code`). */
const LEGACY_INPUT_CODES = new Set(['invalid_prompt', 'invalid_selector', 'invalid_rule', 'invalid_time_zone', 'not_future', 'time_out_of_range', 'frequency_too_high'])

/**
 * DSH 0.2.1 keeps the Session-bound reminder API (`create(sessionId, …)`, `update`, `delete`);
 * 0.2.2 replaced it with Host tasks (`remoteCreate`, `edit`, `run`).
 * @param {any} schedule
 */
export function legacySchedule(schedule) {
  return typeof schedule?.catalog === 'function' && typeof schedule.remoteCreate !== 'function' &&
    typeof schedule.edit !== 'function' && typeof schedule.update === 'function'
}

/** `expectedUpdatedAt` the phone read, so an edit of a task changed meanwhile is refused. @param {unknown} value */
function expected(value) {
  return typeof value === 'string' && value.length > 0 ? { expectedUpdatedAt: value } : {}
}

/**
 * Run one Schedule service call, turning its validation errors into phone-readable codes.
 * @template T @param {() => Promise<T>} call @returns {Promise<T>}
 */
async function scheduleCall(call) {
  try {
    return await call()
  } catch (error) {
    const code = String(error?.code ?? '')
    if (code.includes('input-invalid') || LEGACY_INPUT_CODES.has(code)) throw new BridgeError('invalid', error instanceof Error ? error.message : String(error))
    if (code === 'subagent_session') throw new BridgeError('refused', 'reminders cannot be delivered into a subagent session')
    if (code.includes('target-archived')) throw new BridgeError('archived', 'the destination session is archived')
    throw error
  }
}

/** A task after run or edit, or the matching refusal. @param {any} result */
function scheduleOutcome(result) {
  if (result?.code === 'schedule_not_found') throw new BridgeError('not-found', 'the task no longer exists')
  if (result?.code === 'schedule_conflict') throw new BridgeError('conflict', 'the task changed on the computer; reload it')
  if (result?.code === 'schedule_execution_pending') throw new BridgeError('busy', 'the task is already running')
  return { item: scheduleItem(result) }
}

/** @param {unknown} value @param {boolean} [file] */
function checkedPath(value, file = false) {
  const path = workspacePath(value)
  if (path === undefined) throw new BridgeError('bad-request', 'the path must stay inside the workspace')
  if (file && path === '') throw new BridgeError('bad-request', 'path is required')
  return path
}

/**
 * Run one workspaceFiles call, turning its remote errors into phone-readable codes.
 * @template T @param {() => Promise<T>} call @returns {Promise<T>}
 */
async function fileCall(call) {
  try {
    return await call()
  } catch (error) {
    const code = String(error?.code ?? '')
    const message = error instanceof Error ? error.message : String(error)
    if (code.includes('not-found')) throw new BridgeError('not-found', message)
    if (code.includes('binary') || code.includes('not-text') || code.includes('encoding')) throw new BridgeError('binary', message)
    if (code.includes('too-large') || code.includes('limit')) throw new BridgeError('too-large', message)
    if (code.includes('not-directory') || code.includes('not-regular') || code.includes('not-file') || code.includes('outside') || code.includes('denied')) throw new BridgeError('refused', message)
    throw error
  }
}

/** Session address for follow/history: a direct subagent child when `parentId` is given. */
/** @param {any} value @param {string} [name] */
function requireSeq(value, name = 'seq') {
  if (typeof value !== 'number' || !Number.isInteger(value) || value < 0) throw new BridgeError('bad-request', `${name} must be a non-negative integer`)
  return value
}

function addressOf(m) {
  const sessionId = requireString(m.sessionId, 'sessionId')
  if (typeof m.parentId !== 'string' || m.parentId.length === 0) return { kind: 'session', sessionId }
  const mode = m.mode === 'one-shot' || m.mode === 'continuable' ? m.mode : 'unknown'
  return { kind: 'subagent', parentSessionId: m.parentId, childSessionId: sessionId, mode }
}

/** @param {any} action */
function queueAction(action) {
  if (action === 'remove') return { kind: 'remove' }
  if (action === 'steer') return { kind: 'steer' }
  if (typeof action?.edit === 'string' && action.edit.trim().length > 0) {
    return { kind: 'edit', content: [{ type: 'text', text: action.edit }] }
  }
  throw new BridgeError('bad-request', 'action must be "remove", "steer" or { edit: text }')
}

/** @param {any} catalog */
function modelCatalog(catalog) {
  return {
    default: catalog.default,
    groups: (catalog.groups ?? []).map(group => ({
      id: group.id,
      name: group.name,
      models: (group.models ?? []).map(model => ({
        id: model.id,
        name: model.name,
        ...(model.description ? { description: model.description } : {}),
        ...(model.reasoning ? { reasoning: model.reasoning } : {}),
      })),
    })),
    failures: catalog.failures ?? [],
  }
}

/**
 * The desktop's branch title: a trailing "(n)" / "（n）" counts up, an
 * unnumbered title gets " (1)", skipping titles already in the list.
 * @param {string} title @param {ReadonlySet<string>} taken
 */
export function increasedForkTitle(title, taken) {
  let next = incrementedTitle(title)
  while (taken.has(next)) next = incrementedTitle(next)
  return next
}

/** @param {string} title */
function incrementedTitle(title) {
  const ascii = /^(.*?)\((\d+)\)$/u.exec(title)
  if (ascii !== null) return `${ascii[1]}(${BigInt(ascii[2]) + 1n})`
  const full = /^(.*?)（(\d+)）$/u.exec(title)
  if (full !== null) return `${full[1]}（${BigInt(full[2]) + 1n}）`
  return `${title} (1)`
}
