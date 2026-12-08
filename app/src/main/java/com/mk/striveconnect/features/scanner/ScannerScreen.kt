package com.mk.striveconnect.features.scanner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.core.bluetooth.MatchHint
import com.mk.striveconnect.core.bluetooth.UuidUtils
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.Mono
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.SectionLabel
import com.mk.striveconnect.ui.StatusChip
import com.mk.striveconnect.ui.WarningCard

@Composable
fun ScannerScreen(vm: MainViewModel, withBle: (() -> Unit) -> Unit, openGatt: () -> Unit) {
    val items by vm.scanner.results.collectAsStateWithLifecycle()
    val scanning by vm.scanner.scanning.collectAsStateWithLifecycle()
    val error by vm.scanner.error.collectAsStateWithLifecycle()
    val cb by vm.scanner.callbackCount.collectAsStateWithLifecycle()

    LazyColumn(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 20.dp)) {
        item { ScreenHeader("Find your watch") }
        item { Text("Keep the watch within one metre and awake.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item {
            AppCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (scanning) CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 3.dp)
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text(if (scanning) "Scanning..." else "Ready to scan", fontWeight = FontWeight.SemiBold)
                        Text("${items.size} device(s) found, $cb advertisements", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (scanning) SecondaryButton("Stop scan", { vm.stopScan() }, Modifier.fillMaxWidth())
                else PrimaryButton("Start scan (20 s)", { withBle { vm.startScan() } }, Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item { SectionLabel("Nearby devices") }
        items(items, key = { it.address }) { d ->
            val likely = d.match != MatchHint.NONE
            AppCard(borderColor = if (likely) MaterialTheme.colorScheme.primary else null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text(d.name ?: "Unnamed device", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Mono(d.address)
                    }
                    if (likely) StatusChip("Likely your watch", Kind.OK)
                }
                Text("Signal ${d.rssi} dBm   Connectable: ${d.connectable ?: "unknown"}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (d.serviceUuids.isNotEmpty())
                    Mono("Services:\n" + d.serviceUuids.joinToString("\n") { "$it ${UuidUtils.serviceName(it)?.let { n -> "($n)" } ?: ""}" })
                if (d.manufacturerIds.isNotEmpty())
                    Mono("Manufacturer IDs: " + d.manufacturerIds.joinToString { "0x%04X".format(it) })
                if (likely) PrimaryButton("Connect and inspect", { withBle { vm.connect(d); openGatt() } }, Modifier.fillMaxWidth())
                else SecondaryButton("Connect and inspect", { withBle { vm.connect(d); openGatt() } }, Modifier.fillMaxWidth())
            }
        }
        item { WarningCard("Not listed? Forget the watch in the phone's Bluetooth settings, close any other app using it, then scan again.") }
    }
}
