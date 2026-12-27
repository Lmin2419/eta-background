import { test } from 'node:test'
import assert from 'node:assert/strict'
import { Bridge, answerItems, projectionChanges, questionItems } from '../lib/bridge.js'
import { startServer } from '../lib/server.js'

const TOKEN = 'test-token-0123456789'
const quiet = { info() {}, warn() {}, error() {} }

/** Push-driven async iterable used to script follow/projection streams. */
function channel() {
  const items = []
  let waiter = null
  let done = false
  return {
    push(item) { items.push(item); waiter?.() },
    end() { done = true; waiter?.() },
    iterate(signal) {
      return (async function* () {
        while (true) {
          while (items.length > 0) yield items.shift()
          if (done || signal.aborted) return
          let wake
          await new Promise((resolve) => {
            waiter = wake = resolve
            signal.addEventListener('abort', resolve, { once: true })
          })
          // A replaced follow wakes late on its abort; leave the new reader's waiter alone.
          if (waiter === wake) waiter = null
        }
      })()
    },
  }
}

/**
 * A scripted `sessionController`. `legacy` models DSH 0.2.1 and earlier: no
 * `events`, `state` or `observeProjections`, history through `page`.
 */
function fakeController({ legacy = false } = {}) {
  const follow = channel()
  const control = channel()
  const calls = []
  const inbox = { 'next-turn': [], 'next-step': [] }
  const fake = {
    follow,
    control,
    calls,
    inbox,
    /** Push one projection change the way this DSH generation frames it. */
    project(sessionId, seq, changes) {
      if (!legacy) control.push({ type: 'projection', sessionId, seq, changes })
      else for (const change of changes) control.push({ type: 'projection', sessionId, seq, key: change.key, value: change.val })
    },
    controller: {
      async list() {
        return { items: [{ sessionId: 's1', updatedAt: 5, running: false, blank: false, agentAvailable: false, projections: { kind: 'cached', asOfSeq: 1, values: { title: 'One' } } }] }
      },
      async create(request) { calls.push(['create', request]); return { sessionId: 's2' } },
      async prompt(request) { calls.push(['prompt', request]); return { accepted: true } },
      cancel(request) { calls.push(['cancel', request]); return { accepted: true } },
      async events(request) {
        calls.push(['events', request])
        return { records: [{ type: 'event', event: { type: 'turn/start', seq: 1, time: 1, data: { turn: 1 } } }], hasMore: false, cursor: 1 }
      },
      async page(request) {
        calls.push(['page', request])
        return { records: [{ type: 'event', event: { type: 'turn/start', seq: 1, time: 1, data: { turn: 1 } } }], hasMore: false }
      },
      async updateQueue(request) {
        calls.push(['updateQueue', request])
        return { accepted: true }
      },
      control(signal) { return control.iterate(signal) },
      async modelCatalog() {
        return { default: { provider: 'deepseek', model: 'chat' }, routableProviders: ['deepseek'], groups: [{ id: 'deepseek', name: 'DeepSeek', models: [{ id: 'chat', name: 'Chat' }] }], failures: [] }
      },
      follow(request, signal) { calls.push(['follow', request]); return follow.iterate(signal) },
      async projections({ sessionId }) {
        if (sessionId === 's1') return { kind: 'sequenced', asOfSeq: 1, values: { inbox, subagentCatalog: [{ id: 'c1', mode: 'continuable', label: 'scan', name: 'lister', createdAt: 3 }, { id: 'x', mode: 'external', createdAt: 4 }] } }
        return { kind: 'sequenced', asOfSeq: 1, values: { title: 'child', tokenUsage: { uncachedInputTokens: 1, outputTokens: 2, cacheReadTokens: 3, cacheWriteTokens: 0 }, subagentTiming: { settledMs: 50 } } }
      },
      async state({ sessionId }) { return { cursor: 1, active: true, running: sessionId === 'c1', queue: [], pendingInput: [] } },
    },
  }
  if (legacy) {
    delete fake.controller.events
    delete fake.controller.state
  }
  return fake
}

function fakeWorkspaces() {
  return {
    list: () => [{ id: 'w1', title: 'repo', path: '/repo', sessionIds: ['s1'] }],
    archivedSessionIds: [],
    pinnedSessionIds: ['s1'],
    async archiveSession(id) {
      if (id === 'busy') throw new (class WorkspaceActiveSessionError extends Error {})('active')
      this.pinnedSessionIds = this.pinnedSessionIds.filter(item => item !== id)
      this.archivedSessionIds = [...this.archivedSessionIds, id]
    },
    async unarchiveSession(id) { this.archivedSessionIds = this.archivedSessionIds.filter(item => item !== id) },
    async pinSession(id) { this.pinnedSessionIds = [id, ...this.pinnedSessionIds] },
    async unpinSession(id) { this.pinnedSessionIds = this.pinnedSessionIds.filter(item => item !== id) },
  }
}

async function setup({ legacy = false, ...extra } = {}) {
  const fake = fakeController({ legacy })
  const workspaces = fakeWorkspaces()
  const bridge = new Bridge({ controller: fake.controller, workspaces, logger: quiet, version: 'test', ...extra })
  const server = await startServer({ bridge, token: TOKEN, host: '127.0.0.1', port: 0, logger: quiet })
  const stopFeed = bridge.startProjectionFeed()
  const handle = { port: server.port, close: async () => { stopFeed(); await server.close() } }
  return { fake, bridge, workspaces, handle, url: `ws://127.0.0.1:${handle.port}/v1/ws` }
}

/** Open a client that records every server message. */
function connect(url, token = TOKEN) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(url, { headers: { Authorization: `Bearer ${token}` } })
    const messages = []
    const waiters = []
    let seq = 0
    ws.onmessage = (event) => {
      const message = JSON.parse(event.data)
      messages.push(message)
      for (const waiter of [...waiters]) {
        if (waiter.match(message)) {
          waiters.splice(waiters.indexOf(waiter), 1)
          waiter.resolve(message)
        }
      }
    }
    ws.onerror = () => reject(new Error('connect failed'))
    ws.onopen = () => resolve({
      ws,
      messages,
      next(match) {
        const found = messages.find(match)
        if (found) {
          messages.splice(messages.indexOf(found), 1)
          return Promise.resolve(found)
        }
        return new Promise((done, fail) => {
          const timer = setTimeout(() => fail(new Error('timed out waiting for message')), 2000)
          waiters.push({ match, resolve: (m) => { clearTimeout(timer); messages.splice(messages.indexOf(m), 1); done(m) } })
        })
      },
      async call(op, params = {}) {
        const id = String(++seq)
        ws.send(JSON.stringify({ id, op, ...params }))
        const res = await this.next(m => m.t === 'res' && m.id === id)
        if (!res.ok) throw Object.assign(new Error(res.error.message), { code: res.error.code })
        return res.data
      },
    })
  })
}

test('rejects a wrong token', async () => {
  const { handle, url } = await setup()
  await assert.rejects(connect(url, 'wrong-token-xxxxxxxxxx'))
  await handle.close()
})

test('health endpoint is open', async () => {
  const { handle } = await setup()
  const res = await fetch(`http://127.0.0.1:${handle.port}/v1/health`)
  assert.deepEqual(await res.json(), {
    ok: true, protocol: 1, version: 'test', runtime: 'node',
    dsh: { version: null, api: ['control', 'page', 'events', 'state', 'projections'] }, tunnel: null,
  })
  await handle.close()
})

test('list, create, prompt, cancel, models and older history', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.equal(hello.protocol, 1)
  assert.ok(!hello.features.includes('hdc-relay'))
  assert.deepEqual(hello.approvals, [])

  const list = await c.call('sessions.list')
  assert.deepEqual(list.sessions, [{ id: 's1', title: 'One', updatedAt: 5, running: false, blank: false, live: false, workspaceId: 'w1', pinned: true }])
  assert.deepEqual(list.workspaces, [{ id: 'w1', title: 'repo', path: '/repo' }])

  assert.deepEqual(await c.call('sessions.create', { workspaceId: 'w1' }), { sessionId: 's2' })
  const prompt = await c.call('sessions.prompt', { sessionId: 's1', text: 'hi', mode: 'steer', requestId: 'r1' })
  assert.deepEqual(prompt, { accepted: true, requestId: 'r1' })
  await c.call('sessions.cancel', { sessionId: 's1' })
  const older = await c.call('sessions.older', { sessionId: 's1', beforeSeq: 10 })
  assert.deepEqual(older.items, [{ k: 'turn_start', seq: 1, time: 1, turn: 1 }])
  assert.equal(older.firstSeq, 1)
  const models = await c.call('models.list')
  assert.equal(models.groups[0].models[0].id, 'chat')

  assert.deepEqual(fake.calls.find(call => call[0] === 'prompt')[1], {
    requestId: 'r1', sessionId: 's1', mode: 'steer', content: [{ type: 'text', text: 'hi' }],
  })
  await assert.rejects(c.call('sessions.prompt', {}), /sessionId is required/)
  await assert.rejects(c.call('nope'), /unknown op/)
  c.ws.close()
  await handle.close()
})

test('follow streams snapshot, live deltas, items and projections', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({
    type: 'snapshot',
    header: { cwd: '/repo' },
    cursor: 3,
    hasMore: true,
    records: [
      { type: 'event', event: { type: 'user/message', seq: 2, time: 1, surfaceOp: 'append', data: { id: 'u', content: [{ type: 'text', text: 'q' }], source: { kind: 'user' } } } },
    ],
    projections: { asOfSeq: 3, values: { title: 'One', inbox: { 'next-turn': [], 'next-step': [] } } },
    assistantStream: { revision: 2, activeAttempt: { attemptId: 'a1', startedAfterSeq: 3, turn: 1, step: 1, nextIndex: 1, stream: [{ type: 'text-chunks', time0: 0, index: 0, dt: [0], texts: ['Hel'] }] } },
  })
  const snapshot = await c.next(m => m.t === 'snapshot')
  assert.equal(snapshot.title, 'One')
  assert.equal(snapshot.cwd, '/repo')
  assert.equal(snapshot.items[0].text, 'q')
  assert.deepEqual(snapshot.live, { attemptId: 'a1', turn: 1, step: 1, blocks: [{ index: 0, kind: 'text', text: 'Hel' }] })

  fake.follow.push({ type: 'assistant-stream', frame: { type: 'chunk', attemptId: 'a1', revision: 3, index: 1, time: 2, chunk: { type: 'text-delta', index: 0, text: 'lo' } } })
  fake.follow.push({ type: 'assistant-stream', frame: { type: 'chunk', attemptId: 'a1', revision: 4, index: 2, time: 2, chunk: { type: 'text-delta', index: 0, text: '!' } } })
  const delta = await c.next(m => m.t === 'live' && m.op === 'delta')
  assert.deepEqual(delta.deltas, [{ index: 0, kind: 'text', text: 'lo!' }])

  fake.follow.push({ type: 'event', event: { type: 'assistant/message', seq: 4, time: 3, data: { turn: 1, step: 1, message: { id: 'm', content: [{ type: 'text', text: 'Hello!' }] }, stream: [] } } })
  fake.follow.push({ type: 'assistant-stream', frame: { type: 'end', attemptId: 'a1', revision: 5, index: 3, outcome: { kind: 'committed', eventType: 'assistant/message', seq: 4 } } })
  const item = await c.next(m => m.t === 'item')
  assert.equal(item.item.blocks[0].text, 'Hello!')
  const end = await c.next(m => m.t === 'live' && m.op === 'end')
  assert.deepEqual({ committed: end.committed, seq: end.seq }, { committed: true, seq: 4 })

  // Projection at the snapshot cut is dropped, a later one is forwarded.
  fake.project('s1', 3, [{ key: 'title', val: 'stale' }])
  fake.project('other', 9, [{ key: 'inbox', val: { 'next-turn': [], 'next-step': [] } }])
  fake.project('s1', 5, [{ key: 'title', val: 'Two' }, { key: 'inbox', val: { 'next-turn': [{ id: 'q', content: [{ type: 'text', text: 'more' }] }], 'next-step': [] } }])
  const projection = await c.next(m => m.t === 'projection')
  assert.equal(projection.title, 'Two')
  assert.deepEqual(projection.queue, [{ id: 'q', text: 'more', placement: 'queued' }])
  c.ws.close()
  await handle.close()
})

test('follow resumes from afterSeq without resending held items', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1', afterSeq: 2 })
  fake.follow.push({
    type: 'snapshot', header: {}, cursor: 3, hasMore: false,
    records: [
      { type: 'event', event: { type: 'turn/start', seq: 1, time: 1, data: { turn: 1 } } },
      { type: 'event', event: { type: 'user/message', seq: 2, time: 1, data: { id: 'u', content: [{ type: 'text', text: 'old' }], source: { kind: 'user' } } } },
      { type: 'event', event: { type: 'turn/end', seq: 3, time: 1, data: { turn: 1, reason: { kind: 'completed' } } } },
    ],
    projections: { asOfSeq: 3, values: {} },
  })
  const snapshot = await c.next(m => m.t === 'snapshot')
  assert.equal(snapshot.resumed, true)
  assert.deepEqual(snapshot.items.map(i => i.seq), [3])
  c.ws.close()
  await handle.close()
})

