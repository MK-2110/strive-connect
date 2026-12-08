package com.mk.striveconnect

import com.mk.striveconnect.core.bluetooth.CharacteristicInfo
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.core.bluetooth.DescriptorInfo
import com.mk.striveconnect.core.bluetooth.GattProps
import com.mk.striveconnect.core.bluetooth.MatchHint
import com.mk.striveconnect.core.bluetooth.ServiceInfo
import com.mk.striveconnect.core.bluetooth.UuidKind
import com.mk.striveconnect.core.bluetooth.UuidUtils
import com.mk.striveconnect.core.bluetooth.WatchHint
import com.mk.striveconnect.core.database.Observation
import com.mk.striveconnect.features.diagnostics.ReportBuilder
import com.mk.striveconnect.features.diagnostics.ReportInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UuidTests {
    @Test fun parsesShortForms() {
        assertEquals("0000180f-0000-1000-8000-00805f9b34fb", UuidUtils.parse("180F").toString())
        assertEquals("0000180f-0000-1000-8000-00805f9b34fb", UuidUtils.parse("0x180f").toString())
        assertNull(UuidUtils.parse("zzzz"))
        assertNull(UuidUtils.parse("12345"))
    }
    @Test fun shortFormAndKind() {
        val b = UuidUtils.parse("180F")!!
        assertEquals("180F", UuidUtils.shortForm(b))
        assertEquals(UuidKind.BLUETOOTH_BASE, UuidUtils.kind(b))
        assertEquals("Battery", UuidUtils.serviceName(b))
        val custom = UuidUtils.parse("6e400001-b5a3-f393-e0a9-e50e24dcca9e")!!
        assertNull(UuidUtils.shortForm(custom))
        assertEquals(UuidKind.CUSTOM_128, UuidUtils.kind(custom))
        assertNull(UuidUtils.serviceName(custom))
    }
}

class GattPropsTests {
    @Test fun interpretsFlags() {
        val p = GattProps.READ or GattProps.NOTIFY
        assertTrue(GattProps.canRead(p)); assertTrue(GattProps.canNotify(p))
        assertFalse(GattProps.canWrite(p)); assertFalse(GattProps.canIndicate(p))
        assertEquals(listOf("READ", "NOTIFY"), GattProps.describe(p))
        assertEquals(listOf("WRITE_NO_RESPONSE", "WRITE"), GattProps.describe(0x0C))
    }
}

class StateTests {
    @Test fun connectionStateRules() {
        assertTrue(ConnState.DISCONNECTED.canStartConnection)
        assertTrue(ConnState.ERROR.canStartConnection)
        assertFalse(ConnState.CONNECTING.canStartConnection)
        assertTrue(ConnState.READY.canOperate)
        assertFalse(ConnState.DISCOVERING_SERVICES.canOperate)
        assertTrue(ConnState.DISCONNECTING.isBusy)
    }
    @Test fun watchHintMatching() {
        assertEquals(MatchHint.ADDRESS, WatchHint.match("AA:BB:CC:DD:EE:3C", null, "AA:BB:CC:DD:EE"))
        assertEquals(MatchHint.ADDRESS, WatchHint.match("3C:AA:BB:CC:DD:EE", null, "AA:BB:CC:DD:EE"))
        assertEquals(MatchHint.NAME, WatchHint.match("11:22:33:44:55:66", "Strive 300"))
        assertEquals(MatchHint.NONE, WatchHint.match("11:22:33:44:55:66", null))
    }
}

