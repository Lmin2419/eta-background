import { test } from 'node:test'
import assert from 'node:assert/strict'
import { LiveAttempt, inboxItems, sessionRow, translateEvent, translateRecords } from '../lib/translate.js'

test('user message keeps text, attachments and rpc id', () => {
  const item = translateEvent({
    type: 'user/message',
    seq: 7,
    time: 100,
    surfaceOp: 'append',
    data: {
      id: 'm1',
      role: 'user',
      content: [
        { type: 'text', text: 'hello' },
        { type: 'image', attachment: {} },
        { type: 'file', attachment: { name: 'a.txt' } },
      ],
      source: { kind: 'user', rpcId: 'r1' },
    },
  })
  assert.deepEqual(item, {
    k: 'user', seq: 7, time: 100, id: 'm1', text: 'hello', images: 1, files: ['a.txt'], source: 'user', rpcId: 'r1',
  })
})

test('harness-injected context messages are hidden', () => {
  for (const kind of ['runtime-context', 'time-context']) {
    assert.equal(translateEvent({
      type: 'user/message', seq: 1, time: 1, data: { id: 'x', content: [{ type: 'text', text: 'ctx' }], source: { kind } },
    }), null)
  }
  assert.equal(translateEvent({
    type: 'user/message', seq: 2, time: 1, data: { id: 'y', content: [], source: { kind: 'retry', rpcId: 'r' } },
  }).source, 'retry')
})

test('replacement surface events are skipped', () => {
  const item = translateEvent({
    type: 'user/message', seq: 9, time: 1, surfaceOp: { op: 'replace', startSeq: 1, endSeq: 2 },
    data: { id: 'x', content: [], source: { kind: 'user' } },
  })
  assert.equal(item, null)
})

test('assistant message maps reasoning, text, tool calls and usage', () => {
  const item = translateEvent({
    type: 'assistant/message',
    seq: 10,
    time: 5,
    data: {
      turn: 1,
      step: 2,
      message: {
        id: 'a1',
        role: 'assistant',
        content: [
          { type: 'reasoning', text: 'think' },
          { type: 'text', text: 'answer' },
          { type: 'tool-call', id: 'c1', name: 'bash', arguments: '{"cmd":"ls"}' },
        ],
      },
      stream: [],
      usage: { inputTokens: 10, outputTokens: 3, cacheReadTokens: 8, reasoningTokens: 1 },
      interrupted: true,
    },
  })
  assert.deepEqual(item, {
    k: 'assistant',
    seq: 10,
    time: 5,
    id: 'a1',
    turn: 1,
    step: 2,
    blocks: [
      { type: 'reasoning', text: 'think' },
      { type: 'text', text: 'answer' },
      { type: 'tool', id: 'c1', name: 'bash', args: '{"cmd":"ls"}', summary: { cmd: 'ls' } },
    ],
    usage: { input: 10, output: 3, cacheRead: 8, reasoning: 1 },
    interrupted: true,
  })
})

test('tool result is clipped and carries error identity', () => {
  const item = translateEvent({
    type: 'tool/result',
    seq: 11,
    time: 6,
    data: {
      message: { toolCallId: 'c1', isError: true, content: [{ type: 'text', text: 'x'.repeat(7000) }] },
      error: { name: 'E', code: 'EXIT', reason: 'exit 1' },
    },
  })
  assert.equal(item.k, 'tool_result')
  assert.equal(item.callId, 'c1')
  assert.equal(item.isError, true)
  // Head and tail with an ellipsis line between them.
  assert.equal(item.text.length, 6000 + 3)
  assert.equal(item.truncated, true)
  assert.equal(item.omitted, 1000)
  assert.deepEqual(item.error, { code: 'EXIT', reason: 'exit 1' })
})

test('turn end reports reason, cause and failure message', () => {
  assert.deepEqual(
    translateEvent({ type: 'turn/end', seq: 3, time: 1, data: { turn: 1, reason: { kind: 'aborted', reason: { kind: 'user' } } } }),
    { k: 'turn_end', seq: 3, time: 1, turn: 1, reason: 'aborted', cause: 'user' },
  )
  assert.deepEqual(
    translateEvent({ type: 'turn/end', seq: 4, time: 1, data: { turn: 2, reason: { kind: 'error', error: { message: 'boom', code: 'X' } } } }),
    { k: 'turn_end', seq: 4, time: 1, turn: 2, reason: 'error', message: 'boom' },
  )
})

test('unknown and log-only events produce nothing', () => {
  assert.deepEqual(translateRecords([
    { type: 'event', event: { type: 'request/header', seq: 1, time: 1, data: {} } },
    { type: 'event', event: { type: 'step/end', seq: 2, time: 1, data: {} } },
    { type: 'event', event: { type: 'session/title', seq: 3, time: 1, data: { title: 'T' } } },
  ]), [{ k: 'title', seq: 3, time: 1, title: 'T' }])
})

