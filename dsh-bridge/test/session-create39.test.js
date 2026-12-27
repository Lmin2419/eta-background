import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createDesktopSession, recoverWorkspaceAttach } from '../lib/session-create.js'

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

function movedError(details = { sessionId: 'already-created' }, code = 'session/workspace-attach-failed') {
  return Object.assign(new Error('session "already-created" was created but could not attach to workspace "old": its cwd resolves to \'/new/project\''), { code, details })
}

test('workspace moved returns the single created session and attaches only to one exact existing workspace', async () => {
  let creates = 0
  const attached = []
  const rows = [{ id: 'old', path: '/old/project' }, { id: 'new', path: '/new/project' }]
  const registry = { list: () => rows, get: id => ({ path: rows.find(row => row.id === id).path, attachSession: async sid => attached.push([id, sid]) }) }
  const controller = { async create() { creates++; throw movedError() } }
  assert.deepEqual(await createDesktopSession(controller, { workspaceId: 'old' }, registry),
    { sessionId: 'already-created', workspaceMoved: { from: '/old/project', to: '/new/project', attachedWorkspaceId: 'new' } })
  assert.equal(creates, 1)
  assert.deepEqual(attached, [['new', 'already-created']])
  rows.push({ id: 'duplicate', path: '/new/project' })
  assert.deepEqual(await createDesktopSession(controller, { workspaceId: 'old' }, registry),
    { sessionId: 'already-created', workspaceMoved: { from: '/old/project', to: '/new/project' } })
  assert.equal(creates, 2)
  assert.equal(attached.length, 1)
})

test('workspace moved without matching registry or after attachment refusal stays ungrouped', async () => {
  const controller = { async create() { throw movedError() } }
  assert.deepEqual(await createDesktopSession(controller, { workspaceId: 'old' }), {
    sessionId: 'already-created', workspaceMoved: { to: '/new/project' },
  })
  const registry = { list: () => [{ id: 'new', path: '/new/project' }],
    get: () => ({ path: '/new/project', async attachSession() { throw new Error('changed') } }) }
  assert.deepEqual(await createDesktopSession(controller, { workspaceId: 'old' }, registry), {
    sessionId: 'already-created', workspaceMoved: { to: '/new/project' },
  })
})

test('attach failure without a valid unique structured session ID or exact error code is unchanged', async () => {
  for (const cause of [movedError({}), movedError({ sessionId: '' }), movedError({ sessionId: 'null' }),
    movedError({ sessionId: 'wrong' }), movedError({ sessionId: ['already-created'] }),
    movedError({ sessionId: 'already-created' }, 'internal')]) {
    const controller = { async create() { throw cause } }
    await assert.rejects(createDesktopSession(controller, { workspaceId: 'old' }), err => err === cause)
  }
})

test('conflicting structured workspace identity never attaches to guessed destination', async () => {
  const cause = movedError({ sessionId: 'already-created', workspaceId: 'another' })
  const controller = { async create() { throw cause } }
  const registry = { list: () => [{ id: 'new', path: '/new/project' }],
    get: () => ({ path: '/new/project', async attachSession() { assert.fail('must not attach') } }) }
  assert.deepEqual(await createDesktopSession(controller, { workspaceId: 'old' }, registry),
    { sessionId: 'already-created', workspaceMoved: { to: '/new/project' } })
})

test('official fork wording recovers and attaches only the explicit created child', async () => {
  const cause = Object.assign(movedError({ sessionId: 'already-created', workspaceId: 'old' }), {
    message: 'session "already-created" was forked but could not attach to workspace "old": its cwd resolves to \'/new/project\'',
  })
  const attached = []
  const registry = { list: () => [{ id: 'old', path: '/old/project' }, { id: 'new', path: '/new/project' }],
    get: () => ({ path: '/new/project', async attachSession(id) { attached.push(id) } }) }
  assert.deepEqual(await recoverWorkspaceAttach(cause, registry), {
    sessionId: 'already-created', workspaceMoved: { from: '/old/project', to: '/new/project', attachedWorkspaceId: 'new' },
  })
  assert.deepEqual(attached, ['already-created'])
})

test('0.4 never guesses a destination shared by two environments or one that changed during lookup', async () => {
  const rows = [{ id: 'old', defaultEnvironmentId: 'a' }, { id: 'new', defaultEnvironmentId: 'b' }]
  const attached = []
  const registry = {
    list: () => rows,
    environments: { mainDirectory: id => id === 'a' ? '/old/project' : '/new/project' },
    get: id => ({ ...rows.find(row => row.id === id), attachSession: async sid => attached.push(sid) }),
  }
  const moved = { from: '/old/project', to: '/new/project' }
  const result = await recoverWorkspaceAttach(movedError(), registry)
  assert.deepEqual(result.workspaceMoved, { ...moved, attachedWorkspaceId: 'new' })
  rows.push({ id: 'other', defaultEnvironmentId: 'c' })
  assert.deepEqual((await recoverWorkspaceAttach(movedError(), registry)).workspaceMoved, moved)
  rows.pop()
  registry.get = () => ({ defaultEnvironmentId: 'a', attachSession: async sid => attached.push(sid) })
  assert.deepEqual((await recoverWorkspaceAttach(movedError(), registry)).workspaceMoved, moved)
  assert.deepEqual(attached, ['already-created'])
})
