package io.github.deluf.c1tydash.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.deluf.c1tydash.AppSettings
import io.github.deluf.c1tydash.ui.theme.Dash

@Composable
fun SettingsScreen(settings: AppSettings) {
    val context = LocalContext.current
    var startOnBoot by remember { mutableStateOf(settings.startOnBoot) }
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var justAllowed by remember { mutableStateOf(false) }
    var noPermissionScreen by remember { mutableStateOf(false) }

    // The permission is granted in the system settings, so check again when coming back.
    DisposableEffect(context) {
        val lifecycle = (context as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = Settings.canDrawOverlays(context)
                if (now && !allowed) justAllowed = true
                allowed = now
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun askPermission() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()),
            )
        } catch (_: ActivityNotFoundException) {
            noPermissionScreen = true
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Settings", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            SwitchRow("Start on boot", "Open the dashboard when the head unit turns on", startOnBoot) { on ->
                startOnBoot = on
                settings.startOnBoot = on
                if (on && !allowed) askPermission()
            }
            if (startOnBoot && !allowed) {
                Text(
                    if (noPermissionScreen) {
                        "This head unit has no screen for the \"display over other apps\" permission. Grant it from a PC:\n" +
                            "adb shell appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow"
                    } else {
                        "Android only lets an app open itself at boot if it may display over other apps."
                    },
                    fontSize = 17.sp, lineHeight = 22.sp, color = Dash.Orange,
                )
                DashButton("Allow display over other apps", ::askPermission)
            }
            if (startOnBoot && allowed && justAllowed) {
                // AppOpsService only writes grants to disk every 30 minutes, or on a clean shutdown.
                Text(
                    "Permission granted. Android can take 30 minutes to save it: restart the head unit from its " +
                        "own menu now, or keep it powered for that long, otherwise it may be forgotten.",
                    fontSize = 17.sp, lineHeight = 22.sp, color = Dash.Orange,
                )
            }
        }
    }
}
