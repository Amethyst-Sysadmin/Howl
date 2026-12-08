package com.example.howl

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dev.control.contract.OutputConnectionStatus
import kotlinx.coroutines.*
import java.util.IdentityHashMap
import java.util.UUID

/** Phone-thread adapter. Watch IDs are process-local opaque handles, never Bluetooth addresses. */
object WatchOutputs {
    private class Entry(val id: String = UUID.randomUUID().toString(), var job: Job? = null, var error: String? = null)
    private val entries = IdentityHashMap<BluetoothOutput, Entry>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun configured(): List<BluetoothOutput> {
        val current = OutputManager.outputs.value.filterIsInstance<BluetoothOutput>()
        entries.keys.toList().filter { it !in current }.forEach { old ->
            entries.remove(old)?.job?.cancel()
        }
        current.forEach { entries.getOrPut(it) { Entry() } }
        return current
    }

    private fun unavailable(output: BluetoothOutput): String? {
        val context = HowlApp.context
        if (BluetoothHandler.ALL_BLE_PERMISSIONS.any {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED })
            return "Allow Bluetooth permissions on phone"
        if (context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled != true)
            return "Turn on phone Bluetooth"
        if (output.handler.rememberedAddress.isNullOrBlank()) return "Connect this device once on phone"
        return null
    }

    fun status(): List<OutputConnectionStatus> = configured().mapIndexed { index, output ->
        val entry = entries.getValue(output)
        val state = when (output.connectionStatus.value) {
            ConnectionStatus.Disconnected -> if (entry.job?.isActive == true) "connecting" else "disconnected"
            ConnectionStatus.Scanning -> "scanning"
            ConnectionStatus.Connecting -> "connecting"
            ConnectionStatus.Connected -> if (output.ready) "connected" else "setting_up"
        }
        val reason = if (state == "disconnected") unavailable(output) else null
        OutputConnectionStatus(entry.id, "Device ${index + 1}", state,
            canConnect = reason == null && state == "disconnected",
            batteryPercent = if (state == "connected") output.batteryLevel.value.takeIf { it in 0..100 } else null,
            error = if (state == "disconnected") entry.error ?: reason else null)
    }

    fun set(id: String, connected: Boolean) {
        val output = configured().find { entries.getValue(it).id == id }
            ?: throw IllegalArgumentException("Unknown configured output")
        val entry = entries.getValue(output)
        if (!connected) {
            entry.job?.cancel()
            entry.job = null
            entry.error = null
            output.disconnect()
            return
        }
        if (entry.job?.isActive == true || output.connectionStatus.value != ConnectionStatus.Disconnected) return
        check(unavailable(output) == null)
        entry.error = null
        entry.job = scope.launch {
            try {
                val result = output.connectRemembered()
                if (output !in OutputManager.outputs.value || !Prefs.watchControl.value) output.disconnect()
                else if (result.isFailure) entry.error = "Connection failed; check device and retry"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { entry.error = "Connection failed; open phone to check"; output.disconnect() }
        }
    }

    fun cancelPending() {
        entries.forEach { (output, entry) ->
            if (entry.job?.isActive == true) { entry.job?.cancel(); output.disconnect() }
            entry.job = null
        }
    }
}
