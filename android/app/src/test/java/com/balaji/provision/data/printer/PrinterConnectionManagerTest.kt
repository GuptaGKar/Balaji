package com.balaji.provision.data.printer

import com.balaji.provision.domain.model.PrinterConnectionState
import com.balaji.provision.domain.model.PrinterDevice
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The manager owns the one promise that matters for labels: a write that did not reach
 * the printer is never reported as success. One reconnect and retry is allowed; a second
 * failure surfaces as failed so the batch stops at the honest label count.
 */
class PrinterConnectionManagerTest {

    private class FakePrinter : LabelPrinter {
        override var isConnected: Boolean = false
            private set

        var connectCalls = 0
        var failConnects = 0
        var writeCalls = 0
        var successfulWrites = 0
        val commands = mutableListOf<ByteArray>()

        /** 1-based write call numbers that should fail. */
        val failingWriteCalls = mutableSetOf<Int>()

        override fun connect(device: PrinterDevice) {
            connectCalls += 1
            if (failConnects > 0) {
                failConnects -= 1
                isConnected = false
                throw PrinterException("Printer not reachable")
            }
            isConnected = true
        }

        override fun disconnect() {
            isConnected = false
        }

        override fun write(commands: ByteArray) {
            if (!isConnected) throw PrinterException("Printer is not connected.")
            writeCalls += 1
            if (writeCalls in failingWriteCalls) {
                isConnected = false
                throw PrinterException("The printer stopped responding.")
            }
            successfulWrites += 1
            this.commands += commands.copyOf()
        }
    }

    private val printer = FakePrinter()
    private val manager = PrinterConnectionManager(printer)
    private val device = PrinterDevice("Atpos E58", "AA:BB:CC:DD:EE:FF", bonded = true)

    @Test
    fun `connecting records the device and exposes it for the job metadata`() = runTest {
        val result = manager.connect(device)

        assertTrue(result.isSuccess)
        assertEquals(PrinterConnectionState.Connected(device.name, device.address), manager.state.value)
        assertEquals(device.name, manager.printerName)
        assertEquals(device.address, manager.printerAddress)
    }

    @Test
    fun `a connection refusal is reported and never claims connected`() = runTest {
        printer.failConnects = 1

        val result = manager.connect(device)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is PrinterException)
        assertEquals(
            "Printer not reachable",
            (manager.state.value as PrinterConnectionState.Failed).message
        )
        assertEquals(null, manager.printerName)
    }

    @Test
    fun `printing before connecting fails honestly`() = runTest {
        val result = manager.print(byteArrayOf(1, 2, 3))

        assertTrue(result.isFailure)
        assertEquals(0, printer.writeCalls)
    }

    @Test
    fun `a dropped link reconnects once and retries the same label`() = runTest {
        assertTrue(manager.connect(device).isSuccess)
        printer.failingWriteCalls += 1

        val result = manager.print(byteArrayOf(9, 9))

        assertTrue(result.isSuccess)
        assertEquals(2, printer.connectCalls) // initial + one reconnect
        assertEquals(2, printer.writeCalls) // failed attempt + retry
        assertEquals(1, printer.successfulWrites)
        assertEquals(PrinterConnectionState.Connected(device.name, device.address), manager.state.value)
    }

    @Test
    fun `a second failed write is reported as failed, not success`() = runTest {
        assertTrue(manager.connect(device).isSuccess)
        printer.failingWriteCalls += 1
        printer.failingWriteCalls += 2

        val result = manager.print(byteArrayOf(9, 9))

        assertTrue(result.isFailure)
        assertEquals(0, printer.successfulWrites)
        assertTrue(manager.state.value is PrinterConnectionState.Failed)
    }

    @Test
    fun `disconnecting clears the saved device`() = runTest {
        assertTrue(manager.connect(device).isSuccess)

        manager.disconnect()

        assertEquals(PrinterConnectionState.Disconnected, manager.state.value)
        assertEquals(null, manager.printerName)
        assertEquals(null, manager.printerAddress)
    }

    @Test
    fun `the demo printer records commands without hardware`() = runTest {
        assertTrue(manager.connectDemo().isSuccess)
        assertEquals(PrinterConnectionState.Connected("Demo printer", PrinterConnectionManager.DEMO_ADDRESS), manager.state.value)

        val printed = manager.print(byteArrayOf(1))
        assertTrue(printed.isSuccess)
        assertEquals(1, manager.writtenDemoCommands().size)
    }
}
