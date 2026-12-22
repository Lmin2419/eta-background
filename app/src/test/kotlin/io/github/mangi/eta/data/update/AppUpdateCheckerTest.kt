package io.github.mangi.eta.data.update

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 检查更新只认 PANG 自己仓库的安装包 Release。 */
@RunWith(RobolectricTestRunner::class)
class AppUpdateCheckerTest {
    private val page = "https://github.com/Lmin2419/eta-background/releases/tag/"

    private fun release(tag: String, draft: Boolean = false, url: String = page + tag) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":true,"html_url":"$url"}"""

    private fun parse(vararg releases: String) = AppUpdateChecker.parse(releases.joinToString(",", "[", "]"))

    @Test fun picksTheHighestVersionCodeWhateverTheOrder() {
        val latest = parse(release("etax-2026111642-466a65c"), release("etax-2026122210-20dcd8c"), release("etax-2026111657-20dcd8c"))
        assertEquals(AppLatestRelease(2026122210, page + "etax-2026122210-20dcd8c"), latest)
    }

    @Test fun skipsDraftsOtherTagsAndLinksToOtherRepositories() {
        assertEquals(2026111657, parse(
            release("etax-2026122399-abcdef0", draft = true),
            release("v4.0.2"), release("dsh-bridge-1.2.0"), release("etax-99-abcdef0"),
            release("etax-2026122401-abcdef0", url = "https://github.com/someone/else/releases/tag/x"),
            release("etax-2026111657-20dcd8c"),
        )?.versionCode)
    }

    @Test fun noUsableReleaseMeansNothingToOffer() {
        assertNull(parse()); assertNull(parse(release("v4.0.2")))
    }

    @Test fun anErrorPageIsReportedAsAFailure() {
        assertThrows(IOException::class.java) { AppUpdateChecker.parse("<html>") }
        assertThrows(IOException::class.java) { AppUpdateChecker.parse("""{"message":"rate limited"}""") }
    }
}
