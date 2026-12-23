package io.github.deluf.c1tydash

import android.app.Activity
import android.os.Bundle

/**
 * Being the target of USB_DEVICE_ATTACHED is what lets the user grant USB access permanently.
 * This invisible activity takes that role so that plugging in the controller, or booting with it
 * connected, does not bring the dashboard to the front. DashApp reconnects on its own.
 */
class UsbAttachActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