test('approval goes to phone and desktop; phone answer wins and withdraws desktop prompt', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  let downstreamSignal
  const next = () => new Promise((_resolve, reject) => {
    downstreamSignal = request.signal
    request.signal.addEventListener('abort', () => reject(new Error('withdrawn')), { once: true })
  })
  const original = new AbortController()
  const request = { agent: { id: 's1', session: { id: 's1' } }, toolName: 'bash', callId: 'c1', reason: 'rm -rf', signal: original.signal }
  const pending = bridge.requestApproval(request, next)
  const ask = await c.next(m => m.t === 'approval')
  assert.equal(ask.approval.toolName, 'bash')
  assert.equal(ask.approval.sessionId, 's1')
  await c.call('approval.answer', { approvalId: ask.approval.id, outcome: 'allowed-once' })
  assert.equal(await pending, 'allowed-once')
  assert.equal(downstreamSignal.aborted, true)
  const done = await c.next(m => m.t === 'approval-done')
  assert.equal(done.outcome, 'allowed-once')
  assert.equal(original.signal.aborted, false)
  c.ws.close()
  await handle.close()
})

test('approval answered on desktop clears the phone card', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  const request = { agent: { id: 's1', session: { id: 's1' } }, toolName: 'bash' }
  const pending = bridge.requestApproval(request, () => Promise.resolve('rejected'))
  assert.equal(await pending, 'rejected')
  await c.next(m => m.t === 'approval')
  const done = await c.next(m => m.t === 'approval-done')
  assert.equal(done.outcome, 'rejected')
  assert.equal(bridge.pendingApprovals().length, 0)
  c.ws.close()
  await handle.close()
})

test('approval without a phone passes straight through', async () => {
  const { bridge, handle } = await setup()
  assert.equal(await bridge.requestApproval({ agent: { id: 's' }, toolName: 'x' }, () => Promise.resolve('rejected')), 'rejected')
  // With no phone a downstream failure is DSH's own outcome, not a wait for a phone.
  await assert.rejects(bridge.requestApproval({ agent: { id: 's' }, toolName: 'x' }, () => Promise.reject(new Error('no ui'))), /no ui/)
  assert.equal(bridge.pendingApprovals().length, 0)
  await handle.close()
})

test('an approval raised before the phone connects is offered in hello', async () => {
  const { bridge, handle, url } = await setup()
  const pending = bridge.requestApproval({ agent: { id: 's1' }, toolName: 'bash' }, () => new Promise(() => {}))
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.equal(hello.runtime, 'node')
  assert.equal(hello.approvals.length, 1)
  await c.call('approval.answer', { approvalId: hello.approvals[0].id, outcome: 'rejected' })
  assert.equal(await pending, 'rejected')
  c.ws.close()
  await handle.close()
})

test('questions race phone and desktop; the phone answer is normalised per question', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  let withdrawn = false
  const request = {
    agent: { id: 's1', session: { id: 's1' } },
    wait: { callId: 'call-1', timed: true },
    questions: [
      { id: 'q1', question: 'Which?', options: [{ label: 'A' }, { label: 'B' }] },
      { id: 'q2', question: 'Also?', options: [{ label: 'X' }, { label: 'Y' }], multiSelect: true },
      { id: 'plan', question: 'Approve plan?', detail: '# Plan', options: [{ label: 'Approve' }, { label: 'Revise' }], intent: { kind: 'plan-review', approve: 'Approve' } },
    ],
  }
  const next = () => new Promise((_resolve, reject) => {
    request.signal.addEventListener('abort', () => { withdrawn = true; reject(new Error('withdrawn')) }, { once: true })
  })
  const pending = bridge.requestQuestion(request, next)
  const ask = await c.next(m => m.t === 'question')
  assert.equal(ask.question.callId, 'call-1')
  assert.equal(ask.question.timed, true)
  assert.equal(ask.question.questions[2].intent.kind, 'plan-review')
  await c.call('question.answer', {
    questionId: ask.question.id,
    answers: [{ id: 'q1', selected: ['B', 'A'] }, { id: 'q2', selected: ['X', 'Z', 'Y'], custom: 'more' }],
  })
  assert.deepEqual(await pending, {
    answers: [{ id: 'q1', selected: ['B'] }, { id: 'q2', selected: ['X', 'Y'], custom: 'more' }, { id: 'plan', selected: [] }],
  })
  assert.equal(withdrawn, true)
  assert.equal((await c.next(m => m.t === 'question-done')).outcome, 'answered')
  c.ws.close()
  await handle.close()
})

test('a desktop countdown that ends is passed through as a timeout', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  const timeout = Object.assign(new Error('timed out'), { code: 'ASK_TIMED_OUT' })
  await assert.rejects(bridge.requestQuestion({ agent: { id: 's1' }, questions: [{ id: 'q', question: '?' }] }, () => Promise.reject(timeout)), /timed out/)
  assert.equal((await c.next(m => m.t === 'question-done')).outcome, 'timeout')
  await c.next(m => m.t === 'question')
  // With a phone connected, a missing desktop answerer leaves the phone to answer.
  const noUi = Object.assign(new Error('none'), { code: 'NO_PROVIDER' })
  const pending = bridge.requestQuestion({ agent: { id: 's1' }, questions: [{ id: 'q', question: '?', options: [{ label: 'ok' }] }] }, () => Promise.reject(noUi))
  const ask = await c.next(m => m.t === 'question')
  await c.call('question.answer', { questionId: ask.question.id, answers: [{ id: 'q', selected: ['ok'] }] })
  assert.deepEqual(await pending, { answers: [{ id: 'q', selected: ['ok'] }] })
  c.ws.close()
  await handle.close()
})

test('single-select custom text replaces the choice', () => {
  const questions = questionItems([{ id: 'q', question: '?', options: [{ label: 'a' }] }, { question: 'no id' }, null])
  assert.equal(questions.length, 1)
  assert.deepEqual(answerItems([{ id: 'q', selected: ['a'], custom: '  mine ' }], questions), [{ id: 'q', selected: [], custom: 'mine' }])
})

test('archive, unarchive, pin and unpin go through the workspace registry', async () => {
  const { handle, url, workspaces } = await setup()
  const c = await connect(url)
  await c.call('hello')
  assert.deepEqual(await c.call('sessions.archive', { sessionId: 's1' }), { archived: true, pinned: false })
  assert.deepEqual(await c.next(m => m.t === 'session-flags'), { t: 'session-flags', sessionId: 's1', archived: true, pinned: false })
  const list = await c.call('sessions.list')
  assert.equal(list.sessions[0].archived, true)
  assert.equal(list.sessions[0].pinned, undefined)
  assert.deepEqual(await c.call('sessions.unarchive', { sessionId: 's1' }), { archived: false, pinned: false })
  assert.deepEqual(await c.call('sessions.pin', { sessionId: 's1' }), { archived: false, pinned: true })
  assert.deepEqual(await c.call('sessions.unpin', { sessionId: 's1' }), { archived: false, pinned: false })
  assert.deepEqual(workspaces.pinnedSessionIds, [])
  await assert.rejects(c.call('sessions.archive', { sessionId: 'busy' }), err => err.code === 'busy')
  c.ws.close()
  await handle.close()
})

test('turn ends are announced with the last assistant text; subagents stay quiet', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  const session = { id: 's1', header: {} }
  bridge.onSessionEvent(session, { type: 'turn/start', data: { turn: 2 } })
  bridge.onSessionEvent(session, { type: 'assistant/message', data: { message: { content: [{ type: 'text', text: 'All done.' }] } } })
  bridge.onSessionEvent({ id: 'c1', header: { origin: 'subagent' } }, { type: 'turn/end', data: { turn: 1, reason: { kind: 'completed' } } })
  bridge.onSessionEvent(session, { type: 'turn/end', time: 9, data: { turn: 2, reason: { kind: 'completed' } } })
  assert.deepEqual(await c.next(m => m.t === 'turn'), { t: 'turn', sessionId: 's1', turn: 2, reason: 'completed', text: 'All done.', time: 9 })
  assert.equal(c.messages.some(m => m.t === 'turn' && m.sessionId === 'c1'), false)
  c.ws.close()
  await handle.close()
})

test('title changes reach phones that are not following the session', async () => {
  const sessions = new Map([['child', { header: { origin: 'subagent' } }], ['s9', { header: {} }]])
  const { fake, handle, url } = await setup({ sessionOf: id => sessions.get(id) })
  const c = await connect(url)
  await c.call('hello')
  fake.project('s9', 7, [{ key: 'tokenUsage', val: {} }, { key: 'title', val: 'Fix login' }])
  assert.deepEqual(await c.next(m => m.t === 'projection'), { t: 'projection', sessionId: 's9', seq: 7, title: 'Fix login' })
  fake.project('child', 1, [{ key: 'title', val: 'hidden' }])
  fake.project('s9', 8, [{ key: 'tokenUsage', val: {} }])
  await new Promise(resolve => setTimeout(resolve, 50))
  assert.equal(c.messages.some(m => m.t === 'projection'), false)
  c.ws.close()
  await handle.close()
})

test('DSH 0.2.1: queue and title changes arrive through the per-key control stream', async () => {
  assert.deepEqual(projectionChanges({ type: 'projection', sessionId: 's', seq: 1, key: 'title', value: 'x' }), [{ key: 'title', val: 'x' }])
  assert.deepEqual(projectionChanges({ type: 'baseline', value: {} }), [])
  const { fake, bridge, handle, url } = await setup({ legacy: true })
  assert.deepEqual(bridge.hostApi(), ['control', 'page', 'projections'])
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', header: { cwd: '/repo' }, cursor: 3, hasMore: true, records: [], projections: { asOfSeq: 3, values: {} } })
  await c.next(m => m.t === 'snapshot')
  fake.project('s1', 4, [{ key: 'inbox', val: { 'next-turn': [{ id: 'q', content: [{ type: 'text', text: 'wait' }], source: { kind: 'user', rpcId: 'r7' } }], 'next-step': [] } }])
  const queued = await c.next(m => m.t === 'projection' && m.queue)
  assert.deepEqual(queued.queue, [{ id: 'q', text: 'wait', placement: 'queued', rpcId: 'r7' }])
  fake.project('s1', 5, [{ key: 'inbox', val: { 'next-turn': [], 'next-step': [] } }])
  assert.deepEqual((await c.next(m => m.t === 'projection' && m.queue)).queue, [])
  c.ws.close()
  await handle.close()
})

test('DSH 0.2.1: older history pages through page() with the opening snapshot cut', async () => {
  const { fake, handle, url } = await setup({ legacy: true })
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', header: {}, cursor: 42, hasMore: true, records: [], projections: { asOfSeq: 42, values: {} } })
  await c.next(m => m.t === 'snapshot')
  const older = await c.call('sessions.older', { sessionId: 's1', beforeSeq: 10 })
  assert.deepEqual(older, { items: [{ k: 'turn_start', seq: 1, time: 1, turn: 1 }], hasMore: false, cursor: null, firstSeq: 1 })
  const page = fake.calls.find(call => call[0] === 'page')[1]
  assert.equal(page.throughSeq, 42)
  assert.equal(page.beforeSeq, 10)
  assert.deepEqual(page.address, { kind: 'session', sessionId: 's1' })
  c.ws.close()
  await handle.close()
})

test('DSH 0.2.1: the subagent directory reads running state from the live agent', async () => {
  const agents = new Map([['c1', { status: 'running' }]])
  const { handle, url } = await setup({ legacy: true, agentOf: id => agents.get(id) })
  const c = await connect(url)
  const dir = await c.call('sessions.subagents', { sessionId: 's1' })
  assert.equal(dir.children[0].running, true)
  assert.equal(dir.children[0].title, 'child')
  c.ws.close()
  await handle.close()
})

test('a queued message can be steered or removed by the request that sent it', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  fake.inbox['next-turn'].push({ id: 'm1', content: [{ type: 'text', text: 'later' }], source: { kind: 'user', rpcId: 'r1' } })
  assert.deepEqual(await c.call('sessions.queue', { sessionId: 's1', requestId: 'r1', action: 'steer' }), { accepted: true, itemId: 'm1' })
  assert.deepEqual(fake.calls.find(call => call[0] === 'updateQueue')[1], { sessionId: 's1', itemId: 'm1', action: { kind: 'steer' } })
  await assert.rejects(c.call('sessions.queue', { sessionId: 's1', requestId: 'gone', action: 'remove' }), err => err.code === 'not-queued')
  await assert.rejects(c.call('sessions.queue', { sessionId: 's1', action: 'remove' }), /itemId or requestId is required/)
  c.ws.close()
  await handle.close()
})

