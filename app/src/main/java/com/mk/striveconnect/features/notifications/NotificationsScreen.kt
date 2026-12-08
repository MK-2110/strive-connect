package com.mk.striveconnect.features.notifications

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.Notification
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.app.StriveApp
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.features.sync.MoyoungFrames
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.StatusChip
import com.mk.striveconnect.ui.WarningCard

/** Forwards chosen notifications to the watch while the app is alive and the watch is READY. Experimental. */
class StriveNotificationListener : NotificationListenerService() {
    private val whatsapp = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val sms = setOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging", "com.miui.mms")

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val type = when {
            n.category == Notification.CATEGORY_CALL && prefs.getBoolean("notif_calls", false) -> MoyoungFrames.MsgType.CALL
            sbn.packageName in whatsapp && prefs.getBoolean("notif_whatsapp", false) -> MoyoungFrames.MsgType.WHATSAPP
            sbn.packageName in sms && prefs.getBoolean("notif_sms", false) -> MoyoungFrames.MsgType.SMS
            else -> return
        }
        (application as StriveApp).container.sendMessageToWatch(type, title, text)
    }
}

@Composable
fun NotificationsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val on by vm.notifPrefs.collectAsStateWithLifecycle()
    val state by vm.displayState.collectAsStateWithLifecycle()
    val access = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    ScreenColumn {
        ScreenHeader("Notifications", "Experimental" to Kind.WARN)
        WarningCard("Uses the watch's documented message command. Not verified on your watch. Works only while this app is running and connected.")
        AppCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Notification access", fontWeight = FontWeight.SemiBold)
                StatusChip(if (access) "Allowed" else "Off", if (access) Kind.OK else Kind.PLAN)
            }
            Text("Android needs your permission to let this app read notifications. Text is sent only to your watch, never uploaded.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SecondaryButton("Open Android settings", { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth())
        }
        AppCard {
            listOf(
                Triple("calls", "Incoming calls", "Caller name from the dialer notification"),
                Triple("sms", "Text messages", "Common SMS apps"),
                Triple("whatsapp", "WhatsApp", "Sender and message text"),
            ).forEach { (key, title, sub) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.SemiBold)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = key in on, onCheckedChange = { vm.toggleNotif(key) })
                }
            }
        }
        PrimaryButton("Send test message to watch", { vm.sendTestMessage() }, Modifier.fillMaxWidth(), enabled = state == ConnState.READY)
        Text("The watch should show \"Strive Connect: Test message\". Tell me if it does.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
