import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createSocket } from 'node:dgram'
import { once } from 'node:events'
import { createServer } from 'node:net'
import { HdcRelay, askPort, parseTarget } from '../lib/hdc-relay.js'
import { startServer } from '../lib/server.js'

const TOKEN = 'test-token-0123456789'
const quiet = { info() {}, warn() {}, error() {} }
const bridge = { host: { version: 'test' }, hostApi: () => [], attach() { throw new Error('not the session socket') } }

/** Loopback is refused in real use; the tests stand a fake phone up there. */
const loopback = (text) => {
  const [host, port] = String(text).split(':')
  return port === undefined ? { host } : { host, port: Number(port) }
}

async function phone(t, onSocket) {
  const server = createServer(onSocket).listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => server.close())
  return server.address().port
}

async function relay(t, options = {}) {
  const hdcRelay = new HdcRelay({ logger: quiet, allow: loopback, ...options })
  const handle = await startServer({ bridge, token: TOKEN, host: '127.0.0.1', port: 0, logger: quiet, hdcRelay })
  t.after(() => handle.close())
  return { hdcRelay, dial: (to, token = TOKEN) => {
    const ws = new WebSocket(`ws://127.0.0.1:${handle.port}/v1/hdc?to=${to}`, { headers: { Authorization: `Bearer ${token}` } })
    ws.binaryType = 'arraybuffer'
    const received = []
    ws.onmessage = event => received.push(Buffer.from(event.data))
    const settled = new Promise((resolve) => {
      ws.onopen = () => resolve('open')
      ws.onerror = () => resolve('error')
    })
    const closed = new Promise((resolve) => { ws.onclose = resolve })
    return { ws, received, settled, closed }
  } }
}

async function until(check) {
  for (let i = 0; i < 400; i++) { if (check()) return; await new Promise(done => setTimeout(done, 5)) }
  assert.fail('timed out')
}

test('only home and office addresses are accepted', () => {
  assert.deepEqual(parseTarget('192.168.1.5:43210'), { host: '192.168.1.5', port: 43210 })
  assert.deepEqual(parseTarget('10.0.0.7'), { host: '10.0.0.7' })
  assert.deepEqual(parseTarget('172.31.2.3:5555'), { host: '172.31.2.3', port: 5555 })
  for (const bad of [null, '', '127.0.0.1:43210', '8.8.8.8:43210', '172.32.0.1:5555', '169.254.1.1:5555', '192.168.1.5:80',
    '192.168.1.5:99999', '192.168.1.256:5555', '192.168.1.5:43210@evil', 'phone.local:43210', '::1']) {
    assert.equal(parseTarget(bad), null, String(bad))
  }
})

test('bytes pass both ways unchanged, large answers included', async (t) => {
  const big = Buffer.alloc(3 * 1024 * 1024, 7)
  big.write('HW')
  const seen = []
  const port = await phone(t, (socket) => socket.on('data', (data) => { seen.push(data); if (seen.length === 1) socket.write(big) }))
  const { hdcRelay, dial } = await relay(t)
  const { ws, received, settled, closed } = dial(`127.0.0.1:${port}`)
  assert.equal(await settled, 'open')
  ws.send(Buffer.from('HW\0\0hello'))
  await until(() => received.reduce((sum, part) => sum + part.length, 0) === big.length)
  assert.ok(Buffer.concat(received).equals(big))
  assert.equal(Buffer.concat(seen).toString(), 'HW\0\0hello')
  assert.equal(hdcRelay.active, 1)
  ws.close()
  await closed
  await until(() => hdcRelay.active === 0)
})

test('anything that is not hdc is dropped, from either side', async (t) => {
  const heard = []
  const silent = await phone(t, socket => socket.on('data', data => heard.push(data)))
  const chatty = await phone(t, socket => socket.write('SSH-2.0-server\r\n'))
  const { dial } = await relay(t)
  const app = dial(`127.0.0.1:${silent}`)
  await app.settled
  app.ws.send(Buffer.from('GET / HTTP/1.1\r\n'))
  await app.closed
  assert.equal(heard.length, 0)
  const other = dial(`127.0.0.1:${chatty}`)
  await other.settled
  await other.closed
  assert.equal(other.received.length, 0)
})

test('the token is checked first, and a phone that refuses frees its slot', async (t) => {
  const port = await phone(t, socket => socket.destroy())
  const { hdcRelay, dial } = await relay(t)
  assert.equal(await dial(`127.0.0.1:${port}`, 'wrong').settled, 'error')
  const unused = createServer().listen(0, '127.0.0.1')
  await once(unused, 'listening')
  const closedPort = unused.address().port
  await new Promise(done => unused.close(done))
  for (let i = 0; i < 6; i++) assert.equal(await dial(`127.0.0.1:${closedPort}`).settled, 'error')
  assert.equal(hdcRelay.active, 0)
})

test('without a port the phone is asked for it', async (t) => {
  const port = await phone(t, socket => socket.on('data', data => socket.write(data)))
  const daemon = createSocket('udp4')
  daemon.bind(0, '127.0.0.1')
  await once(daemon, 'listening')
  t.after(() => daemon.close())
  const answerAt = 20_000 + Math.floor(Math.random() * 20_000)
  daemon.on('message', data => { if (data.toString() === 'OHOS HDC') daemon.send(`OHOS HDC-${port}`, answerAt, '127.0.0.1') })
  const ask = host => askPort(host, { askAt: daemon.address().port, answerAt, timeoutMs: 1_000 })
  assert.equal(await ask('127.0.0.1'), port)
  const { dial } = await relay(t, { discover: ask })
  assert.equal(await dial('127.0.0.1').settled, 'open')
  const { dial: blind, hdcRelay } = await relay(t, { discover: async () => null })
  assert.equal(await blind('127.0.0.1').settled, 'error')
  assert.equal(hdcRelay.active, 0)
})
