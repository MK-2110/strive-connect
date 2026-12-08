package com.mk.striveconnect.features.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mk.striveconnect.app.MainViewModel
import com.mk.striveconnect.core.bluetooth.ConnState
import com.mk.striveconnect.ui.AppCard
import com.mk.striveconnect.ui.Kind
import com.mk.striveconnect.ui.PrimaryButton
import com.mk.striveconnect.ui.ScreenColumn
import com.mk.striveconnect.ui.ScreenHeader
import com.mk.striveconnect.ui.SecondaryButton
import com.mk.striveconnect.ui.SelectChip

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, step: Int, fmt: (Int) -> String = { it.toString() }, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        SecondaryButton("-", { onChange((value - step).coerceAtLeast(min)) })
        Text(fmt(value), Modifier.padding(horizontal = 12.dp), fontWeight = FontWeight.Bold)
        SecondaryButton("+", { onChange((value + step).coerceAtMost(max)) })
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}

private fun hhmm(m: Int) = "%02d:%02d".format(m / 60, m % 60)

@Composable
fun ControlsScreen(vm: MainViewModel) {
    val state by vm.displayState.collectAsStateWithLifecycle()
    val ready = state == ConnState.READY
    var goal by remember { mutableIntStateOf(8000) }
    var alarmMin by remember { mutableIntStateOf(7 * 60) }
    var alarmDays by remember { mutableIntStateOf(127) }
    var alarmOn by remember { mutableStateOf(true) }
    var sitting by remember { mutableStateOf(false) }
    var period by remember { mutableIntStateOf(60) }
    var dndOn by remember { mutableStateOf(false) }
    var dndStart by remember { mutableIntStateOf(22 * 60) }
    var dndEnd by remember { mutableIntStateOf(7 * 60) }
    var wake by remember { mutableStateOf(true) }
    var imperial by remember { mutableStateOf(false) }
    var weather by remember { mutableIntStateOf(5) }
    var temp by remember { mutableIntStateOf(30) }
    val weatherNames = listOf("Cloudy", "Foggy", "Overcast", "Rainy", "Snowy", "Sunny", "Sandstorm", "Haze")

    ScreenColumn {
        ScreenHeader("Watch controls", "Untested" to Kind.WARN)
        Text(if (ready) "Each button sends one setting to the watch. Check the watch after each." else "Connect to the watch first (Scan tab).", color = MaterialTheme.colorScheme.onSurfaceVariant)

        AppCard {
            Text("Find my watch", fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Make watch buzz", { vm.findWatch() }, Modifier.weight(1f), enabled = ready)
                SecondaryButton("Stop phone ringing", { vm.stopRinging() }, Modifier.weight(1f))
            }
            Text("Pressing find on the watch makes this phone ring.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppCard {
            Text("Music", fontWeight = FontWeight.SemiBold)
            Text("The watch's music buttons control playback on this phone while the app is connected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Show playing", { vm.musicPlaying(true, "Strive Connect") }, Modifier.weight(1f), enabled = ready)
                SecondaryButton("Show paused", { vm.musicPlaying(false, null) }, Modifier.weight(1f), enabled = ready)
            }
        }
        AppCard {
            Text("Alarm 1", fontWeight = FontWeight.SemiBold)
            Stepper("Time", alarmMin, 0, 23 * 60 + 59, 5, ::hhmm) { alarmMin = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("Once", alarmDays == 0, { alarmDays = 0 }, Modifier.weight(1f))
                SelectChip("Every day", alarmDays == 127, { alarmDays = 127 }, Modifier.weight(1f))
                SelectChip("Weekdays", alarmDays == 31, { alarmDays = 31 }, Modifier.weight(1f))
            }
            SwitchRow("Alarm on", "Turn off to cancel it", alarmOn) { alarmOn = it }
            PrimaryButton("Set alarm on watch", { vm.setAlarm(0, alarmOn, alarmMin / 60, alarmMin % 60, alarmDays) }, Modifier.fillMaxWidth(), enabled = ready)
        }
        AppCard {
            Text("Daily step goal", fontWeight = FontWeight.SemiBold)
            Stepper("Steps", goal, 1000, 50000, 500) { goal = it }
            PrimaryButton("Set goal on watch", { vm.setGoalSteps(goal) }, Modifier.fillMaxWidth(), enabled = ready)
        }
        AppCard {
            Text("Sitting reminder", fontWeight = FontWeight.SemiBold)
            SwitchRow("Remind me to move", "Buzzes if you sit too long", sitting) { sitting = it }
            Stepper("Every (min)", period, 30, 180, 15) { period = it }
            PrimaryButton("Apply", { vm.setSedentary(sitting); if (sitting) vm.setMovePeriod(period, 50, 9, 21) }, Modifier.fillMaxWidth(), enabled = ready)
        }
        AppCard {
            Text("Do not disturb", fontWeight = FontWeight.SemiBold)
            Stepper("From", dndStart, 0, 23 * 60 + 30, 30, ::hhmm) { dndStart = it }
            Stepper("To", dndEnd, 0, 23 * 60 + 30, 30, ::hhmm) { dndEnd = it }
            PrimaryButton("Set quiet hours", { vm.setDnd(dndStart / 60, dndStart % 60, dndEnd / 60, dndEnd % 60) }, Modifier.fillMaxWidth(), enabled = ready)
        }
        AppCard {
            Text("Raise to wake", fontWeight = FontWeight.SemiBold)
            SwitchRow("Light up when I lift my wrist", "From 00:00 to 23:59", wake) { wake = it }
            PrimaryButton("Apply", { vm.setQuickView(wake, 0, 0, 23, 59) }, Modifier.fillMaxWidth(), enabled = ready)
        }
        AppCard {
            Text("Units", fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectChip("Metric", !imperial, { imperial = false }, Modifier.weight(1f))
                SelectChip("Imperial", imperial, { imperial = true }, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Send", { vm.setImperial(imperial) }, Modifier.weight(1f), enabled = ready)
                SecondaryButton("Shows opposite? Swap", { vm.flipMetricMapping() }, Modifier.weight(1f))
            }
        }
        AppCard {
            Text("Weather (entered by you)", fontWeight = FontWeight.SemiBold)
            Text("No weather service is used, so nothing about your location leaves the phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Stepper("Condition", weather, 0, 7, 1, { weatherNames[it] }) { weather = it }
            Stepper("Temperature (C)", temp, -20, 50, 1) { temp = it }
            PrimaryButton("Send weather", { vm.setWeather(weather, temp, "") }, Modifier.fillMaxWidth(), enabled = ready)
        }
    }
}
