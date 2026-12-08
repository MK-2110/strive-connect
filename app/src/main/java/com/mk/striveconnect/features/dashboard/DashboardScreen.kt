package com.mk.striveconnect.features.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.features.watch.WatchPreview
import com.mk.striveconnect.navigation.Routes
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.SectionLabel
import com.mk.striveconnect.ui.StatusChip
import com.mk.striveconnect.ui.StatusRow
import com.mk.striveconnect.ui.connKind
import com.mk.striveconnect.ui.rememberNow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(vm: MainViewModel, withBle: (() -> Unit) -> Unit, go: (String) -> Unit) {
    val state by vm.displayState.collectAsStateWithLifecycle()
    val target by vm.gatt.target.collectAsStateWithLifecycle()
    val scanning by vm.scanner.scanning.collectAsStateWithLifecycle()
    val battery by vm.batteryLevel.collectAsStateWithLifecycle()
    val fw by vm.softwareRevision.collectAsStateWithLifecycle()
    val lastSync by vm.lastConfirmedSync.collectAsStateWithLifecycle()
    val error by vm.gatt.error.collectAsStateWithLifecycle()
    val face by vm.face.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val hour24 by vm.hour24.collectAsStateWithLifecycle()
    val dateFmt by vm.dateFmt.collectAsStateWithLifecycle()
    val now = rememberNow()
    val ready = state == ConnState.READY

    ScreenColumn {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                SectionLabel("Strive Connect")
                Text(target?.name ?: "No watch selected", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
            StatusChip(state.name, connKind(state))
        }

        AppCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                WatchPreview(face, Color(accent), now, hour24, dateFmt, Modifier.width(116.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text("Battery", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(battery?.let { "$it%" } ?: "--", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            if (battery != null) StatusChip("Verified", Kind.OK)
                        }
                    }
                    Column {
                        Text("Firmware", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(fw ?: "not read yet", fontWeight = FontWeight.SemiBold)
                    }
                    Column {
                        Text("Last confirmed sync", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(lastSync?.let { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(it)) } ?: "Not yet confirmed", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Sync time", { go(Routes.SYNC) }, Modifier.weight(1f), icon = Icons.Default.Send)
            SecondaryButton("Inspect", { go(Routes.GATT) }, Modifier.weight(1f), icon = Icons.Default.Search)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(
                if (scanning) "Stop scan" else "Rescan",
                { if (scanning) vm.stopScan() else withBle { vm.startScan(); go(Routes.SCANNER) } },
                Modifier.weight(1f), icon = Icons.Default.Refresh,
            )
            if (ready || state.isBusy) {
                SecondaryButton("Disconnect", { vm.disconnectByUser() }, Modifier.weight(1f), icon = Icons.Default.Close)
            } else {
                SecondaryButton("Connect", { withBle { vm.connectLast() } }, Modifier.weight(1f), enabled = target != null && state.canStartConnection)
            }
        }

        AppCard {
            Text("What works on your watch", fontWeight = FontWeight.SemiBold)
            StatusRow("Connect and read services", "Verified", Kind.OK)
            StatusRow("Battery level", "Verified", Kind.OK)
            StatusRow("Time and date sync", "Experimental", Kind.WARN)
            StatusRow("Steps, heart rate, sleep", "Planned", Kind.PLAN)
            StatusRow("Notifications and calls", "Planned", Kind.PLAN)
        }
    }
}