test('workspace registry changes are pushed once per burst with membership and flags', async () => {
  const { bridge, handle, url, workspaces } = await setup()
  const c = await connect(url)
  await c.call('hello')
  workspaces.archivedSessionIds = ['old']
  bridge.onWorkspacesChanged()
  bridge.onWorkspacesChanged()
  bridge.onSessionAdded({ sessionId: 's3', updatedAt: 1, running: false, blank: true, agentAvailable: true })
  const push = await c.next(m => m.t === 'workspaces')
  assert.deepEqual(push, {
    t: 'workspaces',
    workspaces: [{ id: 'w1', title: 'repo', path: '/repo', sessionIds: ['s1'] }],
    archived: ['old'],
    pinned: ['s1'],
  })
  await new Promise(resolve => setTimeout(resolve, 250))
  assert.equal(c.messages.some(m => m.t === 'workspaces'), false)
  c.ws.close()
  await handle.close()
})

test('an approval the desktop cannot ask waits for the phone', async () => {
  const { bridge, handle, url } = await setup()
  // No phone: DSH's own fail-closed outcome passes through.
  assert.equal(await bridge.requestApproval({ agent: { id: 's' }, toolName: 'x' }, () => Promise.resolve('unavailable')), 'unavailable')
  const c = await connect(url)
  await c.call('hello')
  const pending = bridge.requestApproval({ agent: { id: 's1' }, toolName: 'bash' }, () => Promise.resolve('unavailable'))
  const ask = await c.next(m => m.t === 'approval')
  await new Promise(resolve => setTimeout(resolve, 30))
  assert.equal(bridge.pendingApprovals().length, 1)
  await c.call('approval.answer', { approvalId: ask.approval.id, outcome: 'allowed-once' })
  assert.equal(await pending, 'allowed-once')
  c.ws.close()
  await handle.close()
})

test('a phone-only approval is released when the phone stays away', async () => {
  const { bridge, handle, url } = await setup({ phoneGraceMs: 60 })
  const c = await connect(url)
  await c.call('hello')
  const phoneOnly = bridge.requestApproval({ agent: { id: 's1' }, toolName: 'bash' }, () => Promise.resolve('unavailable'))
  let desktopAnswer
  const shared = bridge.requestApproval({ agent: { id: 's1' }, toolName: 'edit' }, () => new Promise((resolve) => { desktopAnswer = resolve }))
  await c.next(m => m.t === 'approval' && m.approval.toolName === 'edit')
  c.ws.close()
  assert.equal(await phoneOnly, 'unavailable')
  // The one the desktop is still showing is untouched and answered there.
  assert.equal(bridge.pendingApprovals().length, 1)
  desktopAnswer('allowed-once')
  assert.equal(await shared, 'allowed-once')
  await handle.close()
})

test('stopping the bridge leaves desktop prompts alone and releases phone-only ones', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  let desktopAnswer
  const shared = bridge.requestApproval({ agent: { id: 's1' }, toolName: 'edit' }, () => new Promise((resolve) => { desktopAnswer = resolve }))
  const phoneOnly = bridge.requestApproval({ agent: { id: 's1' }, toolName: 'bash' }, () => Promise.resolve('unavailable'))
  const noUi = Object.assign(new Error('none'), { code: 'NO_PROVIDER' })
  const question = bridge.requestQuestion({ agent: { id: 's1' }, questions: [{ id: 'q', question: '?' }] }, () => Promise.reject(noUi))
  await c.next(m => m.t === 'question')
  await new Promise(resolve => setTimeout(resolve, 20))
  bridge.dispose()
  assert.equal(await phoneOnly, 'unavailable')
  await assert.rejects(question, err => err.code === 'NO_PROVIDER')
  desktopAnswer('rejected')
  assert.equal(await shared, 'rejected')
  await handle.close()
})

test('a client can lengthen its heartbeat within bounds', async () => {
  const { handle, url } = await setup()
  const c = await connect(url)
  assert.deepEqual(await c.call('client.heartbeat', { intervalMs: 60_000 }), { intervalMs: 60_000 })
  assert.deepEqual(await c.call('client.heartbeat', { intervalMs: 1 }), { intervalMs: 10_000 })
  assert.deepEqual(await c.call('client.heartbeat', { intervalMs: 10_000_000 }), { intervalMs: 120_000 })
  c.ws.close()
  await handle.close()
})

test('status and session list events are broadcast', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  await c.call('hello')
  bridge.onStatus('s1', true)
  assert.deepEqual(await c.next(m => m.t === 'status'), { t: 'status', sessionId: 's1', running: true })
  bridge.onSessionAdded({ sessionId: 's3', updatedAt: 1, running: false, blank: true, agentAvailable: true })
  const added = await c.next(m => m.t === 'session')
  assert.equal(added.session.id, 's3')
  c.ws.close()
  await handle.close()
})

test('subagent directory and child follow address', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  const dir = await c.call('sessions.subagents', { sessionId: 's1' })
  assert.deepEqual(dir.children, [
    { id: 'c1', mode: 'continuable', createdAt: 3, label: 'scan', name: 'lister', title: 'child', usage: { uncachedInputTokens: 1, outputTokens: 2, cacheReadTokens: 3, cacheWriteTokens: 0 }, timing: { settledMs: 50 }, running: true },
    { id: 'x', mode: 'external', createdAt: 4 },
  ])
  await c.call('sessions.follow', { sessionId: 'c1', parentId: 's1', mode: 'continuable' })
  const follow = fake.calls.find(call => call[0] === 'follow')[1]
  assert.deepEqual(follow.address, { kind: 'subagent', parentSessionId: 's1', childSessionId: 'c1', mode: 'continuable' })
  await assert.rejects(c.call('subagents.interrupt', { childSessionId: 'c1' }), /not available/)
  c.ws.close()
  await handle.close()
})

test('snapshot forwards stats, usage, pressure and subagent projections', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', header: {}, cursor: 1, hasMore: false, records: [], projections: { asOfSeq: 1, values: {
    sessionStats: { turns: 1 }, tokenUsage: { outputTokens: 2 }, contextPressure: { contextWindow: 9 }, subagentCatalog: [{ id: 'c' }],
  } } })
  const snap = await c.next(m => m.t === 'snapshot')
  assert.deepEqual([snap.stats, snap.usage, snap.pressure, snap.subagents, snap.timing], [{ turns: 1 }, { outputTokens: 2 }, { contextWindow: 9 }, [{ id: 'c' }], null])
  fake.project('s1', 5, [{ key: 'tokenUsage', val: { outputTokens: 7 } }])
  const update = await c.next(m => m.t === 'projection')
  assert.deepEqual(update.usage, { outputTokens: 7 })
  c.ws.close()
  await handle.close()
})

// --- 0.5.0: frpc supervisor, phone files and image previews -------------------------------
import { classifyLine, startTunnel } from '../lib/tunnel.js'
import { mkdtempSync, writeFileSync as writeFile2, mkdirSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join as join2 } from 'node:path'
import { EventEmitter } from 'node:events'

test('frpc log lines map to tunnel states', () => {
  assert.equal(classifyLine('2026/11/11 [I] [proxy_manager.go:1] [dsh] start proxy success')?.state, 'connected')
  assert.equal(classifyLine('[E] login to the server failed: dial tcp: i/o timeout')?.state, 'error')
  assert.equal(classifyLine('[I] something unrelated'), undefined)
})

test('tunnel is absent without frpc, supervised and stopped with it', async () => {
  const home = mkdtempSync(join2(tmpdir(), 'tunnel-'))
  const paths = { home, binary: join2(home, 'frpc'), config: join2(home, 'frpc.toml'), pidFile: join2(home, 'frpc.pid') }
  const absent = startTunnel({ paths, logger: { info() {} } })
  assert.equal(absent.state.state, 'absent')
  absent.stop()
  writeFile2(paths.binary, ''); writeFile2(paths.config, '')
  const spawned = []
  const spawnImpl = () => {
    const proc = new EventEmitter()
    proc.stdout = new EventEmitter(); proc.stderr = new EventEmitter()
    proc.pid = 4242; proc.exitCode = null
    proc.kill = () => { proc.killed = true }
    spawned.push(proc)
    return proc
  }
  const seen = []
  const tunnel = startTunnel({ paths, spawnImpl, logger: { info() {} }, onChange: (s) => seen.push(s.state) })
  assert.equal(spawned.length, 1)
  spawned[0].stdout.emit('data', Buffer.from('[I] start proxy success\n'))
  assert.equal(tunnel.state.state, 'connected')
  tunnel.stop()
  assert.equal(spawned[0].killed, true)
  assert.deepEqual(seen, ['starting', 'connected', 'stopped'])
})

// --- 0.6.0: branch, retry and slash commands ---------------------------------------------
import { increasedForkTitle } from '../lib/bridge.js'
import { translateEvent as translate6 } from '../lib/translate.js'

test('branch titles count up like the desktop', () => {
  assert.equal(increasedForkTitle('Plan', new Set()), 'Plan (1)')
  assert.equal(increasedForkTitle('Plan (1)', new Set(['Plan (2)'])), 'Plan (3)')
  assert.equal(increasedForkTitle('计划（2）', new Set()), '计划（3）')
})

test('fork cuts at the given seq, titles the branch and keeps the model', async () => {
  const { fake, handle, url } = await setup()
  const forks = []
  const renames = []
  const models = []
  fake.controller.fork = async (request) => { forks.push(request); return { sessionId: 's9' } }
  fake.controller.rename = async (request) => { renames.push(request); return { title: request.title, seq: 1 } }
  fake.controller.selectModel = async (request) => { models.push(request); return { selected: true } }
  const projections = fake.controller.projections
  fake.controller.projections = async (request) => {
    const value = await projections(request)
    return request.sessionId === 's1' ? { ...value, values: { ...value.values, modelSelection: { provider: 'deepseek', model: 'chat', reasoningEffort: 'high' } } } : value
  }
  const c = await connect(url)
  assert.ok((await c.call('hello')).features.includes('fork'))
  const res = await c.call('sessions.fork', { sessionId: 's1', atSeq: 12 })
  assert.deepEqual(res, { sessionId: 's9', title: 'One (1)', model: { provider: 'deepseek', model: 'chat', reasoningEffort: 'high' } })
  assert.deepEqual(forks, [{ sessionId: 's1', atSeq: 12 }])
  assert.deepEqual(renames, [{ sessionId: 's9', title: 'One (1)' }])
  assert.deepEqual(models, [{ sessionId: 's9', provider: 'deepseek', model: 'chat', reasoningEffort: 'high' }])
  await assert.rejects(c.call('sessions.fork', { sessionId: 's1', atSeq: -1 }), /non-negative/)
  fake.controller.fork = async () => { throw Object.assign(new Error('no turn'), { code: 'session/fork-unavailable' }) }
  await assert.rejects(c.call('sessions.fork', { sessionId: 's1' }), (error) => error.code === 'fork-unavailable')
  c.ws.close()
  await handle.close()
})

test('retry sends the empty continuation and explains a refusal', async () => {
  const { fake, handle, url } = await setup()
  const c = await connect(url)
  const res = await c.call('sessions.retry', { sessionId: 's1', requestId: 'r7' })
  assert.deepEqual(res, { accepted: true, requestId: 'r7' })
  assert.deepEqual(fake.calls.find(call => call[0] === 'prompt')[1], { requestId: 'r7', sessionId: 's1', mode: 'queue', content: [] })
  fake.controller.prompt = async () => { throw Object.assign(new Error('busy'), { code: 'session/agent-busy' }) }
  await assert.rejects(c.call('sessions.retry', { sessionId: 's1' }), (error) => error.code === 'not-retryable')
  fake.controller.prompt = async () => { throw Object.assign(new Error('empty'), { code: 'gateway/bad-request' }) }
  await assert.rejects(c.call('sessions.retry', { sessionId: 's1' }), (error) => error.code === 'unsupported')
  c.ws.close()
  await handle.close()
})

test('paired file completion is scoped to the session and projects paths only', async () => {
  const agent = { id: 'agent-s1' }
  const calls = []
  const { fake, handle, url } = await setup({ fileReferences: {
    async list(target, query, signal) {
      assert.equal(target, agent)
      assert.ok(signal instanceof AbortSignal)
      calls.push(query)
      return [{ path: 'docs/my notes.md', kind: 'file', body: 'private content' },
        { path: '../outside', kind: 'file' }, { path: 'docs', kind: 'directory' }]
    },
  } })
  fake.controller.resolveAgent = async id => id === 's1' ? { agent } : { error: { code: 'not-found' } }
  const c = await connect(url)
  try {
    assert.ok((await c.call('hello')).features.includes('file-references'))
    assert.deepEqual(await c.call('files.complete', { sessionId: 's1', query: 'doc' }),
      { items: [{ path: 'docs/my notes.md', kind: 'file' }, { path: 'docs', kind: 'directory' }] })
    await assert.rejects(c.call('files.complete', { sessionId: 's1', query: '../' }), error => error.code === 'bad-request')
    await assert.rejects(c.call('files.complete', { sessionId: 'other', query: '' }), error => error.code === 'not-found')
    assert.deepEqual(calls, ['doc'])
  } finally {
    c.ws.close()
    await handle.close()
  }
})

