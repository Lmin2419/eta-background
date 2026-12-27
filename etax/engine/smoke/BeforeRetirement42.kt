package io.github.mangi.eta

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import io.github.mangi.eta.ui.MainActivity
import android.os.Bundle
import io.github.mangi.eta.config.Prefs

/** Compiled only in the pinned 2026122607 checkout. No device host or key is used. */
class BeforeRetirement42 : Instrumentation() {
    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        try {
            check(BuildConfig.DEBUG && BuildConfig.VERSION_CODE == 2026122607)
            check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
            val app = targetContext
            val address = "127.0.0.1:43210"
            val prefs = app.getSharedPreferences("eta_agent_preferences", 0)
            check(!prefs.contains("legacy_debug_cleanup_v1"))
            Prefs.setPhoneSystem("harmony", prefs)
            check(Prefs.setCapsuleAroundCamera(true, prefs))
            check(prefs.getString("phone_system", null) == "harmony")
            Prefs.setHarmonyLink(address, true, prefs)
            check(Prefs.setBuiltinAdbPaired(true, prefs))
            check(Prefs.harmonyLinkEndpoint(prefs) == address && Prefs.harmonyLinkViaDesktop(prefs))
            val dir = app.noBackupFilesDir
            for (name in listOf("hdc/hdckey.bin", "adb/adbkey.bin")) {
                val file = dir.resolve(name)
                check(!file.exists())
                file.parentFile!!.mkdirs()
                file.writeText("fixture-$name")
            }
            val host = startActivitySync(Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
            islandUpgrade42(host)
            finish(Activity.RESULT_OK, Bundle().apply { putString("seed42", "OK") })
        } catch (e: Exception) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("failure", e.javaClass.simpleName) })
        }
    }
}
