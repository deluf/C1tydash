package io.github.deluf.c1tydash

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Opens the dashboard at boot. Needs the overlay permission, see SettingsScreen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in BOOT_ACTIONS || !AppSettings(context).startOnBoot) return
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        val BOOT_ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON")
    }
}
