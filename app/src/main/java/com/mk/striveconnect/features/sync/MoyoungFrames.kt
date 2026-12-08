package com.mk.striveconnect.features.sync

import com.mk.striveconnect.core.bluetooth.UuidUtils

/**
 * EXPERIMENTAL / UNVERIFIED on the Wings Strive 300.
 * Source: Gadgetbridge MoYoung support (MoyoungConstants / MoyoungDeviceSupport), AGPL reference.
 *  - Frame (V2): FE EA | size_hi+0x20 | size_lo | command | payload ; size = 5 + payload length
 *  - Phone->watch frames go to FEE2 (write without response, chunked to 20 bytes); replies arrive on FEE3 (notify).
 * Only the command ids in [ALLOWED] can ever be written. No firmware/DFD/shutdown/other commands exist in this app.
 */
object MoyoungFrames {
    val SERVICE = UuidUtils.fromShort(0xFEEA)
    val STEPS_CHAR = UuidUtils.fromShort(0xFEE1)
    val WRITE_CHAR = UuidUtils.fromShort(0xFEE2)
    val NOTIFY_CHAR = UuidUtils.fromShort(0xFEE3)

    object Cmd {
        const val SYNC_TIME = 0x31
        const val SYNC_SLEEP = 0x32
        const val SYNC_PAST = 0x33
        const val SET_TIME_SYSTEM = 0x17
        const val QUERY_TIME_SYSTEM = 0x27
        const val SET_WATCH_FACE = 0x19
        const val QUERY_WATCH_FACE = 0x29
        const val QUERY_SUPPORT_FACE = 0x84
        const val SEND_MESSAGE = 0x41
        const val TRIGGER_SPO2 = 0x6B
        const val TRIGGER_HEART_RATE = 0x6D
        const val FIND_WATCH = 0x61
        const val FIND_PHONE = 0x62          // watch -> phone
        const val PHONE_OPERATION = 0x67     // watch -> phone (music keys)
        const val MUSIC_INFO = 0x44
        const val MUSIC_STATE = 0x7B
        const val SET_ALARM = 0x11
        const val SET_GOAL_STEPS = 0x16
        const val SET_SEDENTARY = 0x1D
        const val SET_MOVE_PERIOD = 0x73
        const val SET_DND = 0x71
        const val SET_QUICK_VIEW = 0x18
        const val SET_QUICK_VIEW_TIME = 0x72
        const val SET_METRIC = 0x1A
        const val WEATHER_TODAY = 0x43
    }

    /** Message types for SEND_MESSAGE (from the Gadgetbridge constants). */
    object MsgType { const val CALL = 0; const val SMS = 1; const val WHATSAPP = 8; const val OTHER = 11 }

    val ALLOWED = setOf(
        Cmd.SYNC_TIME, Cmd.SYNC_SLEEP, Cmd.SYNC_PAST, Cmd.SET_TIME_SYSTEM, Cmd.QUERY_TIME_SYSTEM, Cmd.SET_WATCH_FACE,
        Cmd.QUERY_WATCH_FACE, Cmd.QUERY_SUPPORT_FACE, Cmd.SEND_MESSAGE, Cmd.TRIGGER_SPO2, Cmd.TRIGGER_HEART_RATE,
        Cmd.FIND_WATCH, Cmd.MUSIC_INFO, Cmd.MUSIC_STATE, Cmd.SET_ALARM, Cmd.SET_GOAL_STEPS, Cmd.SET_SEDENTARY,
        Cmd.SET_MOVE_PERIOD, Cmd.SET_DND, Cmd.SET_QUICK_VIEW, Cmd.SET_QUICK_VIEW_TIME, Cmd.SET_METRIC, Cmd.WEATHER_TODAY,
    )
    const val CHUNK = 20
    private const val WATCH_ZONE_OFFSET_SECONDS = 8 * 3600
    private const val MAX_FRAME = 2000

    fun frame(cmd: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val size = 5 + payload.size
        return byteArrayOf(0xFE.toByte(), 0xEA.toByte(), ((size shr 8) + 0x20).toByte(), (size and 0xFF).toByte(), cmd.toByte()) + payload
    }

    /** Local wall-clock time interpreted as GMT+8 (the watch is documented as hardcoded to GMT+8); last byte constant 8. */
    fun timeSync(epochSeconds: Long, phoneOffsetSeconds: Int): ByteArray {
        val ts = (epochSeconds + phoneOffsetSeconds - WATCH_ZONE_OFFSET_SECONDS) and 0xFFFFFFFFL
        return frame(Cmd.SYNC_TIME, byteArrayOf((ts shr 24).toByte(), (ts shr 16).toByte(), (ts shr 8).toByte(), ts.toByte(), 8))
    }

    fun heartRate(start: Boolean) = frame(Cmd.TRIGGER_HEART_RATE, byteArrayOf(if (start) 0 else -1))
    fun spo2(start: Boolean) = frame(Cmd.TRIGGER_SPO2, byteArrayOf(if (start) 0 else -1))
    fun sleepQuery() = frame(Cmd.SYNC_SLEEP)
    fun timeSystemQuery() = frame(Cmd.QUERY_TIME_SYSTEM)
    fun timeSystemSet(value: Int) = frame(Cmd.SET_TIME_SYSTEM, byteArrayOf(value.toByte()))
    fun watchFaceQuery() = frame(Cmd.QUERY_WATCH_FACE)
    fun watchFaceSet(n: Int) = frame(Cmd.SET_WATCH_FACE, byteArrayOf(n.toByte()))
    fun faceSupportQuery() = frame(Cmd.QUERY_SUPPORT_FACE)

