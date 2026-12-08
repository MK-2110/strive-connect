package com.mk.striveconnect.features.gatt

import androidx.compose.foundation.layout.Arrangement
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
import com.mk.striveconnect.core.bluetooth.CharacteristicInfo
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.core.bluetooth.GattProps
import com.mk.striveconnect.core.bluetooth.Ops
import com.mk.striveconnect.core.bluetooth.UuidKind
import com.mk.striveconnect.core.bluetooth.UuidUtils
import com.mk.striveconnect.core.bluetooth.asciiPreview
import com.mk.striveconnect.core.bluetooth.toHex
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.Mono
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.StatusChip
import com.mk.striveconnect.ui.connKind

@Composable
fun GattScreen(vm: MainViewModel, withBle: (() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val state by vm.displayState.collectAsStateWithLifecycle()
    val services by vm.gatt.services.collectAsStateWithLifecycle()
    val reads by vm.gatt.readValues.collectAsStateWithLifecycle()
    val descVals by vm.gatt.descValues.collectAsStateWithLifecycle()
    val subs by vm.gatt.subscribed.collectAsStateWithLifecycle()
    val target by vm.gatt.target.collectAsStateWithLifecycle()
    val error by vm.gatt.error.collectAsStateWithLifecycle()
    val obs by vm.observations.collectAsStateWithLifecycle()
    val ready = state == ConnState.READY
    val notifyCount = services.flatMap { it.characteristics }.count { GattProps.canNotify(it.properties) || GattProps.canIndicate(it.properties) }

    LazyColumn(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 20.dp)) {
        item { ScreenHeader("Device explorer", state.name to connKind(state)) }
        item { Mono(target?.let { "${it.name ?: "(no name)"}  ${it.address}" } ?: "no device selected") }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("services", services.size.toString(), Modifier.weight(1f))
                Stat("errors", obs.count { it.operation == Ops.ERROR }.toString(), Modifier.weight(1f))
                Stat("can notify", notifyCount.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Read all", { vm.gatt.readAllReadable() }, Modifier.weight(1f), enabled = ready)
                SecondaryButton("Read descs", { vm.gatt.readAllDescriptors() }, Modifier.weight(1f), enabled = ready)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Reconnect", { withBle { vm.gatt.reconnect() } }, Modifier.weight(1f), enabled = target != null)
                PrimaryButton("Export JSON", { vm.exportReport(ctx) }, Modifier.weight(1f))
            }
        }
        if (state != ConnState.DISCONNECTED && state != ConnState.SCANNING) item {
            SecondaryButton("Disconnect", { vm.disconnectByUser() }, Modifier.fillMaxWidth())
        }
        if (services.isEmpty()) item { Text("No services yet. Connect from the Scan tab. Nothing is shown unless the watch reported it.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else if (!ready) item { Text("Showing services from the last connection.", style = MaterialTheme.typography.bodySmall) }

        for (s in services) {
            item(key = "s-${s.uuid}") {
                AppCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(UuidUtils.serviceName(s.uuid) ?: "Vendor / unknown service", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (UuidUtils.kind(s.uuid) == UuidKind.BLUETOOTH_BASE && UuidUtils.serviceName(s.uuid) != null) StatusChip("Standard", Kind.OK)
                        else StatusChip("Vendor", Kind.PLAN)
                    }
                    Mono(s.uuid.toString())
                }
            }
            items(s.characteristics, key = { it.key }) { c ->
                CharCard(c, reads[c.key]?.bytes, descVals, c.key in subs, ready,
                    onRead = { vm.gatt.read(c.key) }, onNotify = { vm.gatt.setNotify(c.key, it) })
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    AppCard(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CharCard(
    c: CharacteristicInfo, value: ByteArray?, descVals: Map<String, String>, subscribed: Boolean, ready: Boolean,
    onRead: () -> Unit, onNotify: (Boolean) -> Unit,
) {
    AppCard(Modifier.padding(start = 12.dp)) {
        Text(UuidUtils.characteristicName(c.uuid) ?: "Characteristic", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Mono(c.uuid.toString())
        Mono(GattProps.describe(c.properties).joinToString(" | ").ifEmpty { "(no properties)" } + "  (0x%02X)".format(c.properties))
        value?.let {
            Mono("value: ${it.toHex()}  [${it.size} B]")
            it.asciiPreview()?.let { a -> Mono("ascii: $a") }
        }
        c.descriptors.forEach { d -> Mono("desc ${UuidUtils.descriptorName(d.uuid) ?: d.uuid}${descVals[d.key]?.let { " = $it" } ?: ""}") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (GattProps.canRead(c.properties)) SecondaryButton("Read", onRead, enabled = ready)
            if (GattProps.canNotify(c.properties) || GattProps.canIndicate(c.properties))
                SecondaryButton(if (subscribed) "Unsubscribe" else "Subscribe", { onNotify(!subscribed) }, enabled = ready)
        }
        if (GattProps.canWrite(c.properties) || GattProps.canWriteNoResponse(c.properties))
            Text("Writable. Writes are not offered here (protocol unverified).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
