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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextDecoration
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.GestureInclusion
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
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
                    pageChanged: (Int) -> Unit, catalog: (String, Int) -> Unit, action: PageAction,
                    option: (Command, Int, DisplayMode?) -> Unit = { _, _, _ -> }, exit: () -> Unit = {},
                    progressModeChanged: () -> Unit = {}, seekPosition: (String, Int) -> Unit = { _, _ -> }) {
    val pager = rememberPagerState(initialPage = 5000, pageCount = { 10001 })
    // Reorder presentation without changing the v1 page IDs used for name/privacy leases.
    val pageOrder = listOf(0, 1, 3, 4, 2)
    val pageIndex = pager.currentPage % 5
    val currentPage = pageOrder[pageIndex]
    val dismiss = rememberSwipeToDismissBoxState()
    val edgeGestures = remember { object : GestureInclusion {
        override fun ignoreGestureStart(offset: Offset, layoutCoordinates: LayoutCoordinates) =
            offset.x < layoutCoordinates.size.width * .12f
    } }
    val scope = rememberCoroutineScope()
    val pageScrolls = listOf(rememberScrollState(), rememberScrollState(), rememberScrollState(),
        rememberScrollState(), rememberScrollState())
    val labels = listOf("Power", "Activity", "Sleep timer", "Player", "Generator")
    LaunchedEffect(state.entry) { pager.scrollToPage(5000) }
    LaunchedEffect(pager.currentPage, pager.isScrollInProgress, state.entry) {
        if (!pager.isScrollInProgress) {
            if (pager.currentPage < 50 || pager.currentPage > 9950) pager.scrollToPage(5000 + pageIndex)
            pageChanged(currentPage)
        }
    }
    val canAct = state.controlsReady && state.fresh && !state.pending && !pager.isScrollInProgress
    val visible = state.namesVisible && (!pager.isScrollInProgress || state.status?.display?.mode == DisplayMode.ALWAYS)
    val status = if (visible) state.status else state.status?.copy(appName = null, activityName = null)
    val safeState = (if (visible) state else state.copy(status = status,
        catalogs = state.catalogs.mapValues { (_, page) -> page.copy(items = page.items.map { it.copy(name = null) }) }))
        .copy(controlsReady = canAct)
    fun send(command: Command, target: String = "", item: String = "", value: Boolean? = null,
             channel: Int = 0, direction: Int = 0, minutes: Int = 0) =
        action(command, target, item, value, channel, direction, minutes)
    CompositionLocalProvider(LocalControlAppearance provides state.presentationConnected) {
    BasicSwipeToDismissBox(onDismissed = exit, state = dismiss) { background ->
    if (!background) Column(Modifier.fillMaxSize().background(Color.Black).edgeSwipeToDismiss(dismiss)
        .padding(top = 17.dp)
        .testTag("pages").semantics {
            customActions = listOf(
                CustomAccessibilityAction("Next page") {
                    scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }; true
                }, CustomAccessibilityAction("Previous page") {
                    scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }; true
                })
        }, horizontalAlignment = Alignment.CenterHorizontally) {
        val heading = if (currentPage == 0 && status?.appName != null) "${status.appName}  1/5"
            else "${labels[currentPage]}  ${pageIndex + 1}/5"
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(4.dp).background(if (state.fresh) Color(0xFF7DE4D4) else Color(0xFFFFC476),
            androidx.compose.foundation.shape.CircleShape))
        Text(buildAnnotatedString {
            val parts = heading.split("  ", limit = 2)
            append(parts[0])
            if (parts.size == 2) withStyle(SpanStyle(fontSize = 8.sp)) { append("  ${parts[1]}") }
        }, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 100.dp).semantics {
                contentDescription = "${labels[currentPage]}, page ${pageIndex + 1} of 5. ${state.message}" +
                    if (status?.autoIncrease == true) ". Auto increase on" else ""
            },
            color = MaterialTheme.colorScheme.onBackground)
        }
        HorizontalPager(state = pager, gestureInclusion = edgeGestures,
            modifier = Modifier.fillMaxWidth().weight(1f).semantics {
                collectionInfo = CollectionInfo(1, 5)
                stateDescription = "Page ${pageIndex + 1} of 5"
            }) { virtualPage ->
            val page = pageOrder[virtualPage % 5]
            if (page == 0) ControlScreen(safeState, adjust, link, mute, playback, embedded = true,
                autoIncrease = { send(Command.AUTO_INCREASE, value = status?.autoIncrease != true) },
                scrollState = pageScrolls[0],
                deviceConnection = { id, connected -> send(Command.OUTPUT_CONNECTION, item = id, value = connected) })
            else PageBody(page, pageScrolls[page]) {
                val feature = listOf("", Features.ACTIVITIES, Features.TIMER, Features.FILES, Features.GENERATOR)[page]
                if (feature !in status?.capabilities.orEmpty()) {
                    Text("Update phone app for this page", fontSize = 12.sp)
                } else when (page) {
                    1 -> {
                        val items = safeState.catalogs["activities"]?.items.orEmpty()
                        val selected = items.find { it.id == status?.activityId }
                        Text(selected?.let { it.name ?: it.alias } ?: "Activity", fontSize = 12.sp)
                        PageButton(sourceLabel(status, "activity"), canAct) {
                            send(Command.SOURCE_PLAYBACK, "activity", value = !(status?.source == "activity" && status.playing))
                        }
                        PageButton("Restart activity", canAct) { send(Command.RESTART_ACTIVITY) }
                        if (Features.ACTIVITY_PROBABILITY in status?.capabilities.orEmpty()) {
                            val percent = status?.activityProbability ?: 0
                            Text("Random change probability", fontSize = 12.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { option(Command.ACTIVITY_PROBABILITY, percent - 1, null) },
                                    enabled = canAct && percent > 0, colors = quietIconColors(percent > 0), modifier = Modifier.size(48.dp).semantics {
                                        contentDescription = "Decrease random change probability" }) { Text("−") }
                                Text(String.format(Locale.US, "%.2f", percent / 100.0), fontSize = 14.sp,
                                    modifier = Modifier.width(48.dp).semantics {
                                        contentDescription = "Random change probability: $percent percent" })
                                IconButton(onClick = { option(Command.ACTIVITY_PROBABILITY, percent + 1, null) },
                                    enabled = canAct && percent < 100, colors = quietIconColors(percent < 100), modifier = Modifier.size(48.dp).semantics {
                                        contentDescription = "Increase random change probability" }) { Text("+") }
                            }
                        }
                        CatalogButtons("activities", safeState, canAct, catalog) { send(Command.SELECT_ACTIVITY, item = it) }
                        Column(if (page == currentPage) Modifier else Modifier.clearAndSetSemantics {},
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            DiscreetControl(status, canAct && page == currentPage, option)
                        }
                    }
                    2 -> {
                        val sleep = status?.sleep
                        var minutes by remember { mutableIntStateOf(sleep?.selectedMinutes ?: 30) }
                        LaunchedEffect(sleep?.selectedMinutes) { sleep?.let { minutes = it.selectedMinutes } }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(painterResource(R.drawable.sleep_fade),
                                contentDescription = if (sleep?.remainingSeconds != null) "Sleep timer active" else "Sleep timer off",
                                tint = if (sleep?.remainingSeconds != null) Color(0xFF7DE4D4) else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(14.dp))
                            Text(sleep?.remainingSeconds?.let { "${if (sleep.fading) "Fading" else "Stops in"} ${time(it.toDouble())}" }
                                ?: if (sleep?.expired == true) "Timer finished" else "Stop in:", fontSize = 12.sp)
                        }
                        Text(if (sleep?.remainingSeconds != null) "New: $minutes minutes" else "$minutes minutes", fontSize = 14.sp)
                        Row {
                            IconButton(onClick = { minutes = (minutes - 1).coerceAtLeast(1) }, enabled = minutes > 1,
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "One minute less" }) { Text("−") }
                            IconButton(onClick = { minutes = (minutes + 1).coerceAtMost(300) }, enabled = minutes < 300,
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "One minute more" }) { Text("+") }
                        }
                        listOf(15, 30, 60, 90, 120, 180, 240, 300).chunked(2).forEach { presets ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                presets.forEach { preset -> Box(Modifier.weight(1f)) {
                                    PageButton("$preset min", true) { minutes = preset }
                                } }
                            }
                        }
                        PageButton(if (sleep?.remainingSeconds != null) "Replace timer" else "Start timer", canAct) {
                            send(Command.SLEEP_TIMER, minutes = minutes)
                        }
                        PageButton("Cancel timer", canAct) { send(Command.SLEEP_TIMER, minutes = 0) }
                    }
                    3 -> {
                        ProgressReadout(safeState, progressModeChanged)
                        SeekBar(safeState, seekPosition)
                        val speed = status?.playbackSpeedPercent
                        val controls = canAct && Features.TRANSPORT in status?.capabilities.orEmpty() && status?.sourceToken != null
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { option(Command.PLAYBACK_SPEED, speed!! - 25, null) },
                                enabled = controls && speed != null && speed > 25,
                                colors = quietIconColors(Features.TRANSPORT in status?.capabilities.orEmpty() &&
                                    status?.sourceToken != null && speed != null && speed > 25),
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "Slower playback" }) { Text("−") }
                            Text(speed?.let { String.format(Locale.US, "%.2f×", it / 100.0) } ?: "—", fontSize = 12.sp)
                            IconButton(onClick = { option(Command.PLAYBACK_SPEED, speed!! + 25, null) },
                                enabled = controls && speed != null && speed < 400,
                                colors = quietIconColors(Features.TRANSPORT in status?.capabilities.orEmpty() &&
                                    status?.sourceToken != null && speed != null && speed < 400),
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "Faster playback" }) { Text("+") }
                        }
                        PageButton(if (status?.playing == true) "Pause" else "Play", canAct && status?.ready == true,
                            appearanceAvailable = status?.ready == true, onClick = playback)
                        Row {
                            IconButton(onClick = { send(Command.SEEK, direction = -1) }, enabled = canAct && status?.seekable == true,
                                colors = quietIconColors(status?.seekable == true),
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "Back ten seconds" }) { Text("−10") }
                            IconButton(onClick = { send(Command.SEEK, direction = 1) }, enabled = canAct && status?.seekable == true,
                                colors = quietIconColors(status?.seekable == true),
                                modifier = Modifier.size(48.dp).semantics { contentDescription = "Forward ten seconds" }) { Text("+10") }
                        }
                        Text("Recent files", fontSize = 12.sp)
                        CatalogButtons("files", safeState, canAct, catalog) { send(Command.LOAD_FILE, item = it) }
                        Column(if (page == currentPage) Modifier else Modifier.clearAndSetSemantics {},
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            DiscreetControl(status, canAct && page == currentPage, option)
                        }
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
                                    colors = quietIconColors(),
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Decrease speed ${if (channel == 0) "A" else "B"}" }) { Text("−") }
                                IconButton(onClick = { send(Command.GENERATOR_SPEED, channel = channel, direction = 1) }, enabled = canAct,
                                    colors = quietIconColors(),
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
                colors = quietButtonColors(colors = ButtonDefaults.buttonColors(containerColor =
                    if (status?.muted == true) Color(0xFF17574F) else Color(0xFF39334D), contentColor = Color.White)),
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = if (state.fresh && status?.muted == true) "Unmute" else "Mute"
                    stateDescription = if (!state.fresh) "Unconfirmed" else if (status?.muted == true) "Muted" else "Sound on"
                }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    FooterIcon(if (status?.muted == true) "muted" else "sound")
                }
            }
            Button(onClick = { send(Command.SWAP_CHANNELS, value = status?.swapped != true) },
                enabled = canAct && Features.SWAP in status?.capabilities.orEmpty() && status?.swapped != null,
                contentPadding = PaddingValues(4.dp),
                colors = quietButtonColors(Features.SWAP in status?.capabilities.orEmpty() && status?.swapped != null,
                    ButtonDefaults.buttonColors(containerColor =
                    if (status?.swapped == true) Color(0xFF17574F) else Color(0xFF39334D), contentColor = Color.White)),
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = "Swap channels"
                    stateDescription = when {
                        !state.fresh -> "Unconfirmed"
                        status?.swapped == null -> "Update phone app"
                        status?.swapped == true -> "Swapped"
                        else -> "Normal"
                    }
                }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_swap), contentDescription = null,
                        modifier = Modifier.size(24.dp).testTag("footer-swap-icon"))
                }
            }
            Button(onClick = if (currentPage == 0) playback else stop,
                enabled = state.reachable && (currentPage != 0 || !state.fresh || status?.playing == true ||
                    (status?.ready == true && !state.pending)), contentPadding = PaddingValues(4.dp),
                colors = quietButtonColors(colors = ButtonDefaults.buttonColors(containerColor =
                    if (currentPage == 0 && status?.playing == false) Color(0xFF17574F) else Color(0xFF7E2633),
                    contentColor = Color.White)),
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = if (currentPage == 0 && state.fresh && status?.playing == false) "Play" else "Stop"
                }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    FooterIcon(if (currentPage == 0 && state.fresh && status?.playing == false) "play" else "stop")
                }
            }
        }
        Text(when {
            !state.reachable -> "Offline"
            state.pending -> "Pending"
            !state.fresh -> "Last known"
            !state.controlsReady -> "Updating"
            else -> "Ready"
        }, fontSize = 8.sp, lineHeight = 8.sp, maxLines = 1,
            color = if (state.fresh) Color(0xFF7DE4D4) else Color(0xFFFFC476),
            modifier = Modifier.widthIn(max = 60.dp).semantics { contentDescription = "Phone connection: ${state.message}" })
    }
    }
    }
}

