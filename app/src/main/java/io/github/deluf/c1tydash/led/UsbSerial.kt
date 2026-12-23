package io.github.deluf.c1tydash.led

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

const val ACTION_USB_PERMISSION = "io.github.deluf.c1tydash.USB_PERMISSION"

class UsbTransport(usb: UsbManager, driver: UsbSerialDriver) : SerialTransport {
    override val name: String = driver.device.productName ?: driver.javaClass.simpleName.removeSuffix("SerialDriver")

    private val port: UsbSerialPort = driver.ports.first()
    private val received = LinkedBlockingQueue<ByteArray>()
    @Volatile private var error: Exception? = null
    private val reader: SerialInputOutputManager

    init {
        val connection = usb.openDevice(driver.device) ?: throw IOException("Cannot open $name")
        try {
            port.open(connection)
            port.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            // Native-USB boards only talk while DTR is set. Raising DTR before RTS keeps an ESP32 out of
            // reset; an Arduino Uno/Nano does reboot here, which the handshake waits for.
            runCatching { port.dtr = true; port.rts = true }
        } catch (e: Exception) {
            runCatching { port.close() }
            connection.close()
            throw if (e is IOException) e else IOException(e)
        }
        reader = SerialInputOutputManager(port, object : SerialInputOutputManager.Listener {
            override fun onNewData(data: ByteArray) { received.put(data) }
            override fun onRunError(e: Exception) {
                error = e
                received.put(ByteArray(0))
            }
        })
        reader.start()
    }

    override fun write(data: ByteArray) {
        error?.let { throw IOException(it) }
        port.write(data, 200)
    }

    override fun read(timeoutMs: Long): ByteArray {
        val data = received.poll(timeoutMs, TimeUnit.MILLISECONDS)
        error?.let { throw IOException(it) }
        return data ?: ByteArray(0)
    }

    override fun close() {
        reader.listener = null
        reader.stop()
        runCatching { port.close() }
    }
}

fun findUsbSerial(usb: UsbManager): List<UsbSerialDriver> =
    UsbSerialProber.getDefaultProber().findAllDrivers(usb).filter { it.ports.isNotEmpty() }

fun requestUsbPermission(context: Context, usb: UsbManager, driver: UsbSerialDriver) {
    // The system adds the outcome to the intent, so it has to be mutable (and therefore explicit).
    val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
    usb.requestPermission(driver.device, PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_MUTABLE))
}