test('live attempt coalesces deltas and rebuilds from compact records', () => {
  const live = new LiveAttempt('att')
  live.applyChunk({ type: 'block-start', index: 0, blockType: 'reasoning' })
  live.applyChunk({ type: 'reasoning-delta', index: 0, text: 'a' })
  live.applyChunk({ type: 'reasoning-delta', index: 0, text: 'b' })
  live.applyChunk({ type: 'text-delta', index: 1, text: 'hi' })
  assert.deepEqual(live.drain(), [
    { index: 0, kind: 'reasoning', text: 'ab' },
    { index: 1, kind: 'text', text: 'hi' },
  ])
  assert.deepEqual(live.drain(), [])
  live.applyChunk({ type: 'tool-call-delta', index: 2, id: 'c', name: 'bash', argumentsDelta: '{"a"' })
  live.applyChunk({ type: 'tool-call-delta', index: 2, id: 'c', argumentsDelta: ':1}' })
  assert.deepEqual(live.drain(), [{ index: 2, kind: 'tool', text: '{"a":1}', id: 'c', name: 'bash' }])

  const rebuilt = new LiveAttempt('att2')
  rebuilt.applyRecord({ type: 'reasoning-chunks', time0: 0, index: 0, dt: [0, 1], texts: ['a', 'b'] })
  rebuilt.applyRecord({ type: 'text-chunks', time0: 0, index: 1, dt: [0], texts: ['hi'] })
  rebuilt.applyRecord({ type: 'chunk', time: 1, chunk: { type: 'text-delta', index: 1, text: '!' } })
  assert.deepEqual(rebuilt.snapshot(), [
    { index: 0, kind: 'reasoning', text: 'ab' },
    { index: 1, kind: 'text', text: 'hi!' },
  ])
})

test('inbox projection becomes queued and steering items', () => {
  assert.deepEqual(inboxItems({
    'next-turn': [{ id: 'q1', content: [{ type: 'text', text: 'later' }] }],
    'next-step': [{ message: { id: 'q2', content: [{ type: 'text', text: 'now' }] } }],
  }), [
    { id: 'q1', text: 'later', placement: 'queued' },
    { id: 'q2', text: 'now', placement: 'steering' },
  ])
})

test('session row reads title projection and workspace', () => {
  const row = sessionRow({
    sessionId: 's1', updatedAt: 9, running: true, blank: false, agentAvailable: true, cwd: '/w',
    projections: { kind: 'sequenced', asOfSeq: 3, values: { title: 'Fix bug' } },
  }, new Map([['s1', { id: 'w1', title: 'repo' }]]))
  assert.deepEqual(row, {
    id: 's1', title: 'Fix bug', updatedAt: 9, running: true, blank: false, live: true, cwd: '/w', workspaceId: 'w1',
  })
})

test('runtime-triggered user messages become trigger items', () => {
  const item = translateEvent({
    type: 'user/message', seq: 5, time: 9,
    data: {
      id: 'm', content: [{ type: 'text', text: 'Background subagent c1 finished' }],
      source: { kind: 'subagent-settled', form: 'notice', summary: 'finished', stopReason: 'completed', senderSessionId: 'c1' },
    },
  })
  assert.deepEqual(item, {
    k: 'trigger', seq: 5, time: 9, id: 'm', kind: 'subagent-settled', text: 'Background subagent c1 finished',
    summary: 'finished', stopReason: 'completed', sender: 'c1', form: 'notice',
  })
})

test('assistant message carries model and first-token time', () => {
  const item = translateEvent({
    type: 'assistant/message', seq: 3, time: 500,
    data: {
      turn: 1, step: 1,
      message: { id: 'a', content: [{ type: 'text', text: 'hi' }], source: { kind: 'model', provider: 'deepseek', model: 'v4' } },
      stream: [{ type: 'chunk', time: 90, chunk: { type: 'usage' } }, { type: 'text-chunks', time0: 120, index: 0, dt: [0], texts: ['hi'] }],
      usage: { inputTokens: 1, outputTokens: 2, cacheWriteTokens: 3 },
    },
  })
  assert.deepEqual(item.model, { provider: 'deepseek', model: 'v4' })
  assert.equal(item.firstTokenAt, 120)
  assert.deepEqual(item.usage, { input: 1, output: 2, cacheWrite: 3 })
})