@Composable private fun FooterIcon(kind: String) {
    Canvas(Modifier.size(22.dp).testTag("footer-$kind-icon")) {
        val white = Color.White
        val stroke = 2.dp.toPx()
        when (kind) {
            "stop" -> drawRoundRect(white, Offset(size.width * .2f, size.height * .2f),
                Size(size.width * .6f, size.height * .6f), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
            "play" -> drawPath(Path().apply {
                moveTo(size.width * .25f, size.height * .15f); lineTo(size.width * .85f, size.height * .5f)
                lineTo(size.width * .25f, size.height * .85f); close()
            }, white)
            else -> {
                drawPath(Path().apply {
                    moveTo(size.width * .12f, size.height * .35f); lineTo(size.width * .35f, size.height * .35f)
                    lineTo(size.width * .6f, size.height * .12f); lineTo(size.width * .6f, size.height * .88f)
                    lineTo(size.width * .35f, size.height * .65f); lineTo(size.width * .12f, size.height * .65f); close()
                }, white, style = Stroke(stroke))
                if (kind == "muted") drawLine(white, Offset(size.width * .75f, size.height * .35f),
                    Offset(size.width * .95f, size.height * .65f), stroke, StrokeCap.Round)
                else drawArc(white, -65f, 130f, false, Offset(size.width * .5f, size.height * .2f),
                    Size(size.width * .45f, size.height * .6f), style = Stroke(stroke))
            }
        }
    }
}

@Composable private fun SeekBar(state: WatchUiState, seek: (String, Int) -> Unit) {
    val status = state.status
    val duration = status?.durationSeconds?.takeIf { it.isFinite() && it > 0 }
    val token = status?.sourceToken
    val enabled = state.controlsReady && status?.seekable == true && duration != null &&
        token != null && Features.TRANSPORT in status.capabilities
    var draft by remember(token, enabled) { mutableStateOf<Float?>(null) }
    val current = ((state.progress?.elapsed?.toDouble() ?: status?.positionSeconds ?: 0.0) /
        (duration ?: 1.0) * 1000).toFloat().coerceIn(0f, 1000f)
    androidx.compose.material3.Slider(value = draft ?: current, enabled = enabled,
        onValueChange = { draft = it }, valueRange = 0f..1000f,
        onValueChangeFinished = {
            val target = draft
            draft = null
            if (enabled && target != null && token != null) seek(token, target.toInt().coerceIn(0, 1000))
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("playback-seek").semantics {
            contentDescription = "Playback position"
        })
    if (draft != null && duration != null) Text("Seek: ${time(duration * draft!! / 1000)}", fontSize = 10.sp)
}

@Composable private fun ProgressReadout(state: WatchUiState, cycle: () -> Unit) {
    val status = state.status
    val p = state.progress ?: PlaybackProgressEstimator { 0L }.run { sample(status); current(state.fresh) }
    val mode = state.progressMode
    val value = when (mode) {
        ProgressMode.ELAPSED -> p.elapsed?.let { time(it.toDouble()) } ?: "—"
        ProgressMode.REMAINING -> p.remaining?.let { time(it.toDouble()) } ?: "—"
        ProgressMode.PERCENT -> p.playedPercent?.let { "$it% played" } ?: "—"
    }
    val caption = when (mode) {
        ProgressMode.ELAPSED -> "Elapsed"
        ProgressMode.REMAINING -> if (p.remaining == null) "Unknown length" else "Remaining"
        ProgressMode.PERCENT -> p.playedPercent?.let { "${100 - it}% left" } ?: "Unknown length"
    }
    Button(onClick = cycle, contentPadding = PaddingValues(4.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
            contentDescription = "$caption: $value${if (p.estimated) ", estimated" else ""}. Tap to change progress view"
        }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ProgressIcon(mode)
            Column {
                Text((if (p.estimated && mode != ProgressMode.PERCENT) "~" else "") + value, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable private fun ProgressIcon(mode: ProgressMode) {
    val tint = MaterialTheme.colorScheme.onPrimary
    Canvas(Modifier.size(20.dp)) {
        val stroke = Stroke(1.5.dp.toPx())
        if (mode == ProgressMode.REMAINING) {
            drawPath(Path().apply {
                moveTo(size.width * .2f, size.height * .1f); lineTo(size.width * .8f, size.height * .1f)
                lineTo(size.width * .8f, size.height * .25f); lineTo(size.width * .6f, size.height * .5f)
                lineTo(size.width * .8f, size.height * .75f); lineTo(size.width * .8f, size.height * .9f)
                lineTo(size.width * .2f, size.height * .9f); lineTo(size.width * .2f, size.height * .75f)
                lineTo(size.width * .4f, size.height * .5f); lineTo(size.width * .2f, size.height * .25f); close()
            }, tint, style = stroke)
        } else if (mode == ProgressMode.ELAPSED) {
            drawCircle(tint, radius = size.width * .36f, center = Offset(size.width * .5f, size.height * .58f), style = stroke)
            drawLine(tint, Offset(size.width * .35f, size.height * .04f), Offset(size.width * .65f, size.height * .04f), stroke.width)
            drawLine(tint, Offset(size.width * .5f, size.height * .58f), Offset(size.width * .5f, size.height * .3f), stroke.width)
        } else {
            drawLine(tint, Offset(size.width * .2f, size.height * .8f), Offset(size.width * .8f, size.height * .2f), stroke.width)
            drawCircle(tint, size.width * .12f, Offset(size.width * .25f, size.height * .25f), style = stroke)
            drawCircle(tint, size.width * .12f, Offset(size.width * .75f, size.height * .75f), style = stroke)
        }
    }
}

@Composable private fun DiscreetControl(status: ControlStatus?, canAct: Boolean,
                                        option: (Command, Int, DisplayMode?) -> Unit) {
    if (Features.DISPLAY !in status?.capabilities.orEmpty()) return
    Spacer(Modifier.height(64.dp))
    val mode = status?.display?.mode ?: DisplayMode.DISCREET
    val next = when (mode) {
        DisplayMode.DISCREET -> DisplayMode.TEMPORARY
        DisplayMode.TEMPORARY -> DisplayMode.ALWAYS
        DisplayMode.ALWAYS -> DisplayMode.DISCREET
    }
    Button(onClick = { option(Command.DISPLAY_MODE, 0, next) }, enabled = canAct, colors = quietButtonColors(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
            contentDescription = when (mode) {
                DisplayMode.DISCREET -> "Discreet, names hidden. Show names temporarily"
                DisplayMode.TEMPORARY -> "Names temporarily shown. Always show names"
                DisplayMode.ALWAYS -> "Always Show, locked. Hide names"
            }
        }) {
        Text(if (mode == DisplayMode.ALWAYS) "Always Show 🔒" else "Discreet", fontSize = 12.sp,
            color = if (mode == DisplayMode.DISCREET) Color.White else Color(0xFFFF8A80),
            textDecoration = if (mode == DisplayMode.TEMPORARY) TextDecoration.LineThrough else TextDecoration.None)
    }
}

@Composable private fun PageBody(page: Int, scrollState: androidx.compose.foundation.ScrollState, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().testTag("page-$page"), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.width(152.dp).fillMaxHeight().verticalScroll(scrollState).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable private fun PageButton(label: String, enabled: Boolean, appearanceAvailable: Boolean = true,
                                 onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, colors = quietButtonColors(appearanceAvailable), contentPadding = PaddingValues(4.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable internal fun DeviceConnections(state: WatchUiState, connect: (String, Boolean) -> Unit) {
    val status = state.status ?: return
    if (Features.OUTPUTS !in status.capabilities) return
    if (status.outputs.isEmpty()) Text("Set up device on phone", fontSize = 10.sp)
    status.outputs.forEach { output ->
        key(output.id) {
            Text(output.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val active = output.state != "disconnected"
            val description = when (output.state) {
                "scanning" -> "Searching"
                "connecting" -> "Connecting"
                "setting_up" -> "Setting up"
                "connected" -> output.batteryPercent?.let { "Connected · $it%" } ?: "Connected"
                else -> "Disconnected"
            }
            Text(description, fontSize = 10.sp)
            val actionLabel = if (active) "Disconnect" else "Connect"
            Button(onClick = { connect(output.id, !active) },
                enabled = if (active) state.reachable else state.controlsReady && output.canConnect,
                colors = quietButtonColors(active || output.canConnect),
                contentPadding = PaddingValues(4.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                    contentDescription = "$actionLabel ${output.label}"
                    stateDescription = description
                }) {
                Icon(painterResource(R.drawable.ic_bluetooth), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(actionLabel, fontSize = 12.sp, maxLines = 1)
            }
            output.error?.let { Text(it, fontSize = 10.sp) }
        }
    }
}

@Composable private fun CatalogButtons(kind: String, state: WatchUiState, canAct: Boolean,
                                     catalog: (String, Int) -> Unit, select: (String) -> Unit) {
    val page = state.catalogs[kind]
    if (kind in state.catalogErrors) PageButton("Retry list", canAct) { catalog(kind, 0) }
    else if (page == null) Text("Loading list…", fontSize = 12.sp)
    if (page?.items?.isEmpty() == true) Text(if (kind == "files") "Open files on phone first" else "No entries", fontSize = 12.sp)
    page?.items?.forEach { item -> key(item.id) {
        PageButton((if (kind == "activities" && item.id == state.status?.activityId) "✓ " else "") + (item.name ?: item.alias),
            canAct && item.available && kind !in state.refreshingCatalogs, appearanceAvailable = item.available) { select(item.id) }
        if (!item.available) Text("${item.alias}: open on phone", fontSize = 10.sp)
    } }
}

private fun sourceLabel(status: ControlStatus?, source: String) =
    if (status?.source == source && status.playing) "Pause" else "Play"

private fun time(seconds: Double): String {
    val whole = seconds.coerceAtLeast(0.0).toLong()
    return if (whole >= 3600) "${whole / 3600}:${(whole / 60 % 60).toString().padStart(2, '0')}:${(whole % 60).toString().padStart(2, '0')}"
        else "${whole / 60}:${(whole % 60).toString().padStart(2, '0')}"
}
