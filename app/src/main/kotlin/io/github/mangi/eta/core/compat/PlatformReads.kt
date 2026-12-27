@file:Suppress("DEPRECATION")

package io.github.mangi.eta.core.compat

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import androidx.core.os.BundleCompat
import java.io.ByteArrayOutputStream
import java.io.InputStream

// Some callers read a short signature, others cap the size of an untrusted document.
// Allocate progressively rather than allocating the limit before a byte is available.
internal fun InputStream.readAtMost(limit: Int): ByteArray {
    require(limit >= 0)
    val buffer = ByteArray(minOf(8192, limit))
    val result = ByteArrayOutputStream(buffer.size)
    while (result.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - result.size()))
        if (n < 0) break
        if (n == 0) {
            val value = read()
            if (value < 0) break
            result.write(value)
        } else result.write(buffer, 0, n)
    }
    return result.toByteArray()
}

internal fun <T : Parcelable> Bundle.parcelOrNull(key: String, type: Class<T>): T? =
    try { BundleCompat.getParcelable(this, key, type) } catch (_: RuntimeException) { null }

// Before API 34 BundleCompat cannot check the element types. Reject the entire list
// on a mismatch so a corrupt item cannot shift attachment or history indices.
internal fun <T : Parcelable> Bundle.parcelsOrNull(key: String, type: Class<T>): List<T>? =
    try {
        val raw: List<*>? = BundleCompat.getParcelableArrayList(this, key, type)
        raw?.takeIf { list -> list.all(type::isInstance) }?.map { requireNotNull(type.cast(it)) }
    } catch (_: RuntimeException) { null }

internal fun PackageManager.applicationInfoCompat(pkg: String, flags: Int) =
    if (Build.VERSION.SDK_INT >= 33) getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(flags.toLong()))
    else getApplicationInfo(pkg, flags)

internal fun PackageManager.packageInfoCompat(pkg: String, flags: Int) =
    if (Build.VERSION.SDK_INT >= 33) getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
    else getPackageInfo(pkg, flags)

internal fun PackageManager.serviceInfoCompat(name: ComponentName, flags: Int) =
    if (Build.VERSION.SDK_INT >= 33) getServiceInfo(name, PackageManager.ComponentInfoFlags.of(flags.toLong()))
    else getServiceInfo(name, flags)

internal fun PackageManager.activitiesCompat(intent: Intent, flags: Int) =
    if (Build.VERSION.SDK_INT >= 33) queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
    else queryIntentActivities(intent, flags)

internal fun PackageManager.servicesCompat(intent: Intent, flags: Int) =
    if (Build.VERSION.SDK_INT >= 33) queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
    else queryIntentServices(intent, flags)
