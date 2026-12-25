const ATTACH_FAILED = 'session/workspace-attach-failed'

/** Only an explicit ID in this particular host error proves that creation succeeded. */
function recoveredId(value) {
  return typeof value === 'string' && /^[A-Za-z0-9_-]{1,160}$/.test(value) &&
    value !== 'null' && value !== 'undefined' ? value : undefined
}

/** Recover the already-created session, never repeat creation or alter the workspace registry.
 * The only optional mutation is attaching to a uniquely matching, existing workspace. */
export async function recoverWorkspaceAttach(error, registry, requestedWorkspaceId) {
  if (error?.code !== ATTACH_FAILED) return undefined
  const sessionId = recoveredId(error.details?.sessionId)
  if (!sessionId) return undefined
  const message = typeof error.message === 'string' ? error.message : ''
  const prefix = /^session "([^"\r\n]+)" was (?:created|forked) but could not attach to workspace "([^"\r\n]+)":/.exec(message)
  if (prefix && prefix[1] !== sessionId) return undefined
  const moved = {}
  // The error describes the actual cwd; never resolve arbitrary user input or use a path guess.
  const destinations = [...message.matchAll(/its cwd resolves to '([^'\r\n]+)'/g)]
  if (prefix && destinations.length === 1) {
    const structuredWorkspaceId = error.details?.workspaceId
    const originalId = requestedWorkspaceId ?? (typeof structuredWorkspaceId === 'string' ? structuredWorkspaceId : prefix[2])
    const to = destinations[0][1]
    moved.to = to
    try {
      const rows = registry?.list()
      const old = Array.isArray(rows) ? rows.find(row => String(row.id) === originalId) : undefined
      if (typeof old?.path === 'string') moved.from = old.path
      // Attach only when the selected workspace is consistent with the error and the destination is unique.
      if (originalId !== prefix[2] || (structuredWorkspaceId !== undefined && structuredWorkspaceId !== originalId)) {
        return { sessionId, workspaceMoved: moved }
      }
      const matches = Array.isArray(rows) ? rows.filter(row =>
        String(row.id) !== originalId && typeof row.path === 'string' && row.path === to) : []
      if (matches.length === 1 && typeof registry?.get === 'function') {
        const id = String(matches[0].id)
        const current = registry.get(id)
        if (current?.path === to && typeof current.attachSession === 'function') {
          await current.attachSession(sessionId)
          moved.attachedWorkspaceId = id
        }
      }
    } catch {
      // An unavailable/changed registry does not undo the already-created session.
    }
  }
  return { sessionId, workspaceMoved: moved }
}

/** Keep the selected workspace and preset. Never retry in another workspace or mode. */
export async function createDesktopSession(controller, message, registry) {
  const request = {}
  if (typeof message.workspaceId === 'string') request.workspaceId = message.workspaceId
  else if (typeof message.cwd === 'string') request.cwd = message.cwd
  if (typeof message.agentPreset === 'string') request.agentPreset = message.agentPreset
  let created
  try {
    created = await controller.create(request)
  } catch (error) {
    const recovered = await recoverWorkspaceAttach(error, registry, request.workspaceId)
    if (recovered) return recovered
    throw error
  }
  const sessionId = created?.sessionId
  if (typeof sessionId !== 'string' || !sessionId.trim()) {
    // Do not turn an absent ID into the literal string "undefined" or "null".
    throw Object.assign(new Error('The desktop did not return a session ID'), { code: 'session-create/no-id' })
  }
  return { sessionId }
}