    // ---- Settings and controls (layouts from the Gadgetbridge MoYoung constants; untested on this watch) ----
    fun findWatch() = frame(Cmd.FIND_WATCH)
    fun musicState(playing: Boolean) = frame(Cmd.MUSIC_STATE, byteArrayOf(if (playing) 1 else 0))
    /** [artist] false = track title, true = artist name. */
    fun musicInfo(artist: Boolean, text: String) = frame(Cmd.MUSIC_INFO, byteArrayOf(if (artist) 1 else 0) + text.take(32).toByteArray(Charsets.UTF_8))
    fun goalSteps(steps: Int) = frame(Cmd.SET_GOAL_STEPS, byteArrayOf((steps ushr 24).toByte(), (steps ushr 16).toByte(), (steps ushr 8).toByte(), steps.toByte()))
    fun sedentary(on: Boolean) = frame(Cmd.SET_SEDENTARY, byteArrayOf(if (on) 1 else 0))
    fun movePeriod(periodMin: Int, steps: Int, startHour: Int, endHour: Int) =
        frame(Cmd.SET_MOVE_PERIOD, byteArrayOf(periodMin.toByte(), steps.toByte(), startHour.toByte(), endHour.toByte()))
    fun doNotDisturb(sh: Int, sm: Int, eh: Int, em: Int) = frame(Cmd.SET_DND, byteArrayOf(sh.toByte(), sm.toByte(), eh.toByte(), em.toByte()))
    fun quickView(on: Boolean) = frame(Cmd.SET_QUICK_VIEW, byteArrayOf(if (on) 1 else 0))
    fun quickViewTime(sh: Int, sm: Int, eh: Int, em: Int) = frame(Cmd.SET_QUICK_VIEW_TIME, byteArrayOf(sh.toByte(), sm.toByte(), eh.toByte(), em.toByte()))
    fun metric(value: Int) = frame(Cmd.SET_METRIC, byteArrayOf(value.toByte()))

    /** Alarm slot [id]. [days] is a bitmask Mon=1..Sun=64 (127 = every day); 0 = once, on [year]-[month]-[day]. */
    fun alarm(id: Int, enabled: Boolean, hour: Int, minute: Int, days: Int, year: Int = 2026, month: Int = 1, day: Int = 1): ByteArray {
        val once = days == 0
        val repeat = when (days) { 0 -> 0; 127 -> 1; else -> 2 }
        val i = if (once) ((year - 2015) shl 12) + (month shl 8) + day else 0
        return frame(Cmd.SET_ALARM, byteArrayOf(id.toByte(), if (enabled) 1 else 0, repeat.toByte(), hour.toByte(), minute.toByte(),
            (i shr 8).toByte(), i.toByte(), (if (once) 0 else days).toByte()))
    }

    /** Weather today. [weatherId] 0 cloudy,1 foggy,2 overcast,3 rainy,4 snowy,5 sunny,6 sandstorm,7 haze (values above 7 glitch). City: 4 characters. */
    fun weatherToday(weatherId: Int, tempC: Int, city: String): ByteArray {
        val blank = "    ".toByteArray(Charsets.UTF_16BE)
        val name = city.take(4).padEnd(4).toByteArray(Charsets.UTF_16BE)
        return frame(Cmd.WEATHER_TODAY, byteArrayOf(0, weatherId.coerceIn(0, 7).toByte(), tempC.toByte()) + blank + name)
    }

    /** Payload: type byte + "sender:body" (sender max 32 chars with ':' replaced by ';', body max 128 here). */
    fun message(type: Int, sender: String, body: String): ByteArray {
        val text = sender.take(32).replace(':', ';') + ":" + body.take(128)
        return frame(Cmd.SEND_MESSAGE, byteArrayOf(type.toByte()) + text.toByteArray(Charsets.UTF_8))
    }

    /** The only frames this app may write: well-formed frames whose command is in [ALLOWED]. */
    fun isAllowedWrite(f: ByteArray): Boolean {
        if (f.size < 5 || f.size > MAX_FRAME) return false
        if (f[0] != 0xFE.toByte() || f[1] != 0xEA.toByte()) return false
        val size = ((f[2].toInt() and 0xFF) - 0x20 shl 8) or (f[3].toInt() and 0xFF)
        return size == f.size && (f[4].toInt() and 0xFF) in ALLOWED
    }

    fun chunks(f: ByteArray): List<ByteArray> = f.toList().chunked(CHUNK).map { it.toByteArray() }
}

data class Reply(val cmd: Int, val payload: ByteArray)

/** Reassembles watch->phone frames that may arrive split across several notifications. */
class FrameAssembler {
    private var buf = ByteArray(0)

    fun feed(chunk: ByteArray): List<Reply> {
        buf += chunk
        val out = ArrayList<Reply>()
        while (true) {
            val start = (0 until buf.size - 1).firstOrNull { buf[it] == 0xFE.toByte() && buf[it + 1] == 0xEA.toByte() }
            if (start == null) { buf = ByteArray(0); break }
            if (start > 0) buf = buf.copyOfRange(start, buf.size)
            if (buf.size < 5) break
            val size = ((buf[2].toInt() and 0xFF) - 0x20 shl 8) or (buf[3].toInt() and 0xFF)
            if (size < 5 || size > 4000) { buf = buf.copyOfRange(2, buf.size); continue }
            if (buf.size < size) break
            out += Reply(buf[4].toInt() and 0xFF, buf.copyOfRange(5, size))
            buf = buf.copyOfRange(size, buf.size)
        }
        return out
    }
}