test('slash commands are listed and run on the session agent', async () => {
  const agent = { id: 'agent-s1' }
  const runs = []
  const commands = {
    list: (target) => { assert.equal(target, agent); return [{ name: 'compact', description: 'Compact history' }, { name: 'goal', description: 'Set a goal', input: { hint: '<text>' } }] },
    async execute(target, line, attachments, signal) {
      assert.equal(target, agent)
      assert.deepEqual(attachments, [])
      assert.ok(signal instanceof AbortSignal)
      runs.push(line)
      return line.startsWith('/compact') ? { commandId: 'cmd-1', result: { kind: 'success', text: 'Compacted 3 history items' } } : undefined
    },
  }
  const { fake, handle, url } = await setup({ commands })
  fake.controller.resolveAgent = async (sessionId) => sessionId === 's1' ? { agent } : { error: { code: 'session/not-found' } }
  const c = await connect(url)
  assert.ok((await c.call('hello')).features.includes('commands'))
  assert.deepEqual(await c.call('commands.list', { sessionId: 's1' }), { commands: [
    { name: 'compact', description: 'Compact history' }, { name: 'goal', description: 'Set a goal', hint: '<text>' },
  ] })
  assert.deepEqual(await c.call('commands.run', { sessionId: 's1', line: ' /compact ' }), { commandId: 'cmd-1', kind: 'success', text: 'Compacted 3 history items' })
  await assert.rejects(c.call('commands.run', { sessionId: 's1', line: '/nope' }), (error) => error.code === 'unknown-command')
  await assert.rejects(c.call('commands.run', { sessionId: 's1', line: 'hello' }), (error) => error.code === 'bad-request')
  await assert.rejects(c.call('commands.list', { sessionId: 'zz' }), (error) => error.code === 'not-found')
  assert.deepEqual(runs, ['/compact', '/nope'])
  c.ws.close()
  await handle.close()
})

test('command events become notices', () => {
  assert.deepEqual(translate6({ type: 'command/run', seq: 4, time: 9, data: { commandId: 'c1', name: 'goal', args: ' ship it ', source: { kind: 'user' } } }),
    { k: 'notice', seq: 4, time: 9, code: 'command', id: 'c1', text: '/goal ship it' })
  assert.deepEqual(translate6({ type: 'command/done', seq: 5, time: 10, data: { commandId: 'c1', kind: 'error', text: 'busy' } }),
    { k: 'notice', seq: 5, time: 10, code: 'command_done', id: 'c1', kind: 'error', text: 'busy' })
})

test('the opening snapshot says whether the session is running now', async () => {
  const { fake, handle, url } = await setup()
  let running = true
  fake.controller.state = async () => ({ cursor: 3, active: true, running, queue: [], pendingInput: [] })
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1', afterSeq: 1 })
  const snapshotFrame = {
    type: 'snapshot', header: {}, cursor: 3, hasMore: false,
    records: [
      { type: 'event', event: { type: 'turn/start', seq: 1, time: 1, data: { turn: 1 } } },
      { type: 'event', event: { type: 'turn/end', seq: 3, time: 1, data: { turn: 1, reason: { kind: 'completed' } } } },
    ],
    projections: { asOfSeq: 3, values: {} },
  }
  fake.follow.push(snapshotFrame)
  assert.equal((await c.next(m => m.t === 'snapshot')).running, true)
  // Reopened after the turn finished while the phone was away: the snapshot itself says idle.
  running = false
  await c.call('sessions.follow', { sessionId: 's1', afterSeq: 1 })
  fake.follow.push(snapshotFrame)
  assert.equal((await c.next(m => m.t === 'snapshot')).running, false)
  c.ws.close()
  await handle.close()
})

test('a streaming attempt in the snapshot counts as running even before state catches up', async () => {
  const { fake, handle, url } = await setup()
  fake.controller.state = async () => ({ cursor: 3, active: true, running: false, queue: [], pendingInput: [] })
  const c = await connect(url)
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({
    type: 'snapshot', header: {}, cursor: 3, hasMore: false, records: [], projections: { asOfSeq: 3, values: {} },
    assistantStream: { revision: 1, activeAttempt: { attemptId: 'a1', startedAfterSeq: 3, turn: 1, step: 1, nextIndex: 0, stream: [] } },
  })
  assert.equal((await c.next(m => m.t === 'snapshot')).running, true)
  c.ws.close()
  await handle.close()
})

test('after a turn ends an idle session is announced idle once, even if its status event was lost', async () => {
  const { fake, bridge, handle, url } = await setup()
  let running = true
  fake.controller.state = async () => ({ cursor: 3, active: true, running, queue: [], pendingInput: [] })
  const c = await connect(url)
  await c.call('hello')
  bridge.onStatus('s1', true)
  await c.next(m => m.t === 'status' && m.running === true)
  // The Agent went idle but DSH's status event never arrived.
  running = false
  bridge.onSessionEvent({ id: 's1', header: {} }, { type: 'turn/end', time: 9, data: { turn: 1, reason: { kind: 'completed' } } })
  assert.deepEqual(await c.next(m => m.t === 'status'), { t: 'status', sessionId: 's1', running: false })
  // Already announced idle: the next turn end check stays quiet.
  bridge.onSessionEvent({ id: 's1', header: {} }, { type: 'turn/end', time: 10, data: { turn: 2, reason: { kind: 'completed' } } })
  await new Promise(resolve => setTimeout(resolve, 700))
  assert.equal(c.messages.some(m => m.t === 'status'), false)
  // A subagent child is checked the same way.
  bridge.onStatus('c9', true)
  await c.next(m => m.t === 'status' && m.sessionId === 'c9')
  bridge.onSessionEvent({ id: 'c9', header: { origin: 'subagent' } }, { type: 'turn/end', time: 11, data: { turn: 1, reason: { kind: 'completed' } } })
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'c9'), { t: 'status', sessionId: 'c9', running: false })
  c.ws.close()
  await handle.close()
})

test('a session still running after its turn ends is not announced idle', async () => {
  const { fake, bridge, handle, url } = await setup()
  fake.controller.state = async () => ({ cursor: 3, active: true, running: true, queue: [], pendingInput: [] })
  const c = await connect(url)
  await c.call('hello')
  bridge.onSessionEvent({ id: 's1', header: {} }, { type: 'turn/end', time: 9, data: { turn: 1, reason: { kind: 'completed' } } })
  await new Promise(resolve => setTimeout(resolve, 700))
  assert.equal(c.messages.some(m => m.t === 'status'), false)
  c.ws.close()
  await handle.close()
})

test('a disposed session is announced idle and removed', async () => {
  const { bridge, handle, url } = await setup()
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.ok(hello.features.includes('snapshot-running'))
  assert.ok(hello.features.includes('session-removed'))
  bridge.onSessionRemoved('s1')
  assert.deepEqual(await c.next(m => m.t === 'status'), { t: 'status', sessionId: 's1', running: false })
  assert.deepEqual(await c.next(m => m.t === 'session-removed'), { t: 'session-removed', sessionId: 's1' })
  c.ws.close()
  await handle.close()
})

test('DSH 0.2.3: the model catalog comes from modelController', async () => {
  const models = { async catalog() { return { default: { provider: 'mock', model: 'm' }, groups: [{ id: 'mock', name: 'Mock', models: [{ id: 'm', name: 'M' }] }], failures: [] } } }
  const { fake, handle, url } = await setup({ models })
  delete fake.controller.modelCatalog
  const c = await connect(url)
  const catalog = await c.call('models.list')
  assert.deepEqual(catalog.default, { provider: 'mock', model: 'm' })
  assert.equal(catalog.groups[0].models[0].id, 'm')
  c.ws.close()
  await handle.close()
})

test('without any model catalog the phone is told it is unavailable', async () => {
  const { fake, handle, url } = await setup()
  delete fake.controller.modelCatalog
  const c = await connect(url)
  await assert.rejects(c.call('models.list'), error => error.code === 'unavailable')
  c.ws.close()
  await handle.close()
})

test('changed files, their diffs, full tool results and action cards', async () => {
  const agent = { id: 'agent-s1' }
  const workspaceChanges = {
    summary: (sessionId, seq) => sessionId === 's1' && seq === 12
      ? { turn: 2, cwd: '/repo', total: 2, added: 5, deleted: 1, files: [
        { path: 'a.kt', display: 'a.kt', added: 4, deleted: 1 }, { path: 'logo.png', display: 'logo.png', added: 0, deleted: 0, binary: true }] }
      : undefined,
    async diff(sessionId, seq, index, signal) {
      assert.ok(signal instanceof AbortSignal)
      if (index === 1) return { kind: 'binary', path: 'logo.png', display: 'logo.png' }
      return index === 0 ? { kind: 'text', path: 'a.kt', display: 'a.kt', before: true, after: true, coarse: false,
        hunks: [{ oldStart: 1, oldLines: 2, newStart: 1, newLines: 2, lines: [' a', '-b', '+c'] }] } : undefined
    },
  }
  const acts = []
  const actionCards = {
    async act(target, cardId, verb) {
      assert.equal(target, agent)
      acts.push([cardId, verb])
      return verb === 'dismiss' ? { status: 'settled', decision: { cardId, action: 'enable_official_plugin', phase: 'dismissed' } } : { status: 'refused', reason: 'unavailable' }
    },
  }
  const { fake, handle, url } = await setup({ workspaceChanges, actionCards })
  fake.controller.resolveAgent = async () => ({ agent })
  fake.controller.events = async (request) => {
    fake.calls.push(['events', request])
    return { records: [
      { type: 'event', event: { type: 'assistant/message', seq: 8, time: 1, data: {} } },
      { type: 'event', event: { type: 'tool/result', seq: 9, time: 1, data: { message: { toolCallId: 'c', content: [{ type: 'text', text: 'z'.repeat(9000) }] } } } },
    ], hasMore: true }
  }
  const c = await connect(url)
  const hello = await c.call('hello')
  for (const feature of ['tool-meta', 'tool-result', 'changes', 'action-cards']) assert.ok(hello.features.includes(feature), feature)
  assert.deepEqual(await c.call('changes.summary', { sessionId: 's1', seq: 12 }), { available: true, turn: 2, total: 2, added: 5, deleted: 1, files: [
    { path: 'a.kt', display: 'a.kt', added: 4, deleted: 1 }, { path: 'logo.png', display: 'logo.png', added: 0, deleted: 0, binary: true }] })
  assert.deepEqual(await c.call('changes.summary', { sessionId: 's1', seq: 99 }), { available: false })
  assert.deepEqual(await c.call('changes.diff', { sessionId: 's1', seq: 12, index: 0 }), { available: true, kind: 'text', path: 'a.kt', display: 'a.kt',
    before: true, after: true, coarse: false, hunks: [{ oldStart: 1, oldLines: 2, newStart: 1, newLines: 2, lines: [' a', '-b', '+c'] }] })
  assert.deepEqual(await c.call('changes.diff', { sessionId: 's1', seq: 12, index: 1 }), { available: true, kind: 'binary', path: 'logo.png', display: 'logo.png' })
  assert.deepEqual(await c.call('changes.diff', { sessionId: 's1', seq: 12, index: 7 }), { available: false })
  await assert.rejects(c.call('changes.diff', { sessionId: 's1', seq: -1, index: 0 }), (error) => error.code === 'bad-request')
  const full = await c.call('tools.result', { sessionId: 's1', seq: 9 })
  assert.equal(full.text.length, 9000)
  assert.deepEqual(fake.calls.at(-1), ['events', { address: { kind: 'session', sessionId: 's1' }, beforeSeq: 10, maxMessages: 1 }])
  await assert.rejects(c.call('tools.result', { sessionId: 's1', seq: 8 }), (error) => error.code === 'not-found')
  assert.deepEqual(await c.call('actionCards.act', { sessionId: 's1', cardId: 'm1', verb: 'dismiss' }), { status: 'settled', phase: 'dismissed' })
  assert.deepEqual(await c.call('actionCards.act', { sessionId: 's1', cardId: 'm1', verb: 'enable' }), { status: 'refused', reason: 'unavailable' })
  assert.deepEqual(acts, [['m1', 'dismiss'], ['m1', 'enable']])
  c.ws.close()
  await handle.close()
})

test('without the optional services the phone is told they are unavailable', async () => {
  const { handle, url } = await setup()
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.ok(!hello.features.includes('changes'))
  assert.ok(!hello.features.includes('action-cards'))
  await assert.rejects(c.call('changes.summary', { sessionId: 's1', seq: 1 }), (error) => error.code === 'unavailable')
  await assert.rejects(c.call('actionCards.act', { sessionId: 's1', cardId: 'm', verb: 'dismiss' }), (error) => error.code === 'unavailable')
  c.ws.close()
  await handle.close()
})

