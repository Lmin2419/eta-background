import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createDesktopSession } from '../lib/session-create.js'

test('create keeps the precise selected workspace after name and path changes', async () => {
  for (const workspaceId of ['registered', 'renamed', 'migrated-new-id']) {
    const calls = []
    const controller = { async create(request) { calls.push(request); return { sessionId: 'new-session' } } }
    assert.deepEqual(await createDesktopSession(controller, { workspaceId, cwd: '/synthetic/old', agentPreset: 'custom-mode' }),
      { sessionId: 'new-session' })
    assert.deepEqual(calls, [{ workspaceId, agentPreset: 'custom-mode' }])
  }
})

test('create does not fall back to a different workspace or preset after a rejection', async () => {
  for (const code of ['workspace/not-found', 'workspace/archived', 'preset/not-found', 'login/required', 'model/not-found', 'service/unavailable']) {
    const calls = []
    const cause = Object.assign(new Error('synthetic failure'), { code })
    const controller = { async create(request) { calls.push(request); throw cause } }
    await assert.rejects(createDesktopSession(controller, { workspaceId: 'old-id', cwd: '/synthetic/old', agentPreset: 'custom-mode' }),
      caught => caught === cause)
    assert.deepEqual(calls, [{ workspaceId: 'old-id', agentPreset: 'custom-mode' }])
  }
})

test('missing or malformed host ID is rejected instead of opening a phantom conversation', async () => {
  for (const result of [undefined, null, {}, { sessionId: undefined }, { sessionId: null }, { sessionId: '' }, { sessionId: ' ' }, { sessionId: {} }]) {
    await assert.rejects(createDesktopSession({ async create() { return result } }, {}),
      err => err.code === 'session-create/no-id')
  }
})
