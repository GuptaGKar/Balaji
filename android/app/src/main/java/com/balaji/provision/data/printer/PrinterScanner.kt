package com.balaji.provision.data.printer

import android.annotation.SuppressLint
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.balaji.provision.domain.model.PrinterDevice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Bluetooth discovery behind an interface so the ViewModel can be tested off-device. */
interface PrinterScanner {
    fun bondedDevices(): List<PrinterDevice>
    fun discover(): Flow<List<PrinterDevice>>
    fun pair(device: PrinterDevice): Boolean
}

// The staff manifest declares the Bluetooth permissions and the label screen requests them; these
// classes are also compiled into the customer app, which never reaches them. Every call that needs
// a permission is guarded or catches SecurityException, so lint's customer-only report is noise.
@SuppressLint("MissingPermission")
@Singleton
class AndroidPrinterScanner @Inject constructor(
    @ApplicationContext private val context: Context
) : PrinterScanner {

    override fun bondedDevices(): List<PrinterDevice> {
        val adapter = adapterOrThrow()
        return try {
            adapter.bondedDevices
                .orEmpty()
                .map { it.toPrinterDevice(bonded = true) }
                .sortedBy { it.name.lowercase() }
        } catch (e: SecurityException) {
            throw PrinterException("Bluetooth permission denied. Allow Nearby devices and try again.", e)
        }
    }

    override fun discover(): Flow<List<PrinterDevice>> = callbackFlow {
        val adapter = adapterOrThrow()
        val found = LinkedHashMap<String, PrinterDevice>()
        try {
            adapter.bondedDevices.orEmpty().forEach { found[it.address] = it.toPrinterDevice(bonded = true) }
        } catch (e: SecurityException) {
            close(PrinterException("Bluetooth permission denied.", e))
            return@callbackFlow
        }
        trySend(found.values.sortedBy { it.name.lowercase() })

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = intent.bluetoothDevice() ?: return
                        found[device.address] = device.toPrinterDevice(bonded = device.isBonded())
                        trySend(found.values.sortedBy { it.name.lowercase() })
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        val device = intent.bluetoothDevice() ?: return
                        found[device.address] = device.toPrinterDevice(bonded = device.isBonded())
                        trySend(found.values.sortedBy { it.name.lowercase() })
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        trySend(found.values.sortedBy { it.name.lowercase() })
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        try {
            adapter.startDiscovery()
        } catch (e: SecurityException) {
            runCatching { context.unregisterReceiver(receiver) }
            close(PrinterException("Bluetooth permission denied.", e))
            return@callbackFlow
        }

        awaitClose {
            if (hasScanPermission()) {
                try {
                    adapter.cancelDiscovery()
                } catch (_: SecurityException) {
                    // Permission was revoked mid-scan; discovery can stay running until the OS stops it.
                }
            }
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    override fun pair(device: PrinterDevice): Boolean {
        val adapter = adapterOrThrow()
        return try {
            val remote = adapter.getRemoteDevice(device.address)
            remote.createBond()
        } catch (e: SecurityException) {
            throw PrinterException("Bluetooth permission denied.", e)
        } catch (e: IllegalArgumentException) {
            throw PrinterException("Unknown printer address.", e)
        }
    }

    private fun adapterOrThrow(): BluetoothAdapter {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) throw PrinterException("This device has no Bluetooth.")
        if (!adapter.isEnabled) throw PrinterException("Bluetooth is turned off. Turn it on and try again.")
        return adapter
    }

    private fun BluetoothDevice.toPrinterDevice(bonded: Boolean): PrinterDevice {
        val label = try {
            name
        } catch (_: SecurityException) {
            null
        }
        return PrinterDevice(
            name = label?.takeIf { it.isNotBlank() } ?: "Unknown printer",
            address = address,
            bonded = bonded
        )
    }

    /** `bondState` needs BLUETOOTH_CONNECT on Android 12+; treat a denial as not bonded. */
    private fun BluetoothDevice.isBonded(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
    }

    private fun hasScanPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
            PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    private fun Intent.bluetoothDevice(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
}

/** Runtime permissions the staff build asks for before touching Bluetooth. */
object BluetoothPermissions {
    fun required(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
        if (sdkInt >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            // BLUETOOTH / BLUETOOTH_ADMIN are install-time permissions before Android 12.
            emptyArray()
        }

    /**
     * Android 6–11 needs location to return nearby devices from discovery. The staff
     * build deliberately does not request it, so discovery on those versions can be
     * empty; paired printers still work.
     */
    fun discoveryNeedsLocation(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt < Build.VERSION_CODES.S
}
