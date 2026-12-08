package com.mk.striveconnect.app

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.core.bluetooth.ScanItem
import com.mk.striveconnect.core.bluetooth.UuidUtils
import com.mk.striveconnect.core.database.KnownDevice
import com.mk.striveconnect.core.database.Observation
import com.mk.striveconnect.core.bluetooth.toHex
import androidx.compose.ui.graphics.asImageBitmap
import com.mk.striveconnect.features.sync.FrameAssembler
import com.mk.striveconnect.features.sync.MoyoungFrames
import com.mk.striveconnect.features.sync.Reply
import com.mk.striveconnect.features.watch.WatchFace
import com.mk.striveconnect.ui.theme.ThemeMode
import com.mk.striveconnect.features.diagnostics.ReportBuilder
import com.mk.striveconnect.features.diagnostics.ReportInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainViewModel(private val c: AppContainer) : ViewModel() {
    val scanner = c.scanner
    val gatt = c.gatt

    val displayState: StateFlow<ConnState> = combine(gatt.state, scanner.scanning) { s, scanning ->
        if (scanning && s == ConnState.DISCONNECTED) ConnState.SCANNING else s
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ConnState.DISCONNECTED)

    val observations: StateFlow<List<Observation>> =
        c.dao.observeRecent(1000).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val observationCount: StateFlow<Int> =
        c.dao.countObservations().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val knownDevices: StateFlow<List<KnownDevice>> =
        c.dao.observeDevices().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Battery level ONLY if the standard Battery Level characteristic was actually read from the watch. */
    val batteryLevel: StateFlow<Int?> = gatt.readValues.combine(gatt.state) { m, _ ->
        m.values.firstOrNull { UuidUtils.shortForm(it.charUuid) == "2A19" && it.bytes.isNotEmpty() }
            ?.bytes?.get(0)?.toInt()?.and(0xFF)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Model string ONLY if the standard Model Number characteristic was read. */
    val modelString: StateFlow<String?> = gatt.readValues.combine(gatt.state) { m, _ ->
        m.values.firstOrNull { UuidUtils.shortForm(it.charUuid) == "2A24" }?.bytes?.let { String(it, Charsets.UTF_8) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Software revision string (0x2A28) ONLY if actually read from the watch. */
    val softwareRevision: StateFlow<String?> = gatt.readValues.combine(gatt.state) { m, _ ->
        m.values.firstOrNull { UuidUtils.shortForm(it.charUuid) == "2A28" && it.bytes.isNotEmpty() }?.bytes?.let { String(it, Charsets.UTF_8) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ---- UI preferences (phone-side only; nothing is sent to the watch) ----
    private val ui = c.app.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val _face = kotlinx.coroutines.flow.MutableStateFlow(
        runCatching { WatchFace.valueOf(ui.getString("face", "ANALOG")!!) }.getOrDefault(WatchFace.ANALOG))
    val face: StateFlow<WatchFace> = _face
    private val _accent = kotlinx.coroutines.flow.MutableStateFlow(ui.getInt("accent", 0xFF22D3EE.toInt()))
    val accent: StateFlow<Int> = _accent
    private val _hour24 = kotlinx.coroutines.flow.MutableStateFlow(ui.getBoolean("hour24", true))
    val hour24: StateFlow<Boolean> = _hour24
    private val _dateFmt = kotlinx.coroutines.flow.MutableStateFlow(ui.getInt("dateFmt", 0))
    val dateFmt: StateFlow<Int> = _dateFmt
    private val _theme = kotlinx.coroutines.flow.MutableStateFlow(
        runCatching { ThemeMode.valueOf(ui.getString("theme", "DARK")!!) }.getOrDefault(ThemeMode.DARK))
    val theme: StateFlow<ThemeMode> = _theme
    private val _notifPrefs = kotlinx.coroutines.flow.MutableStateFlow(
        setOf("calls", "sms", "whatsapp").filter { ui.getBoolean("notif_$it", false) }.toSet())
    val notifPrefs: StateFlow<Set<String>> = _notifPrefs

    fun setFace(f: WatchFace) { _face.value = f; ui.edit().putString("face", f.name).apply() }
    fun setAccent(argb: Int) { _accent.value = argb; ui.edit().putInt("accent", argb).apply() }
    fun setHour24(v: Boolean) { _hour24.value = v; ui.edit().putBoolean("hour24", v).apply() }
    fun setDateFmt(i: Int) { _dateFmt.value = i; ui.edit().putInt("dateFmt", i).apply() }
    fun setTheme(m: ThemeMode) { _theme.value = m; ui.edit().putString("theme", m.name).apply() }
    fun toggleNotif(key: String) {
        val n = _notifPrefs.value.let { if (key in it) it - key else it + key }
        _notifPrefs.value = n; ui.edit().putBoolean("notif_$key", key in n).apply()
    }

    private val prefs = c.app.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val _lastConfirmedSync = kotlinx.coroutines.flow.MutableStateFlow(
        prefs.getLong("lastConfirmedV2", 0L).takeIf { it > 0 })  // V2: earlier wrong-format "confirmations" ignored
    /** Set only when the USER confirms the watch clock actually changed. */
    val lastConfirmedSync: StateFlow<Long?> = _lastConfirmedSync
    private val _awaitingConfirm = kotlinx.coroutines.flow.MutableStateFlow(false)
    val awaitingConfirm: StateFlow<Boolean> = _awaitingConfirm

    fun previewTimeSync(): ByteArray {
        val tz = java.util.TimeZone.getDefault()
        val now = System.currentTimeMillis()
        return MoyoungFrames.timeSync(now / 1000, tz.getOffset(now) / 1000)
    }

    /** Sends the (already user-confirmed) frame. Subscribes to FEE3 first so any reply is recorded. */
    fun sendTimeSync() {
        val fee3 = gatt.services.value.firstOrNull { it.uuid == MoyoungFrames.SERVICE }
            ?.characteristics?.firstOrNull { it.uuid == MoyoungFrames.NOTIFY_CHAR }
        if (fee3 != null && fee3.key !in gatt.subscribed.value) gatt.setNotify(fee3.key, true)
        if (gatt.writeFrame(previewTimeSync())) _awaitingConfirm.value = true
    }

    fun confirmSync(watchClockChanged: Boolean) {
        if (watchClockChanged) {
            val t = System.currentTimeMillis()
            prefs.edit().putLong("lastConfirmedV2", t).apply()
            _lastConfirmedSync.value = t
        }
        _awaitingConfirm.value = false
    }

    // ---- Watch data via the MoYoung command channel (EXPERIMENTAL, unverified) ----
    private val assembler = FrameAssembler()
    private val _hr = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val heartRate: StateFlow<Int?> = _hr
    private val _spo2 = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val spo2: StateFlow<Int?> = _spo2
    private val _sleep = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    val sleep: StateFlow<List<String>> = _sleep
    private val _timeSys = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val timeSystemValue: StateFlow<Int?> = _timeSys
    private val _faceNo = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
    val watchFaceNumber: StateFlow<Int?> = _faceNo
    private val _replies = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    val replies: StateFlow<List<String>> = _replies
    private val _steps = kotlinx.coroutines.flow.MutableStateFlow<List<Int>?>(null)
    /** Three little-endian 24-bit values from FEE1 (order/meaning NOT verified until the user confirms). */
    val stepsRaw: StateFlow<List<Int>?> = _steps
    private val _stepsIdx = kotlinx.coroutines.flow.MutableStateFlow(ui.getInt("stepsIdx", -1))
    /** Index (0..2) the user confirmed to match the watch's step count, or -1. */
    val stepsIdx: StateFlow<Int> = _stepsIdx
    private val _ts24 = kotlinx.coroutines.flow.MutableStateFlow(ui.getInt("ts24", 0))

    private fun u24(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16)
    private fun decodeSteps(b: ByteArray) { if (b.size >= 9) _steps.value = listOf(u24(b, 0), u24(b, 3), u24(b, 6)) }

    private fun handleReply(r: Reply) {
        val p = r.payload
        _replies.value = (listOf("cmd 0x%02X  %s".format(r.cmd, p.toHex().ifEmpty { "(empty)" })) + _replies.value).take(12)
        when (r.cmd) {
            MoyoungFrames.Cmd.TRIGGER_HEART_RATE -> if (p.isNotEmpty() && (p[0].toInt() and 0xFF) in 1..250) _hr.value = p[0].toInt() and 0xFF
            MoyoungFrames.Cmd.TRIGGER_SPO2 -> if (p.isNotEmpty() && (p[0].toInt() and 0xFF) in 1..100) _spo2.value = p[0].toInt() and 0xFF
            MoyoungFrames.Cmd.QUERY_TIME_SYSTEM -> if (p.isNotEmpty()) _timeSys.value = p[0].toInt() and 0xFF
            MoyoungFrames.Cmd.QUERY_WATCH_FACE -> if (p.isNotEmpty()) _faceNo.value = p[0].toInt() and 0xFF
            MoyoungFrames.Cmd.PHONE_OPERATION -> if (p.isNotEmpty()) when (p[0].toInt() and 0xFF) {
                0 -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                1 -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                2 -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
                6 -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
                7 -> mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
                4 -> volume(android.media.AudioManager.ADJUST_RAISE)
                5 -> volume(android.media.AudioManager.ADJUST_LOWER)
            }
            MoyoungFrames.Cmd.FIND_PHONE -> ringPhone(p.isNotEmpty() && p[0].toInt() == 0)
            MoyoungFrames.Cmd.SYNC_SLEEP -> if (p.size % 3 == 0) {
                val names = listOf("Awake", "Light", "Deep", "REM")
                _sleep.value = (0 until p.size / 3).map { i ->
                    "${names.getOrElse(p[3 * i].toInt()) { "type ${p[3 * i]}" }} from %02d:%02d".format(p[3 * i + 1], p[3 * i + 2])
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            gatt.notifications.collect { (u, b) ->
                when (UuidUtils.shortForm(u)) {
                    "2A37" -> if (b.size >= 2) { // standard Heart Rate Measurement: flags, then uint8 or uint16 bpm
                        val v = if (b[0].toInt() and 1 == 0) b[1].toInt() and 0xFF else (b[1].toInt() and 0xFF) or ((b[2].toInt() and 0xFF) shl 8)
                        if (v in 1..250) _hr.value = v
                    }
                    "FEE3" -> assembler.feed(b).forEach(::handleReply)
                    "FEE1" -> decodeSteps(b)
                }
            }
        }
        viewModelScope.launch {
            gatt.readValues.collect { m -> m.values.firstOrNull { UuidUtils.shortForm(it.charUuid) == "FEE1" }?.let { decodeSteps(it.bytes) } }
        }
    }

    private fun ensureSubscribed(vararg shorts: String) {
        gatt.services.value.flatMap { it.characteristics }
            .filter { UuidUtils.shortForm(it.uuid) in shorts && it.key !in gatt.subscribed.value }
            .forEach { gatt.setNotify(it.key, true) }
    }
    private fun send(frame: ByteArray) { ensureSubscribed("FEE3"); gatt.writeFrame(frame) }

    fun measureHeartRate(start: Boolean) { ensureSubscribed("2A37"); if (start) _hr.value = null; send(MoyoungFrames.heartRate(start)) }
    fun measureSpo2(start: Boolean) { if (start) _spo2.value = null; send(MoyoungFrames.spo2(start)) }
    fun querySleep() = send(MoyoungFrames.sleepQuery())
    fun queryTimeSystem() = send(MoyoungFrames.timeSystemQuery())
    /** Value mapping (0 = 24h) is from memory of the source and unconfirmed; [flipTimeMapping] corrects it. */
    fun setTimeSystem(h24: Boolean) = send(MoyoungFrames.timeSystemSet(if (h24) _ts24.value else 1 - _ts24.value))
    fun flipTimeMapping() { _ts24.value = 1 - _ts24.value; ui.edit().putInt("ts24", _ts24.value).apply() }
    fun queryWatchFace() = send(MoyoungFrames.watchFaceQuery())
    fun setWatchFace(n: Int) = send(MoyoungFrames.watchFaceSet(n))
    fun queryFaceSupport() = send(MoyoungFrames.faceSupportQuery())
    fun readSteps() {
        ensureSubscribed("FEE1")
        gatt.services.value.flatMap { it.characteristics }.firstOrNull { UuidUtils.shortForm(it.uuid) == "FEE1" }?.let { gatt.read(it.key) }
    }
    fun confirmStepsIndex(i: Int) { _stepsIdx.value = i; ui.edit().putInt("stepsIdx", i).apply() }
    // ---- Watch controls (layouts from Gadgetbridge constants; not yet seen working on this watch) ----
    private val audio get() = c.app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private fun mediaKey(code: Int) {
        audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
    }
    private fun volume(dir: Int) = audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, dir, android.media.AudioManager.FLAG_SHOW_UI)
    private var ringtone: android.media.Ringtone? = null
    private fun ringPhone(start: Boolean) {
        ringtone?.stop(); ringtone = null
        if (!start) return
        ringtone = android.media.RingtoneManager.getRingtone(c.app, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE))?.also { it.play() }
        viewModelScope.launch { kotlinx.coroutines.delay(20_000); ringtone?.stop() }
    }
    fun stopRinging() = ringPhone(false)

    fun findWatch() = send(MoyoungFrames.findWatch())
    fun setGoalSteps(n: Int) = send(MoyoungFrames.goalSteps(n))
    fun setSedentary(on: Boolean) = send(MoyoungFrames.sedentary(on))
    fun setMovePeriod(period: Int, steps: Int, sh: Int, eh: Int) = send(MoyoungFrames.movePeriod(period, steps, sh, eh))
    fun setDnd(sh: Int, sm: Int, eh: Int, em: Int) = send(MoyoungFrames.doNotDisturb(sh, sm, eh, em))
    fun setQuickView(on: Boolean, sh: Int, sm: Int, eh: Int, em: Int) { send(MoyoungFrames.quickView(on)); if (on) send(MoyoungFrames.quickViewTime(sh, sm, eh, em)) }
    /** Unit values are not documented; 0 is assumed metric. [flipMetricMapping] corrects it if the watch shows the opposite. */
    fun setImperial(imperial: Boolean) { val base = ui.getInt("metricBase", 0); send(MoyoungFrames.metric(if (imperial) 1 - base else base)) }
    fun flipMetricMapping() { ui.edit().putInt("metricBase", 1 - ui.getInt("metricBase", 0)).apply() }
    fun setAlarm(id: Int, on: Boolean, h: Int, m: Int, days: Int) {
        val d = java.time.LocalDate.now()
        send(MoyoungFrames.alarm(id, on, h, m, days, d.year, d.monthValue, d.dayOfMonth))
    }
    fun setWeather(id: Int, temp: Int, city: String) = send(MoyoungFrames.weatherToday(id, temp, city))
    fun musicPlaying(playing: Boolean, track: String?) { send(MoyoungFrames.musicState(playing)); track?.let { send(MoyoungFrames.musicInfo(false, it)) } }
    fun sendTestMessage() = send(MoyoungFrames.message(MoyoungFrames.MsgType.OTHER, "Strive Connect", "Test message"))

    // ---- Auto-connect to the remembered watch ----
    private val _autoConnect = kotlinx.coroutines.flow.MutableStateFlow(ui.getBoolean("autoConnect", true))
    val autoConnectEnabled: StateFlow<Boolean> = _autoConnect
    fun setAutoConnect(v: Boolean) { _autoConnect.value = v; ui.edit().putBoolean("autoConnect", v).apply() }
    private var retries = 0

    fun autoConnect() = c.autoConnect()
    fun disconnectByUser() { c.manualDisconnect = true; gatt.disconnect() }

    init {
        viewModelScope.launch {
            gatt.state.collect { s ->
                if (s == ConnState.READY) {
                    retries = 0
                    gatt.target.value?.let { ui.edit().putString("lastAddr", it.address).putString("lastName", it.name).apply() }
                    gatt.readAllReadable() // safe reads: battery, firmware, etc.
                    queryWatchFace()
                }
            }
        }
    }

    // ---- Custom photo background (phone-side composer) ----
    private val bgFile = File(c.app.filesDir, "face_bg.jpg")
    private fun loadBg(): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        if (bgFile.exists()) android.graphics.BitmapFactory.decodeFile(bgFile.path)?.asImageBitmap() else null
    }.getOrNull()
    private val _bg = kotlinx.coroutines.flow.MutableStateFlow(loadBg())
    val background: StateFlow<androidx.compose.ui.graphics.ImageBitmap?> = _bg
    private val _zoom = kotlinx.coroutines.flow.MutableStateFlow(ui.getFloat("bgZoom", 1f))
    val bgZoom: StateFlow<Float> = _zoom
    private val _offX = kotlinx.coroutines.flow.MutableStateFlow(ui.getFloat("bgX", 0f))
    val bgX: StateFlow<Float> = _offX
    private val _offY = kotlinx.coroutines.flow.MutableStateFlow(ui.getFloat("bgY", 0f))
    val bgY: StateFlow<Float> = _offY
    private val _textPos = kotlinx.coroutines.flow.MutableStateFlow(ui.getInt("textPos", 1))
    val textPos: StateFlow<Int> = _textPos
    fun setBgZoom(v: Float) { _zoom.value = v; ui.edit().putFloat("bgZoom", v).apply() }
    fun setBgX(v: Float) { _offX.value = v; ui.edit().putFloat("bgX", v).apply() }
    fun setBgY(v: Float) { _offY.value = v; ui.edit().putFloat("bgY", v).apply() }
    fun setTextPos(v: Int) { _textPos.value = v; ui.edit().putInt("textPos", v).apply() }

    /** Copies the chosen photo (downscaled to max 1024 px) into app storage. Nothing is uploaded anywhere. */
    fun setBackground(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = context.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }!!
                bgFile.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                _bg.value = bmp.asImageBitmap()
                setBgZoom(1f); setBgX(0f); setBgY(0f)
            }.onFailure { toast.emit("Could not load that image") }
        }
    }
    fun clearBackground() { bgFile.delete(); _bg.value = null }

    val exportReady = MutableSharedFlow<Uri>(extraBufferCapacity = 1)
    val toast = MutableSharedFlow<String>(extraBufferCapacity = 4)

    init {
        scanner.onScanStopped = { items ->
            viewModelScope.launch(Dispatchers.IO) {
                c.dao.upsertDevices(items.map {
                    KnownDevice(it.address, it.name, it.rssi, it.lastSeen, it.serviceUuids.joinToString(","))
                })
            }
        }
    }

    fun startScan() = scanner.start()
    fun stopScan() = scanner.stop()

    fun connect(item: ScanItem) {
        c.manualDisconnect = false
        scanner.stop()
        gatt.connect(item.device, item.name)
    }

    fun connectLast() {
        c.manualDisconnect = false
        val t = gatt.target.value ?: return
        scanner.deviceFor(t.address)?.let { gatt.connect(it, t.name) } ?: gatt.reconnect()
    }

    fun exportReport(context: Context) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                val obs = c.dao.since(c.sessionStart)
                val t = gatt.target.value
                val json = ReportBuilder.build(ReportInput(
                    timestampMillis = System.currentTimeMillis(),
                    androidRelease = Build.VERSION.RELEASE, sdkInt = Build.VERSION.SDK_INT,
                    phoneModel = Build.MODEL, watchName = t?.name, watchAddress = t?.address,
                    bondState = gatt.bondStateName(), connectionState = gatt.state.value.name,
                    services = gatt.services.value, observations = obs,
                ))
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val f = File(dir, "strive_diagnostic_$stamp.json")
                f.writeText(json.toString(2))
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            }
            exportReady.emit(uri)
        }
    }

    fun deleteAllData(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            c.dao.clearObservations(); c.dao.clearDevices()
            File(context.cacheDir, "exports").deleteRecursively()
            toast.emit("Diagnostic data deleted")
        }
    }

    class Factory(private val c: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(c) as T
    }
}
