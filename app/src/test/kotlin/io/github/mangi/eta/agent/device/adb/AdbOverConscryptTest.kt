package io.github.mangi.eta.agent.device.adb

import java.security.Provider
import java.security.Security
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * 手机上的 TLS 是 Conscrypt（BoringSSL），和 adbd 同一套实现。这里把 Conscrypt 排到第一位，
 * 让我们这一端和扮演手机的那一端都走 BoringSSL：证书解析、TLS 1.3 客户端证书、RSA-PSS 签名、导出密钥都按手机上的样子来一遍。
 */
class AdbOverConscryptTest {
    private var installed: Provider? = null

    @Before
    fun putConscryptFirst() {
        val provider = runCatching {
            Class.forName("org.conscrypt.Conscrypt").getMethod("newProvider").invoke(null) as Provider
        }.getOrNull()
        assumeTrue("Conscrypt not on the test classpath", provider != null)
        if (Security.getProvider(provider!!.name) == null) {
            Security.insertProviderAt(provider, 1)
            installed = provider
        }
        assumeTrue(Security.getProviders().first().name == provider.name)
    }

    @After
    fun restore() {
        installed?.let { Security.removeProvider(it.name) }
    }

    @Test
    fun pairsThenConnectsWithBoringSslOnBothEnds() {
        val key = AdbKey.generate()
        val context = AdbTls.context(key)
        assertEquals("Conscrypt", context.provider.name.take(9))
        // BoringSSL 能解析我们手写的证书。
        val parsed = java.security.cert.CertificateFactory.getInstance("X.509")
            .generateCertificate(key.certificate.encoded.inputStream())
        assertArrayEquals(key.publicKey.encoded, parsed.publicKey.encoded)

        FakePairingServer("246810").use { server ->
            val outcome = AdbPairingClient(key, "PANG@Test", JdkExporter).pair("127.0.0.1", server.port, "246810")
            server.await()
            assertEquals(AdbPairingClient.Outcome.Paired("adb-FAKE0001-pang"), outcome)
        }
        FakeConnectServer(key) { cmd -> AdbConnection.ShellResult(0, "ok:$cmd", "") }.use { server ->
            AdbConnection.connect("127.0.0.1", server.port, key).use { adb ->
                assertEquals("ok:id", adb.shell("id").stdout)
            }
        }
    }
}
