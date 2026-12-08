package com.mk.striveconnect.features.protocol

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.core.bluetooth.GattProps
import com.mk.striveconnect.core.bluetooth.UuidKind
import com.mk.striveconnect.core.bluetooth.UuidUtils
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Mono
import com.mk.striveconnect.ui.Unverified
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProtocolScreen(vm: MainViewModel) {
    val services by vm.gatt.services.collectAsStateWithLifecycle()
    val obs by vm.observations.collectAsStateWithLifecycle()
    val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    val std = services.filter { UuidUtils.kind(it.uuid) == UuidKind.BLUETOOTH_BASE }
    val vendor = services.filter { UuidUtils.kind(it.uuid) == UuidKind.CUSTOM_128 }
    val chars = services.flatMap { it.characteristics }

    LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Protocol Investigation", style = MaterialTheme.typography.headlineSmall) }
        item {
            AppCard {
                Text("Classification (from discovered GATT only)", style = MaterialTheme.typography.titleMedium)
                if (services.isEmpty()) Text("No GATT data yet. Connect to the watch first.")
                else {
                    Text("Standard-base services: ${std.size}")
                    std.forEach { Mono("${it.uuid}  ${UuidUtils.serviceName(it.uuid) ?: "(SIG UUID, name not in local table)"}") }
                    Text("Vendor-specific (custom 128-bit) services: ${vendor.size}")
                    vendor.forEach { Mono(it.uuid.toString()) }
                    Text("Readable: ${chars.count { GattProps.canRead(it.properties) }}   Writable: ${chars.count { GattProps.canWrite(it.properties) || GattProps.canWriteNoResponse(it.properties) }}   Notify: ${chars.count { GattProps.canNotify(it.properties) }}   Indicate: ${chars.count { GattProps.canIndicate(it.properties) }}")
                }
            }
        }
        item {
            AppCard {
                Text("Status of what we know", style = MaterialTheme.typography.titleMedium)
                Text("Time sync: no verified characteristic or command."); Unverified()
                Text("Health data: nothing verified."); Unverified()
                Text("Notifications / calls: nothing verified."); Unverified()
                Text("Evidence needed: a capture (e.g. Android 'Bluetooth HCI snoop log') of the original Wings Lifestyle Fit app performing a time sync, plus the GATT report above. Vendor characteristics will NOT be written to until a payload format is observed.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Text("Observations (latest ${obs.size})", style = MaterialTheme.typography.titleMedium) }
        items(obs, key = { it.id }) { o ->
            Mono("${fmt.format(Date(o.timestamp))} ${o.operation} st=${o.gattStatus ?: "-"} v=${o.verified} len=${o.payloadLength}\n" +
                "svc=${o.serviceUuid ?: "-"}\nchr=${o.characteristicUuid ?: "-"}\n" +
                (if (o.payloadHex.isNotEmpty()) "hex=${o.payloadHex}\n" else "") + (o.note ?: ""))
        }
    }
}
