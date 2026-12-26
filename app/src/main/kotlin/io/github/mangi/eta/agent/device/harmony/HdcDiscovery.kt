package io.github.mangi.eta.agent.device.harmony

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

/** 调试服务的地址。 */
internal data class HdcEndpoint(val host: String, val port: Int) {
    override fun toString() = "$host:$port"

    companion object {
        private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

        /**
         * 「43210」或手机设置里显示的「192.168.1.5:43210」。只填端口时返回的 host 为空，由调用方按本机地址逐个试。
         * 只收本机和局域网地址：这条通道权限很高，不能被填成外网的机器。
         */
        fun parse(text: String): HdcEndpoint? {
            val clean = text.trim().replace('：', ':')
            val port = clean.substringAfterLast(':').trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (':' !in clean) return HdcEndpoint("", port)
            val host = clean.substringBeforeLast(':').trim()
            if (!IPV4.matches(host) || host.split('.').any { it.toInt() > 255 }) return null
            val address = InetAddress.getByName(host)
            return HdcEndpoint(host, port).takeIf { address.isLoopbackAddress || address.isSiteLocalAddress }
        }
    }
}

/**
 * 问手机自己：调试服务开在哪个端口。只在本机里问，不向局域网广播，免得连到别人的设备上。
 *
 * 手机把回答发到来源地址的 8710 端口，所以要先占住 127.0.0.1:8710。调试服务听的是所有地址的 8710，
 * 问 127.0.0.1 会被自己收走，所以问 127.0.0.2（同样是本机）。占不到端口、或容器和手机不共用网络时，就只能手填。
 */
internal object HdcDiscovery {
    private val REPLY = Regex("^" + Regex.escape(HdcProtocol.BANNER) + "-(\\d{1,5})")
    private const val SELF = "127.0.0.1"
    private const val SELF_OTHER = "127.0.0.2"

    /** 只知道端口时逐个试的地址，都是这台手机自己的。 */
    fun localHosts(): List<String> = (listOf(SELF) + runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }.mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())).distinct()

    /**
     * 这个网络里没人在听 [port]：手机的调试服务听的是所有地址，端口又确实开着，那 PANG 就是被关在另一个网络里。
     * 自己去占一下这个端口就知道，占得到说明没人用。
     */
    fun nobodyListens(port: Int): Boolean = runCatching { java.net.ServerSocket(port).close() }.isSuccess

    fun find(timeoutMs: Int = 1_200, askPort: Int = HdcProtocol.DISCOVERY_PORT, answerPort: Int = HdcProtocol.DISCOVERY_PORT): HdcEndpoint? =
        runCatching {
            DatagramSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(SELF, answerPort))
                val question = HdcProtocol.BANNER.toByteArray()
                socket.send(DatagramPacket(question, question.size, InetAddress.getByName(SELF_OTHER), askPort))
                answer(socket, System.nanoTime() + timeoutMs * 1_000_000L)?.let { HdcEndpoint(SELF, it) }
            }
        }.getOrNull()

    private fun answer(socket: DatagramSocket, deadline: Long): Int? {
        val buffer = ByteArray(256)
        while (true) {
            val left = (deadline - System.nanoTime()) / 1_000_000L
            if (left <= 0) return null
            socket.soTimeout = left.toInt().coerceAtLeast(1)
            val packet = DatagramPacket(buffer, buffer.size).also(socket::receive)
            if (!packet.address.isLoopbackAddress) continue
            REPLY.find(String(packet.data, 0, packet.length))?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..65535 }?.let { return it }
        }
    }
}