test('action card projections carry title, brief and the latest phase', async () => {
  const { actionCardItems } = await import('../lib/bridge.js')
  assert.deepEqual(actionCardItems({
    proposals: { m1: { cardId: 'm1', turn: 3, action: 'enable_official_plugin', title: 'Browser', brief: 'Lets the agent browse', details: { plugin: 'x' } },
      m2: { cardId: 'm2', turn: 4, action: 'create_personalized_page', title: 'Page', brief: 'Make a page', details: {} } },
    decisions: { m1: { cardId: 'm1', action: 'enable_official_plugin', phase: 'enabled' } },
  }), [
    { cardId: 'm1', turn: 3, action: 'enable_official_plugin', title: 'Browser', brief: 'Lets the agent browse', phase: 'enabled' },
    { cardId: 'm2', turn: 4, action: 'create_personalized_page', title: 'Page', brief: 'Make a page' },
  ])
  assert.deepEqual(actionCardItems(null), [])
})

test('permission presets, plan, goal, background jobs and agent presets are controllable from the phone', async () => {
  const agent = { id: 'agent-s1' }
  const sets = []
  const permissionPresets = {
    catalog: () => ({ options: [{ value: 'read-only', name: 'Read only', description: 'No writes' }, { value: 'full-access', name: 'Full access' }],
      defaultOptions: [], defaultPreset: 'read-only' }),
    setPreset(request) {
      sets.push(request)
      if (request.preset === 'nope') throw new Error('unknown preset "nope"')
      return { currentValue: request.preset }
    },
  }
  let goal = { id: 'g1', revision: 2, objective: 'Ship it', phase: 'active', maxGoalRounds: 10, roundsStarted: 3, createdAt: 1, updatedAt: 2, activation: 'armed' }
  const goalCalls = []
  const goals = {
    get: target => { assert.equal(target, agent); return goal ?? undefined },
    create: (target, request) => { goalCalls.push(['create', request]); goal = { ...goal, id: 'g2', revision: 1, objective: request.objective, roundsStarted: 0 }; return goal },
    edit: (target, ref, request) => { goalCalls.push(['edit', ref, request]); goal = { ...goal, revision: goal.revision + 1, objective: request.objective }; return goal },
    pause: (target, ref) => { goalCalls.push(['pause', ref]); goal = { ...goal, revision: goal.revision + 1, phase: 'paused' }; return goal },
    resume: (target, ref) => { goalCalls.push(['resume', ref]); throw new Error('goal "g1" exhausted 10 goal rounds') },
    complete: (target, ref) => { goalCalls.push(['complete', ref]); return goal },
    clear: (target, ref) => { goalCalls.push(['clear', ref]); goal = null; return ref },
  }
  const listeners = []
  const job = { id: 'bash-1', kind: 'bash', label: 'npm run dev', status: 'running', progress: 'watching', startedAt: 5, output: { total: 12, earliest: 0 } }
  const killed = []
  const jobs = {
    list: caller => caller === 's1' ? [job] : [],
    get: (id, caller) => { if (id !== 'bash-1' || caller !== 's1') throw new Error(`unknown job ${id}`); return job },
    readAt: (id, from) => ({ chunks: [{ at: 0, text: 'hello world\n'.slice(from), channel: 'stdout' }], next: 12, lossy: false }),
    kill: (id, caller, reason) => { killed.push([id, caller, reason]); return 'requested' },
    events: { subscribe(filter, listener) { listeners.push([filter, listener]); return () => listeners.splice(listeners.findIndex(item => item[1] === listener), 1) } },
  }
  const agentPresets = {
    async remoteExportList() {
      return { presets: [{ id: 'standard', name: 'Standard', description: 'Everyday coding', isDefault: true }, { id: 'broken', broken: 'missing plugin' }] }
    },
  }
  const commandLines = []
  const commands = {
    list: () => [],
    async execute(target, line) { commandLines.push(line); return { commandId: 'k1', result: { kind: 'success', text: line === '/plan' ? 'Plan mode on.' : 'Plan mode off.' } } },
  }
  const { fake, handle, url } = await setup({ permissionPresets, goals, jobs, agentPresets, commands })
  fake.controller.resolveAgent = async () => ({ agent })
  const c = await connect(url)
  const hello = await c.call('hello')
  for (const feature of ['permissions', 'goal', 'jobs', 'presets', 'plan']) assert.ok(hello.features.includes(feature), feature)

  assert.deepEqual(await c.call('permissions.catalog'), { defaultPreset: 'read-only', options: [
    { value: 'read-only', name: 'Read only', description: 'No writes' }, { value: 'full-access', name: 'Full access' }] })
  assert.deepEqual(await c.call('permissions.set', { sessionId: 's1', preset: 'full-access' }), { currentValue: 'full-access' })
  assert.deepEqual(sets[0], { sessionId: 's1', preset: 'full-access' })
  await assert.rejects(c.call('permissions.set', { sessionId: 's1', preset: 'nope' }), (error) => error.code === 'refused' && /unknown preset/.test(error.message))

  assert.deepEqual(await c.call('plan.set', { sessionId: 's1', active: true }), { commandId: 'k1', kind: 'success', text: 'Plan mode on.' })
  await c.call('plan.set', { sessionId: 's1', active: false })
  assert.deepEqual(commandLines, ['/plan', '/plan off'])

  const paused = await c.call('goal.act', { sessionId: 's1', action: 'pause' })
  assert.deepEqual(paused.goal, { id: 'g1', revision: 3, objective: 'Ship it', phase: 'paused', maxRounds: 10, rounds: 3, updatedAt: 2 })
  assert.deepEqual(goalCalls[0], ['pause', { id: 'g1', revision: 2 }])
  await assert.rejects(c.call('goal.act', { sessionId: 's1', action: 'resume' }), (error) => error.code === 'refused' && /exhausted/.test(error.message))
  assert.equal((await c.call('goal.act', { sessionId: 's1', action: 'edit', objective: ' Ship v2 ' })).goal.objective, 'Ship v2')
  await assert.rejects(c.call('goal.act', { sessionId: 's1', action: 'edit', objective: '  ' }), (error) => error.code === 'bad-request')
  await assert.rejects(c.call('goal.act', { sessionId: 's1', action: 'explode' }), (error) => error.code === 'bad-request')
  assert.deepEqual(await c.call('goal.act', { sessionId: 's1', action: 'clear' }), { goal: null })
  await assert.rejects(c.call('goal.act', { sessionId: 's1', action: 'pause' }), (error) => error.code === 'not-found')
  assert.equal((await c.call('goal.act', { sessionId: 's1', action: 'create', objective: 'New aim' })).goal.objective, 'New aim')

  assert.deepEqual(await c.call('jobs.list', { sessionId: 's1' }), { jobs: [
    { id: 'bash-1', kind: 'bash', label: 'npm run dev', status: 'running', progress: 'watching', startedAt: 5, outputBytes: 12 }] })
  const output = await c.call('jobs.output', { sessionId: 's1', jobId: 'bash-1' })
  assert.equal(output.text, 'hello world\n')
  assert.equal(output.next, 12)
  assert.equal(output.gap, false)
  assert.equal((await c.call('jobs.output', { sessionId: 's1', jobId: 'bash-1', from: 6 })).text, 'world\n')
  await assert.rejects(c.call('jobs.output', { sessionId: 's1', jobId: 'other' }), (error) => error.code === 'not-found')
  assert.deepEqual(await c.call('jobs.kill', { sessionId: 's1', jobId: 'bash-1' }), { result: 'requested' })
  assert.deepEqual(killed, [['bash-1', 's1', 'stopped from the phone']])

  assert.deepEqual(await c.call('presets.list'), { presets: [
    { id: 'standard', name: 'Standard', description: 'Everyday coding', isDefault: true }, { id: 'broken', name: 'broken', isDefault: false, broken: 'missing plugin' }] })

  // Following a session brings its jobs in the snapshot, then pushes roster changes.
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', cursor: 1, records: [], projections: { asOfSeq: 1, values: {
    permissions: { currentValue: 'read-only' }, plan: { active: true, pending: false }, agentPreset: 'standard',
    goal: { goal: { id: 'g9', revision: 1, objective: 'Aim', phase: 'blocked', blockedReason: { code: 'x', message: 'needs input' }, maxGoalRounds: 5 }, roundsStarted: 1, createdAt: 1, updatedAt: 4 } } } })
  const snapshot = await c.next(m => m.t === 'snapshot')
  assert.deepEqual(snapshot.permission, { currentValue: 'read-only' })
  assert.deepEqual(snapshot.plan, { active: true, pending: false })
  assert.equal(snapshot.preset, 'standard')
  assert.deepEqual(snapshot.goal, { id: 'g9', revision: 1, objective: 'Aim', phase: 'blocked', blockedReason: 'needs input', maxRounds: 5, rounds: 1, updatedAt: 4 })
  assert.equal(snapshot.jobs.length, 1)
  assert.deepEqual(listeners[0][0], { owner: 's1' })
  job.status = 'completed'
  job.exitCode = 0
  listeners[0][1]({ type: 'output', id: 'bash-1', total: 20 })
  listeners[0][1]({ type: 'settled', job, cause: 'producer', awaited: false })
  listeners[0][1]({ type: 'removed', job })
  const pushed = await c.next(m => m.t === 'jobs')
  assert.equal(pushed.jobs[0].status, 'completed')
  assert.equal(pushed.jobs[0].exitCode, 0)
  fake.project('s1', 5, [{ key: 'goal', val: null }, { key: 'permissions', val: { currentValue: 'full-access' } }])
  const projection = await c.next(m => m.t === 'projection' && m.seq === 5)
  assert.equal(projection.goal, null)
  assert.deepEqual(projection.permission, { currentValue: 'full-access' })
  await c.call('sessions.unfollow', { sessionId: 's1' })
  assert.equal(listeners.length, 0)
  c.ws.close()
  await handle.close()
})

test('without the control services their ops are unavailable', async () => {
  const { handle, url } = await setup()
  const c = await connect(url)
  const hello = await c.call('hello')
  for (const feature of ['permissions', 'goal', 'jobs', 'presets', 'plan']) assert.ok(!hello.features.includes(feature), feature)
  await assert.rejects(c.call('permissions.catalog'), (error) => error.code === 'unavailable')
  await assert.rejects(c.call('goal.act', { sessionId: 's1', action: 'pause' }), (error) => error.code === 'unavailable')
  await assert.rejects(c.call('jobs.list', { sessionId: 's1' }), (error) => error.code === 'unavailable')
  await assert.rejects(c.call('presets.list'), (error) => error.code === 'unavailable')
  c.ws.close()
  await handle.close()
})

test('read and unread marks follow the host reading records shared with the desktop', async () => {
  const frames = channel()
  const marks = []
  const sessionStatus = {
    follow: signal => frames.iterate(signal),
    async mark(sessionId, action) {
      if (sessionId === 'gone') throw Object.assign(new Error('Session no longer exists'), { code: 'session-status/not-found' })
      marks.push([sessionId, action])
    },
  }
  const { bridge, handle, url } = await setup({ sessionStatus })
  const stopReading = bridge.startReadingFeed(sessionStatus)
  frames.push({ type: 'baseline', items: [
    { sessionId: 's1', completedTurn: 3, failed: false, readTurn: 2, manualUnread: false },
    { sessionId: 's2', completedTurn: 1, failed: true, readTurn: 1, manualUnread: true },
    { sessionId: 's3', completedTurn: 4, failed: false, readTurn: 4, manualUnread: false },
  ] })
  await new Promise(resolve => setTimeout(resolve, 20))
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.ok(hello.features.includes('reading'))
  assert.deepEqual(hello.reading, [
    { sessionId: 's1', unread: true, manual: false, failed: false, completedTurn: 3 },
    { sessionId: 's2', unread: true, manual: true, failed: true, completedTurn: 1 },
    { sessionId: 's3', unread: false, manual: false, failed: false, completedTurn: 4 },
  ])

  // Opening on the phone clears through the latest known turn; an open Session only acknowledges.
  await c.call('reading.mark', { sessionId: 's1' })
  await c.call('reading.mark', { sessionId: 's2', action: 'acknowledge', throughTurn: 1 })
  await c.call('reading.mark', { sessionId: 's3', action: 'unread' })
  assert.deepEqual(marks, [
    ['s1', { type: 'read', throughTurn: 3 }],
    ['s2', { type: 'acknowledge', throughTurn: 1 }],
    ['s3', { type: 'unread' }],
  ])
  await assert.rejects(c.call('reading.mark', { sessionId: 'gone' }), error => error.code === 'not-found')

  // A change on the desktop (or a turn ending) reaches the phone as one record.
  frames.push({ type: 'changed', state: { sessionId: 's1', completedTurn: 3, failed: false, readTurn: 3, manualUnread: false } })
  const push = await c.next(m => m.t === 'reading')
  assert.deepEqual(push, { t: 'reading', items: [{ sessionId: 's1', unread: false, manual: false, failed: false, completedTurn: 3 }] })
  stopReading()
  assert.equal(bridge.readingItems(), null)
  c.ws.close()
  await handle.close()
})

