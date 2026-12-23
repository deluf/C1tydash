package io.github.deluf.c1tydash.led

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** Owns the LED settings, stores them, and keeps a link to the microcontroller open. */
@OptIn(FlowPreview::class)
class LedController(private val context: Context) {
    private val prefs = context.getSharedPreferences("led", Context.MODE_PRIVATE)
    private val usb = context.getSystemService(UsbManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val usbChanged = Channel<Unit>(Channel.CONFLATED)
    private val askedPermission = mutableSetOf<Int>()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<LedState> = _state
    private val _status = MutableStateFlow<LinkStatus>(LinkStatus.Disconnected)
    val status: StateFlow<LinkStatus> = _status

    private val link = LedLink({ _state.value }, _status)

    init {
        val filter = IntentFilter(ACTION_USB_PERMISSION).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { usbChanged.trySend(Unit) }
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        scope.launch { connectForever() }
        scope.launch {
            _state.debounce(300).collect { s ->
                prefs.edit { putString(KEY, s.toBytes().joinToString("") { "%02x".format(it) }) }
            }
        }
    }

    fun update(change: (LedState) -> LedState) {
        _state.update(change)
        link.stateChanged()
    }

    suspend fun saveAsPowerOnDefault() = link.save()

    /** Shows the USB permission dialog again after it was dismissed. */
    fun retryPermission() {
        synchronized(askedPermission) { askedPermission.clear() }
        usbChanged.trySend(Unit)
    }

    private suspend fun connectForever() {
        var next = 0
        while (true) {
            var transport: SerialTransport? = null
            try {
                transport = open(next)
                if (transport != null) {
                    link.run(transport)
                    // Silent device, maybe not ours: head units can have a modem or GPS on USB serial too.
                    next++
                }
            } catch (e: IOException) {
                Log.i(TAG, "Link lost: $e")
            } finally {
                transport?.close()
            }
            if (transport == null) withTimeoutOrNull(3000) { usbChanged.receive() } else delay(500)
        }
    }

    private fun open(index: Int): SerialTransport? {
        val drivers = findUsbSerial(usb)
        if (drivers.isEmpty()) {
            val simulator = openSimulator()
            if (simulator == null) _status.value = LinkStatus.Disconnected
            return simulator
        }
        val allowed = drivers.filter { usb.hasPermission(it.device) }
        drivers.firstOrNull { it !in allowed && synchronized(askedPermission) { askedPermission.add(it.device.deviceId) } }
            ?.let { requestUsbPermission(context, usb, it) }
        if (allowed.isEmpty()) {
            _status.value = LinkStatus.NoPermission
            return null
        }
        return UsbTransport(usb, allowed[index % allowed.size])
    }

    private fun load(): LedState {
        val hex = prefs.getString(KEY, null) ?: return LedState()
        return runCatching { ledStateFromBytes(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }
            .getOrNull() ?: LedState()
    }

    private companion object {
        const val TAG = "LedController"
        const val KEY = "state_v$PROTOCOL_VERSION"
    }
}
