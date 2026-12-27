package io.github.mangi.eta.agent.device.adb

import java.security.GeneralSecurityException
import android.net.ssl.SSLSockets
import android.os.Build
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager

/** TLS 导出密钥（RFC 8446 7.5）。安卓上走系统的 [SSLSockets]，JVM 测试里换成 JDK 的实现。 */
internal fun interface KeyingMaterialExporter {
    fun export(socket: SSLSocket, label: String, length: Int): ByteArray

    companion object {
        val Android = KeyingMaterialExporter { socket, label, length ->
            pairingMaterial(Build.VERSION.SDK_INT, length, publicApi = {
                if (Build.VERSION.SDK_INT >= 31) SSLSockets.exportKeyingMaterial(socket, label, null, length) else null
            }, android11 = {
                // 只在 Android 11 且框架确认是系统 TLS 套接字时查询相同的系统实现。
                // 厂商替换了提供方或没有导出方法时停止配对，不回退到应用的类加载器。
                if (Build.VERSION.SDK_INT != 30 || !SSLSockets.isSupportedSocket(socket)) {
                    throw PairingUnavailable()
                }
                val platform = SSLSockets::class.java.classLoader ?: throw PairingUnavailable()
                val implementation = socket.javaClass
                val systemPackage = implementation.`package`?.name
                if (implementation.classLoader !== platform || systemPackage != "com.android.org.conscrypt") {
                    throw PairingUnavailable()
                }
                // Use only the exporter that belongs to the active, verified system socket.
                val provider = platform.loadClass("$systemPackage.Conscrypt")
                if (provider.classLoader !== platform) throw PairingUnavailable()
                HiddenApiBypass.invoke(provider, null, "exportKeyingMaterial", socket, label, null, length) as? ByteArray
            })
        }
    }
}

/**
 * 无线调试用的 TLS 1.3：客户端出示 PANG 的证书（手机按公钥认人），手机这一端的证书是 adbd 临时自签的。
 * 和 AOSP adb 客户端一样不校验手机证书：配对时安全性来自 SPAKE2 把 TLS 导出密钥和配对码绑在一起（中间人两边导出的不一样，配对必败）；
 * 连接时由手机校验我们，而我们只连本机 127.0.0.1 上 mDNS 报出来的端口。
 */
internal object AdbTls {
    private const val ALIAS = "pang"

    fun context(key: AdbKey, onServerCertificate: (X509Certificate?) -> Unit = {}): SSLContext =
        SSLContext.getInstance("TLS").apply {
            init(arrayOf<KeyManager>(KeyManagerFor(key)), arrayOf(ServerRecorder(onServerCertificate)), null)
        }

    fun clientSocket(context: SSLContext, raw: Socket, host: String, port: Int): SSLSocket =
        (context.socketFactory.createSocket(raw, host, port, true) as SSLSocket).apply {
            useClientMode = true
            enabledProtocols = arrayOf("TLSv1.3")
        }

    private class KeyManagerFor(private val key: AdbKey) : X509ExtendedKeyManager() {
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
        override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = ALIAS
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
        override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
            if (alias == ALIAS) arrayOf(key.certificate) else null
        override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == ALIAS) key.keyPair.private else null
    }

    /** 记下手机给的证书（诊断用）；我们只当客户端，别人拿它当服务端来验客户端一律拒绝。 */
    private class ServerRecorder(private val onServerCertificate: (X509Certificate?) -> Unit) : X509ExtendedTrustManager() {
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            onServerCertificate(chain?.firstOrNull())
        }
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
            onServerCertificate(chain?.firstOrNull())
        }
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
            onServerCertificate(chain?.firstOrNull())
        }
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = refuse()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = refuse()
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = refuse()
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        private fun refuse(): Nothing = throw CertificateException("client role only")
    }

}

internal class PairingUnavailable : GeneralSecurityException()

internal fun pairingMaterial(
    sdk: Int,
    length: Int,
    publicApi: () -> ByteArray?,
    android11: () -> ByteArray?,
): ByteArray {
    val material = try {
        if (sdk >= 31) publicApi() else android11()
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }
    return material?.takeIf { it.size == length } ?: throw PairingUnavailable()
}
