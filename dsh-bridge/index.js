// dsh-bridge: DeepSeek Harness plugin that mirrors desktop Sessions to the
// PANG Android app over one authenticated WebSocket.

import { startTunnel } from './lib/tunnel.js'
import { randomBytes } from 'node:crypto'
import { chmodSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { homedir } from 'node:os'
import { dirname, join } from 'node:path'
import { Bridge, RUNTIME } from './lib/bridge.js'
import { startServer } from './lib/server.js'

export const name = 'dsh-bridge'
export const inject = ['sessionController', 'workspaceRegistry']

const VERSION = (() => {
  try {
    return JSON.parse(readFileSync(new URL('./package.json', import.meta.url), 'utf8')).version
  } catch {
    return '0.0.0'
  }
})()

/**
 * Version of the DSH runtime this plugin is loaded into, read from the package
 * the running entry script belongs to. Best effort: `null` when the layout is
 * not recognised (the bridge itself relies on feature detection, not on this).
 * @returns {string | null}
 */
export function detectDshVersion() {
  const names = ['@deepseek-ai/dsh/package.json', '@deepseek-ai/dsh-api-session-controller/package.json', '@deepseek-ai/dsh-base/package.json']
  for (const from of [process.argv[1], process.execPath]) {
    if (typeof from !== 'string' || from.length === 0) continue
    for (const name of names) {
      try {
        const version = JSON.parse(readFileSync(createRequire(from).resolve(name), 'utf8')).version
        if (typeof version === 'string' && version.length > 0) return version
      } catch { /* try the next location */ }
    }
  }
  return null
}

/**
 * Resolve the shared secret: explicit config, then DSH_BRIDGE_TOKEN, then a
 * token file created on first start with owner-only permissions.
 * @param {{ token?: string, tokenFile?: string }} config
 * @returns {{ token: string, source: string }}
 */
export function resolveToken(config) {
  if (typeof config.token === 'string' && config.token.length > 0) return { token: config.token, source: 'config' }
  const env = process.env.DSH_BRIDGE_TOKEN
  if (typeof env === 'string' && env.length > 0) return { token: env, source: 'env DSH_BRIDGE_TOKEN' }
  const file = config.tokenFile ?? join(homedir(), '.dsh-bridge', 'token')
  if (existsSync(file)) {
    const stored = readFileSync(file, 'utf8').trim()
    if (stored.length >= 16) return { token: stored, source: file }
  }
  const token = randomBytes(32).toString('base64url')
  mkdirSync(dirname(file), { recursive: true, mode: 0o700 })
  writeFileSync(file, `${token}\n`, { mode: 0o600 })
  try { chmodSync(file, 0o600) } catch { /* Windows */ }
  return { token, source: `${file} (new)` }
}

/**
 * @param {any} ctx - Cordis context.
 * @param {{ host?: string, port?: number, token?: string, tokenFile?: string }} [config]
 */
export function apply(ctx, config = {}) {
  const logger = ctx.logger ?? console
  const host = typeof config.host === 'string' ? config.host : (process.env.DSH_BRIDGE_HOST ?? '127.0.0.1')
  const port = Number(config.port ?? process.env.DSH_BRIDGE_PORT ?? 7788)
  const services = {
    controller: ctx.sessionController,
    workspaces: ctx.workspaceRegistry,
    subagents: undefined,
    userQuestions: undefined,
    commands: undefined,
    agentOf: (sessionId) => {
      const agents = typeof ctx.get === 'function' ? ctx.get('agents') : ctx.agents
      return agents?.get?.(sessionId)
    },
    sessionOf: (sessionId) => {
      const sessions = typeof ctx.get === 'function' ? ctx.get('sessions') : ctx.sessions
      return sessions?.get?.(sessionId)
    },
    // DSH 0.2.1's workspaceFiles has no `scopeOf`: resolve the Session's workspace root the way its
    // own wire lookup does (live header, then the stored header, then the sandbox root).
    workspaceScopeOf: async (sessionId) => {
      const get = (name) => typeof ctx.get === 'function' ? ctx.get(name) : ctx[name]
      const live = get('sessions')?.get?.(sessionId)?.header
      const stored = live === undefined ? await get('sessionPersistence')?.stat?.(sessionId) : undefined
      const header = live ?? stored?.header
      if (header === undefined) return undefined
      return { sessionId, workspaceRoot: header.cwd ?? get('sandboxPolicy')?.workspaceRoot }
    },
    dshVersion: detectDshVersion(),
    logger,
    version: VERSION,
  }
  const bridge = new Bridge(services)
  // Optional: subagent continuation and stop exist only when the profile composes subagents.
  if (typeof ctx.inject === 'function') {
    ctx.inject(['subagents'], (child) => {
      services.subagents = child.subagents
      child.effect(() => () => { services.subagents = undefined }, 'dsh-bridge: subagents')
    })
    // Optional: answering continued questions needs the userQuestions service.
    ctx.inject(['fileReferences'], (child) => {
      services.fileReferences = child.fileReferences
      child.effect(() => () => { services.fileReferences = undefined }, 'dsh-bridge: file references')
    })
    ctx.inject(['userQuestions'], (child) => {
      services.userQuestions = child.userQuestions
      child.effect(() => () => { services.userQuestions = undefined }, 'dsh-bridge: userQuestions')
    })
    // Optional: files from the phone are staged through the host's own upload service, and
    // image previews read the stored attachment, so the desktop shows them natively.
    ctx.inject(['fileUploads'], (child) => {
      services.fileUploads = child.fileUploads
      child.effect(() => () => { services.fileUploads = undefined }, 'dsh-bridge: fileUploads')
    })
    // Optional: slash commands (/compact and the profile's own) run through the command runtime.
    ctx.inject(['commands'], (child) => {
      services.commands = child.commands
      child.effect(() => () => { services.commands = undefined }, 'dsh-bridge: commands')
    })
    // Optional: DSH 0.2.3 serves the model catalog from modelController instead of sessionController.
    ctx.inject(['modelController'], (child) => {
      services.models = child.modelController
      child.effect(() => () => { services.models = undefined }, 'dsh-bridge: modelController')
    })
    ctx.inject(['attachments'], (child) => {
      services.attachments = child.attachments
      child.effect(() => () => { services.attachments = undefined }, 'dsh-bridge: attachments')
    })
    // Per-turn changed files (workspace-changes) and the action cards answers offer.
    ctx.inject(['workspaceChanges'], (child) => {
      services.workspaceChanges = child.workspaceChanges
      child.effect(() => () => { services.workspaceChanges = undefined }, 'dsh-bridge: workspaceChanges')
    })
    ctx.inject(['actionCards'], (child) => {
      services.actionCards = child.actionCards
      child.effect(() => () => { services.actionCards = undefined }, 'dsh-bridge: actionCards')
    })
    // Session controls from the phone: permission preset, goal, background jobs and the
    // agent presets a new Session can start with.
    ctx.inject(['permissionPresets'], (child) => {
      services.permissionPresets = child.permissionPresets
      child.effect(() => () => { services.permissionPresets = undefined }, 'dsh-bridge: permissionPresets')
    })
    ctx.inject(['goals'], (child) => {
      services.goals = child.goals
      child.effect(() => () => { services.goals = undefined }, 'dsh-bridge: goals')
    })
    ctx.inject(['jobs'], (child) => {
      services.jobs = child.jobs
      child.effect(() => () => { services.jobs = undefined }, 'dsh-bridge: jobs')
    })
    // Shared read/unread marks (DSH 0.2.3 web and desktop apps): the phone and the desktop
    // sidebar show and change the same state.
    ctx.inject(['sessionStatus'], (child) => {
      services.sessionStatus = child.sessionStatus
      const stop = bridge.startReadingFeed(child.sessionStatus)
      child.effect(() => () => { stop(); services.sessionStatus = undefined }, 'dsh-bridge: sessionStatus')
    })
    ctx.inject(['agentPresets'], (child) => {
      services.agentPresets = child.agentPresets
      child.effect(() => () => { services.agentPresets = undefined }, 'dsh-bridge: agentPresets')
    })
    // Host scheduled tasks (the desktop Automation page): list, run, pause, edit, create, delete.
    ctx.inject(['schedule'], (child) => {
      services.schedule = child.schedule
      child.on('schedule/changed', () => bridge.onScheduleChanged())
      child.effect(() => () => { services.schedule = undefined }, 'dsh-bridge: schedule')
    })
    // Agent Teams mode switch; the board itself arrives as the `agentTeam` projection.
    ctx.inject(['agentTeams'], (child) => {
      services.agentTeams = child.agentTeams
      child.effect(() => () => { services.agentTeams = undefined }, 'dsh-bridge: agentTeams')
    })
    // Read-only workspace browsing and previews for a Session.
    ctx.inject(['workspaceFiles'], (child) => {
      services.workspaceFiles = child.workspaceFiles
      child.effect(() => () => { services.workspaceFiles = undefined }, 'dsh-bridge: workspaceFiles')
    })
  }

  ctx.on('api-session/added', summary => bridge.onSessionAdded(summary))
  ctx.on('api-session/status', (sessionId, running) => bridge.onStatus(sessionId, running))
  // A disposed Session (deleted, or a finished subagent child) never reports going idle.
  ctx.on('api-session/removed', sessionId => bridge.onSessionRemoved(sessionId))
  ctx.on('api-session/activity', (sessionId, updatedAt) => bridge.onActivity(sessionId, updatedAt))
  ctx.on('api-session/error', (sessionId, message) => bridge.onSessionError(sessionId, message))
  // Workspace registry writes: new or renamed workspaces, membership, archive and pin sets.
  ctx.on('domain/changed', (change) => { if (change?.domain === 'workspace') bridge.onWorkspacesChanged() })
  // Every Session's events, for turn-end reminders on the phone.
  ctx.on('session/event', (session, event) => bridge.onSessionEvent(session, event), { global: true })
  // Prepended so the phone sees approvals and questions even while the desktop UI's forwarder holds them.
  ctx.on('approval/request', (request, next) => bridge.requestApproval(request, next), true)
  ctx.on('user-questions/request', (request, next) => bridge.requestQuestion(request, next), true)

  ctx.effect(async () => {
    const { token, source } = resolveToken(config)
    let handle
    try {
      handle = await startServer({ bridge, token, host, port, logger })
    } catch (error) {
      logger.error(`dsh-bridge: cannot listen on ${host}:${port}: ${error?.message ?? error}`)
      return () => bridge.dispose()
    }
    const stopFeed = bridge.startProjectionFeed()
    // The relay tunnel runs only while the plugin does: one switch for the whole link.
    const tunnel = startTunnel({ logger, onChange: (state) => bridge.onTunnelChanged(state) })
    services.tunnel = () => tunnel.state
    logger.info(`dsh-bridge ${VERSION} (${RUNTIME}, DSH ${services.dshVersion ?? 'unknown'}, api ${bridge.hostApi().join('+')}) listening on http://${host}:${handle.port} (token from ${source})`)
    return async () => {
      tunnel.stop()
      services.tunnel = undefined
      stopFeed()
      bridge.dispose()
      await handle.close()
    }
  }, 'dsh-bridge: server')
}
