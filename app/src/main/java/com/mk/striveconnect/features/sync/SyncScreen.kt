package com.mk.striveconnect.features.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.core.bluetooth.Ops
import com.mk.striveconnect.core.bluetooth.toHex
import com.mk.striveconnect.features.watch.TimeFormats
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.KeyValue
import com.mk.striveconnect.ui.Mono
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SectionLabel
import com.mk.striveconnect.ui.SelectChip
import com.mk.striveconnect.ui.StatusChip
import com.mk.striveconnect.ui.rememberNow
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

@Composable
fun SyncScreen(vm: MainViewModel) {
    val state by vm.displayState.collectAsStateWithLifecycle()
    val last by vm.lastConfirmedSync.collectAsStateWithLifecycle()
    val awaiting by vm.awaitingConfirm.collectAsStateWithLifecycle()
    val obs by vm.observations.collectAsStateWithLifecycle()
    val services by vm.gatt.services.collectAsStateWithLifecycle()
    val error by vm.gatt.error.collectAsStateWithLifecycle()
    val hour24 by vm.hour24.collectAsStateWithLifecycle()
    val dateFmt by vm.dateFmt.collectAsStateWithLifecycle()
    val now = rememberNow()
    var confirming by remember { mutableStateOf(false) }
    val canSend = state == ConnState.READY && services.any { it.uuid == MoyoungFrames.SERVICE }
    val t = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
    val fmt = SimpleDateFormat("EEE d MMM HH:mm:ss", Locale.getDefault())
    val tsFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    ScreenColumn {
        ScreenHeader("Time and date", "Experimental" to Kind.WARN)
        AppCard {
            Text("PHONE TIME", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(TimeFormats.time(t, hour24), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text("${TimeFormats.dayName(t)}, ${TimeFormats.date(t, dateFmt)}", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(t.zone.id + "  UTC" + t.offset.id.replace("Z", "+00:00"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        AppCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("How it is shown", fontWeight = FontWeight.SemiBold); StatusChip("Planned", Kind.PLAN)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("24-hour", hour24, { vm.setHour24(true) }, Modifier.weight(1f))
                SelectChip("12-hour", !hour24, { vm.setHour24(false) }, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeFormats.DATE_LABELS.forEachIndexed { i, l -> SelectChip(l, dateFmt == i, { vm.setDateFmt(i) }, Modifier.weight(1f)) }
            }
            Text("Date format has no known watch command, so it changes phone previews only.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val tsv by vm.timeSystemValue.collectAsStateWithLifecycle()
            Text("Watch reports time-format value: ${tsv ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.mk.striveconnect.ui.SecondaryButton("Send ${if (hour24) "24h" else "12h"} to watch", { vm.setTimeSystem(hour24) }, Modifier.weight(1f), enabled = state == ConnState.READY)
                com.mk.striveconnect.ui.SecondaryButton("Read", { vm.queryTimeSystem() }, Modifier.weight(1f), enabled = state == ConnState.READY)
            }
            com.mk.striveconnect.ui.SecondaryButton("Watch shows the opposite? Swap meaning", { vm.flipTimeMapping() }, Modifier.fillMaxWidth())
        }
        AppCard {
            Text("Last sync", fontWeight = FontWeight.SemiBold)
            KeyValue("Confirmed by you", last?.let { fmt.format(Date(it)) } ?: "Not yet")
            KeyValue("Connected, FEEA found", if (canSend) "yes" else "no")
            Mono("Frame: " + vm.previewTimeSync().toHex())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        PrimaryButton("Sync time now", { confirming = true }, Modifier.fillMaxWidth(), enabled = canSend && !awaiting)
        if (!canSend) Text("Connect to the watch first (Scan tab).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppCard {
            SectionLabel("Writes and watch replies")
            val rel = obs.filter { it.operation == Ops.WRITE || it.operation == Ops.NOTIFICATION }.take(6)
            if (rel.isEmpty()) Text("none yet", style = MaterialTheme.typography.bodySmall)
            rel.forEach { Mono("${tsFmt.format(Date(it.timestamp))} ${it.operation} ${it.characteristicUuid?.take(8)} ${it.payloadHex} st=${it.gattStatus ?: "-"}") }
        }
    }

    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Send this to the watch?") },
        text = { Text("Exact bytes to FEEA / FEE2 (write without response):\n\n" + vm.previewTimeSync().toHex() + "\n\nUnverified. It should only set the watch clock.") },
        confirmButton = { TextButton({ confirming = false; vm.sendTimeSync() }) { Text("Send") } },
        dismissButton = { TextButton({ confirming = false }) { Text("Cancel") } },
    )
    if (awaiting) AlertDialog(
        onDismissRequest = {},
        title = { Text("Did the watch's time change?") },
        text = { Text("Look at the watch. Answer Yes only if it now shows the correct time. That is the only thing that counts as a verified sync.") },
        confirmButton = { TextButton({ vm.confirmSync(true) }) { Text("Yes, it changed") } },
        dismissButton = { TextButton({ vm.confirmSync(false) }) { Text("No / not sure") } },
    )
}
