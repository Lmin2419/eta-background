package io.github.mangi.eta.data.update

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/** PANG 自己仓库里的一个安装包 Release；[versionCode] 从标签 `etax-<versionCode>-<提交号>` 里取。 */
internal data class AppLatestRelease(
    val versionCode: Int,
    val url: String,
)

/**
 * 应用更新检查：读 PANG 仓库的 Release 列表，和当前安装的 versionCode 比。
 *
 * 不查上游 Eta 的 Release：那是包名不同的另一个应用，装上也不是更新。PANG 的 Release 都标成预发布，
 * `/releases/latest` 查不到，所以取列表自己挑。所有网络与响应错误统一抛 [IOException]，由调用方提示。
 */
internal object AppUpdateChecker {

    /** 最新的安装包；仓库里还没有可用的 Release 时返回 null。 */
    fun fetchLatest(): AppLatestRelease? {
        val request = Request.Builder()
            .url(RELEASES_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(
                    AppStrings.get(
                        R.string.update_err_github_release_http,
                        "GitHub Release 请求失败（HTTP %1\$d）",
                        response.code,
                    ),
                )
            }
            return parse(response.body.string())
        }
    }

    /** 从 Release 列表里挑 versionCode 最大的那个；草稿、别的标签（插件等）都跳过。 */
    internal fun parse(body: String): AppLatestRelease? {
        val releases = runCatching { JSONArray(body) }.getOrElse {
            throw IOException(
                AppStrings.get(R.string.update_err_github_release_invalid_json, "GitHub Release 响应不是有效 JSON"), it,
            )
        }
        return (0 until releases.length()).mapNotNull { index ->
            val release = releases.optJSONObject(index)?.takeUnless { it.optBoolean("draft") } ?: return@mapNotNull null
            val code = TAG.matchEntire(release.optString("tag_name").trim())?.groupValues?.get(1)?.toIntOrNull()
            val url = release.optString("html_url").trim()
            if (code == null || !url.startsWith(SOURCE_URL)) null else AppLatestRelease(code, url)
        }.maxByOrNull { it.versionCode }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val TAG = Regex("etax-(\\d{10})-[0-9a-f]+")

    /** PANG 的源代码（GPL-3.0）。 */
    const val SOURCE_URL = "https://github.com/Lmin2419/eta-background"
    private const val RELEASES_URL = "https://api.github.com/repos/Lmin2419/eta-background/releases?per_page=10"
    private const val USER_AGENT = "PANG-Update-Checker"
}
