package com.mk.striveconnect.features.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.mk.striveconnect.ui.SectionLabel
import com.mk.striveconnect.ui.SelectChip
import com.mk.striveconnect.ui.rememberNow

internal val ACCENTS = listOf("Cyan" to 0xFF22D3EE, "Amber" to 0xFFFBBF24, "Violet" to 0xFFA78BFA, "Green" to 0xFF4ADE80, "Pink" to 0xFFF472B6)

@Composable
fun WatchFacesScreen(vm: MainViewModel, openComposer: () -> Unit = {}) {
    val face by vm.face.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val hour24 by vm.hour24.collectAsStateWithLifecycle()
    val dateFmt by vm.dateFmt.collectAsStateWithLifecycle()
    val now = rememberNow()

    ScreenColumn {
        ScreenHeader("Watch faces", "Preview only" to Kind.WARN)
        AppCard {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                WatchPreview(face, Color(accent), now, hour24, dateFmt, Modifier.width(200.dp))
            }
            Text("Phone-side preview. Applying a face to the watch is not verified.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PrimaryButton("Design with your photo", openComposer, Modifier.fillMaxWidth())
        SectionLabel("Style")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WatchFace.entries.forEach { f -> SelectChip(f.label, face == f, { vm.setFace(f) }, Modifier.weight(1f)) }
        }
        SectionLabel("Accent colour")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ACCENTS.forEach { (name, argb) ->
                Box(
                    Modifier.size(48.dp).background(Color(argb), CircleShape)
                        .border(3.dp, if (accent == argb.toInt()) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        .clickable(role = Role.RadioButton) { vm.setAccent(argb.toInt()) }
                        .semantics { contentDescription = name },
                )
            }
        }
        val state by vm.displayState.collectAsStateWithLifecycle()
        val current by vm.watchFaceNumber.collectAsStateWithLifecycle()
        val ready = state == com.mk.striveconnect.core.bluetooth.ConnState.READY
        AppCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Watch's built-in faces", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                com.mk.striveconnect.ui.StatusChip("Experimental", Kind.WARN)
            }
            Text("Current face on watch: ${current ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..5).forEach { n -> SelectChip("$n", current == n, { vm.setWatchFace(n) }, Modifier.weight(1f)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.mk.striveconnect.ui.SecondaryButton("Read current", { vm.queryWatchFace() }, Modifier.weight(1f), enabled = ready)
                com.mk.striveconnect.ui.SecondaryButton("Ask what's supported", { vm.queryFaceSupport() }, Modifier.weight(1f), enabled = ready)
            }
            Text("Tapping a number asks the watch to show that built-in face (numbering from the documented protocol). The watch ignores numbers it doesn't have. Custom face upload is NOT included: a failed upload could break the watch.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
