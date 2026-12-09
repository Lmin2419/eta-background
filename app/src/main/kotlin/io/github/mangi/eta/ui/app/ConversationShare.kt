package io.github.mangi.eta.ui.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.mangi.eta.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keep the transcript out of Binder and grant the chosen recipient read access to one file. */
internal suspend fun shareConversation(context: Context, title: String, markdown: String) {
    val name = ConversationMarkdownExporter.defaultFileName(title, context.getString(R.string.conversation_export_default_name))
    val uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared_conversations")
        check(dir.isDirectory || dir.mkdirs())
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        dir.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
        val file = File.createTempFile("conversation-", ".md", dir)
        try {
            file.writeText(markdown)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, name)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/markdown")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri(name, uri) }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.hig_share_conversation)))
}
