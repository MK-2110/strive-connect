package com.mk.striveconnect.features.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.Mono
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.StatusChip

@Composable
private fun Big(v: String) = Text(v, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)

@Composable
fun HealthScreen(vm: MainViewModel) {
    val state by vm.displayState.collectAsStateWithLifecycle()
    val battery by vm.batteryLevel.collectAsStateWithLifecycle()
    val hr by vm.heartRate.collectAsStateWithLifecycle()
    val spo2 by vm.spo2.collectAsStateWithLifecycle()
    val sleep by vm.sleep.collectAsStateWithLifecycle()
    val steps by vm.stepsRaw.collectAsStateWithLifecycle()
    val idx by vm.stepsIdx.collectAsStateWithLifecycle()
    val replies by vm.replies.collectAsStateWithLifecycle()
    val ready = state == ConnState.READY

    ScreenColumn {
        ScreenHeader("Health", "Experimental" to Kind.WARN)
        Text(if (ready) "Values below come only from the watch. Compare each with the watch screen." else "Connect to the watch first (Scan tab).",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppCard {
            Text("Battery", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Big(battery?.let { "$it%" } ?: "--"); if (battery != null) StatusChip("Verified", Kind.OK)
            }
        }
        AppCard {
            Text("Heart rate", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Big(hr?.let { "$it bpm" } ?: "--"); StatusChip("Not verified", Kind.WARN)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Measure", { vm.measureHeartRate(true) }, Modifier.weight(1f), enabled = ready)
                SecondaryButton("Stop", { vm.measureHeartRate(false) }, Modifier.weight(1f), enabled = ready)
            }
            Text("Wear the watch snugly. Takes up to about 30 seconds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppCard {
            Text("Blood oxygen", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Big(spo2?.let { "$it %" } ?: "--"); StatusChip("Not verified", Kind.WARN)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Measure", { vm.measureSpo2(true) }, Modifier.weight(1f), enabled = ready)
                SecondaryButton("Stop", { vm.measureSpo2(false) }, Modifier.weight(1f), enabled = ready)
            }
        }
        AppCard {
            Text("Steps", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val s = steps
            if (s == null) { Big("--"); StatusChip("Tap Refresh", Kind.PLAN) }
            else if (idx in 0..2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Big("${s[idx]}"); StatusChip("Confirmed by you", Kind.OK) }
            } else {
                Mono("Raw values: ${s.joinToString("   ")}  (3rd is probably calories)")
                Text("Which number equals the step count on your watch right now?", fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    s.take(2).forEachIndexed { i, v -> SecondaryButton("$v", { vm.confirmStepsIndex(i) }, Modifier.weight(1f)) }
                }
            }
            SecondaryButton("Refresh steps", { vm.readSteps() }, Modifier.fillMaxWidth(), enabled = ready)
            if (idx in 0..2) Text("Wrong pick? Tap Refresh and compare again. Reset by clearing app data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppCard {
            Text("Sleep", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (sleep.isEmpty()) Text("No sleep records received yet.", style = MaterialTheme.typography.bodySmall)
            sleep.forEach { Text(it) }
            SecondaryButton("Read sleep", { vm.querySleep() }, Modifier.fillMaxWidth(), enabled = ready)
        }
        AppCard {
            Text("Raw replies from the watch", fontWeight = FontWeight.SemiBold)
            if (replies.isEmpty()) Text("none yet", style = MaterialTheme.typography.bodySmall)
            replies.forEach { Mono(it) }
        }
    }
}
