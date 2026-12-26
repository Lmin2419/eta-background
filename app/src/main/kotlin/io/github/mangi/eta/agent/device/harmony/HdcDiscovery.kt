package io.github.mangi.eta.agent.device.harmony

import android.content.Context
import android.net.ConnectivityManager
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
 * 问手机自己：调试服务开在哪个端口，以及从 PANG 这边该连哪个地址。只问这台手机，不向局域网广播，免得连到别人的设备上。
 *
 * 卓易通里的应用有自己的网络：127.0.0.1 和 Wi-Fi 地址都是容器自己，手机在 [CONTAINER_HOST]。
 * 手机把端口回答到来源地址的 8710，所以要先占住这边的 8710。和手机共用网络时，调试服务听的是所有地址的 8710，
 * 问 127.0.0.1 会被自己收走，所以问 127.0.0.2（同样是本机）。都问不到就只能手填端口。
 */
internal object HdcDiscovery {
    private val REPLY = Regex("^" + Regex.escape(HdcProtocol.BANNER) + "-(\\d{1,5})")
    private const val SELF = "127.0.0.1"
    private const val SELF_OTHER = "127.0.0.2"

    /** 从卓易通里面看手机自己。小白调试助手的说明也让卓易通里的用户填这个地址。 */
    const val CONTAINER_HOST = "172.17.1.1"

    /** PANG 这边自己的地址。 */
    fun localHosts(): List<String> = (listOf(SELF) + runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }.mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())).distinct()

    /**
     * 容器外面那一侧的地址：[CONTAINER_HOST] 在前，换了版本可能会变，所以把网关、DNS、DHCP 服务器也算上。
     * 其中有路由器的话，它会直接拒绝，没有别的影响。
     */
    fun outsideHosts(context: Context): List<String> = (listOf(CONTAINER_HOST) + runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val link = manager.getLinkProperties(manager.activeNetwork) ?: return@runCatching emptyList()
        (link.routes.mapNotNull { it.gateway } + link.dnsServers + listOfNotNull(link.dhcpServerAddress))
            .filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())).distinct()

    /** PANG 这边没人在听 [port]：自己去占一下就知道，占得到说明没人用。端口又确实开着的话，手机就在另一个网络里。 */
    fun nobodyListens(port: Int): Boolean = runCatching { java.net.ServerSocket(port).close() }.isSuccess

    /** 先问容器外面的手机，再问共用网络时的本机。 */
    fun find(timeoutMs: Int = 1_000, outside: String = CONTAINER_HOST, askPort: Int = HdcProtocol.DISCOVERY_PORT, answerPort: Int = HdcProtocol.DISCOVERY_PORT): HdcEndpoint? =
        ask(null, outside, askPort, answerPort, timeoutMs)?.let { HdcEndpoint(outside, it) }
            ?: ask(SELF, SELF_OTHER, askPort, answerPort, timeoutMs)?.let { HdcEndpoint(SELF, it) }

    private fun ask(from: String?, target: String, askPort: Int, answerPort: Int, timeoutMs: Int): Int? = runCatching {
        DatagramSocket(null).use { socket ->
            socket.reuseAddress = true
            socket.bind(if (from == null) InetSocketAddress(answerPort) else InetSocketAddress(from, answerPort))
            val address = InetAddress.getByName(target)
            val question = HdcProtocol.BANNER.toByteArray()
            socket.send(DatagramPacket(question, question.size, address, askPort))
            answer(socket, address, System.nanoTime() + timeoutMs * 1_000_000L)
        }
    }.getOrNull()

    /** 只认被问的那个地址的回答；问本机时，本机的哪个地址答都算。 */
    private fun answer(socket: DatagramSocket, asked: InetAddress, deadline: Long): Int? {
        val buffer = ByteArray(256)
        while (true) {
            val left = (deadline - System.nanoTime()) / 1_000_000L
            if (left <= 0) return null
            socket.soTimeout = left.toInt().coerceAtLeast(1)
            val packet = DatagramPacket(buffer, buffer.size).also(socket::receive)
            if (packet.address != asked && !(asked.isLoopbackAddress && packet.address.isLoopbackAddress)) continue
            REPLY.find(String(packet.data, 0, packet.length))?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..65535 }?.let { return it }
        }
    }
}
