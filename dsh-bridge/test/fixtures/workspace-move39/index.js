// This fixture is never included in the shipped dsh-bridge package.
// It uses only the official DSH workspace and session services in host-smoke.
import assert from 'node:assert/strict'
import { mkdir, rename, symlink, realpath, writeFile } from 'node:fs/promises'
import { basename, join } from 'node:path'

export const name = 'eta-workspace-move-fixture39'
export const inject = ['workspaceRegistry', 'sessionController']

export function apply(ctx) {
  const home = process.env.HOME
  const root = process.env.ETA39_WORKSPACE_FIXTURE_ROOT
  // Never register directories or create sessions outside our newly-created test HOME.
  if (!home || !basename(home).startsWith('eta-bridge-') || root !== join(home, 'workspace-move39') ||
      process.env.DSH_HOME !== join(home, '.dsh') || process.env.CI !== 'true') {
    throw new Error('workspace movement fixture requires host-smoke synthetic HOME')
  }
  const marker = join(home, 'workspace-move39-result.json')
  let step = 'start'
  const write = async data => {
    const next = marker + '.new'
    await writeFile(next, JSON.stringify(data), { mode: 0o600, flag: 'wx' })
    await rename(next, marker)
  }
  async function prepare() {
    const registry = ctx.workspaceRegistry
    const controller = ctx.sessionController
    const usesEnvironments = typeof registry.environments?.mainDirectory === 'function'
    const mainDirectory = workspace => usesEnvironments
      ? registry.environments.mainDirectory(workspace.defaultEnvironmentId) : workspace.path
    await mkdir(root)
    assert.equal(await realpath(root), root)
    const paths = name => ({ old: join(root, name + '-old'), moved: join(root, name + '-moved') })
    const createCase = async (name, registerDestination) => {
      step = name
      const { old, moved } = paths(name)
      await mkdir(old)
      const workspace = await registry.create(old, 'ETA synthetic ' + name)
      assert.equal(mainDirectory(workspace), old)
      assert.equal(mainDirectory(registry.get(workspace.id)), old)
      assert.ok(registry.list().some(row => row.id === workspace.id && mainDirectory(row) === old))
      await rename(old, moved)
      await symlink(moved, old, 'dir')
      assert.equal(await realpath(old), moved)
      assert.equal(mainDirectory(registry.get(workspace.id)), old)
      assert.equal(await registry.resolveByPath(moved), undefined)
      const result = { oldId: String(workspace.id), oldPath: old, newPath: moved }
      if (registerDestination) {
        const destination = await registry.create(moved, 'ETA synthetic destination')
        assert.notEqual(destination.id, workspace.id)
        assert.equal(mainDirectory(registry.get(destination.id)), moved)
        assert.equal(typeof registry.get(destination.id)?.attachSession, 'function')
        assert.ok(registry.list().some(row => row.id === destination.id && mainDirectory(row) === moved))
        assert.equal((await registry.resolveByPath(moved))?.id, destination.id)
        result.destinationId = String(destination.id)
      }
      return result
    }
    const baseline = await createCase('baseline', false)
    step = 'baseline raw controller creation'
    const list = async () => (await controller.list({}, new AbortController().signal)).items.map(row => String(row.sessionId))
    const before = await list()
    if (usesEnvironments) {
      // DSH 0.4 no longer compares the session cwd to the workspace directory at attachment.
      const created = await controller.create({ workspaceId: baseline.oldId })
      assert.ok(created.sessionId)
      assert.deepEqual((await list()).filter(id => !before.includes(id)), [created.sessionId])
      assert.deepEqual([...registry.get(baseline.oldId).sessionIds], [created.sessionId])
      baseline.sessionId = created.sessionId
    } else {
      let rejected
      try { await controller.create({ workspaceId: baseline.oldId }) }
      catch (error) { rejected = error }
      assert.equal(rejected?.code, 'session/workspace-attach-failed')
      assert.equal(typeof rejected.details?.sessionId, 'string')
      assert.equal(rejected.details?.workspaceId, baseline.oldId)
      assert.ok(rejected.details.sessionId)
      assert.ok(rejected.message.startsWith('session "' + rejected.details.sessionId +
        '" was created but could not attach to workspace "' + baseline.oldId + '":'))
      assert.ok(rejected.message.includes("its cwd resolves to '" + baseline.newPath + "'"))
      const after = await list()
      assert.deepEqual(after.filter(id => !before.includes(id)), [rejected.details.sessionId],
        'raw rejection must leave exactly one addressable created session')
      assert.ok(![...registry.get(baseline.oldId).sessionIds].includes(rejected.details.sessionId))
      baseline.sessionId = rejected.details.sessionId
      baseline.code = rejected.code
    }
    const unmatched = await createCase('unmatched', false)
    const matched = await createCase('matched', true)
    await write({ ok: true, usesEnvironments, baseline, unmatched, matched })
  }
  // The host process owns the test lifetime; always report preparation outcome via a private marker.
  void prepare().catch(async error => {
    await write({ ok: false, step, kind: error?.name ?? 'Error', code: error?.code ?? null })
  })
}
