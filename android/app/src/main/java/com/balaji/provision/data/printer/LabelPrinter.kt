package com.balaji.provision.data.printer

import android.annotation.SuppressLint
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.balaji.provision.domain.model.PrinterDevice
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class PrinterException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** One RFCOMM connection. Kept behind an interface so the manager is unit-testable. */
interface PrinterTransport {
    val isOpen: Boolean
    fun open(address: String)
    fun write(bytes: ByteArray)
    fun close()
}

/**
 * Classic Bluetooth SPP (RFCOMM). Most 58 mm-class thermal printers expose the standard
 * SPP UUID; some clones only accept the first RFCOMM channel, so that is the fallback.
 * BLE-only printers are intentionally not claimed to work.
 */
// The staff manifest declares the Bluetooth permissions and the label screen requests them; these
// classes are also compiled into the customer app, which never reaches them. Every call that needs
// a permission is guarded or catches SecurityException, so lint's customer-only report is noise.
@SuppressLint("MissingPermission")
@Singleton
class BluetoothSppTransport @Inject constructor(
    @ApplicationContext private val context: Context
) : PrinterTransport {

    private var socket: BluetoothSocket? = null

    override val isOpen: Boolean
        get() = socket?.isConnected == true

    override fun open(address: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw PrinterException("Bluetooth permission denied. Allow Nearby devices and try again.")
        }

        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw PrinterException("This device has no Bluetooth.")
        if (!adapter.isEnabled) {
            throw PrinterException("Bluetooth is turned off. Turn it on and try again.")
        }

        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            throw PrinterException("Unknown printer address.", e)
        }

        // Discovery starves an RFCOMM connect on many phones.
        try {
            adapter.cancelDiscovery()
        } catch (_: SecurityException) {
        }

        val created = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID)
        } catch (e: SecurityException) {
            throw PrinterException("Bluetooth permission denied.", e)
        } catch (e: IOException) {
            null
        } ?: try {
            // Fallback used by printers that only accept channel 1.
            device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                .invoke(device, 1) as BluetoothSocket
        } catch (e: Exception) {
            throw PrinterException("Could not open a Bluetooth connection to the printer.", e)
        }

        try {
            created.connect()
        } catch (e: IOException) {
            runCatching { created.close() }
            throw PrinterException(
                "Could not connect to ${device.name ?: address}. Check the printer is on and paired.",
                e
            )
        } catch (e: SecurityException) {
            runCatching { created.close() }
            throw PrinterException("Bluetooth permission denied.", e)
        }

        socket = created
    }

    override fun write(bytes: ByteArray) {
        val current = socket ?: throw PrinterException("Printer is not connected.")
        try {
            current.outputStream.write(bytes)
            current.outputStream.flush()
        } catch (e: IOException) {
            throw PrinterException("The printer stopped responding.", e)
        }
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

interface LabelPrinter {
    val isConnected: Boolean
    fun connect(device: PrinterDevice)
    fun disconnect()
    fun write(commands: ByteArray)
}

@Singleton
class BluetoothLabelPrinter @Inject constructor(
    private val transport: PrinterTransport
) : LabelPrinter {

    override val isConnected: Boolean get() = transport.isOpen

    override fun connect(device: PrinterDevice) {
        transport.close()
        transport.open(device.address)
    }

    override fun disconnect() = transport.close()

    override fun write(commands: ByteArray) {
        if (commands.isEmpty()) return
        transport.write(commands)
    }
}

/**
 * Records commands instead of writing to hardware. Debug builds expose it as a
 * "Demo printer" so the full workflow can be exercised without a physical unit.
 */
class MockLabelPrinter : LabelPrinter {

    private val written = mutableListOf<ByteArray>()
    private var failWritesRemaining = 0
    private var failMessage: String? = null

    override var isConnected: Boolean = false
        private set

    fun failNextWrites(message: String, count: Int) {
        if (count <= 0) return
        failMessage = message
        failWritesRemaining = count
    }

    override fun connect(device: PrinterDevice) {
        isConnected = true
    }

    override fun disconnect() {
        isConnected = false
    }

    override fun write(commands: ByteArray) {
        if (!isConnected) throw PrinterException("Demo printer is not connected.")
        if (failWritesRemaining > 0) {
            failWritesRemaining--
            val message = failMessage ?: "Simulated printer failure."
            if (failWritesRemaining == 0) failMessage = null
            throw PrinterException(message)
        }
        written += commands.copyOf()
    }

    fun writtenCommands(): List<ByteArray> = written.toList()
}
