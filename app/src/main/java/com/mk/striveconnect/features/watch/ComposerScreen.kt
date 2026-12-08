package com.mk.striveconnect.features.watch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.SectionLabel
import com.mk.striveconnect.ui.SelectChip
import com.mk.striveconnect.ui.rememberNow

@Composable
fun ComposerScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val face by vm.face.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val hour24 by vm.hour24.collectAsStateWithLifecycle()
    val dateFmt by vm.dateFmt.collectAsStateWithLifecycle()
    val bg by vm.background.collectAsStateWithLifecycle()
    val zoom by vm.bgZoom.collectAsStateWithLifecycle()
    val offX by vm.bgX.collectAsStateWithLifecycle()
    val offY by vm.bgY.collectAsStateWithLifecycle()
    val textPos by vm.textPos.collectAsStateWithLifecycle()
    val now = rememberNow()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.setBackground(ctx, it) } }

    ScreenColumn {
        ScreenHeader("Design with your photo", "Phone preview" to Kind.WARN)
        AppCard {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                WatchPreview(face, Color(accent), now, hour24, dateFmt, Modifier.width(220.dp), bg, zoom, offX, offY, textPos)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(if (bg == null) "Choose photo" else "Change photo",
                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f))
            if (bg != null) SecondaryButton("Remove", { vm.clearBackground() }, Modifier.weight(1f))
        }
        if (bg != null) AppCard {
            SectionLabel("Position the photo")
            Text("Zoom", style = MaterialTheme.typography.bodySmall)
            Slider(zoom, { vm.setBgZoom(it) }, valueRange = 1f..3f)
            Text("Left / right", style = MaterialTheme.typography.bodySmall)
            Slider(offX, { vm.setBgX(it) }, valueRange = -1f..1f)
            Text("Up / down", style = MaterialTheme.typography.bodySmall)
            Slider(offY, { vm.setBgY(it) }, valueRange = -1f..1f)
        }
        SectionLabel("Clock style")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WatchFace.entries.forEach { f -> SelectChip(f.label, face == f, { vm.setFace(f) }, Modifier.weight(1f)) }
        }
        SectionLabel("Clock position")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Top", "Middle", "Bottom").forEachIndexed { i, l -> SelectChip(l, textPos == i, { vm.setTextPos(i) }, Modifier.weight(1f)) }
        }
        SectionLabel("Colour")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ACCENTS.forEach { (name, argb) ->
                Box(
                    Modifier.size(48.dp).background(Color(argb), CircleShape)
                        .border(3.dp, if (accent == argb.toInt()) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        .clickable(role = Role.RadioButton) { vm.setAccent(argb.toInt()) }.semantics { contentDescription = name },
                )
            }
        }
        SectionLabel("Time and date format")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SelectChip("24-hour", hour24, { vm.setHour24(true) }, Modifier.weight(1f))
            SelectChip("12-hour", !hour24, { vm.setHour24(false) }, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeFormats.DATE_LABELS.forEachIndexed { i, l -> SelectChip(l, dateFmt == i, { vm.setDateFmt(i) }, Modifier.weight(1f)) }
        }
        AppCard {
            Text("Sending this design to the watch is not built yet", style = MaterialTheme.typography.titleSmall)
            Text("The photo stays on your phone. The watch background upload needs the exact image format the watch expects (resolution and encoding), which is not confirmed yet. Next step.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
