package com.mk.striveconnect.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.mk.striveconnect.core.database.Observation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

fun interface ObservationRecorder { fun record(o: Observation) }

private sealed interface GattOp {
    data class ReadChar(val key: String) : GattOp
    data class ReadDesc(val key: String) : GattOp
    data class SetNotify(val key: String, val enable: Boolean) : GattOp
    class WriteChar(val key: String, val bytes: ByteArray) : GattOp
    data class Delay(val ms: Long) : GattOp
}

/**
 * Owns the single BluetoothGatt. All GATT operations go through one serialized queue
 * (one in flight at a time, waiting for its callback or a timeout).
 *
 * The only write this class can ever perform is the standard CCCD descriptor write used to
 * enable/disable notifications/indications, and only on explicit user request.
 * There is intentionally NO API for writing characteristic values.
 */
@SuppressLint("MissingPermission")
class GattManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val recorder: ObservationRecorder,
) {
    private val _state = MutableStateFlow(ConnState.DISCONNECTED)
    val state: StateFlow<ConnState> = _state.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _services = MutableStateFlow<List<ServiceInfo>>(emptyList())
    val services: StateFlow<List<ServiceInfo>> = _services.asStateFlow()
    private val _readValues = MutableStateFlow<Map<String, ReadValue>>(emptyMap())
    val readValues: StateFlow<Map<String, ReadValue>> = _readValues.asStateFlow()
    private val _descValues = MutableStateFlow<Map<String, String>>(emptyMap())
    val descValues: StateFlow<Map<String, String>> = _descValues.asStateFlow()
    private val _subscribed = MutableStateFlow<Set<String>>(emptySet())
    val subscribed: StateFlow<Set<String>> = _subscribed.asStateFlow()
    private val _target = MutableStateFlow<TargetDevice?>(null)
    val target: StateFlow<TargetDevice?> = _target.asStateFlow()

    private val _notif = kotlinx.coroutines.flow.MutableSharedFlow<Pair<java.util.UUID, ByteArray>>(extraBufferCapacity = 64)
    /** Every raw notification/indication from the watch. */
    val notifications: kotlinx.coroutines.flow.SharedFlow<Pair<java.util.UUID, ByteArray>> = _notif

    private val _mtu = MutableStateFlow(23)
    val mtu: StateFlow<Int> = _mtu.asStateFlow()
    private val _uploadSent = MutableStateFlow(0)
    val uploadSent: StateFlow<Int> = _uploadSent.asStateFlow()
    private val _uploadTotal = MutableStateFlow(0)
    val uploadTotal: StateFlow<Int> = _uploadTotal.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var device: BluetoothDevice? = null
    private var userDisconnect = false
    private var wasConnected = false
    private var timeoutJob: Job? = null

    private val chars = ConcurrentHashMap<String, BluetoothGattCharacteristic>()
    private val descs = ConcurrentHashMap<String, BluetoothGattDescriptor>()
    private val charServices = ConcurrentHashMap<String, String>()

    private val queue = Channel<GattOp>(Channel.UNLIMITED)
    @Volatile private var pending: CompletableDeferred<Unit>? = null
    @Volatile private var currentOp: GattOp? = null

    init {
        scope.launch(Dispatchers.Default) { for (op in queue) runOp(op) }
    }

    // ---------- public API ----------

    fun bondStateName(): String? = device?.bondState?.let {
        when (it) { BluetoothDevice.BOND_NONE -> "NONE"; BluetoothDevice.BOND_BONDING -> "BONDING"; BluetoothDevice.BOND_BONDED -> "BONDED"; else -> "UNKNOWN($it)" }
    }

    fun connect(dev: BluetoothDevice, name: String?) {
        if (!_state.value.canStartConnection) return
        device = dev
        _target.value = TargetDevice(dev.address, name)
        _error.value = null
        userDisconnect = false; wasConnected = false; _mtu.value = 23; _uploadSent.value = 0; _uploadTotal.value = 0
        _services.value = emptyList(); _readValues.value = emptyMap()
        _descValues.value = emptyMap(); _subscribed.value = emptySet()
        chars.clear(); descs.clear(); charServices.clear()
        _state.value = ConnState.CONNECTING
        event("connectGatt(autoConnect=false, TRANSPORT_LE) to ${dev.address}", null, true)
        try {
            gatt = dev.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            fail("connectGatt threw: ${e.message}")
            return
        }
        startTimeout(CONNECT_TIMEOUT_MS, "Connection timed out after ${CONNECT_TIMEOUT_MS / 1000}s", ConnState.CONNECTING)
    }

    fun disconnect() {
        val g = gatt
        userDisconnect = true
        timeoutJob?.cancel()
        if (g == null) { _state.value = ConnState.DISCONNECTED; return }
        _state.value = ConnState.DISCONNECTING
        event("disconnect() requested by user", null, true)
        try { g.disconnect() } catch (e: Exception) { closeGatt(); _state.value = ConnState.DISCONNECTED; return }
        timeoutJob = scope.launch {
            delay(5_000)
            if (_state.value == ConnState.DISCONNECTING) { closeGatt(); _state.value = ConnState.DISCONNECTED }
        }
    }

    fun reconnect() {
        val dev = device ?: return
        val name = _target.value?.name
        scope.launch {
            if (!_state.value.canStartConnection) {
                disconnect()
                withTimeoutOrNull(8_000) { _state.first { it.canStartConnection } }
            }
            delay(600) // let the stack settle before a new connectGatt
            connect(dev, name)
        }
    }

    fun read(charKey: String) { if (guard()) queue.trySend(GattOp.ReadChar(charKey)) }
    fun readDescriptor(descKey: String) { if (guard()) queue.trySend(GattOp.ReadDesc(descKey)) }

    fun readAllReadable() {
        if (!guard()) return
        _services.value.flatMap { it.characteristics }.filter { GattProps.canRead(it.properties) }
            .forEach { queue.trySend(GattOp.ReadChar(it.key)) }
    }

    fun readAllDescriptors() {
        if (!guard()) return
        _services.value.flatMap { it.characteristics }.flatMap { it.descriptors }
            .forEach { queue.trySend(GattOp.ReadDesc(it.key)) }
    }

    fun setNotify(charKey: String, enable: Boolean) { if (guard()) queue.trySend(GattOp.SetNotify(charKey, enable)) }

    /**
     * The ONLY characteristic write this class permits: allow-listed MoYoung frames (see MoyoungFrames.ALLOWED)
     * to FEEA/FEE2, sent in 20-byte chunks. Everything else is refused. Experimental.
     */
    fun writeFrame(frame: ByteArray): Boolean {
        if (!guard()) return false
        val mf = com.mk.striveconnect.features.sync.MoyoungFrames
        if (!mf.isAllowedWrite(frame)) { err("Refused: frame is not on the allow-list"); return false }
        val c = chars.entries.firstOrNull { it.value.uuid == mf.WRITE_CHAR && it.value.service.uuid == mf.SERVICE }
            ?: run { err("FEEA/FEE2 characteristic not found on this watch"); return false }
        mf.chunks(frame).forEach { queue.trySend(GattOp.WriteChar(c.key, it)) }
        return true
    }

    private fun charKeyFor(short: String): String? = chars.entries.firstOrNull {
        UuidUtils.shortForm(it.value.uuid) == short && it.value.service.uuid == com.mk.striveconnect.features.sync.MoyoungFrames.SERVICE
    }?.key

    /**
     * Queues the whole custom-face upload (see FaceUpload). Returns the number of data chunks, or 0 if refused.
     * Writes only to FEE2 (fixed frames) and FEE6 (file data), and only through this method.
     */
    fun queueFaceUpload(data: ByteArray, chunkSize: Int, delayMs: Long, finishFrames: List<ByteArray>): Int {
        if (!guard()) return 0
        val k2 = charKeyFor("FEE2"); val k6 = charKeyFor("FEE6")
        if (k2 == null || k6 == null) { err("FEE2/FEE6 not found on this watch"); return 0 }
        val chunks = data.toList().chunked(chunkSize.coerceIn(20, 512)).map { it.toByteArray() }
        _uploadSent.value = 0; _uploadTotal.value = chunks.size
        queue.trySend(GattOp.WriteChar(k2, com.mk.striveconnect.features.watch.FaceUpload.start(data.size)))
        queue.trySend(GattOp.Delay(500))
        chunks.forEach { queue.trySend(GattOp.WriteChar(k6, it)); queue.trySend(GattOp.Delay(delayMs)) }
        finishFrames.forEach { f ->
            com.mk.striveconnect.features.sync.MoyoungFrames.chunks(f).forEach { queue.trySend(GattOp.WriteChar(k2, it)) }
            queue.trySend(GattOp.Delay(500))
        }
        return chunks.size
    }

    /** Stops sending further queued writes. A half-sent face leaves the watch to time the transfer out. */
    fun cancelQueue() { while (queue.tryReceive().isSuccess) { /* drain */ } }

    fun shutdown() { closeGatt() }

    // ---------- internals ----------

    private fun guard(): Boolean {
        if (!_state.value.canOperate) { _error.value = "Not ready (state=${_state.value})"; return false }
        return true
    }

    private fun event(note: String, status: Int?, verified: Boolean) =
        recorder.record(Observation(timestamp = now(), serviceUuid = null, characteristicUuid = null,
            operation = Ops.CONNECTION, payloadHex = "", payloadLength = 0, gattStatus = status, verified = verified, note = note))

    private fun err(note: String, status: Int? = null, svc: String? = null, chr: String? = null) {
        _error.value = note
        recorder.record(Observation(timestamp = now(), serviceUuid = svc, characteristicUuid = chr,
            operation = Ops.ERROR, payloadHex = "", payloadLength = 0, gattStatus = status, verified = true, note = note))
    }

    private fun now() = System.currentTimeMillis()

    private fun startTimeout(ms: Long, msg: String, whileIn: ConnState) {
        timeoutJob?.cancel()
        timeoutJob = scope.launch { delay(ms); if (_state.value == whileIn) fail(msg) }
    }

    private fun fail(msg: String, status: Int? = null) {
        err(msg, status)
        closeGatt()
        _state.value = ConnState.ERROR
    }

    private fun closeGatt() {
        timeoutJob?.cancel()
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null
        pending?.complete(Unit)
        while (queue.tryReceive().isSuccess) { /* drain */ }
    }

    private suspend fun runOp(op: GattOp) {
        if (op is GattOp.Delay) { delay(op.ms); return }
        val g = gatt ?: return
        if (_state.value != ConnState.READY) return
        val done = CompletableDeferred<Unit>()
        pending = done; currentOp = op
        val started = try { start(g, op) } catch (e: Exception) { err("Operation threw: ${e.message}"); false }
        if (started) {
            if (withTimeoutOrNull(OP_TIMEOUT_MS) { done.await() } == null) err("Operation timed out: $op")
        }
        pending = null; currentOp = null
    }

    private fun splitKey(key: String): Pair<String?, String?> =
        (charServices[key] ?: charServices[key.substringBeforeLast("|")]) to key.split("|").getOrNull(1)

    private fun start(g: BluetoothGatt, op: GattOp): Boolean {
        when (op) {
            is GattOp.ReadChar -> {
                val c = chars[op.key] ?: return false.also { err("Unknown characteristic ${op.key}") }
                if (!GattProps.canRead(c.properties)) return false.also { err("Characteristic not readable", null, c.service.uuid.toString(), c.uuid.toString()) }
                return g.readCharacteristic(c).also { if (!it) err("readCharacteristic() returned false", null, c.service.uuid.toString(), c.uuid.toString()) }
            }
            is GattOp.ReadDesc -> {
                val d = descs[op.key] ?: return false.also { err("Unknown descriptor ${op.key}") }
                return g.readDescriptor(d).also { if (!it) err("readDescriptor() returned false", null, null, d.uuid.toString()) }
            }
            is GattOp.Delay -> return true
            is GattOp.WriteChar -> {
                val c = chars[op.key] ?: return false.also { err("Unknown characteristic ${op.key}") }
                if (!GattProps.canWriteNoResponse(c.properties)) return false.also { err("FEE2 does not support write-without-response") }
                return writeNoResp(g, c, op.bytes).also { if (!it) err("writeCharacteristic() was rejected", null, c.service.uuid.toString(), c.uuid.toString()) }
            }
            is GattOp.SetNotify -> {
                val c = chars[op.key] ?: return false.also { err("Unknown characteristic ${op.key}") }
                val p = c.properties
                val useNotify = GattProps.canNotify(p)
                if (!useNotify && !GattProps.canIndicate(p)) return false.also { err("Characteristic supports neither notify nor indicate", null, c.service.uuid.toString(), c.uuid.toString()) }
                val cccd = c.getDescriptor(UuidUtils.CCCD) ?: return false.also { err("No CCCD descriptor on characteristic", null, c.service.uuid.toString(), c.uuid.toString()) }
                if (!g.setCharacteristicNotification(c, op.enable)) return false.also { err("setCharacteristicNotification() returned false") }
                val v = when {
                    !op.enable -> BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                    useNotify -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    else -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
                return writeCccd(g, cccd, v).also { if (!it) err("writeDescriptor(CCCD) was rejected", null, c.service.uuid.toString(), c.uuid.toString()) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun writeNoResp(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, v, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS
        else { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE; c.value = v; g.writeCharacteristic(c) }

    @Suppress("DEPRECATION")
    private fun writeCccd(g: BluetoothGatt, d: BluetoothGattDescriptor, v: ByteArray): Boolean =
        if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
        else { d.value = v; g.writeDescriptor(d) }

    private fun keyOf(c: BluetoothGattCharacteristic) = "${c.service.uuid}|${c.uuid}|${c.instanceId}"

    private fun complete() { pending?.complete(Unit) }

    private fun onCharRead(c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
        val key = keyOf(c)
        recorder.record(Observation(timestamp = now(), serviceUuid = c.service.uuid.toString(), characteristicUuid = c.uuid.toString(),
            operation = Ops.READ, payloadHex = value.toHex(), payloadLength = value.size, gattStatus = status,
            verified = status == BluetoothGatt.GATT_SUCCESS, note = if (status != 0) describeStatus(status) else null))
        if (status == BluetoothGatt.GATT_SUCCESS) {
            _readValues.update { it + (key to ReadValue(c.service.uuid, c.uuid, value)) }
        } else _error.value = "Read ${c.uuid} failed: ${describeStatus(status)}"
        complete()
    }

    private fun onDescRead(d: BluetoothGattDescriptor, value: ByteArray, status: Int) {
        val c = d.characteristic
        recorder.record(Observation(timestamp = now(), serviceUuid = c.service.uuid.toString(), characteristicUuid = c.uuid.toString(),
            operation = Ops.DESC_READ, payloadHex = value.toHex(), payloadLength = value.size, gattStatus = status,
            verified = status == BluetoothGatt.GATT_SUCCESS, note = "descriptor ${d.uuid}" + if (status != 0) " " + describeStatus(status) else ""))
        if (status == BluetoothGatt.GATT_SUCCESS) _descValues.update { it + ("${keyOf(c)}|${d.uuid}" to value.toHex()) }
        else _error.value = "Descriptor read ${d.uuid} failed: ${describeStatus(status)}"
        complete()
    }

    private fun onChanged(c: BluetoothGattCharacteristic, value: ByteArray) {
        recorder.record(Observation(timestamp = now(), serviceUuid = c.service.uuid.toString(), characteristicUuid = c.uuid.toString(),
            operation = Ops.NOTIFICATION, payloadHex = value.toHex(), payloadLength = value.size, gattStatus = null, verified = true))
        _notif.tryEmit(c.uuid to value)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (gatt != null && g !== gatt) { g.close(); return }
            event("onConnectionStateChange newState=$newState (${describeStatus(status)})", status, true)
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                wasConnected = true
                _state.value = ConnState.CONNECTED
                _state.value = ConnState.DISCOVERING_SERVICES
                startTimeout(DISCOVERY_TIMEOUT_MS, "Service discovery timed out", ConnState.DISCOVERING_SERVICES)
                if (!g.discoverServices()) fail("discoverServices() returned false")
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                timeoutJob?.cancel()
                val expected = userDisconnect && status == BluetoothGatt.GATT_SUCCESS
                closeGatt()
                if (expected) _state.value = ConnState.DISCONNECTED
                else {
                    val phase = if (wasConnected) "Unexpected disconnect" else "Connection failed"
                    err("$phase: ${describeStatus(status)}", status)
                    _state.value = ConnState.ERROR
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) { fail("Service discovery failed: ${describeStatus(status)}", status); return }
            timeoutJob?.cancel()
            val list = g.services.map { s ->
                ServiceInfo(s.uuid, s.type == android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY, s.characteristics.map { c ->
                    val key = keyOf(c)
                    chars[key] = c
                    CharacteristicInfo(key, s.uuid, c.uuid, c.properties, c.descriptors.map { d ->
                        val dk = "$key|${d.uuid}"
                        descs[dk] = d
                        DescriptorInfo(dk, d.uuid)
                    })
                })
            }
            list.forEach { s ->
                s.characteristics.forEach { c ->
                    recorder.record(Observation(timestamp = now(), serviceUuid = s.uuid.toString(), characteristicUuid = c.uuid.toString(),
                        operation = Ops.DISCOVERY, payloadHex = "", payloadLength = 0, gattStatus = status, verified = true,
                        note = "props=" + GattProps.describe(c.properties).joinToString(",") + " descriptors=" + c.descriptors.joinToString(",") { it.uuid.toString() }))
                }
            }
            _services.value = list
            _state.value = ConnState.READY
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            onCharRead(c, value, status)

        @Deprecated("API < 33")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) @Suppress("DEPRECATION") onCharRead(c, c.value ?: ByteArray(0), status)
        }

        override fun onDescriptorRead(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int, value: ByteArray) =
            onDescRead(d, value, status)

        @Deprecated("API < 33")
        override fun onDescriptorRead(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (Build.VERSION.SDK_INT < 33) @Suppress("DEPRECATION") onDescRead(d, d.value ?: ByteArray(0), status)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) =
            onChanged(c, value)

        @Deprecated("API < 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) @Suppress("DEPRECATION") onChanged(c, c.value ?: ByteArray(0))
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) _mtu.value = mtu
            event("MTU changed to $mtu (${describeStatus(status)})", status, true)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            val op = currentOp as? GattOp.WriteChar
            val bytes = op?.bytes ?: ByteArray(0)
            if (UuidUtils.shortForm(c.uuid) == "FEE6") {
                if (status == BluetoothGatt.GATT_SUCCESS) _uploadSent.update { it + 1 } else _error.value = "Upload write failed: ${describeStatus(status)}"
                complete(); return
            }
            recorder.record(Observation(timestamp = now(), serviceUuid = c.service.uuid.toString(), characteristicUuid = c.uuid.toString(),
                operation = Ops.WRITE, payloadHex = bytes.toHex(), payloadLength = bytes.size, gattStatus = status,
                verified = false, note = "write handed to stack: ${describeStatus(status)}; delivery/effect NOT confirmed"))
            if (status != BluetoothGatt.GATT_SUCCESS) _error.value = "Write failed: ${describeStatus(status)}"
            complete()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            val c = d.characteristic
            val op = currentOp as? GattOp.SetNotify
            val key = keyOf(c)
            @Suppress("DEPRECATION") val v = if (Build.VERSION.SDK_INT < 33) d.value ?: ByteArray(0) else ByteArray(0)
            recorder.record(Observation(timestamp = now(), serviceUuid = c.service.uuid.toString(), characteristicUuid = c.uuid.toString(),
                operation = Ops.DESC_WRITE, payloadHex = v.toHex(), payloadLength = v.size, gattStatus = status,
                verified = status == BluetoothGatt.GATT_SUCCESS,
                note = "CCCD write ${if (op?.enable == true) "enable" else "disable"} result: ${describeStatus(status)}"))
            if (status == BluetoothGatt.GATT_SUCCESS && op != null) {
                _subscribed.update { if (op.enable) it + key else it - key }
            } else if (status != BluetoothGatt.GATT_SUCCESS) _error.value = "CCCD write failed: ${describeStatus(status)}"
            complete()
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 20_000L
        const val DISCOVERY_TIMEOUT_MS = 20_000L
        const val OP_TIMEOUT_MS = 10_000L

        fun describeStatus(status: Int): String = "status=$status" + when (status) {
            0 -> " (SUCCESS)"
            2 -> " (READ_NOT_PERMITTED)"
            3 -> " (WRITE_NOT_PERMITTED)"
            5 -> " (INSUFFICIENT_AUTHENTICATION)"
            6 -> " (REQUEST_NOT_SUPPORTED)"
            7 -> " (INVALID_OFFSET)"
            8 -> " (connection timeout / supervision)"
            13 -> " (INVALID_ATTRIBUTE_LENGTH)"
            15 -> " (INSUFFICIENT_ENCRYPTION)"
            19 -> " (remote device terminated connection)"
            22 -> " (local host terminated connection)"
            34 -> " (LMP response timeout)"
            62 -> " (connection failed to establish)"
            133 -> " (GATT_ERROR - generic; device out of range, off, or stack failure)"
            257 -> " (GATT_FAILURE)"
            else -> ""
        }
    }
}
