package com.balaji.provision.data.printer

import com.balaji.provision.domain.model.PrinterConnectionState
import com.balaji.provision.domain.model.PrinterDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Serialises all printer writes and owns the one reconnection attempt the workflow
 * promises: a write that fails on a dropped link closes the socket, reconnects to the
 * same printer, and retries that label once. A second failure is reported as failed —
 * the UI never shows a label as printed unless the write returned.
 */
@Singleton
class PrinterConnectionManager @Inject constructor(
    private val bluetoothPrinter: LabelPrinter
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<PrinterConnectionState>(PrinterConnectionState.Disconnected)
    val state: StateFlow<PrinterConnectionState> = _state.asStateFlow()

    private var currentDevice: PrinterDevice? = null
    private var activePrinter: LabelPrinter? = null
    private val mockPrinter = MockLabelPrinter()

    val printerName: String?
        get() = currentDevice?.name

    val printerAddress: String?
        get() = currentDevice?.address

    suspend fun connect(device: PrinterDevice): Result<Unit> = mutex.withLock {
        _state.value = PrinterConnectionState.Connecting
        return try {
            bluetoothPrinter.connect(device)
            activePrinter = bluetoothPrinter
            currentDevice = device
            _state.value = PrinterConnectionState.Connected(device.name, device.address)
            Result.success(Unit)
        } catch (e: Exception) {
            currentDevice = null
            activePrinter = null
            val message = e.message ?: "Could not connect to the printer."
            _state.value = PrinterConnectionState.Failed(message)
            Result.failure(PrinterException(message, e))
        }
    }

    /** Debug builds only: exercises the print workflow with no hardware attached. */
    suspend fun connectDemo(): Result<Unit> = mutex.withLock {
        runCatching {
            mockPrinter.connect(PrinterDevice("Demo printer", DEMO_ADDRESS, bonded = false))
            activePrinter = mockPrinter
            currentDevice = PrinterDevice("Demo printer", DEMO_ADDRESS, bonded = false)
            _state.value = PrinterConnectionState.Connected("Demo printer", DEMO_ADDRESS)
        }.onFailure {
            _state.value = PrinterConnectionState.Failed(it.message ?: "Could not open the demo printer.")
        }
    }

    suspend fun disconnect() = mutex.withLock {
        runCatching { activePrinter?.disconnect() }
        activePrinter = null
        currentDevice = null
        _state.value = PrinterConnectionState.Disconnected
    }

    suspend fun print(commands: ByteArray): Result<Unit> = mutex.withLock {
        val printer = activePrinter
            ?: return Result.failure(PrinterException("Connect a printer before printing."))
        val device = currentDevice
            ?: return Result.failure(PrinterException("Connect a printer before printing."))

        try {
            printer.write(commands)
            return Result.success(Unit)
        } catch (first: Exception) {
            // One reconnect attempt for a dropped link, then report the truth.
            return try {
                printer.disconnect()
                printer.connect(device)
                printer.write(commands)
                _state.value = PrinterConnectionState.Connected(device.name, device.address)
                Result.success(Unit)
            } catch (second: Exception) {
                val message = second.message
                    ?: first.message
                    ?: "The printer did not accept the label."
                _state.value = PrinterConnectionState.Failed(message)
                Result.failure(PrinterException(message, second))
            }
        }
    }

    /** Test/demo hook: fail the next label, surviving the manager's one reconnect attempt. */
    fun failNextDemoWrite(message: String) {
        mockPrinter.failNextWrites(message, count = 2)
    }

    @Suppress("unused")
    fun writtenDemoCommands(): List<ByteArray> = mockPrinter.writtenCommands()

    companion object {
        const val DEMO_ADDRESS = "DEMO:00:00:00:00:00"
    }
}
