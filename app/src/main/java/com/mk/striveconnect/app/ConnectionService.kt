package com.mk.striveconnect.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.mk.striveconnect.core.bluetooth.ConnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app process (and so the watch connection) alive after the UI is closed.
 * The notification is required by Android for any background Bluetooth service.
 */
class ConnectionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Watch connection", NotificationManager.IMPORTANCE_LOW))
        try {
            val n = build("Starting...")
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(ID, n)
        } catch (e: Exception) { stopSelf(); return }
        val c = (application as StriveApp).container
        scope.launch {
            c.gatt.state.collect { s ->
                val name = c.gatt.target.value?.name ?: "your watch"
                val text = when (s) {
                    ConnState.READY -> "Connected to $name"
                    ConnState.CONNECTING, ConnState.CONNECTED, ConnState.DISCOVERING_SERVICES -> "Connecting to $name..."
                    ConnState.ERROR -> "Waiting for $name to come back"
                    else -> "Not connected"
                }
                nm.notify(ID, build(text))
            }
        }
    }

    private fun build(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Strive Connect").setContentText(text)
            .setOngoing(true).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_LOW).build()
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object { const val CHANNEL = "watch_connection"; const val ID = 1 }
}
