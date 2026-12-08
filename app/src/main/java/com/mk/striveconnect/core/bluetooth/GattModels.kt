package com.mk.striveconnect.core.bluetooth

import java.util.UUID

enum class ConnState {
    DISCONNECTED, SCANNING, CONNECTING, CONNECTED, DISCOVERING_SERVICES, READY, DISCONNECTING, ERROR;

    val canStartConnection: Boolean get() = this == DISCONNECTED || this == ERROR
    val canOperate: Boolean get() = this == READY
    val isBusy: Boolean get() = this == CONNECTING || this == CONNECTED ||
        this == DISCOVERING_SERVICES || this == DISCONNECTING
}

/** Bit flags from the BLE characteristic properties field (values defined by the Bluetooth spec). */
object GattProps {
    const val BROADCAST = 0x01
    const val READ = 0x02
    const val WRITE_NO_RESPONSE = 0x04
    const val WRITE = 0x08
    const val NOTIFY = 0x10
    const val INDICATE = 0x20
    const val SIGNED_WRITE = 0x40
    const val EXTENDED = 0x80

    fun canRead(p: Int) = p and READ != 0
    fun canWrite(p: Int) = p and WRITE != 0
    fun canWriteNoResponse(p: Int) = p and WRITE_NO_RESPONSE != 0
    fun canNotify(p: Int) = p and NOTIFY != 0
    fun canIndicate(p: Int) = p and INDICATE != 0

    fun describe(p: Int): List<String> = buildList {
        if (p and BROADCAST != 0) add("BROADCAST")
        if (canRead(p)) add("READ")
        if (canWriteNoResponse(p)) add("WRITE_NO_RESPONSE")
        if (canWrite(p)) add("WRITE")
        if (canNotify(p)) add("NOTIFY")
        if (canIndicate(p)) add("INDICATE")
        if (p and SIGNED_WRITE != 0) add("SIGNED_WRITE")
        if (p and EXTENDED != 0) add("EXTENDED_PROPS")
    }
}

data class DescriptorInfo(val key: String, val uuid: UUID) {
    val isCccd: Boolean get() = uuid == UuidUtils.CCCD
}

data class CharacteristicInfo(
    val key: String,
    val serviceUuid: UUID,
    val uuid: UUID,
    val properties: Int,
    val descriptors: List<DescriptorInfo>,
)

data class ServiceInfo(
    val uuid: UUID,
    val isPrimary: Boolean,
    val characteristics: List<CharacteristicInfo>,
)

data class ReadValue(val serviceUuid: UUID, val charUuid: UUID, val bytes: ByteArray)

data class TargetDevice(val address: String, val name: String?)

object Ops {
    const val CONNECTION = "CONNECTION_STATE"
    const val DISCOVERY = "SERVICE_DISCOVERY"
    const val READ = "CHAR_READ"
    const val DESC_READ = "DESC_READ"
    const val DESC_WRITE = "DESC_WRITE_CCCD"
    const val WRITE = "CHAR_WRITE_NO_RESPONSE"
    const val NOTIFICATION = "NOTIFICATION"
    const val ERROR = "ERROR"
}

fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it) }

fun ByteArray.asciiPreview(): String? =
    if (isNotEmpty() && all { it in 0x20..0x7E }) String(this, Charsets.US_ASCII) else null
