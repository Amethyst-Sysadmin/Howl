package dev.control.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.*
import dev.control.contract.*
import kotlinx.coroutines.launch
import java.util.Locale

typealias PageAction = (Command, String, String, Boolean?, Int, Int, Int) -> Unit

@Composable
fun ControllerPages(state: WatchUiState, adjust: (Int, Int) -> Unit, link: () -> Unit,
                    mute: () -> Unit, playback: () -> Unit, stop: () -> Unit,
                    pageChanged: (Int) -> Unit, catalog: (String, Int) -> Unit, action: PageAction) {
    val pager = rememberPagerState(pageCount = { 5 })
    val scope = rememberCoroutineScope()
    val labels = listOf("Power", "Activity", "Sleep timer", "Player", "Generator")
    LaunchedEffect(state.entry) { pager.scrollToPage(0) }
    LaunchedEffect(pager.settledPage) { pageChanged(pager.settledPage) }
    val canAct = state.fresh && !state.pending
    val status = state.status
    fun send(command: Command, target: String = "", item: String = "", value: Boolean? = null,
             channel: Int = 0, direction: Int = 0, minutes: Int = 0) =
        action(command, target, item, value, channel, direction, minutes)
    Column(Modifier.fillMaxSize().background(Color.Black).padding(top = 16.dp, bottom = 16.dp)
        .testTag("pages").semantics {
            customActions = listOf(
                CustomAccessibilityAction("Next page") {
                    scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(4)) }; true
                }, CustomAccessibilityAction("Previous page") {
                    scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }; true
                })
        }, horizontalAlignment = Alignment.CenterHorizontally) {
        val ordinary = state.fresh && !state.pending && state.message in listOf("Connected", "Confirmed")
        val heading = when {
            !ordinary -> state.message
            pager.currentPage == 0 && status?.autoIncrease == true -> "Auto increase on"
            pager.currentPage == 0 && status?.appName != null -> "${status.appName}  1/5"
            else -> "${labels[pager.currentPage]}  ${pager.currentPage + 1}/5"
        }
        Text(heading, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 96.dp).semantics {
                contentDescription = "${labels[pager.currentPage]}, page ${pager.currentPage + 1} of 5. ${state.message}" +
                    if (status?.autoIncrease == true) ". Auto increase on" else ""
            },
            color = if (state.fresh) Color(0xFF7DE4D4) else Color(0xFFFFC476))
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
            if (page == 0) ControlScreen(state, adjust, link, mute, playback, embedded = true)
            else PageBody(page) {
                val feature = listOf("", Features.ACTIVITIES, Features.TIMER, Features.FILES, Features.GENERATOR)[page]
                if (feature !in status?.capabilities.orEmpty()) {
                    Text("Update phone app for this page", fontSize = 12.sp)
                } else when (page) {
                    1 -> {
                        val items = state.catalogs["activities"]?.items.orEmpty()
                        val selected = items.find { it.id == status?.activityId }
                        Text(selected?.let { it.name ?: it.alias } ?: "Activity", fontSize = 12.sp)
                        PageButton(sourceLabel(status, "activity"), canAct) {
                            send(Command.SOURCE_PLAYBACK, "activity", value = !(status?.source == "activity" && status.playing))
                        }
                        PageButton("Restart activity", canAct) { send(Command.RESTART_ACTIVITY) }
                        CatalogButtons("activities", state, canAct, catalog) { send(Command.SELECT_ACTIVITY, item = it) }
                    }
                    2 -> {
                        val sleep = status?.sleep
                        var minutes by remember { mutableIntStateOf(sleep?.selectedMinutes ?: 30) }
                        LaunchedEffect(sleep?.selectedMinutes) { sleep?.let { minutes = it.selectedMinutes } }
                        Text(sleep?.remainingSeconds?.let { "Stops in ${time(it.toDouble())}" }
                            ?: if (sleep?.expired == true) "Timer finished" else "Timer off", fontSize = 12.sp)
                        Text("$minutes minutes", fontSize = 14.sp)
                        Row {
                            IconButton(onClick = { minutes = (minutes - 1).coerceAtLeast(1) }, enabled = canAct,
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "One minute less" }) { Text("−") }
                            IconButton(onClick = { minutes = (minutes + 1).coerceAtMost(300) }, enabled = canAct,
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "One minute more" }) { Text("+") }
                        }
                        listOf(15, 30, 60).forEach { preset -> PageButton("$preset min", canAct) { minutes = preset } }
                        PageButton(if (sleep?.remainingSeconds != null) "Replace timer" else "Start timer", canAct) {
                            send(Command.SLEEP_TIMER, minutes = minutes)
                        }
                        PageButton("Cancel timer", canAct) { send(Command.SLEEP_TIMER, minutes = 0) }
                    }
                    3 -> {
                        Text("Position ${time(status?.positionSeconds ?: 0.0)}", fontSize = 12.sp)
                        PageButton(if (status?.playing == true) "Pause" else "Play", canAct && status?.ready == true, playback)
                        Row {
                            IconButton(onClick = { send(Command.SEEK, direction = -1) }, enabled = canAct && status?.seekable == true,
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "Back ten seconds" }) { Text("−10") }
                            IconButton(onClick = { send(Command.SEEK, direction = 1) }, enabled = canAct && status?.seekable == true,
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "Forward ten seconds" }) { Text("+10") }
                        }
                        Text("Recent files", fontSize = 12.sp)
                        CatalogButtons("files", state, canAct, catalog) { send(Command.LOAD_FILE, item = it) }
                    }
                    4 -> {
                        PageButton(sourceLabel(status, "generator"), canAct) {
                            send(Command.SOURCE_PLAYBACK, "generator", value = !(status?.source == "generator" && status.playing))
                        }
                        PageButton("Random", canAct) { send(Command.GENERATOR_RANDOM) }
                        PageButton(if (status?.generator?.automatic == true) "Auto change: On" else "Auto change: Off", canAct) {
                            send(Command.GENERATOR_AUTO, value = status?.generator?.automatic != true)
                        }
                        listOf(0, 1).forEach { channel ->
                            val speed = if (channel == 0) status?.generator?.speedA else status?.generator?.speedB
                            Text("${if (channel == 0) "A" else "B"}: ${String.format(Locale.US, "%.1f", speed ?: 0.0)} reps/s", fontSize = 12.sp)
                            Row {
                                IconButton(onClick = { send(Command.GENERATOR_SPEED, channel = channel, direction = -1) }, enabled = canAct,
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Decrease speed ${if (channel == 0) "A" else "B"}" }) { Text("−") }
                                IconButton(onClick = { send(Command.GENERATOR_SPEED, channel = channel, direction = 1) }, enabled = canAct,
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Increase speed ${if (channel == 0) "A" else "B"}" }) { Text("+") }
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = mute, enabled = state.reachable &&
                (!state.fresh || status?.muted != true || !state.pending), contentPadding = PaddingValues(4.dp),
                modifier = Modifier.width(74.dp).height(48.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (state.fresh && status?.muted == true) "Unmute" else "Mute", fontSize = 12.sp, lineHeight = 14.sp)
                }
            }
            Button(onClick = if (pager.currentPage == 0) playback else stop,
                enabled = state.reachable && (pager.currentPage != 0 || !state.fresh || status?.playing == true ||
                    (status?.ready == true && !state.pending)), contentPadding = PaddingValues(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor =
                    if (pager.currentPage == 0 && state.fresh && status?.playing == false) Color(0xFF17574F) else Color(0xFF7E2633),
                    contentColor = Color.White),
                modifier = Modifier.width(74.dp).height(48.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (pager.currentPage == 0 && state.fresh && status?.playing == false) "Play" else "Stop", fontSize = 12.sp, lineHeight = 14.sp)
                }
            }
        }
    }
}

