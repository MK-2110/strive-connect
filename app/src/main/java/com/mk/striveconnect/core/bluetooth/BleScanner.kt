package com.mk.striveconnect.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.mk.striveconnect.core.permissions.BlePermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

enum class MatchHint { NONE, ADDRESS, NAME }

/** The user's observed identifier is only a HINT (and has just 5 octets). */
object WatchHint {
    const val OBSERVED_ADDRESS = "" // optional: part of your own watch address

    fun match(address: String, name: String?, hint: String = OBSERVED_ADDRESS): MatchHint {
        val a = address.replace(":", "").lowercase()
        val h = hint.replace(":", "").lowercase()
        if (h.isNotEmpty() && a.contains(h)) return MatchHint.ADDRESS
        val n = name?.lowercase().orEmpty()
        if (n.contains("strive") || n.contains("wings")) return MatchHint.NAME
        return MatchHint.NONE
    }
}

data class ScanItem(
    val device: BluetoothDevice,
    val address: String,
    val name: String?,
    val rssi: Int,
    val serviceUuids: List<UUID>,
    val manufacturerIds: List<Int>,
    val connectable: Boolean?,
    val lastSeen: Long,
    val match: MatchHint,
)

@SuppressLint("MissingPermission")
class BleScanner(private val context: Context, private val scope: CoroutineScope) {
    private val adapter get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private val found = LinkedHashMap<String, ScanItem>()
    private val _results = MutableStateFlow<List<ScanItem>>(emptyList())
    val results: StateFlow<List<ScanItem>> = _results.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private var timeout: Job? = null
    var onScanStopped: ((List<ScanItem>) -> Unit)? = null

    private val _callbackCount = MutableStateFlow(0)
    /** Number of raw advertisement callbacks received (before de-duplication). */
    val callbackCount: StateFlow<Int> = _callbackCount.asStateFlow()
    private val _startLog = MutableStateFlow("scan not started yet")
    val startLog: StateFlow<String> = _startLog.asStateFlow()

    fun diagnostics(): String {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        val loc = if (android.os.Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else true
        return "permissions=${BlePermissions.hasAll(context)} bluetoothOn=${isBluetoothEnabled()} " +
            "locationOn=$loc scannerObj=${adapter?.bluetoothLeScanner != null}"
    }

    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true
    fun deviceFor(address: String): BluetoothDevice? = found[address]?.device

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, r: ScanResult) = handle(r)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::handle)
        override fun onScanFailed(errorCode: Int) {
            _error.value = "Scan failed (error code $errorCode)"
            _scanning.value = false
            timeout?.cancel()
        }
    }

    private fun handle(r: ScanResult) {
        _callbackCount.value += 1
        val dev = r.device
        val name = r.scanRecord?.deviceName ?: runCatching { dev.name }.getOrNull()
        val mfr = r.scanRecord?.manufacturerSpecificData
        val ids = buildList { if (mfr != null) for (i in 0 until mfr.size()) add(mfr.keyAt(i)) }
        val connectable = if (android.os.Build.VERSION.SDK_INT >= 26) r.isConnectable else null
        found[dev.address] = ScanItem(
            device = dev, address = dev.address, name = name, rssi = r.rssi,
            serviceUuids = r.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty(),
            manufacturerIds = ids, connectable = connectable,
            lastSeen = System.currentTimeMillis(), match = WatchHint.match(dev.address, name),
        )
        _results.value = found.values.sortedWith(
            compareByDescending<ScanItem> { it.match != MatchHint.NONE }.thenByDescending { it.rssi }
        )
    }

    fun start(timeoutMs: Long = 20_000, filterAddress: String? = null) {
        _error.value = null
        if (_scanning.value) return
        if (!BlePermissions.hasAll(context)) { _error.value = "Bluetooth permissions not granted"; return }
        val ad = adapter
        if (ad == null) { _error.value = "This device has no Bluetooth adapter"; return }
        if (!ad.isEnabled) { _error.value = "Bluetooth is turned off"; return }
        val scanner = ad.bluetoothLeScanner
        if (scanner == null) { _error.value = "BLE scanner unavailable"; return }
        found.clear(); _results.value = emptyList(); _callbackCount.value = 0
        _startLog.value = "startScan() called at ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())}"
        try {
            // No filters on purpose: the watch may advertise under any name.
            scanner.startScan(filterAddress?.let { listOf(android.bluetooth.le.ScanFilter.Builder().setDeviceAddress(it).build()) }, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
            _scanning.value = true
        } catch (e: Exception) {
            _error.value = "Could not start scan: ${e.message}"; return
        }
        timeout = scope.launch { delay(timeoutMs); stop() }
    }

    fun stop() {
        timeout?.cancel()
        if (!_scanning.value) return
        try { adapter?.bluetoothLeScanner?.stopScan(callback) } catch (e: Exception) { _error.value = "Stop scan: ${e.message}" }
        _scanning.value = false
        onScanStopped?.invoke(found.values.toList())
    }
}
