package com.mk.striveconnect.features.watch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

enum class WatchFace(val label: String) { ANALOG("Analog"), DIGITAL("Digital"), MINIMAL("Minimal") }

/** Phone-side formatting for time/date previews. */
object TimeFormats {
    val DATE_LABELS = listOf("6 Nov 2026", "06/11/2026", "2026-11-06")
    private val patterns = listOf("d MMM yyyy", "dd/MM/yyyy", "yyyy-MM-dd")

    fun time(t: ZonedDateTime, hour24: Boolean): String =
        if (hour24) "%02d:%02d".format(t.hour, t.minute)
        else "%d:%02d %s".format(if (t.hour % 12 == 0) 12 else t.hour % 12, t.minute, if (t.hour < 12) "AM" else "PM")

    fun date(t: ZonedDateTime, fmt: Int): String =
        t.format(DateTimeFormatter.ofPattern(patterns.getOrElse(fmt) { patterns[2] }, Locale.ENGLISH))

    fun dayName(t: ZonedDateTime): String = t.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))
}

/** Preview drawn on the phone. Applying a face to the watch is NOT implemented/verified. */
@Composable
fun WatchPreview(
    face: WatchFace, accent: Color, nowMillis: Long, hour24: Boolean, dateFmt: Int, modifier: Modifier = Modifier,
    background: ImageBitmap? = null, zoom: Float = 1f, offX: Float = 0f, offY: Float = 0f, textPos: Int = 1,
) {
    val t = remember(nowMillis / 1000) { ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneId.systemDefault()) }
    BoxWithConstraints(modifier.aspectRatio(190f / 224f), contentAlignment = Alignment.Center) {
        val sc = maxWidth.value / 190f
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 190f
            val band = Color(0xFF22304D)
            drawRoundRect(band, Offset(50 * s, 0f), Size(90 * s, 34 * s), CornerRadius(10 * s))
            drawRoundRect(band, Offset(50 * s, 190 * s), Size(90 * s, 34 * s), CornerRadius(10 * s))
            drawRoundRect(Color(0xFF05080F), Offset(8 * s, 20 * s), Size(174 * s, 184 * s), CornerRadius(46 * s))
            if (background != null) {
                val path = Path().apply { addRoundRect(RoundRect(8 * s, 20 * s, 182 * s, 204 * s, CornerRadius(46 * s))) }
                clipPath(path) {
                    val tw = 174 * s; val th = 184 * s
                    val cover = maxOf(tw / background.width, th / background.height) * zoom
                    val dw = background.width * cover; val dh = background.height * cover
                    val dx = 8 * s + (tw - dw) / 2 + offX * (dw - tw) / 2
                    val dy = 20 * s + (th - dh) / 2 + offY * (dh - th) / 2
                    drawImage(background, dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()), dstSize = IntSize(dw.roundToInt(), dh.roundToInt()))
                }
            }
            drawRoundRect(Color(0xFF9DB0D0), Offset(8 * s, 20 * s), Size(174 * s, 184 * s), CornerRadius(46 * s), style = Stroke(4 * s))
            if (face == WatchFace.ANALOG) {
                val c = Offset(95 * s, 112 * s)
                fun tick(x1: Float, y1: Float, x2: Float, y2: Float) =
                    drawLine(accent, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), 4 * s, StrokeCap.Round)
                tick(95f, 38f, 95f, 48f); tick(95f, 176f, 95f, 186f); tick(26f, 112f, 36f, 112f); tick(154f, 112f, 164f, 112f)
                val minA = Math.toRadians((t.minute * 6 + t.second * 0.1).toDouble())
                val hourA = Math.toRadians(((t.hour % 12) * 30 + t.minute * 0.5).toDouble())
                fun hand(a: Double, len: Float, w: Float) = drawLine(
                    Color.White, c, Offset(c.x + (len * s * sin(a)).toFloat(), c.y - (len * s * cos(a)).toFloat()), w * s, StrokeCap.Round)
                hand(hourA, 32f, 6f); hand(minA, 50f, 4f)
                drawCircle(accent, 6 * s, c)
            }
        }
        val tAlign = when (textPos) { 0 -> Alignment.TopCenter; 2 -> Alignment.BottomCenter; else -> Alignment.Center }
        val tPadTop = if (textPos == 0) (46 * sc).dp else 0.dp
        val tPadBottom = if (textPos == 2) (46 * sc).dp else 0.dp
        when (face) {
            WatchFace.ANALOG -> Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = (46 * sc).dp)
                    .background(Color.Black).border(1.dp, accent).padding(horizontal = (6 * sc).dp, vertical = (2 * sc).dp),
            ) { Text(TimeFormats.date(t, 2), color = accent, fontSize = (13 * sc).sp, fontWeight = FontWeight.SemiBold) }
            WatchFace.DIGITAL -> Column(Modifier.align(tAlign).padding(top = tPadTop, bottom = tPadBottom), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(TimeFormats.time(t, hour24), color = Color.White, fontSize = (if (hour24) 54 else 38).times(sc).sp, fontWeight = FontWeight.Bold)
                Text(TimeFormats.date(t, dateFmt).uppercase(), color = accent, fontSize = (14 * sc).sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.padding(top = (10 * sc).dp).width((86 * sc).dp).height((8 * sc).dp).background(Color(0xFF22304D), RoundedCornerShape(50))) {
                    Box(Modifier.width((60 * sc).dp).height((8 * sc).dp).background(accent, RoundedCornerShape(50)))
                }
            }
            WatchFace.MINIMAL -> Column(Modifier.align(tAlign).padding(top = tPadTop, bottom = tPadBottom), horizontalAlignment = Alignment.CenterHorizontally) {
                val h = if (hour24) "%02d".format(t.hour) else (if (t.hour % 12 == 0) 12 else t.hour % 12).toString()
                Text(h, color = Color.White, fontSize = (68 * sc).sp, fontWeight = FontWeight.Medium)
                Text("%02d".format(t.minute), color = accent, fontSize = (68 * sc).sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
