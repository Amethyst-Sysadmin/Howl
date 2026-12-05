package com.example.howl

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
fun SleepTimerButton() {
    var show by remember { mutableStateOf(false) }
    Button(onClick = { show = true }) { Text("Sleep timer") }
    if (show) {
        var status by remember { mutableStateOf(SleepTimer.status()) }
        var minutes by remember { mutableIntStateOf(status.selectedMinutes) }
        LaunchedEffect(Unit) { while (true) { status = SleepTimer.status(); delay(1000) } }
        AlertDialog(onDismissRequest = { show = false }, title = { Text("Sleep timer") },
            text = { Column {
                Text(status.remainingSeconds?.let { "Stops in ${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
                    ?: if (status.expired) "Timer finished" else "Timer off")
                Text("Elapsed time, including pause and mute. Stops the current source without changing power.")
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
