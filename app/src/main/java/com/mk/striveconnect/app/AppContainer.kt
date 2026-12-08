package com.mk.striveconnect.app

import android.app.Application
import androidx.room.Room
import com.mk.striveconnect.core.bluetooth.BleScanner
import com.mk.striveconnect.core.bluetooth.GattManager
import com.mk.striveconnect.core.bluetooth.ObservationRecorder
import com.mk.striveconnect.core.database.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Manual dependency injection. Singletons live as long as the process. */
class AppContainer(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "strive.db").build()
    val dao = db.dao()
    val sessionStart = System.currentTimeMillis()
    private val recorder = ObservationRecorder { o -> scope.launch(Dispatchers.IO) { dao.insertObservation(o) } }
    val scanner = BleScanner(app, scope)
    val gatt = GattManager(app, scope, recorder)
    private val ui = app.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)

    /** True after the user taps Disconnect: no automatic reconnecting until they connect again. */
    @Volatile var manualDisconnect = false
    @Volatile private var btOff = false
    private var retryJob: kotlinx.coroutines.Job? = null

    private fun autoEnabled() = ui.getBoolean("autoConnect", true) && ui.getString("lastAddr", null) != null

    /** Starts the keep-alive service (call while the app is visible). */
    fun ensureService() {
        if (!autoEnabled() && gatt.state.value != com.mk.striveconnect.core.bluetooth.ConnState.READY) return
        try { androidx.core.content.ContextCompat.startForegroundService(app, android.content.Intent(app, ConnectionService::class.java)) } catch (_: Exception) {}
    }

    /** Scans briefly for the remembered address and connects. */
    fun autoConnect() {
        val addr = ui.getString("lastAddr", null) ?: return
        if (!ui.getBoolean("autoConnect", true) || manualDisconnect || btOff) return
        if (!gatt.state.value.canStartConnection || scanner.scanning.value) return
        if (!com.mk.striveconnect.core.permissions.BlePermissions.hasAll(app) || !scanner.isBluetoothEnabled()) return
        scope.launch {
            scanner.start(10_000, addr)
            val hit = kotlinx.coroutines.withTimeoutOrNull(11_000) { scanner.results.first { r -> r.any { it.address == addr } } }
            hit?.firstOrNull { it.address == addr }?.let { scanner.stop(); gatt.connect(it.device, it.name) }
        }
    }

    init {
        // unexpected drops (watch out of range, powered off): keep trying with a growing pause
        scope.launch {
            var attempt = 0
            gatt.state.collect { s ->
                when (s) {
                    com.mk.striveconnect.core.bluetooth.ConnState.READY -> { attempt = 0; retryJob?.cancel() }
                    com.mk.striveconnect.core.bluetooth.ConnState.ERROR -> if (!btOff && !manualDisconnect && ui.getBoolean("autoConnect", true)) {
                        retryJob?.cancel()
                        retryJob = scope.launch {
                            kotlinx.coroutines.delay(minOf(5_000L * (1L shl minOf(attempt, 4)), 60_000L)); attempt++
                            autoConnect()
                        }
                    }
                    else -> {}
                }
            }
        }
        // Bluetooth switched off: disconnect cleanly. Switched on: reconnect.
        app.registerReceiver(object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                when (i.getIntExtra(android.bluetooth.BluetoothAdapter.EXTRA_STATE, -1)) {
                    android.bluetooth.BluetoothAdapter.STATE_TURNING_OFF, android.bluetooth.BluetoothAdapter.STATE_OFF -> {
                        btOff = true; retryJob?.cancel()
                        if (gatt.state.value != com.mk.striveconnect.core.bluetooth.ConnState.DISCONNECTED) gatt.disconnect()
                    }
                    android.bluetooth.BluetoothAdapter.STATE_ON -> { btOff = false; autoConnect() }
                }
            }
        }, android.content.IntentFilter(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    /** Used by the notification listener: forwards a message to the watch only when the watch is READY. */
    fun sendMessageToWatch(type: Int, sender: String, body: String) {
        if (gatt.state.value == com.mk.striveconnect.core.bluetooth.ConnState.READY)
            gatt.writeFrame(com.mk.striveconnect.features.sync.MoyoungFrames.message(type, sender, body))
    }
}

class StriveApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
