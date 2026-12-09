package io.github.mangi.eta.ui.notifications

import android.app.Notification
import android.content.Context
import androidx.annotation.StringRes
import io.github.mangi.eta.R

/** Build the public face from resources only; never copy a private title, expanded text or action. */
internal fun privateNotification(context: Context, channel: String, @StringRes publicTitle: Int): Notification.Builder {
    val publicFace = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(publicTitle))
        .setContentText(context.getString(R.string.hig_unlock_to_view))
        .build()
    return Notification.Builder(context, channel)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setPublicVersion(publicFace)
}
