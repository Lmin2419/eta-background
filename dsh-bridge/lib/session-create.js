/** Keep the selected workspace and preset. Never retry in another workspace or mode. */
export async function createDesktopSession(controller, message) {
  const request = {}
  if (typeof message.workspaceId === 'string') request.workspaceId = message.workspaceId
  else if (typeof message.cwd === 'string') request.cwd = message.cwd
  if (typeof message.agentPreset === 'string') request.agentPreset = message.agentPreset
  const created = await controller.create(request)
  const sessionId = created?.sessionId
  if (typeof sessionId !== 'string' || !sessionId.trim()) {
    // Do not turn an absent ID into the literal string "undefined" or "null".
    throw Object.assign(new Error('The desktop did not return a session ID'), { code: 'session-create/no-id' })
  }
  return { sessionId }
}