test('without the host reading service the phone keeps its own unread marks', async () => {
  const { handle, url } = await setup()
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.ok(!hello.features.includes('reading'))
  assert.equal(hello.reading, null)
  await assert.rejects(c.call('reading.mark', { sessionId: 's1' }), error => error.code === 'unsupported')
  c.ws.close()
  await handle.close()
})

test('host scheduled tasks are listed, run, paused, edited, created and deleted from the phone', async () => {
  const entry = {
    id: 'sch-1', kind: 'daily', title: 'Morning report', prompt: 'Summarise yesterday', time: '09:00:00.000', timeZone: 'Asia/Shanghai',
    scheduledAt: '2026-12-08T01:00:00.000Z', status: 'active', target: { kind: 'session', sessionId: 's1' }, involvedSessionIds: ['s1'],
    createdAt: '2026-12-01T00:00:00.000Z', updatedAt: '2026-12-02T00:00:00.000Z',
    lastDelivery: { scheduledAt: '2026-12-07T01:00:00.000Z', deliveredAt: '2026-12-07T01:00:01.000Z', messageId: 'm1', targetSessionId: 's1' },
  }
  const calls = []
  const schedule = {
    async catalog() { return [entry, { ...entry, id: 'sch-2', kind: 'every', everySeconds: 1800, time: undefined, timeZone: undefined, status: 'paused', target: { kind: 'new', create: { cwd: '/w' } } }] },
    deliveryLimits: () => ({ newSessionIntervalSeconds: 60 }),
    async remoteHistory(request) {
      calls.push(['history', request])
      if (request.id === 'gone') return { id: 'gone', code: 'schedule_not_found' }
      return { id: request.id, records: [{ ...entry.lastDelivery, prompt: 'Summarise yesterday' }], earlierRecordsUnavailable: false, earlierRecordsPruned: false, retention: {} }
    },
    async run(request) {
      calls.push(['run', request])
      return request.id === 'busy' ? { id: 'busy', code: 'schedule_execution_pending' } : { ...entry, executionActive: true }
    },
    async remoteEdit(request) {
      calls.push(['edit', request])
      if (request.expectedUpdatedAt === 'stale') return { id: request.id, code: 'schedule_conflict' }
      if (request.action === 'delete') return { id: request.id, deleted: true }
      return { ...entry, status: request.patch.active === false ? 'paused' : 'active', title: request.patch.title ?? entry.title }
    },
    async remoteCreate(request) {
      calls.push(['create', request])
      if (request.title === 'bad') throw Object.assign(new Error('timing has no future occurrence'), { code: 'schedule/input-invalid' })
      return { ...entry, id: 'sch-3', title: request.title }
    },
  }
  const { bridge, handle, url } = await setup({ schedule })
  const c = await connect(url)
  const hello = await c.call('hello')
  assert.ok(hello.features.includes('schedule'))

  const list = await c.call('schedule.list')
  assert.equal(list.newSessionIntervalSeconds, 60)
  assert.deepEqual(list.items[0], {
    id: 'sch-1', title: 'Morning report', prompt: 'Summarise yesterday', kind: 'daily', status: 'active', scheduledAt: '2026-12-08T01:00:00.000Z',
    createdAt: '2026-12-01T00:00:00.000Z', updatedAt: '2026-12-02T00:00:00.000Z', rule: { time: '09:00:00.000', timeZone: 'Asia/Shanghai' },
    target: { kind: 'session', sessionId: 's1' },
    lastDelivery: { deliveredAt: '2026-12-07T01:00:01.000Z', scheduledAt: '2026-12-07T01:00:00.000Z', targetSessionId: 's1' },
  })
  assert.deepEqual(list.items[1].rule, { everySeconds: 1800 })
  assert.deepEqual(list.items[1].target, { kind: 'new', cwd: '/w' })
  assert.equal(list.items[1].status, 'paused')

  const history = await c.call('schedule.history', { scheduleId: 'sch-1' })
  assert.equal(history.records[0].targetSessionId, 's1')
  assert.deepEqual(calls.at(-1), ['history', { id: 'sch-1', limit: 30 }])
  await assert.rejects(c.call('schedule.history', { scheduleId: 'gone' }), (error) => error.code === 'not-found')

  assert.equal((await c.call('schedule.run', { scheduleId: 'sch-1' })).item.running, true)
  await assert.rejects(c.call('schedule.run', { scheduleId: 'busy' }), (error) => error.code === 'busy')

  const paused = await c.call('schedule.edit', { scheduleId: 'sch-1', patch: { active: false }, expectedUpdatedAt: '2026-12-02T00:00:00.000Z' })
  assert.equal(paused.item.status, 'paused')
  assert.deepEqual(calls.at(-1), ['edit', { id: 'sch-1', action: 'update', patch: { active: false }, expectedUpdatedAt: '2026-12-02T00:00:00.000Z' }])
  await c.call('schedule.edit', { scheduleId: 'sch-1', patch: { title: ' Daily ', timing: { kind: 'weekly', time: '18:30', timeZone: 'Asia/Shanghai', weekdays: [5, 1, 3, 3, 9] } } })
  assert.deepEqual(calls.at(-1)[1].patch, { title: 'Daily', timing: { kind: 'weekly', weekly: { time: '18:30:00', time_zone: 'Asia/Shanghai', weekdays: [1, 3, 5] } } })
  await assert.rejects(c.call('schedule.edit', { scheduleId: 'sch-1', patch: { title: 'x' }, expectedUpdatedAt: 'stale' }), (error) => error.code === 'conflict')
  await assert.rejects(c.call('schedule.edit', { scheduleId: 'sch-1', patch: { timing: { kind: 'every', everySeconds: 30 } } }), (error) => error.code === 'invalid')
  await assert.rejects(c.call('schedule.edit', { scheduleId: 'sch-1', patch: {} }), (error) => error.code === 'bad-request')

  const created = await c.call('schedule.create', { title: 'Standup', prompt: 'Post notes', timing: { kind: 'daily', time: '9:05', timeZone: 'UTC' }, target: { kind: 'new_once', cwd: '/w' } })
  assert.equal(created.item.id, 'sch-3')
  assert.deepEqual(calls.at(-1), ['create', { title: 'Standup', prompt: 'Post notes', timing: { kind: 'daily', daily: { time: '09:05:00', time_zone: 'UTC' } }, target: { kind: 'new_once', create: { cwd: '/w' } } }])
  await assert.rejects(c.call('schedule.create', { title: 'bad', prompt: 'p', timing: { kind: 'every', everySeconds: 60 } }), (error) => error.code === 'invalid')
  await assert.rejects(c.call('schedule.create', { title: 'x', prompt: 'p', timing: { kind: 'daily', time: '25:00', timeZone: 'UTC' } }), (error) => error.code === 'invalid')

  assert.deepEqual(await c.call('schedule.delete', { scheduleId: 'sch-2' }), { deleted: true })

  // A change on the computer nudges phones to read the list again.
  bridge.onScheduleChanged()
  bridge.onScheduleChanged()
  await c.next(message => message.t === 'schedule')
  c.ws.close()
  await handle.close()
})

test('the Team board, context breakdown and Team switch reach the phone', async () => {
  const agent = { id: 'agent-s1' }
  const switches = []
  const agentTeams = { setEnabled: async (target, enabled) => { assert.equal(target, agent); switches.push(enabled) } }
  const { fake, handle, url } = await setup({ agentTeams })
  fake.controller.resolveAgent = async () => ({ agent })
  const c = await connect(url)
  assert.ok((await c.call('hello')).features.includes('team'))
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', cursor: 1, records: [], projections: { asOfSeq: 1, values: {
    contextBreakdown: { systemTokens: 1200, toolsTokens: 3400, messageTokens: 5600 },
    agentTeam: { enabled: true, tasks: [
      { id: '1', revision: 2, subject: 'Write tests', description: 'cover the parser', status: 'in_progress', ownerName: 'lead/tester', blockedBy: [], writeScopes: [], ready: true, writeScopeWarnings: [] },
      { id: '2', revision: 1, subject: 'Old', description: '', status: 'deleted', blockedBy: [], writeScopes: [], ready: false, writeScopeWarnings: [] },
      { id: '3', revision: 1, subject: 'Ship', description: '', status: 'pending', blockedBy: ['1'], writeScopes: [], ready: false, writeScopeWarnings: [] },
    ] },
  } } })
  const snapshot = await c.next(message => message.t === 'snapshot')
  assert.deepEqual(snapshot.breakdown, { system: 1200, tools: 3400, messages: 5600 })
  assert.deepEqual(snapshot.team, { enabled: true, tasks: [
    { id: '1', subject: 'Write tests', description: 'cover the parser', status: 'in_progress', owner: 'lead/tester', blockedBy: [], ready: true },
    { id: '3', subject: 'Ship', description: '', status: 'pending', blockedBy: ['1'], ready: false },
  ] })
  fake.project('s1', 5, [{ key: 'agentTeam', val: { enabled: false, tasks: [] } }])
  const update = await c.next(message => message.t === 'projection' && message.team !== undefined)
  assert.deepEqual(update.team, { enabled: false, tasks: [] })
  assert.deepEqual(await c.call('team.set', { sessionId: 's1', enabled: true }), { enabled: true })
  assert.deepEqual(switches, [true])
  c.ws.close()
  await handle.close()
})

test('the per-turn ledger folds timing and tokens from the Session log', async () => {
  const { fake, handle, url } = await setup()
  const records = [
    { event: { seq: 9, type: 'tool/result', time: 5, data: { message: { source: { callId: 'orphan' } } } } },
    { event: { seq: 10, type: 'turn/start', time: 1000, data: 2 } },
    { event: { seq: 11, type: 'user/message', time: 1000, data: { content: [{ type: 'text', text: 'Fix the build' }], source: { kind: 'user' }, role: 'user' } } },
    { event: { seq: 11, type: 'user/message', time: 1000, data: { content: [{ type: 'text', text: '<system-reminder>cwd</system-reminder>' }], source: { kind: 'time-context' }, role: 'user' } } },
    { event: { seq: 12, type: 'step/start', time: 1100, data: { turn: 2, step: 1 } } },
    { event: { seq: 13, type: 'assistant/attempt', time: 1500, data: { turn: 2, step: 1, stream: [{ type: 'chunk', time: 1400, chunk: { type: 'text-delta', text: 'Ok' } }] } } },
    { event: { seq: 14, type: 'assistant/message', time: 2100, data: { turn: 2, step: 1, usage: { inputTokens: 9000, outputTokens: 70, cacheReadTokens: 8000 } } } },
    { event: { seq: 15, type: 'tool/call', time: 2100, data: { callId: 'c1' } } },
    { event: { seq: 16, type: 'tool/result', time: 2600, data: { message: { source: { callId: 'c1' } } } } },
    { event: { seq: 17, type: 'step/end', time: 2600, data: { turn: 2, step: 1 } } },
    { event: { seq: 18, type: 'step/start', time: 2600, data: { turn: 2, step: 2 } } },
    { event: { seq: 19, type: 'assistant/message', time: 3600, data: { turn: 2, step: 2, usage: { inputTokens: 9500, outputTokens: 30, cacheReadTokens: 9000 },
      stream: [{ type: 'text-chunks', time0: 2900, index: 0, dt: [10], texts: ['', 'Done'] }] } } },
    { event: { seq: 20, type: 'step/end', time: 3600, data: { turn: 2, step: 2 } } },
    { event: { seq: 21, type: 'turn/end', time: 3700, data: { turn: 2 } } },
  ]
  fake.controller.events = async (request) => { fake.calls.push(['events', request]); return { records, hasMore: true } }
  const c = await connect(url)
  assert.ok((await c.call('hello')).features.includes('ledger'))
  const page = await c.call('stats.turns', { sessionId: 's1' })
  assert.equal(page.turns.length, 1)
  assert.deepEqual(page.turns[0], {
    turn: 2, seq: 10, startedAt: 1000, endedAt: 3700, prompt: 'Fix the build', steps: 2, llmMs: 2000, toolMs: 500, toolCalls: 1,
    ttftMs: 300 + 310, ttftSteps: 2, decodeMs: 700 + 690, decodeTokens: 100, inputTokens: 18500, outputTokens: 100,
    cacheReadTokens: 17000, cacheWriteTokens: 0, peakContext: 9500,
  })
  // The page began before turn 2's start, so older turns remain.
  assert.equal(page.hasMore, true)
  assert.equal(page.nextBefore, 10)
  // The oldest page: a turn a scheduled task started, named by the task's prompt.
  const reminder = '[SCHEDULE REMINDER]\nThis is a scheduled message from the user\nreminder_prompt_json: "Morning report"'
  fake.controller.events = async (request) => {
    fake.calls.push(['events', request])
    return { hasMore: false, records: [
      { event: { seq: 1, type: 'turn/start', time: 10, data: { turn: 1 } } },
      { event: { seq: 2, type: 'user/message', time: 10, data: { content: [{ type: 'text', text: '[SCHEDULE CHANGE]\nchange: updated' }], source: { kind: 'schedule' }, role: 'user' } } },
      { event: { seq: 2, type: 'user/message', time: 10, data: { content: [{ type: 'text', text: reminder }], source: { kind: 'schedule' }, role: 'user' } } },
      { event: { seq: 3, type: 'turn/end', time: 20, data: { turn: 1 } } },
    ] }
  }
  const oldest = await c.call('stats.turns', { sessionId: 's1', beforeSeq: 10 })
  assert.equal(fake.calls.at(-1)[1].beforeSeq, 10)
  assert.equal(oldest.turns[0].prompt, 'Morning report')
  assert.equal(oldest.turns[0].scheduled, true)
  assert.equal(oldest.hasMore, false)
  assert.equal(oldest.nextBefore, undefined)
  c.ws.close()
  await handle.close()
})