test('step start and tool call timing items', () => {
  assert.deepEqual(translateEvent({ type: 'step/start', seq: 1, time: 2, data: { turn: 1, step: 2 } }), { k: 'step_start', seq: 1, time: 2, turn: 1, step: 2 })
  assert.deepEqual(translateEvent({ type: 'tool/call', seq: 2, time: 3, data: { callId: 'c', name: 'bash', arguments: '{}' } }), { k: 'tool_call', seq: 2, time: 3, callId: 'c', name: 'bash' })
})

test('workflow run events become workflow items', () => {
  assert.deepEqual(translateRecords([
    { type: 'event', event: { type: 'tool-workflow/run-start', seq: 1, time: 1, data: { runId: 'r1', name: 'fix' } } },
    { type: 'event', event: { type: 'tool-workflow/agent-start', seq: 2, time: 2, data: { runId: 'r1', seq: 1, label: '甲', phase: '执行', childId: 'c1' } } },
    { type: 'event', event: { type: 'tool-workflow/agent-start', seq: 3, time: 3, data: { runId: 'r1', seq: 2, label: '乙' } } },
    { type: 'event', event: { type: 'tool-workflow/agent-end', seq: 4, time: 4, data: { runId: 'r1', seq: 1, outcome: 'failed' } } },
    { type: 'event', event: { type: 'tool-workflow/run-end', seq: 5, time: 5, data: { runId: 'r1', stopReason: 'cancelled' } } },
    { type: 'event', event: { type: 'tool-workflow/run-start', seq: 6, time: 6, data: { name: 'no id' } } },
  ]), [
    { k: 'workflow', seq: 1, time: 1, op: 'run-start', runId: 'r1', name: 'fix' },
    { k: 'workflow', seq: 2, time: 2, op: 'agent-start', runId: 'r1', member: 1, label: '甲', phase: '执行', childId: 'c1' },
    { k: 'workflow', seq: 3, time: 3, op: 'agent-start', runId: 'r1', member: 2, label: '乙' },
    { k: 'workflow', seq: 4, time: 4, op: 'agent-end', runId: 'r1', member: 1, outcome: 'failed' },
    { k: 'workflow', seq: 5, time: 5, op: 'run-end', runId: 'r1', stopReason: 'cancelled' },
  ])
})

test('a large edit keeps its path and description in the summary while args are clipped', async () => {
  const { toolArgsSummary } = await import('../lib/translate.js')
  const big = 'x'.repeat(9000)
  const item = translateEvent({
    type: 'assistant/message', seq: 3, time: 1,
    data: { turn: 1, step: 1, message: { id: 'a', content: [{ type: 'tool-call', id: 'c1', name: 'edit',
      arguments: JSON.stringify({ file_path: '/repo/src/App.kt', old_string: 'old', new_string: big }) }] } },
  })
  const block = item.blocks[0]
  assert.equal(block.args.length, 4000)
  assert.equal(block.argsTruncated, true)
  assert.equal(block.summary.file_path, '/repo/src/App.kt')
  assert.equal(block.summary.edit.oldText, 'old')
  assert.equal(block.summary.edit.newText.length, 4000)
  assert.equal(toolArgsSummary('bash', '{"command":"ls -la","description":"List files","run_in_background":true,"timeout":5000}').run_in_background, true)
  assert.deepEqual(toolArgsSummary('todo_write', JSON.stringify({ todos: [{ content: 'Read', status: 'completed' }, { content: 'Fix', status: 'in_progress' }, { bad: 1 }] })).todos,
    [{ content: 'Read', status: 'completed' }, { content: 'Fix', status: 'in_progress' }])
  assert.deepEqual(toolArgsSummary('apply_patch', JSON.stringify({ input: '*** Begin Patch\n*** Update File: a.js\n@@\n-a\n+b\n*** Add File: b.js\n+x\n*** Delete File: c.js\n*** End Patch' })).files,
    [{ op: 'update', path: 'a.js' }, { op: 'add', path: 'b.js' }, { op: 'delete', path: 'c.js' }])
  assert.equal(toolArgsSummary('write', JSON.stringify({ file_path: 'a', content: 'a\nb\nc\n' })).lines, 3)
  assert.equal(toolArgsSummary('bash', '{"command": "unterminated'), undefined)
})

