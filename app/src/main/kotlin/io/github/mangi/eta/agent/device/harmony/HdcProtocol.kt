package io.github.mangi.eta.agent.device.harmony

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * 鸿蒙调试通道（hdc）的报文格式。hdc 之于鸿蒙，相当于 ADB 之于安卓，但两边协议完全不同，安卓的无线调试连不上它。
 *
 * 依据是 OpenHarmony 公开的 developtools_hdc（session.h / serial_struct.h / define_enum.h / daemon.cpp）：
 * 一帧 = 11 字节包头（「HW」、2 字节保留、版本、2 字节保护段长度、4 字节内容长度，大端）+ 保护段 + 内容；
 * 保护段和握手都是 protobuf 的线上格式。
 */
internal object HdcProtocol {
    const val BANNER = "OHOS HDC"
    /** 比「Ver: 3.0.0b」小的会被手机拒绝。 */
    const val VERSION = "Ver: 3.1.0b"
    /** 手机在这个 UDP 端口上回答自己的调试服务开在哪个端口。 */
    const val DISCOVERY_PORT = 8710

    const val CMD_HANDSHAKE = 1
    const val CMD_CHANNEL_CLOSE = 2
    const val CMD_ECHO = 9
    const val CMD_ECHO_RAW = 10
    const val CMD_EXECUTE = 1001

    const val AUTH_NONE = 0
    const val AUTH_SIGNATURE = 2
    const val AUTH_PUBLIC_KEY = 3
    const val AUTH_OK = 4
    const val AUTH_FAIL = 5

    /** 主机名和公钥之间的分隔符。 */
    const val KEY_SEPARATOR = '\u000c'
    const val TAG_AUTH_TYPE = "authtype"
    /** RSA 3072 + SHA-512 的 PSS 签名；手机不认这一项时退回老的签名办法。 */
    const val AUTH_TYPE_PSS = "1"

    private const val HEAD = 11
    private const val PROTOCOL_VERSION = 1
    private const val VCODE = 0x09
    /** 一帧最大多少：截图也就几兆，再大多半是对面不是 hdc。 */
    private const val MAX_FRAME = 32 * 1024 * 1024
    private const val TLV_FIELD = 16

    class Frame(val channel: Int, val command: Int, val payload: ByteArray)

    class Handshake(
        val banner: String = BANNER,
        val authType: Int = AUTH_NONE,
        val sessionId: Int = 0,
        val connectKey: String = "",
        val body: ByteArray = ByteArray(0),
        val version: String = VERSION,
    ) {
        fun encode(): ByteArray = ByteArrayOutputStream().apply {
            bytes(1, banner.toByteArray())
            number(2, authType)
            number(3, sessionId)
            bytes(4, connectKey.toByteArray())
            bytes(5, body)
            bytes(6, version.toByteArray())
        }.toByteArray()

        companion object {
            fun decode(raw: ByteArray): Handshake {
                val fields = fields(raw)
                fun text(field: Int) = (fields[field] as? ByteArray)?.decodeToString()?.trimEnd('\u0000').orEmpty()
                fun int(field: Int) = (fields[field] as? Long)?.toInt() ?: 0
                return Handshake(text(1), int(2), int(3), text(4), fields[5] as? ByteArray ?: ByteArray(0), text(6))
            }
        }
    }

    fun write(output: OutputStream, frame: Frame) {
        val protect = ByteArrayOutputStream().apply {
            number(1, frame.channel); number(2, frame.command); number(3, 0); number(4, VCODE)
        }.toByteArray()
        val packet = ByteBuffer.allocate(HEAD + protect.size + frame.payload.size)
            .put('H'.code.toByte()).put('W'.code.toByte()).put(0).put(0).put(PROTOCOL_VERSION.toByte())
            .putShort(protect.size.toShort()).putInt(frame.payload.size)
            .put(protect).put(frame.payload)
        // 一次写出去，不让包头和内容分成两个 TCP 包。
        output.write(packet.array())
        output.flush()
    }

    fun read(input: InputStream): Frame {
        val data = input as? DataInputStream ?: DataInputStream(input)
        val head = ByteArray(HEAD).also(data::readFully)
        if (head[0] != 'H'.code.toByte() || head[1] != 'W'.code.toByte()) throw IOException("not an hdc frame")
        val numbers = ByteBuffer.wrap(head)
        val protectSize = numbers.getShort(5).toInt() and 0xffff
        val payloadSize = numbers.getInt(7)
        if (protectSize == 0 || payloadSize < 0 || payloadSize > MAX_FRAME) throw IOException("bad hdc frame size")
        val protect = fields(ByteArray(protectSize).also(data::readFully))
        val payload = ByteArray(payloadSize).also(data::readFully)
        return Frame((protect[1] as? Long)?.toInt() ?: 0, (protect[2] as? Long)?.toInt() ?: -1, payload)
    }

    /** 握手里附带的键值：键和长度各占 16 个字符，后面补空格，再跟内容。 */
    fun tlv(vararg entries: Pair<String, String>): ByteArray = entries.joinToString("") { (tag, value) ->
        tag.padEnd(TLV_FIELD) + value.toByteArray().size.toString().padEnd(TLV_FIELD) + value
    }.toByteArray()

    /** 不是这种格式（老版本直接放一句话）时返回 null。 */
    fun parseTlv(raw: ByteArray): Map<String, String>? {
        val result = LinkedHashMap<String, String>()
        var at = 0
        while (at < raw.size) {
            if (raw.size - at < 2 * TLV_FIELD) return null
            val tag = raw.decodeToString(at, at + TLV_FIELD).trim()
            val size = raw.decodeToString(at + TLV_FIELD, at + 2 * TLV_FIELD).trim().toIntOrNull() ?: return null
            at += 2 * TLV_FIELD
            if (tag.isEmpty() || size < 0 || size > raw.size - at) return null
            result[tag] = raw.decodeToString(at, at + size)
            at += size
        }
        return result
    }

    private fun ByteArrayOutputStream.varint(value: Long) {
        var rest = value
        while (rest and 0x7fL.inv() != 0L) { write((rest and 0x7f or 0x80).toInt()); rest = rest ushr 7 }
        write(rest.toInt())
    }

    private fun ByteArrayOutputStream.number(field: Int, value: Int) {
        varint((field shl 3).toLong()); varint(value.toLong() and 0xffffffffL)
    }

    private fun ByteArrayOutputStream.bytes(field: Int, value: ByteArray) {
        varint((field shl 3 or 2).toLong()); varint(value.size.toLong()); write(value)
    }

    /** 数字读成 Long，内容读成 ByteArray；不认识的字段照样收着，新版本多加几项也不会读错。 */
    internal fun fields(raw: ByteArray): Map<Int, Any> {
        val buffer = ByteBuffer.wrap(raw)
        val result = HashMap<Int, Any>()
        fun varint(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                if (!buffer.hasRemaining() || shift > 63) throw EOFException("truncated hdc field")
                val next = buffer.get().toInt()
                value = value or ((next and 0x7f).toLong() shl shift)
                if (next and 0x80 == 0) return value
                shift += 7
            }
        }
        fun take(size: Long): ByteArray {
            if (size < 0 || size > buffer.remaining()) throw EOFException("truncated hdc field")
            return ByteArray(size.toInt()).also { buffer.get(it) }
        }
        while (buffer.hasRemaining()) {
            val key = varint()
            result[(key ushr 3).toInt()] = when ((key and 7).toInt()) {
                0 -> varint()
                1 -> take(8)
                2 -> take(varint())
                5 -> take(4)
                else -> throw IOException("unknown hdc field type")
            }
        }
        return result
    }
}
