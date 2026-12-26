// Lends this computer's place on the Wi-Fi to the phone.
//
// On HarmonyOS the app lives in an Android container with its own network, so it cannot open the
// phone's own hdc debug port; a computer on the same Wi-Fi can. One WebSocket carries the raw hdc
// bytes of one connection. The hdc login (the app's key and the "trust this device" prompt on the
// phone) stays between the app and the phone: nothing here can read or skip it.
//
// GET /v1/hdc?to=192.168.1.5:43210   connect to that port
// GET /v1/hdc?to=192.168.1.5         ask the phone which port it uses (hdc's own UDP discovery)

import { createSocket } from 'node:dgram'
import { connect } from 'node:net'
import { acceptUpgrade, rejectUpgrade } from './ws.js'

const BANNER = 'OHOS HDC'
const DISCOVERY_PORT = 8710
const CONNECT_TIMEOUT_MS = 5_000
const DISCOVERY_TIMEOUT_MS = 1_500
const MAX_RELAYS = 4
const PAUSE_ABOVE_BYTES = 1024 * 1024
// Every hdc packet starts with these two bytes; anything else is not hdc and is not carried.
const MAGIC = Buffer.from('HW')

/**
 * Only addresses inside a home or office network: this must never become a way to reach
 * this computer itself or a machine on the internet.
 * @param {string | null} text
 * @returns {{ host: string, port?: number } | null}
 */
export function parseTarget(text) {
  const match = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?::(\d{1,5}))?$/.exec(text ?? '')
  if (match === null) return null
  const [a, b, c, d] = match.slice(1, 5).map(Number)
  if ([a, b, c, d].some(part => part > 255)) return null
  if (!(a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168))) return null
  const host = `${a}.${b}.${c}.${d}`
  if (match[5] === undefined) return { host }
  const port = Number(match[5])
  return port >= 1024 && port <= 65535 ? { host, port } : null
}

/**
 * hdc answers to port 8710 of whoever asked, so this has to own that port for a moment.
 * @param {string} host
 * @returns {Promise<number | null>}
 */
export function askPort(host, { askAt = DISCOVERY_PORT, answerAt = DISCOVERY_PORT, timeoutMs = DISCOVERY_TIMEOUT_MS } = {}) {
  return new Promise((resolve) => {
    const socket = createSocket({ type: 'udp4', reuseAddr: true })
    const finish = (port) => {
      clearTimeout(timer)
      try { socket.close() } catch { /* never bound */ }
      resolve(port)
    }
    const timer = setTimeout(() => finish(null), timeoutMs)
    socket.on('error', () => finish(null))
    socket.on('message', (data, from) => {
      const port = Number(/^OHOS HDC-(\d{1,5})/.exec(data.toString('latin1'))?.[1])
      if (from.address === host && port >= 1024 && port <= 65535) finish(port)
    })
    socket.bind(answerAt, () => socket.send(BANNER, askAt, host, (error) => { if (error) finish(null) }))
  })
}

/** Passes hdc packets on; calls [refuse] once if the stream does not start like hdc. */
function hdcOnly(forward, refuse) {
  let head = Buffer.alloc(0)
  let checked = false
  return (chunk) => {
    if (checked) return forward(chunk)
    head = Buffer.concat([head, chunk])
    if (head.length < MAGIC.length) return
    if (!head.subarray(0, MAGIC.length).equals(MAGIC)) return refuse()
    checked = true
    forward(head)
  }
}

export class HdcRelay {
  /** @param {{ logger: any, discover?: typeof askPort, allow?: typeof parseTarget }} options */
  constructor({ logger, discover = askPort, allow = parseTarget }) {
    this.logger = logger
    this.discover = discover
    this.allow = allow
    this.active = 0
  }

  /**
   * @param {import('node:http').IncomingMessage} req - Already authenticated.
   * @param {import('node:stream').Duplex} socket
   * @param {string | null} to
   * @param {(conn: import('./ws.js').WsConnection) => void} onOpen
   */
  async open(req, socket, to, onOpen) {
    const target = this.allow(to)
    if (target === null) return rejectUpgrade(socket, 422, 'Not A Local Address')
    if (this.active >= MAX_RELAYS) return rejectUpgrade(socket, 429, 'Too Many Relays')
    this.active++
    let counted = true
    const release = () => { if (counted) { counted = false; this.active-- } }
    // The caller may give up while the phone is still being looked for.
    let gone = false
    const onGone = () => { gone = true }
    socket.on('close', onGone)
    socket.on('error', onGone)

    const port = target.port ?? await this.discover(target.host)
    if (gone) return release()
    if (port === null) { release(); return rejectUpgrade(socket, 428, 'Port Unknown') }

    const phone = connect({ host: target.host, port, noDelay: true })
    phone.setTimeout(CONNECT_TIMEOUT_MS, () => phone.destroy(new Error('timed out')))
    const failed = (error) => {
      this.logger.warn(`dsh-bridge: hdc relay cannot reach the phone: ${error?.code ?? error?.message ?? 'closed'}`)
      release()
      if (!gone) rejectUpgrade(socket, 424, error?.code === 'ECONNREFUSED' ? 'Phone Refused' : 'Phone Unreachable')
    }
    phone.once('error', failed)
    phone.once('connect', () => {
      phone.off('error', failed)
      phone.setTimeout(0)
      const conn = gone ? null : acceptUpgrade(req, socket, { 'X-Hdc-Port': String(port) })
      if (conn === null) { phone.destroy(); return release() }
      this.logger.info('dsh-bridge: hdc relay opened')
      const stop = () => conn.close(1003, 'not hdc')
      const toPhone = hdcOnly(data => phone.write(data), stop)
      const toApp = hdcOnly((data) => {
        conn.sendBinary(data)
        // Screenshots are large and the phone side is faster than the relay server.
        if (conn.bufferedAmount > PAUSE_ABOVE_BYTES) {
          phone.pause()
          socket.once('drain', () => phone.resume())
        }
      }, stop)
      conn.on('binary', toPhone)
      phone.on('data', toApp)
      phone.on('error', () => {})
      phone.on('close', () => conn.close(1000, 'phone closed'))
      conn.on('close', () => { phone.destroy(); release() })
      onOpen(conn)
    })
  }
}
