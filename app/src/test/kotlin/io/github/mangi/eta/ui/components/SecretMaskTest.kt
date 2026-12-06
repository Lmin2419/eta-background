package io.github.mangi.eta.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 用户消息里的密钥打码（21 号清单 D13），格式与桌面版一致。 */
class SecretMaskTest {
    @Test
    fun providerKeysKeepTheirFirstEightCharacters() {
        val key = "sk-" + "abcdef1234567890ABCDEFGH"
        val masked = SecretMask.mask("用这个 key：$key 试试")
        assertEquals("用这个 key：sk-abcde" + "•".repeat(key.length - 8) + " 试试", masked)
        val github = "ghp_" + "a".repeat(36)
        assertTrue(SecretMask.mask(github).startsWith("ghp_aaaa•"))
        val jwt = "eyJhbGciOiJI.eyJzdWIiOiIx.c2lnbmF0dXJl"
        assertEquals("eyJhbGci" + "•".repeat(jwt.length - 8), SecretMask.mask(jwt))
        assertEquals("AKIAABCD" + "•".repeat(12), SecretMask.mask("AKIAABCDEFGHIJKLMNOP"))
    }

    @Test
    fun addressPasswordsAndKeyBlocksAreHidden() {
        assertEquals("postgres://me:••••••@db/app", SecretMask.mask("postgres://me:s3cret@db/app"))
        val block = "-----BEGIN RSA PRIVATE KEY-----\nMIIEab\ncd12\n-----END RSA PRIVATE KEY-----"
        assertEquals("-----BEGIN RSA PRIVATE KEY-----\n••••••\n••••\n-----END RSA PRIVATE KEY-----", SecretMask.mask(block))
    }

    @Test
    fun ordinaryTextStaysAsWritten() {
        for (text in listOf(
            "sk-learn-is-a-python-library-name", // 没有数字的连字符名字
            "password=hunter2 验证码 123456",
            "https://example.com/path?q=1",
            "短",
        )) assertEquals(text, SecretMask.mask(text))
        assertTrue(SecretMask.find("看 https://user@example.com").isEmpty())
    }

    @Test
    fun overlappingMatchesKeepTheEarliestLongest() {
        // 地址密码本身就是 token：整段按密码遮住，不再拆成 token 留前 8 位。
        val token = "ghp_" + "b".repeat(36)
        val spans = SecretMask.find("https://x:$token@github.com/a.git")
        assertEquals(1, spans.size)
        assertEquals("•".repeat(token.length), spans.single().masked)
    }
}