test('workspace files are listed, read, previewed and searched inside the workspace only', async () => {
  const scope = { root: '/w' }
  const reads = []
  const workspaceFiles = {
    async scopeOf(sessionId) { return sessionId === 's1' ? scope : undefined },
    async list(target, path) {
      assert.equal(target, scope)
      reads.push(['list', path])
      return { path, truncated: false, entries: [{ name: 'b.txt', type: 'file', size: 3 }, { name: 'src', type: 'directory' }, { name: 'A.md', type: 'file', size: 10 }, { name: 'sock', type: 'other' }] }
    },
    async read(target, path, range) {
      reads.push(['read', path, range])
      if (path === 'bin.dat') throw Object.assign(new Error('not UTF-8 text'), { code: 'workspace-file/not-text' })
      if (path === 'src') throw Object.assign(new Error('"src" is a directory'), { code: 'workspace-file/not-regular-file' })
      return { absolutePath: `/w/${path}`, version: 'v1', bytes: 10, offset: range.offset, text: 'line1\nline2', lines: 2, eof: true }
    },
    async stat(target, path) { return { absolutePath: `/w/${path}`, version: 'v1', bytes: path === 'huge.pdf' ? 20 * 1024 * 1024 : 3 } },
    async readBytes(target, path) { reads.push(['bytes', path]); return { absolutePath: `/w/${path}`, version: 'v1', bytes: 3, offset: 0, data: new Uint8Array([1, 2, 3]), eof: true } },
    async search(target, request) { reads.push(['search', request]); return { matches: [{ path: 'src/a.ts', type: 'file' }], truncated: false, incomplete: false } },
  }
  const { handle, url } = await setup({ workspaceFiles })
  const c = await connect(url)
  assert.ok((await c.call('hello')).features.includes('browse'))
  const listing = await c.call('workspace.list', { sessionId: 's1', path: '/src/./' })
  assert.deepEqual(listing, { path: 'src', truncated: false, entries: [
    { name: 'src', type: 'directory' }, { name: 'A.md', type: 'file', size: 10 }, { name: 'b.txt', type: 'file', size: 3 }, { name: 'sock', type: 'other' },
  ] })
  // The root is '' on the phone and '.' in DSH.
  assert.equal((await c.call('workspace.list', { sessionId: 's1', path: '' })).path, '')
  assert.deepEqual(reads.at(-1), ['list', '.'])
  await assert.rejects(c.call('workspace.list', { sessionId: 's1', path: '../etc' }), (error) => error.code === 'bad-request')
  await assert.rejects(c.call('workspace.list', { sessionId: 'nope' }), (error) => error.code === 'not-found')
  const text = await c.call('workspace.read', { sessionId: 's1', path: 'A.md' })
  assert.deepEqual(text, { path: 'A.md', text: 'line1\nline2', offset: 1, lines: 2, eof: true, bytes: 10 })
  assert.deepEqual(reads.at(-1), ['read', 'A.md', { offset: 1, limit: 2000 }])
  await assert.rejects(c.call('workspace.read', { sessionId: 's1', path: 'bin.dat' }), (error) => error.code === 'binary')
  await assert.rejects(c.call('workspace.read', { sessionId: 's1', path: 'src' }), (error) => error.code === 'refused')
  await assert.rejects(c.call('workspace.read', { sessionId: 's1', path: '' }), (error) => error.code === 'bad-request')
  assert.deepEqual(await c.call('workspace.bytes', { sessionId: 's1', path: 'a.png' }), { path: 'a.png', bytes: 3, data: 'AQID' })
  await assert.rejects(c.call('workspace.bytes', { sessionId: 's1', path: 'huge.pdf' }), (error) => error.code === 'too-large')
  assert.deepEqual(await c.call('workspace.search', { sessionId: 's1', query: 'a.ts' }), { matches: [{ path: 'src/a.ts', type: 'file' }], truncated: false })
  assert.deepEqual(reads.at(-1), ['search', { query: 'a.ts', excludedPaths: [], includeHidden: false, respectGitignore: true }])
  c.ws.close()
  await handle.close()
})

test('without the desk services their ops are unavailable', async () => {
  const { handle, url } = await setup()
  const c = await connect(url)
  const hello = await c.call('hello')
  for (const feature of ['schedule', 'team', 'browse']) assert.ok(!hello.features.includes(feature), feature)
  assert.ok(hello.features.includes('context-breakdown'))
  await assert.rejects(c.call('schedule.list'), (error) => error.code === 'unavailable')
  await assert.rejects(c.call('team.set', { sessionId: 's1', enabled: true }), (error) => error.code === 'unavailable')
  await assert.rejects(c.call('workspace.list', { sessionId: 's1' }), (error) => error.code === 'unavailable')
  c.ws.close()
  await handle.close()
})


test('DSH 0.2.1: Session-bound reminders are listed, created into a session, edited, deleted and read back', async () => {
  const record = { id: 'r1', kind: 'daily', title: 'Morning', prompt: 'Report', time: '09:00:00.000', timeZone: 'UTC', scheduledAt: '2026-12-18T09:00:00.000Z' }
  const calls = []
  const schedule = {
    async catalog() {
      return [{ ...record, sessionId: 's1', status: 'active' },
        { id: 'r2', kind: 'after', title: 'Once', prompt: 'p', afterSeconds: 60, scheduledAt: '2026-12-01T00:00:00.000Z', sessionId: 's1', status: 'inactive' }]
    },
    async create(sessionId, request) {
      calls.push(['create', sessionId, request])
      if (request.title === 'bad') throw Object.assign(new Error('every_seconds must be at least 60'), { code: 'frequency_too_high' })
      return { ...record, id: 'r3', title: request.title }
    },
    async history(request) { calls.push(['history', request]); return { id: request.id, records: [], earlierRecordsPruned: false } },
    async delete(request) { calls.push(['delete', request]); return { id: request.id, deleted: true } },
    async update(request) {
      calls.push(['update', request])
      return { id: request.id, updated: true, record: { ...request.expected, title: request.title ?? request.expected.title } }
    },
  }
  const { handle, url } = await setup({ schedule })
  const c = await connect(url)
  try {
    const hello = await c.call('hello')
    assert.ok(hello.features.includes('schedule'))
    assert.ok(hello.features.includes('schedule-reminders'))
    const list = await c.call('schedule.list')
    assert.deepEqual(list.items[0].target, { kind: 'session', sessionId: 's1' })
    assert.equal(list.items[0].status, 'active')
    assert.equal(list.items[1].status, 'ended')

    // A reminder goes into an existing session; the timing is the old flat selector.
    const created = await c.call('schedule.create', { title: 'Standup', prompt: 'Notes', timing: { kind: 'every', everySeconds: 3600 }, target: { kind: 'session', sessionId: 's1' } })
    assert.equal(created.item.id, 'r3')
    assert.deepEqual(created.item.target, { kind: 'session', sessionId: 's1' })
    assert.deepEqual(calls.at(-1), ['create', 's1', { title: 'Standup', prompt: 'Notes', every_seconds: 3600 }])
    await assert.rejects(c.call('schedule.create', { title: 'x', prompt: 'p', timing: { kind: 'every', everySeconds: 3600 } }), (error) => error.code === 'unsupported')
    await assert.rejects(c.call('schedule.create', { title: 'x', prompt: 'p', timing: { kind: 'every', everySeconds: 3600 }, target: { kind: 'new_once' } }), (error) => error.code === 'unsupported')
    await assert.rejects(c.call('schedule.create', { title: 'bad', prompt: 'p', timing: { kind: 'every', everySeconds: 3600 }, target: { kind: 'session', sessionId: 's1' } }), (error) => error.code === 'invalid')

    // An edit names the session and the whole record it read.
    const edited = await c.call('schedule.edit', { scheduleId: 'r1', patch: { title: 'Daily', timing: { kind: 'daily', time: '10:00', timeZone: 'UTC' } } })
    assert.equal(edited.item.title, 'Daily')
    assert.deepEqual(calls.at(-1), ['update', { sessionId: 's1', id: 'r1', expected: record, title: 'Daily', change: { kind: 'daily', daily: { time: '10:00:00', time_zone: 'UTC' } } }])
    await assert.rejects(c.call('schedule.edit', { scheduleId: 'r1', patch: { active: false } }), (error) => error.code === 'unsupported')
    await assert.rejects(c.call('schedule.edit', { scheduleId: 'r2', patch: { title: 'x' } }), (error) => error.code === 'refused')
    await assert.rejects(c.call('schedule.edit', { scheduleId: 'gone', patch: { title: 'x' } }), (error) => error.code === 'not-found')
    await assert.rejects(c.call('schedule.run', { scheduleId: 'r1' }), (error) => error.code === 'unsupported')

    await c.call('schedule.history', { scheduleId: 'r1' })
    assert.deepEqual(calls.at(-1), ['history', { id: 'r1', limit: 30, sessionId: 's1' }])
    assert.deepEqual(await c.call('schedule.delete', { scheduleId: 'r1' }), { deleted: true })
    assert.deepEqual(calls.at(-1), ['delete', { sessionId: 's1', id: 'r1' }])
  } finally {
    c.ws.close()
    await handle.close()
  }
})

test('DSH 0.2.1: workspace files resolve the session root in the plugin and search through the @ index', async () => {
  const agent = { id: 'agent-s1' }
  const workspaceFiles = {
    async list(target, path) {
      assert.deepEqual(target, { sessionId: 's1', workspaceRoot: '/repo' })
      return { path, truncated: false, entries: [{ name: 'a.js', type: 'file', size: 1 }] }
    },
  }
  const fileReferences = {
    async list(target, query) {
      assert.equal(target, agent)
      assert.equal(query, 'a.js')
      return [{ path: 'src/a.js', kind: 'file' }, { path: 'src/', kind: 'directory' }, { path: '../x.js', kind: 'file' }, { path: 'weird', kind: 'symlink' }]
    },
  }
  const workspaceScopeOf = async (sessionId) => sessionId === 's1' ? { sessionId, workspaceRoot: '/repo' } : undefined
  const { fake, handle, url } = await setup({ workspaceFiles, fileReferences, workspaceScopeOf })
  fake.controller.resolveAgent = async id => id === 's1' ? { agent } : { error: { code: 'not-found' } }
  const c = await connect(url)
  try {
    assert.ok((await c.call('hello')).features.includes('browse'))
    assert.equal((await c.call('workspace.list', { sessionId: 's1', path: '' })).entries[0].name, 'a.js')
    await assert.rejects(c.call('workspace.list', { sessionId: 'nope' }), (error) => error.code === 'not-found')
    assert.deepEqual(await c.call('workspace.search', { sessionId: 's1', query: '/a.js' }),
      { matches: [{ path: 'src/a.js', type: 'file' }, { path: 'src', type: 'directory' }], truncated: false })
    assert.deepEqual(await c.call('workspace.search', { sessionId: 's1', query: '../etc' }), { matches: [], truncated: false })
  } finally {
    c.ws.close()
    await handle.close()
  }
})

test('DSH 0.2.1: without a scope lookup the workspace is not offered', async () => {
  const { handle, url } = await setup({ workspaceFiles: { async list() { return { entries: [] } } } })
  const c = await connect(url)
  try {
    assert.ok(!(await c.call('hello')).features.includes('browse'))
    await assert.rejects(c.call('workspace.list', { sessionId: 's1' }), (error) => error.code === 'unavailable')
  } finally {
    c.ws.close()
    await handle.close()
  }
})

test('DSH 0.2.1: the per-turn ledger pages through page() up to the followed session\'s latest event', async () => {
  const { fake, handle, url } = await setup({ legacy: true })
  const c = await connect(url)
  try {
    assert.ok((await c.call('hello')).features.includes('ledger'))
    await assert.rejects(c.call('stats.turns', { sessionId: 's1' }), (error) => error.code === 'unavailable')
    await c.call('sessions.follow', { sessionId: 's1' })
    fake.follow.push({ type: 'snapshot', header: {}, cursor: 42, hasMore: false, records: [], projections: { asOfSeq: 42, values: {} } })
    await c.next(m => m.t === 'snapshot')
    await c.call('stats.turns', { sessionId: 's1' })
    const newest = fake.calls.filter(call => call[0] === 'page').at(-1)[1]
    assert.equal(newest.throughSeq, 42)
    assert.equal(newest.beforeSeq, undefined)
    await c.call('stats.turns', { sessionId: 's1', beforeSeq: 10 })
    const older = fake.calls.filter(call => call[0] === 'page').at(-1)[1]
    assert.equal(older.throughSeq, 42)
    assert.equal(older.beforeSeq, 10)
  } finally {
    c.ws.close()
    await handle.close()
  }
})

