package com.mk.striveconnect.features.misc

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.navigation.Routes
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Mono
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.SectionLabel
import com.mk.striveconnect.ui.SelectChip
import com.mk.striveconnect.ui.KeyValue
import com.mk.striveconnect.ui.theme.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MoreScreen(vm: MainViewModel, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val theme by vm.theme.collectAsStateWithLifecycle()
    val count by vm.observationCount.collectAsStateWithLifecycle()
    ScreenColumn {
        ScreenHeader("More")
        AppCard {
            listOf(
                "Watch controls" to Routes.CONTROLS, "Time and date" to Routes.SYNC, "Notifications" to Routes.NOTIFICATIONS,
                "Device explorer" to Routes.GATT, "Protocol investigation" to Routes.PROTOCOL, "Diagnostic logs" to Routes.LOGS,
            ).forEach { (label, route) ->
                Row(Modifier.fillMaxWidth().clickable { go(route) }.padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, fontWeight = FontWeight.SemiBold); Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val auto by vm.autoConnectEnabled.collectAsStateWithLifecycle()
        AppCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Connect automatically", fontWeight = FontWeight.SemiBold)
                    Text("Reconnects to your watch when the app opens.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(checked = auto, onCheckedChange = { vm.setAutoConnect(it) })
            }
        }
        SectionLabel("App theme")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeMode.entries.forEach { m -> SelectChip(m.name.lowercase().replaceFirstChar { it.uppercase() }, theme == m, { vm.setTheme(m) }, Modifier.weight(1f)) }
        }
        AppCard {
            Text("Data on this phone", fontWeight = FontWeight.SemiBold)
            Text("$count stored observations. Nothing is uploaded anywhere.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Export report", { vm.exportReport(ctx) }, Modifier.weight(1f))
                SecondaryButton("Delete data", { vm.deleteAllData(ctx) }, Modifier.weight(1f))
            }
        }
        AppCard { KeyValue("Strive Connect", "0.2.0"); Text("Free, no account, no cloud.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun LogsScreen(vm: MainViewModel) {
    val obs by vm.observations.collectAsStateWithLifecycle()
    val count by vm.observationCount.collectAsStateWithLifecycle()
    val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    LazyColumn(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 20.dp)) {
        item { ScreenHeader("Diagnostic logs") }
        item { Text("$count stored observations (showing latest ${obs.size})", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(obs, key = { it.id }) { o ->
            Mono("${fmt.format(Date(o.timestamp))} ${o.operation} st=${o.gattStatus ?: "-"} ${o.note ?: ""} ${o.payloadHex}")
        }
    }
}
