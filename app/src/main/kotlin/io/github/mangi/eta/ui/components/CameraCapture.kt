package io.github.mangi.eta.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * 「＋ → 拍照」：用系统相机拍一张，写进本应用缓存，再交给和相册图片同一条附件路径。
 *
 * 附件路径拿到地址后会马上自己复制一份（手机对话暂存到 files，电脑会话转成 data URL），
 * 所以这里的原片只是中转：每次拍照前清掉一小时前的旧片，没拍成的空文件当场删掉。
 * 不申请相机权限：应用没声明 CAMERA，交给系统相机拍照不需要它。
 */
internal object CameraCapture {
    const val DIRECTORY = "camera_photos"
    internal const val KEEP_MILLIS = 60 * 60 * 1000L

    fun available(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    /** 给相机准备一个写入地址；失败（存储不可写等）返回 null。 */
    fun newTarget(context: Context, now: Long = System.currentTimeMillis()): Uri? = runCatching {
        val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        prune(directory, now)
        val file = File(directory, "photo_$now.jpg")
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()

    /** 删掉超过 [KEEP_MILLIS] 的旧片。 */
    internal fun prune(directory: File, now: Long) {
        directory.listFiles()?.filter { now - it.lastModified() > KEEP_MILLIS }?.forEach { runCatching { it.delete() } }
    }

    /** 取消或相机失败时删掉留下的空文件。 */
    fun discard(context: Context, uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
    }
}