@Composable private fun PageBody(page: Int, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().testTag("page-$page"), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.width(152.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable private fun PageButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(4.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable private fun CatalogButtons(kind: String, state: WatchUiState, canAct: Boolean,
                                     catalog: (String, Int) -> Unit, select: (String) -> Unit) {
    val page = state.catalogs[kind]
    PageButton("Refresh list", canAct) { catalog(kind, 0) }
    if (page?.items?.isEmpty() == true) Text(if (kind == "files") "Open files on phone first" else "No entries", fontSize = 12.sp)
    page?.items?.forEach { item ->
        PageButton((if (kind == "activities" && item.id == state.status?.activityId) "✓ " else "") + (item.name ?: item.alias),
            canAct && item.available) { select(item.id) }
        if (!item.available) Text("${item.alias}: open on phone", fontSize = 10.sp)
    }
    page?.nextOffset?.let { offset -> PageButton("More", canAct) { catalog(kind, offset) } }
}

private fun sourceLabel(status: ControlStatus?, source: String) =
    if (status?.source == source && status.playing) "Pause" else "Play"

private fun time(seconds: Double): String {
    val whole = seconds.coerceAtLeast(0.0).toLong()
    return "${whole / 60}:${(whole % 60).toString().padStart(2, '0')}"
}