class FrameTests {
    @Test fun matchesPublishedExample() {
        // Example from Gadgetbridge notes: fe ea 20 0a 31 68 a3 10 03 08
        val f = com.mk.striveconnect.features.sync.MoyoungFrames.timeSync(
            0x68A31003L, 8 * 3600)
        assertEquals("FE EA 20 0A 31 68 A3 10 03 08", f.joinToString(" ") { "%02X".format(it) })
        assertTrue(com.mk.striveconnect.features.sync.MoyoungFrames.isAllowedWrite(f))
    }
    @Test fun indiaWallClockAsGmt8() {
        // IST (+5:30): ts = utc - 2.5h ; tz byte stays 8
        val f = com.mk.striveconnect.features.sync.MoyoungFrames.timeSync(1_000_000_000L, 19800)
        val ts = ((f[5].toLong() and 0xFF) shl 24) or ((f[6].toLong() and 0xFF) shl 16) or ((f[7].toLong() and 0xFF) shl 8) or (f[8].toLong() and 0xFF)
        assertEquals(1_000_000_000L - 9000, ts)
        assertEquals(8, f[9].toInt())
    }
    @Test fun assemblesSplitReplies() {
        val a = com.mk.striveconnect.features.sync.FrameAssembler()
        val f = com.mk.striveconnect.features.sync.MoyoungFrames.frame(0x6D, byteArrayOf(72))
        assertEquals(0, a.feed(f.copyOfRange(0, 3)).size)
        val r = a.feed(f.copyOfRange(3, f.size))
        assertEquals(1, r.size); assertEquals(0x6D, r[0].cmd); assertEquals(72, r[0].payload[0].toInt())
    }
    @Test fun messageFrameIsAllowedAndChunked() {
        val m = com.mk.striveconnect.features.sync.MoyoungFrames.message(11, "A:B", "hi")
        assertTrue(com.mk.striveconnect.features.sync.MoyoungFrames.isAllowedWrite(m))
        assertTrue(com.mk.striveconnect.features.sync.MoyoungFrames.chunks(m).all { it.size <= 20 })
        assertEquals(m.size, com.mk.striveconnect.features.sync.MoyoungFrames.chunks(m).sumOf { it.size })
    }
    @Test fun rejectsOtherCommands() {
        val other = com.mk.striveconnect.features.sync.MoyoungFrames.frame(0x51, byteArrayOf(1)) // 0x51 = shutdown, never allowed
        assertFalse(com.mk.striveconnect.features.sync.MoyoungFrames.isAllowedWrite(other))
        assertFalse(com.mk.striveconnect.features.sync.MoyoungFrames.isAllowedWrite(byteArrayOf(1, 2, 3)))
    }
}

class TimeFormatTests {
    private val t = java.time.ZonedDateTime.of(2026, 11, 6, 12, 57, 0, 0, java.time.ZoneId.of("Asia/Kolkata"))
    @Test fun formats() {
        assertEquals("12:57", com.mk.striveconnect.features.watch.TimeFormats.time(t, true))
        assertEquals("12:57 PM", com.mk.striveconnect.features.watch.TimeFormats.time(t, false))
        assertEquals("6 Nov 2026", com.mk.striveconnect.features.watch.TimeFormats.date(t, 0))
        assertEquals("06/11/2026", com.mk.striveconnect.features.watch.TimeFormats.date(t, 1))
        assertEquals("2026-11-06", com.mk.striveconnect.features.watch.TimeFormats.date(t, 2))
    }
}

class ControlFrameTests {
    private val mf = com.mk.striveconnect.features.sync.MoyoungFrames
    private fun h(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
    @Test fun goalStepsBigEndian() = assertEquals("FE EA 20 09 16 00 00 1F 40", h(mf.goalSteps(8000)))
    @Test fun findWatchIsEmptyFrame() = assertEquals("FE EA 20 05 61", h(mf.findWatch()))
    @Test fun dndLayout() = assertEquals("FE EA 20 09 71 16 00 07 00", h(mf.doNotDisturb(22, 0, 7, 0)))
    @Test fun everydayAlarm() = assertEquals("FE EA 20 0D 11 00 01 01 07 1E 00 00 7F", h(mf.alarm(0, true, 7, 30, 127)))
    @Test fun allNewFramesAreAllowed() {
        listOf(mf.findWatch(), mf.goalSteps(1), mf.sedentary(true), mf.quickView(true), mf.metric(0),
            mf.weatherToday(5, 30, "")).forEach { assertTrue(mf.isAllowedWrite(it)) }
    }
}

class ReportTests {
    @Test fun buildsReport() {
        val svc = UuidUtils.parse("180F")!!
        val chr = UuidUtils.parse("2A19")!!
        val services = listOf(ServiceInfo(svc, true, listOf(
            CharacteristicInfo("k", svc, chr, GattProps.READ or GattProps.NOTIFY,
                listOf(DescriptorInfo("k|d", UuidUtils.CCCD))))))
        val obs = listOf(
            Observation(1, 1000, svc.toString(), chr.toString(), "CHAR_READ", "55", 1, 0, true),
            Observation(2, 2000, svc.toString(), chr.toString(), "CHAR_READ", "", 0, 5, false, "auth"),
            Observation(3, 3000, svc.toString(), UuidUtils.parse("2A25")!!.toString(), "CHAR_READ", "AA BB", 2, 0, true),
        )
        val j = ReportBuilder.build(ReportInput(5000, "15", 35, "Phone", "W", "AA:BB", "NONE", "READY", services, obs))
        assertEquals(1, j.getJSONArray("services").length())
        val ch = j.getJSONArray("services").getJSONObject(0).getJSONArray("characteristics").getJSONObject(0)
        assertEquals(18, ch.getInt("propertiesRaw"))
        assertTrue(ch.getJSONArray("descriptors").getJSONObject(0).getBoolean("isCccd"))
        assertEquals(3, j.getJSONArray("readResults").length())
        assertEquals(1, j.getJSONArray("gattErrors").length())
        assertEquals("<redacted>", j.getJSONArray("readResults").getJSONObject(2).getString("payloadHex"))
    }
}