test('tool results keep head and tail, the exit status and file diffs', async () => {
  const { exitStatus, resultMeta } = await import('../lib/translate.js')
  const long = `${'a'.repeat(5000)}MIDDLE${'b'.repeat(3000)}\n[stderr]\nboom\n[exit code: 2]`
  const item = translateEvent({
    type: 'tool/result', seq: 5, time: 2,
    data: { message: { toolCallId: 'c1', isError: false, content: [{ type: 'text', text: long }] },
      meta: { path: '/repo/a.kt', diffs: [{ path: '/repo/a.kt', oldText: 'x\ny', newText: 'x\nz' }] } },
  })
  assert.equal(item.truncated, true)
  assert.equal(item.length, long.length)
  assert.equal(item.omitted, long.length - 6000)
  assert.ok(item.text.startsWith('aaaa'))
  assert.ok(item.text.endsWith('[exit code: 2]'))
  assert.ok(!item.text.includes('MIDDLE'))
  assert.equal(item.exitCode, 2)
  assert.deepEqual(item.meta, { path: '/repo/a.kt', diffs: [{ path: '/repo/a.kt', oldText: 'x\ny', newText: 'x\nz' }] })
  assert.deepEqual(exitStatus('done'), {})
  assert.deepEqual(exitStatus('x\n[killed by signal: SIGTERM]'), { signal: 'SIGTERM' })
  assert.deepEqual(exitStatus('[exit code: null]'), { exitCode: null })
  // Hunks share one budget; a cut is flagged.
  const many = Array.from({ length: 60 }, (_, i) => ({ path: `f${i}`, oldText: null, newText: 'n'.repeat(500) }))
  const meta = resultMeta({ diffs: many, stopped: true, operation: 'create', sources: [{ url: 'https://a', title: 'A' }, { nope: 1 }] })
  assert.equal(meta.diffs.length, 32)
  assert.equal(meta.diffsTruncated, true)
  assert.equal(meta.stopped, true)
  assert.equal(meta.operation, 'create')
  assert.deepEqual(meta.sources, [{ url: 'https://a', title: 'A' }])
  assert.equal(resultMeta('x'), undefined)
  assert.equal(resultMeta({ other: 1 }), undefined)
})

test('workspace changes and named context injections', () => {
  assert.deepEqual(translateEvent({ type: 'workspace/changes', seq: 12, time: 3, data: { turn: 2 } }), { k: 'changes', seq: 12, time: 3, turn: 2 })
  assert.equal(translateEvent({ type: 'workspace/changes', seq: 12, time: 3, data: {} }), null)
  const skill = translateEvent({
    type: 'user/message', seq: 4, time: 1,
    data: { id: 'm', content: [{ type: 'text', text: 'skill body' }], source: { kind: 'skill-invocation', name: 'pdf', form: 'instructions' } },
  })
  assert.equal(skill.k, 'trigger')
  assert.equal(skill.name, 'pdf')
  assert.equal(skill.form, 'instructions')
  const instructions = translateEvent({
    type: 'user/message', seq: 5, time: 1,
    data: { id: 'n', content: [], source: { kind: 'agent-instructions', changes: [{ path: 'AGENTS.md' }, { path: 'AGENTS.md' }, { path: 'src/AGENTS.md' }] } },
  })
  assert.equal(instructions.name, 'AGENTS.md, src/AGENTS.md')
  const recall = translateEvent({
    type: 'user/message', seq: 6, time: 1,
    data: { id: 'r', content: [], source: { kind: 'session-reference', references: [{ label: 'Fix login' }] } },
  })
  assert.equal(recall.name, 'Fix login')
  assert.equal(translateEvent({ type: 'user/message', seq: 7, time: 1, data: { id: 'p', content: [], source: { kind: 'plan-mode' } } }).name, undefined)
})

test('tool results and assistant messages carry their image attachment refs', () => {
  const shot = { attachmentId: 'sha256:abc', mediaType: 'image/png', width: 10, height: 20 }
  const result = translateEvent({
    type: 'tool/result', seq: 12, time: 6,
    data: { message: { toolCallId: 'c2', isError: false, content: [{ type: 'text', text: '{"ok":true}' }, { type: 'image', attachment: shot }, { type: 'image', attachment: {} }] } },
  })
  assert.equal(result.images, 2)
  assert.deepEqual(result.imageRefs, [shot])
  const many = translateEvent({
    type: 'tool/result', seq: 13, time: 6,
    data: { message: { toolCallId: 'c3', content: Array.from({ length: 9 }, (_, i) => ({ type: 'image', attachment: { attachmentId: `sha256:${i}` } })) } },
  })
  assert.equal(many.images, 9)
  assert.equal(many.imageRefs.length, 6)
  const reply = translateEvent({
    type: 'assistant/message', seq: 14, time: 7,
    data: { turn: 1, step: 1, message: { id: 'a1', content: [{ type: 'text', text: 'here' }, { type: 'image', attachment: shot }] } },
  })
  assert.deepEqual(reply.blocks, [{ type: 'text', text: 'here' }])
  assert.deepEqual(reply.imageRefs, [shot])
  const plain = translateEvent({ type: 'tool/result', seq: 15, time: 6, data: { message: { toolCallId: 'c4', content: [{ type: 'text', text: 'ok' }] } } })
  assert.equal(plain.imageRefs, undefined)
})