/** Session headers for a parent `s1`, its subagent `c1`, and `c1`'s own subagent `c2`. */
function lineage(id) {
  if (id === 'c1') return { header: { origin: 'subagent', parentSession: 's1' } }
  if (id === 'c2') return { header: { origin: 'subagent', parentSession: 'c1' } }
  return { header: {} }
}

test('a parent whose turn ended keeps announcing its subagents at work until they stop', async () => {
  const { bridge, handle, url } = await setup({ sessionOf: lineage })
  const c = await connect(url)
  await c.call('hello')
  bridge.onStatus('s1', true)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 's1'), { t: 'status', sessionId: 's1', running: true })
  bridge.onStatus('c1', true)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'c1'), { t: 'status', sessionId: 'c1', running: true })
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 's1'), { t: 'status', sessionId: 's1', running: true, subagentsRunning: 1 })
  // The parent's own turn ends while the child works in the background.
  bridge.onSessionEvent({ id: 's1', header: {} }, { type: 'turn/end', time: 9, data: { turn: 1, reason: { kind: 'completed' } } })
  const turn = await c.next(m => m.t === 'turn')
  assert.equal(turn.subagentsRunning, 1)
  bridge.onStatus('s1', false)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 's1'), { t: 'status', sessionId: 's1', running: false, subagentsRunning: 1 })
  // A grandchild keeps the whole branch at work; the parent's count stays one child.
  bridge.onStatus('c2', true)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'c1' && m.subagentsRunning === 1), { t: 'status', sessionId: 'c1', running: true, subagentsRunning: 1 })
  bridge.onStatus('c1', false)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'c1'), { t: 'status', sessionId: 'c1', running: false, subagentsRunning: 1 })
  await new Promise(resolve => setTimeout(resolve, 50))
  assert.equal(c.messages.some(m => m.t === 'status' && m.sessionId === 's1'), false)
  // The grandchild is disposed: the branch is idle and the parent is announced done.
  bridge.onSessionRemoved('c2')
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'c1'), { t: 'status', sessionId: 'c1', running: false })
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 's1'), { t: 'status', sessionId: 's1', running: false })
  // The next turn end carries no count.
  bridge.onSessionEvent({ id: 's1', header: {} }, { type: 'turn/end', time: 10, data: { turn: 2, reason: { kind: 'completed' } } })
  assert.equal('subagentsRunning' in await c.next(m => m.t === 'turn'), false)
  c.ws.close()
  await handle.close()
})

/** A branch chain `b0` → `b1` → `b2` (desktop 分支) and `b2`'s own subagent `k2`. */
function branches(id) {
  if (id === 'b1') return { header: { parentSession: 'b0' } }
  if (id === 'b2') return { header: { parentSession: 'b1' } }
  if (id === 'k2') return { header: { origin: 'subagent', parentSession: 'b2' } }
  return { header: {} }
}

test('a branch at work does not keep the Sessions it was branched from busy', async () => {
  const { fake, bridge, handle, url } = await setup({ sessionOf: branches })
  const row = (sessionId, running, extra = {}) =>
    ({ sessionId, updatedAt: 5, running, blank: false, agentAvailable: true, projections: { values: { title: sessionId } }, ...extra })
  fake.controller.list = async () => ({ items: [
    row('b0', false),
    row('b1', false, { parentSessionId: 'b0' }),
    row('b2', true, { parentSessionId: 'b1' }),
    row('k2', true, { parentSessionId: 'b2', origin: 'subagent' }),
  ] })
  const c = await connect(url)
  await c.call('hello')
  const list = await c.call('sessions.list')
  const byId = id => list.sessions.find(r => r.id === id)
  // Branches keep their source as `parentId` but are not subagents; only the subagent counts.
  assert.equal(byId('b1').parentId, 'b0')
  assert.equal('subagent' in byId('b1'), false)
  assert.equal(byId('b2').subagentsRunning, 1)
  assert.equal('subagentsRunning' in byId('b1'), false)
  assert.equal('subagentsRunning' in byId('b0'), false)
  assert.equal(bridge.busy('b1'), false)
  assert.equal(bridge.busy('b0'), false)
  // Live status: the branch and its subagent run, then the branch's turn ends.
  bridge.onStatus('b2', true)
  bridge.onStatus('k2', true)
  bridge.onStatus('b2', false)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'b2' && m.running === false),
    { t: 'status', sessionId: 'b2', running: false, subagentsRunning: 1 })
  bridge.onStatus('k2', false)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 'b2' && !('subagentsRunning' in m)),
    { t: 'status', sessionId: 'b2', running: false })
  await new Promise(resolve => setTimeout(resolve, 50))
  assert.equal(c.messages.some(m => m.t === 'status' && (m.sessionId === 'b0' || m.sessionId === 'b1')), false)
  c.ws.close()
  await handle.close()
})

test('the session list and the opening snapshot count subagents at work', async () => {
  const { fake, bridge, handle, url } = await setup({ sessionOf: lineage })
  fake.controller.list = async () => ({ items: [
    { sessionId: 's1', updatedAt: 5, running: false, blank: false, agentAvailable: true, projections: { values: { title: 'One' } } },
    { sessionId: 'c1', updatedAt: 6, running: true, blank: false, agentAvailable: true, parentSessionId: 's1', origin: 'subagent', projections: { values: {} } },
  ] })
  const c = await connect(url)
  const list = await c.call('sessions.list')
  assert.equal(list.sessions.find(row => row.id === 's1').subagentsRunning, 1)
  assert.equal('subagentsRunning' in list.sessions.find(row => row.id === 'c1'), false)
  assert.equal(bridge.subagentsRunning('s1'), 1)
  // Learning of the running child from the list also tells phones following the parent.
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 's1'), { t: 'status', sessionId: 's1', running: false, subagentsRunning: 1 })
  // The child went idle and its status event was lost: the snapshot's fresh read corrects it.
  fake.controller.state = async () => ({ cursor: 1, active: true, running: false, queue: [], pendingInput: [] })
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', header: {}, cursor: 1, hasMore: false, records: [],
    projections: { asOfSeq: 1, values: { subagentCatalog: [{ id: 'c1', mode: 'continuable', createdAt: 3 }, { id: 'x', mode: 'external', createdAt: 4 }] } } })
  const idle = await c.next(m => m.t === 'snapshot')
  assert.equal('subagentsRunning' in idle, false)
  assert.equal(bridge.subagentsRunning('s1'), 0)
  assert.deepEqual(await c.next(m => m.t === 'status' && m.sessionId === 's1'), { t: 'status', sessionId: 's1', running: false })
  // A bridge that never saw the child start finds it running in the parent's catalog.
  fake.controller.state = async ({ sessionId }) => ({ cursor: 1, active: true, running: sessionId === 'c1', queue: [], pendingInput: [] })
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', header: {}, cursor: 1, hasMore: false, records: [],
    projections: { asOfSeq: 1, values: { subagentCatalog: [{ id: 'c1', mode: 'continuable', createdAt: 3 }] } } })
  assert.equal((await c.next(m => m.t === 'snapshot')).subagentsRunning, 1)
  // A failed read is not taken as the child going idle.
  fake.controller.state = async () => { throw new Error('gone') }
  await c.call('sessions.follow', { sessionId: 's1' })
  fake.follow.push({ type: 'snapshot', header: {}, cursor: 1, hasMore: false, records: [],
    projections: { asOfSeq: 1, values: { subagentCatalog: [{ id: 'c1', mode: 'continuable', createdAt: 3 }] } } })
  assert.equal((await c.next(m => m.t === 'snapshot')).subagentsRunning, 1)
  c.ws.close()
  await handle.close()
})

test('fork workspace attach failure returns existing child and performs no title or model action', async () => {
  const { fake, handle, url } = await setup()
  let forks = 0
  fake.controller.fork = async () => {
    forks++
    throw Object.assign(new Error('session "child-39" was forked but could not attach to workspace "w1": its cwd resolves to \'/moved\''), {
      code: 'session/workspace-attach-failed', details: { sessionId: 'child-39' },
    })
  }
  fake.controller.rename = async () => { assert.fail('unexpected rename') }
  fake.controller.selectModel = async () => { assert.fail('unexpected model selection') }
  const c = await connect(url)
  try {
    const data = await c.call('sessions.fork', { sessionId: 's1', atSeq: 12 })
    assert.equal(data.sessionId, 'child-39')
    assert.equal(data.workspaceMoved.to, '/moved')
    assert.equal(forks, 1)
  } finally { c.ws.close(); await handle.close() }
})

test('workspace attach error with no structured session ID preserves exact code and legacy message over websocket', async () => {
  const { fake, handle, url } = await setup()
  const message = 'session "legacy-created-39" was created but could not attach to workspace "w1": its cwd resolves to \'/moved\''
  fake.controller.create = async () => {
    throw Object.assign(new Error(message), { code: 'session/workspace-attach-failed', details: {} })
  }
  const c = await connect(url)
  try {
    await assert.rejects(c.call('sessions.create', { workspaceId: 'w1' }),
      error => error.code === 'session/workspace-attach-failed' && error.message === message)
  } finally { c.ws.close(); await handle.close() }
})

test('0.4 uses the default environment for workspace listings and pushes as the main directory changes', async () => {
  let directory = '/project/one'
  const registry = {
    list: () => [{ id: 'alpha', title: 'Alpha', defaultEnvironmentId: 'env-a', sessionIds: ['s1'] }],
    environments: {
      mainDirectory(id) { assert.equal(id, 'env-a'); return directory },
    },
  }
  const { bridge, handle, url } = await setup({ workspaces: registry })
  const c = await connect(url)
  try {
    await c.call('hello')
    const listing = await c.call('sessions.list')
    assert.deepEqual(listing.workspaces, [{ id: 'alpha', title: 'Alpha', path: directory }])
    assert.equal(listing.sessions[0].workspaceId, 'alpha')
    directory = '/project/two'
    bridge.onWorkspacesChanged()
    const push = await c.next(m => m.t === 'workspaces')
    assert.deepEqual(push.workspaces, [{ id: 'alpha', title: 'Alpha', path: directory, sessionIds: ['s1'] }])
  } finally {
    c.ws.close()
    await handle.close()
  }
})

test('DSH 0.4: file locations are confined to the Session host and root; the wire stays relative', async t => {
  const local = { host: { kind: 'local' }, rootDir: '/work/repo' }
  const remote = { host: { kind: 'exec-host', id: 'builder' }, rootDir: 'C:\\build' }
  const calls = []
  const files = {
    async scopeOf(sessionId) {
      return { sessionId, roots: sessionId === 's1' ? [local] : sessionId === 's2' ? [remote] : [] }
    },
    async list(scope, target) { calls.push(['list', target]); return { path: '', entries: [] } },
    async read(scope, target) { calls.push(['read', target]); return { text: 'ok' } },
    async stat(scope, target) { calls.push(['stat', target]); return { bytes: 1 } },
    async readBytes(scope, target) { calls.push(['readBytes', target]); return { data: Uint8Array.of(65) } },
    async search(scope, target, request, signal) {
      calls.push(['search', target, request.query, signal.aborted])
      return { matches: [{ type: 'file', path: 'src/a.txt' }] }
    },
  }
  const { handle, url } = await setup({ workspaceFiles: files })
  t.after(() => handle.close())
  const c = await connect(url)
  t.after(() => c.ws.close())
  assert.equal((await c.call('workspace.list', { sessionId: 's1' })).path, '')
  assert.equal((await c.call('workspace.read', { sessionId: 's1', path: 'src/a.txt' })).text, 'ok')
  assert.deepEqual(await c.call('workspace.bytes', { sessionId: 's2', path: 'src/a.txt' }),
    { path: 'src/a.txt', bytes: 1, data: 'QQ==' })
  assert.deepEqual((await c.call('workspace.search', { sessionId: 's2', query: 'a.txt' })).matches,
    [{ path: 'src/a.txt', type: 'file' }])
  await assert.rejects(c.call('workspace.read', { sessionId: 's2', path: '..\\escape' }), { code: 'bad-request' })
  await assert.rejects(c.call('workspace.list', { sessionId: 'missing' }), { code: 'unavailable' })
  assert.deepEqual(calls, [
    ['list', { path: '/work/repo' }],
    ['read', { path: '/work/repo/src/a.txt' }],
    ['stat', { path: 'C:\\build\\src\\a.txt', hostId: 'builder' }],
    ['readBytes', { path: 'C:\\build\\src\\a.txt', hostId: 'builder' }],
    ['search', { path: 'C:\\build', hostId: 'builder' }, 'a.txt', false],
  ])
})
