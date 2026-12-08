package com.mk.striveconnect.features.diagnostics

import com.mk.striveconnect.core.bluetooth.GattProps
import com.mk.striveconnect.core.bluetooth.Ops
import com.mk.striveconnect.core.bluetooth.ServiceInfo
import com.mk.striveconnect.core.bluetooth.UuidUtils
import com.mk.striveconnect.core.database.Observation
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class ReportInput(
    val timestampMillis: Long,
    val androidRelease: String,
    val sdkInt: Int,
    val phoneModel: String,
    val watchName: String?,
    val watchAddress: String?,
    val bondState: String?,
    val connectionState: String,
    val services: List<ServiceInfo>,
    val observations: List<Observation>,
)

/** Builds the JSON diagnostic report. Pure function, unit-tested. Contains no user identity data. */
object ReportBuilder {
    private const val SERIAL_NUMBER_CHAR = "2A25"

    fun build(i: ReportInput): JSONObject {
        val root = JSONObject()
        root.put("reportVersion", 1)
        root.put("generatedAt", Instant.ofEpochMilli(i.timestampMillis).toString())
        root.put("android", JSONObject().put("release", i.androidRelease).put("sdkInt", i.sdkInt))
        root.put("phoneModel", i.phoneModel)
        root.put("watch", JSONObject()
            .put("name", i.watchName ?: JSONObject.NULL)
            .put("addressAsObserved", i.watchAddress ?: JSONObject.NULL)
            .put("bondState", i.bondState ?: JSONObject.NULL))
        root.put("connectionState", i.connectionState)

        val services = JSONArray()
        i.services.forEach { s ->
            val chars = JSONArray()
            s.characteristics.forEach { c ->
                val descs = JSONArray()
                c.descriptors.forEach { d ->
                    descs.put(JSONObject().put("uuid", d.uuid.toString())
                        .put("name", UuidUtils.descriptorName(d.uuid) ?: JSONObject.NULL)
                        .put("isCccd", d.isCccd))
                }
                chars.put(JSONObject()
                    .put("uuid", c.uuid.toString())
                    .put("name", UuidUtils.characteristicName(c.uuid) ?: JSONObject.NULL)
                    .put("propertiesRaw", c.properties)
                    .put("properties", JSONArray(GattProps.describe(c.properties)))
                    .put("descriptors", descs))
            }
            services.put(JSONObject()
                .put("uuid", s.uuid.toString())
                .put("name", UuidUtils.serviceName(s.uuid) ?: JSONObject.NULL)
                .put("kind", UuidUtils.kind(s.uuid).name)
                .put("type", if (s.isPrimary) "PRIMARY" else "SECONDARY")
                .put("characteristics", chars))
        }
        root.put("services", services)

        fun obs(o: Observation): JSONObject {
            val redact = o.characteristicUuid?.let { UuidUtils.parse(it)?.let(UuidUtils::shortForm) } == SERIAL_NUMBER_CHAR
            return JSONObject()
                .put("timestamp", Instant.ofEpochMilli(o.timestamp).toString())
                .put("service", o.serviceUuid ?: JSONObject.NULL)
                .put("characteristic", o.characteristicUuid ?: JSONObject.NULL)
                .put("operation", o.operation)
                .put("payloadHex", if (redact) "<redacted>" else o.payloadHex)
                .put("payloadLength", o.payloadLength)
                .put("gattStatus", o.gattStatus ?: JSONObject.NULL)
                .put("verified", o.verified)
                .put("note", o.note ?: JSONObject.NULL)
        }
        fun arr(pred: (Observation) -> Boolean) = JSONArray().also { a -> i.observations.filter(pred).forEach { a.put(obs(it)) } }

        root.put("readResults", arr { it.operation == Ops.READ || it.operation == Ops.DESC_READ })
        root.put("notificationObservations", arr { it.operation == Ops.NOTIFICATION || it.operation == Ops.DESC_WRITE })
        root.put("writesSent", arr { it.operation == Ops.WRITE })
        root.put("connectionEvents", arr { it.operation == Ops.CONNECTION })
        root.put("gattErrors", arr { it.operation == Ops.ERROR || (it.gattStatus != null && it.gattStatus != 0 && it.operation != Ops.CONNECTION) })
        root.put("disclaimer", "Observations only. Nothing here proves a feature works; protocol meaning is not decoded.")
        return root
    }
}
