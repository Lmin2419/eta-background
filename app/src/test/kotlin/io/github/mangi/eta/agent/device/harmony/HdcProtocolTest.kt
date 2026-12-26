package io.github.mangi.eta.agent.device.harmony

import io.github.mangi.eta.agent.device.harmony.HdcProtocol.Frame
import io.github.mangi.eta.agent.device.harmony.HdcProtocol.Handshake
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HdcProtocolTest {
    private fun hex(text: String) = text.filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** 按 session.h 的 PayloadHead 和 serial_struct.h 手工排出来的字节，两边都写错时也能发现。 */
    @Test fun frameBytesMatchTheOfficialLayout() {
        val raw = ByteArrayOutputStream().also { HdcProtocol.write(it, Frame(300, HdcProtocol.CMD_EXECUTE, "id".toByteArray())) }.toByteArray()
        assertArrayEquals(hex("48 57 00 00 01 0009 00000002  08 ac02 10 e907 18 00 20 09  69 64".replace("0009", "000a")), raw)
        val back = HdcProtocol.read(ByteArrayInputStream(raw))
        assertEquals(300, back.channel)
        assertEquals(1001, back.command)
        assertEquals("id", back.payload.decodeToString())
    }

    @Test fun handshakeWritesEveryFieldEvenWhenEmpty() {
        val raw = Handshake(sessionId = 5, connectKey = "a", version = "v").encode()
        assertArrayEquals(hex("0a 08 4f484f5320484443 10 00 18 05 22 01 61 2a 00 32 01 76"), raw)
        val back = Handshake.decode(Handshake(authType = 3, sessionId = -1, connectKey = "k", body = byteArrayOf(0, 1), version = "x").encode())
        assertEquals(3, back.authType)
        assertEquals(-1, back.sessionId)
        assertArrayEquals(byteArrayOf(0, 1), back.body)
    }

    @Test fun garbageIsRefusedInsteadOfHanging() {
        assertThrows(IOException::class.java) { HdcProtocol.read(ByteArrayInputStream("HTTP/1.1 400 Bad".toByteArray())) }
        assertThrows(IOException::class.java) { HdcProtocol.read(ByteArrayInputStream(hex("4857000001 0008 7fffffff"))) }
        assertThrows(IOException::class.java) { HdcProtocol.fields(hex("0a ff")) }
    }

    @Test fun tagsRoundTripAndPlainTextIsNotMistakenForTags() {
        val raw = HdcProtocol.tlv("authtype" to "1", "emgmsg" to "你好")
        assertEquals(mapOf("authtype" to "1", "emgmsg" to "你好"), HdcProtocol.parseTlv(raw))
        assertNull(HdcProtocol.parseTlv("[E000003]:The device unauthorized.\nplease check".toByteArray()))
    }

    @Test fun theExitLineIsTakenOffTheOutput() {
        val done = HdcConnection.result("hello\nPANG_EXIT:7\n".toByteArray())
        assertEquals(7, done.exitCode)
        assertEquals("hello", done.text)
        assertNull("没有那一行就是不知道结果", HdcConnection.result("hello".toByteArray()).exitCode)
    }

    @Test fun onlyThisPhoneAndTheLocalNetworkCanBeTypedIn() {
        assertEquals(HdcEndpoint("", 43210), HdcEndpoint.parse(" 43210 "))
        assertEquals(HdcEndpoint("192.168.1.5", 43210), HdcEndpoint.parse("192.168.1.5：43210"))
        for (bad in listOf("", "0", "70000", "8.8.8.8:43210", "example.com:43210", "192.168.1.999:1", "a:b")) assertNull(bad, HdcEndpoint.parse(bad))
    }

    @Test fun thePhoneTellsWhichPortItIsOn() {
        fun answering(host: String, find: (askPort: Int, answerPort: Int) -> HdcEndpoint?): HdcEndpoint? =
            DatagramSocket(InetSocketAddress(host, 0)).use { phone ->
                val free = DatagramSocket(0).use { it.localPort }
                val asked = thread {
                    val packet = DatagramPacket(ByteArray(64), 64).also(phone::receive)
                    assertEquals("OHOS HDC", String(packet.data, 0, packet.length))
                    val answer = "OHOS HDC-43210".toByteArray()
                    phone.send(DatagramPacket(answer, answer.size, packet.address, packet.port))
                }
                find(phone.localPort, free).also { asked.join() }
            }
        // 和手机共用网络。
        assertEquals(HdcEndpoint("127.0.0.1", 43210), answering("127.0.0.2") { ask, answer -> HdcDiscovery.find(1_500, outside = "127.0.0.9", askPort = ask, answerPort = answer) })
        // 在卓易通里：问的是容器外面的手机，连也连那个地址。
        assertEquals(HdcEndpoint("127.0.0.5", 43210), answering("127.0.0.5") { ask, answer -> HdcDiscovery.find(1_500, outside = "127.0.0.5", askPort = ask, answerPort = answer) })
        assertNull("没人回答就是没找到", HdcDiscovery.find(200, outside = "127.0.0.9", askPort = 9, answerPort = 0))
    }

    @Test fun successIsReadFromTheWordsNotJustTheExitCode() {
        fun checked(text: String, exit: Int? = 0) = HarmonyScreen.checked(HdcOutput(exit, text.toByteArray())).exitCode
        assertEquals(0, checked("No Error"))
        assertEquals(0, checked("start ability successfully."))
        assertEquals(1, checked("error: failed to start ability."))
        assertNull(checked("", null))
        assertEquals("'it'\\''s \$HOME'", HarmonyScreen.quote("it's \$HOME"))
    }

    @Test fun aScreenshotChangedOnTheWayIsNoticed() {
        val jpeg = byteArrayOf(-1, -40, 10, 10, -1, -39)
        assertArrayEquals(jpeg, HarmonyScreen.sized("6\n".toByteArray() + jpeg))
        assertNull(HarmonyScreen.sized("6\n".toByteArray() + byteArrayOf(-1, -40, 13, 10, 13, 10, -1, -39)))
        assertTrue(HarmonyScreen.parseBundles("ID: 100:\n\tcom.example.notes\n\tcom.example.chat\n") == listOf("com.example.chat", "com.example.notes"))
    }
}
