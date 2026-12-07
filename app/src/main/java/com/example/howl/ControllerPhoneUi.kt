package com.example.howl

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import dev.control.contract.DisplayMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun SleepTimerButton(modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    var buttonStatus by remember { mutableStateOf(SleepTimer.status()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { buttonStatus = SleepTimer.status(); delay(1000) }
        }
    }
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text("Sleep timer") } }, state = rememberTooltipState()) {
        FilledTonalIconButton(onClick = { show = true }, modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 50.dp)
            .semantics { contentDescription = "Sleep timer"
                stateDescription = buttonStatus.remainingSeconds?.let {
                    "${if (buttonStatus.fading) "Fading, " else ""}$it seconds remaining"
                } ?: "Off" }, colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (buttonStatus.remainingSeconds != null) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (buttonStatus.remainingSeconds != null) MaterialTheme.colorScheme.onTertiary
                        else MaterialTheme.colorScheme.onSecondaryContainer)) {
            Icon(painterResource(R.drawable.sleep_fade), contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
    if (show) {
        var status by remember { mutableStateOf(SleepTimer.status()) }
        var minutes by remember { mutableIntStateOf(status.selectedMinutes) }
        LaunchedEffect(Unit) { while (true) { status = SleepTimer.status(); delay(1000) } }
        AlertDialog(onDismissRequest = { show = false }, title = { Text("Sleep timer") },
            text = { Column {
                Text(status.remainingSeconds?.let { "${if (status.fading) "Fading; stops in" else "Stops in"} ${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
                    ?: if (status.expired) "Timer finished" else "Stop in:")
                Text("Fades output over the final 10 seconds, then stops. Time includes pause and mute; power settings stay unchanged. Changing or cancelling a fading timer stops playback first.")
                Row { listOf(15, 30, 60).forEach { value ->
                    TextButton(onClick = { minutes = value }) { Text("$value min") }
                } }
                SliderWithLabel(label = "Duration (minutes)", value = minutes.toFloat(),
                    onValueChange = { minutes = it.toInt() }, onValueChangeFinished = {},
                    valueRange = 1f..300f, steps = 298, valueDisplay = { it.toInt().toString() })
            } }, confirmButton = { TextButton(onClick = { SleepTimer.set(minutes); show = false }) {
                Text(if (status.remainingSeconds == null) "Start timer" else "Replace timer")
            } }, dismissButton = { TextButton(onClick = { SleepTimer.set(0); show = false }) { Text("Cancel timer") } })
    }
}

@Composable
fun WatchDisplayButton() {
    var show by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(WatchDisplay.status()) }
    LaunchedEffect(Unit) { while (true) { status = WatchDisplay.status(); delay(500) } }
    val label = when (status.mode) {
        DisplayMode.DISCREET, DisplayMode.TEMPORARY -> "Discreet"
        DisplayMode.ALWAYS -> "Always Show 🔒"
    }
    Text("Watch activity display", style = MaterialTheme.typography.titleSmall)
    Button(onClick = { show = true }) {
        Text(label, color = if (status.mode == DisplayMode.DISCREET) MaterialTheme.colorScheme.onPrimary else Color(0xFFFF8A80),
            textDecoration = if (status.mode == DisplayMode.TEMPORARY) TextDecoration.LineThrough else TextDecoration.None)
    }
    Text("Controls app, activity and file names on the watch. Temporary display ends when you leave the watch page.",
        style = MaterialTheme.typography.bodySmall)
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text("Watch activity display") },
        text = { Column {
            DisplayMode.entries.forEach { mode ->
                TextButton(enabled = mode != DisplayMode.TEMPORARY || status.temporaryAvailable,
                    onClick = { WatchDisplay.set(mode); status = WatchDisplay.status(); show = false }) {
                    Text(when (mode) {
                        DisplayMode.DISCREET -> "Discreet"
                        DisplayMode.TEMPORARY -> "Discreet — show temporarily"
                        DisplayMode.ALWAYS -> "Always Show 🔒"
                    }, color = if (mode == DisplayMode.DISCREET) MaterialTheme.colorScheme.onSurface else Color(0xFFFF8A80),
                        textDecoration = if (mode == DisplayMode.TEMPORARY) TextDecoration.LineThrough else TextDecoration.None)
                }
            }
            if (!status.temporaryAvailable) Text("Open Control on the connected watch to show names temporarily.")
        } }, confirmButton = { TextButton(onClick = { show = false }) { Text("Done") } })
}

@Composable
fun RecentFilesButton() {
    var show by remember { mutableStateOf(false) }
    Button(onClick = { show = true }) { Text("Recent files") }
    if (show) {
        val revision by RecentFiles.changes.collectAsStateWithLifecycle()
        val entries = remember(revision) { RecentFiles.entries() }
        var message by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { show = false }, title = { Text("Recent files") },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(message)
                if (entries.isEmpty()) Text("Open a file on the phone to add it here and on the watch.")
                entries.forEach { file ->
                    Text("File ${file.number}: ${file.name}")
                    Row {
                        TextButton(onClick = { if (RecentFiles.load(file.id)) show = false
                            else message = "Access unavailable. Open this file again using the file picker." }) { Text("Load stopped") }
                        TextButton(onClick = { RecentFiles.forget(file.id) }) { Text("Forget") }
                    }
                }
            } }, confirmButton = { TextButton(onClick = { show = false }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { RecentFiles.clear() }) { Text("Clear history") } })
    }
}
