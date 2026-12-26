package io.github.mangi.eta.core.compat

import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager

/** 安卓 11 没有多马达管理器，直接取设备自带的振动器。 */
@Suppress("DEPRECATION")
internal fun Context.defaultVibratorCompat(): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(VibratorManager::class.java)?.defaultVibrator
    else getSystemService(Vibrator::class.java)
