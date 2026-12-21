package io.github.mangi.eta.agent.device.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import io.github.mangi.eta.core.AndroidAgentLogger
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.Executor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 无线调试打开后 adbd 在局域网里用 mDNS 报两个端口：配对（只在「使用配对码配对设备」的弹窗开着时有）和连接。
 * 这里用系统的 NsdManager 找**本机**报出来的那个（同一 Wi‑Fi 里别的手机也可能在报），连的时候走 127.0.0.1。
 */
internal object AdbMdns {
    const val PAIRING = "_adb-tls-pairing._tcp"
    const val CONNECT = "_adb-tls-connect._tcp"

    /** 本机的端口；找到发端口，服务没了发 null（比如配对弹窗关了）。 */
    fun watch(context: Context, type: String): Flow<Int?> = callbackFlow {
        val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
        if (nsd == null) {
            close()
            return@callbackFlow
        }
        // 回调直接在 NsdManager 自己的线程上跑（都很轻）。不能用自己开、用完就关的线程池：
        // 注销回调后系统还会往这个执行器送一条「已注销」，执行器已关就抛 RejectedExecutionException，
        // 抛在 NsdManager 的线程上没人接，整个 App 崩掉（2026-12-21 Fold7 一键配齐、免 Root 开电源助手都闪退）。
        val executor = Executor { task -> runCatching { task.run() } }
        val found = HashMap<String, Int>()
        val infoCallbacks = ArrayList<NsdManager.ServiceInfoCallback>()

        fun onResolved(name: String, addresses: List<InetAddress>, port: Int) = runCatching {
            if (port <= 0 || addresses.none(::isLocalAddress)) return@runCatching
            synchronized(found) { found[name] = port }
            trySend(port)
        }

        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                AndroidAgentLogger.warn("mDNS discovery failed for $serviceType: $errorCode")
                close()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                if (Build.VERSION.SDK_INT >= 34) {
                    val callback = object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                        override fun onServiceUpdated(resolved: NsdServiceInfo) {
                            onResolved(resolved.serviceName, resolved.hostAddresses, resolved.port)
                        }
                        override fun onServiceLost() = Unit
                        override fun onServiceInfoCallbackUnregistered() = Unit
                    }
                    synchronized(infoCallbacks) { infoCallbacks += callback }
                    runCatching { nsd.registerServiceInfoCallback(info, executor, callback) }
                } else {
                    @Suppress("DEPRECATION")
                    runCatching {
                        nsd.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                onResolved(resolved.serviceName, listOfNotNull(resolved.host), resolved.port)
                            }
                        })
                    }
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                val remaining = synchronized(found) {
                    found.remove(info.serviceName)
                    found.values.lastOrNull()
                }
                trySend(remaining)
            }
            // DiscoveryListener 的回调也跑在 NsdManager 的线程上，这里不往外抛。
        }
        runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery) }
            .onFailure { close(it) }
        awaitClose {
            runCatching { nsd.stopServiceDiscovery(discovery) }
            if (Build.VERSION.SDK_INT >= 34) {
                synchronized(infoCallbacks) { infoCallbacks.forEach { runCatching { nsd.unregisterServiceInfoCallback(it) } } }
            }
        }
    }.distinctUntilChanged()

    /** 等本机报出端口，最多 [timeoutMs]；找不到返回 null。 */
    suspend fun find(context: Context, type: String, timeoutMs: Long): Int? =
        withTimeoutOrNull(timeoutMs) { watch(context, type).filterNotNull().first() }

    private fun isLocalAddress(address: InetAddress): Boolean =
        address.isLoopbackAddress || runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().any { nic ->
                nic.inetAddresses.toList().any { it == address }
            }
        }.getOrDefault(false)
}
