package com.mk.striveconnect.core.bluetooth

import java.util.UUID

enum class UuidKind { BLUETOOTH_BASE, CUSTOM_128 }

/**
 * UUID helpers. The name tables below contain ONLY Bluetooth SIG assigned numbers
 * (public, standardised). Anything not in the table is reported as "unknown" - never guessed.
 */
object UuidUtils {
    private const val BASE_SUFFIX = "-0000-1000-8000-00805f9b34fb"

    fun parse(input: String): UUID? {
        val t = input.trim().removePrefix("0x").removePrefix("0X")
        return try {
            when (t.length) {
                4 -> fromShort(t.toLong(16))
                8 -> fromShort(t.toLong(16))
                36 -> UUID.fromString(t)
                else -> null
            }
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    fun fromShort(v: Long): UUID = UUID.fromString(String.format("%08x%s", v, BASE_SUFFIX))

    /** "180F" for 16-bit, 8 hex chars for 32-bit, null for custom 128-bit UUIDs. */
    fun shortForm(uuid: UUID): String? {
        val s = uuid.toString().lowercase()
        if (!s.endsWith(BASE_SUFFIX)) return null
        val head = s.substring(0, 8)
        return if (head.startsWith("0000")) head.substring(4).uppercase() else head.uppercase()
    }

    fun kind(uuid: UUID): UuidKind =
        if (shortForm(uuid) != null) UuidKind.BLUETOOTH_BASE else UuidKind.CUSTOM_128

    fun serviceName(uuid: UUID): String? = shortForm(uuid)?.let { SERVICES[it] }
    fun characteristicName(uuid: UUID): String? = shortForm(uuid)?.let { CHARACTERISTICS[it] }
    fun descriptorName(uuid: UUID): String? = shortForm(uuid)?.let { DESCRIPTORS[it] }

    val CCCD: UUID = fromShort(0x2902)

    private val SERVICES = mapOf(
        "1800" to "Generic Access", "1801" to "Generic Attribute", "1802" to "Immediate Alert",
        "1803" to "Link Loss", "1804" to "Tx Power", "1805" to "Current Time",
        "180A" to "Device Information", "180D" to "Heart Rate", "180F" to "Battery",
        "1811" to "Alert Notification", "1812" to "Human Interface Device",
        "1816" to "Cycling Speed and Cadence", "181C" to "User Data",
        "1822" to "Pulse Oximeter", "183E" to "Physical Activity Monitor",
    )
    private val CHARACTERISTICS = mapOf(
        "2A00" to "Device Name", "2A01" to "Appearance", "2A04" to "Peripheral Preferred Connection Parameters",
        "2A05" to "Service Changed", "2A19" to "Battery Level", "2A24" to "Model Number String",
        "2A25" to "Serial Number String", "2A26" to "Firmware Revision String",
        "2A27" to "Hardware Revision String", "2A28" to "Software Revision String",
        "2A29" to "Manufacturer Name String", "2A2B" to "Current Time", "2A0F" to "Local Time Information",
        "2A37" to "Heart Rate Measurement", "2A38" to "Body Sensor Location", "2A50" to "PnP ID",
        "2AC9" to "Resolvable Private Address Only",
    )
    private val DESCRIPTORS = mapOf(
        "2900" to "Characteristic Extended Properties", "2901" to "Characteristic User Description",
        "2902" to "Client Characteristic Configuration", "2903" to "Server Characteristic Configuration",
        "2904" to "Characteristic Presentation Format",
    )
}
