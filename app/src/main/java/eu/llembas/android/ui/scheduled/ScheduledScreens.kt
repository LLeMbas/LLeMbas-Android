@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package eu.llembas.android.ui.scheduled

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.llembas.android.R
import eu.llembas.android.api.ApiClient
import eu.llembas.android.api.ApiException
import eu.llembas.android.api.DeviceDirectory
import eu.llembas.android.api.LembasJson
import eu.llembas.android.api.LinkedDevice
import eu.llembas.android.api.RanOn
import eu.llembas.android.api.RunsOn
import eu.llembas.android.api.Schedule
import eu.llembas.android.api.ScheduleCompiled
import eu.llembas.android.api.ScheduleRun
import eu.llembas.android.api.SchedulesFrame
import eu.llembas.android.api.SchedulingModel
import eu.llembas.android.api.WatchCommand
import eu.llembas.android.api.WhereToRun
import eu.llembas.android.api.agentic
import eu.llembas.android.api.computerAway
import eu.llembas.android.api.named
import eu.llembas.android.api.notifyChoice
import eu.llembas.android.api.saidWithConnection
import eu.llembas.android.api.titleAmong
import eu.llembas.android.lembas
import eu.llembas.android.ui.DirectoryPicker
import eu.llembas.android.ui.appended
import eu.llembas.android.ui.explain
import eu.llembas.android.ui.progressLineOf
import eu.llembas.android.ui.theme.LocalPalette
import eu.llembas.android.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether the Scheduled list starts listening to the events route now: only [inFront], and only once ([listening]). */
fun listens(inFront: Boolean, listening: Boolean): Boolean = inFront && !listening

/** A server without the scheduling routes answers 404 (or 405): it is older, not broken. */
private fun Throwable.unsupported(): Boolean = this is ApiException && (status == 404 || status == 405)

private suspend fun Application.api(): ApiClient = lembas.instances.client() ?: throw ApiException(401, "Not signed in.")

// --- The list --------------------------------------------------------------------------------

data class ScheduledState(
    val schedules: List<Schedule> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val unsupported: Boolean = false,
)

class ScheduledViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(ScheduledState())
    val state = _state.asStateFlow()

    private var live: Job? = null

    /**
     * Whether the list is on screen, in front. The events route is listened to only then: a read
     * that comes back after the screen was left (or the phone locked) must not open it, for
     * nothing would close it again while this model lives.
     */
    private var front = false

    /** The screen came to the front: the list is read, and followed until [stop]. */
    fun shown() {
        front = true
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                _state.value = ScheduledState(schedules = getApplication<Application>().api().schedules())
                watch()
            } catch (e: Exception) {
                _state.update {
                    if (e.unsupported()) {
                        it.copy(
                            loading = false,
                            unsupported = true,
                        )
                    } else {
                        it.copy(loading = false, error = getApplication<Application>().explain(e))
                    }
                }
            }
        }
    }

    /**
     * The person's events route while the list is on screen: the whole list again whenever it
     * changes (a run starting, waiting or finishing, a schedule made or paused elsewhere).
     * Without it the list is what the last read said, and a pull reads it again.
     */
    private fun watch() {
        if (!listens(front, live?.isActive == true)) return
        live = viewModelScope.launch {
            // The one connection the drawer's badge listens on too (`EventsHub`).
            val frames = runCatching { getApplication<Application>().lembas.eventFrames() }.getOrNull() ?: return@launch
            try {
                frames.collect { frame ->
                    if (frame.event != "schedules") return@collect
                    val read = runCatching { LembasJson.decodeFromString(SchedulesFrame.serializer(), frame.data) }.getOrNull() ?: return@collect
                    _state.update { it.copy(schedules = read.schedules) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An older server, or the stream refused: the list stays as last read.
            }
        }
    }

    fun stop() {
        front = false
        live?.cancel()
        live = null
    }

    /** Pause or resume; the switch moves at once and comes back if the server says no. */
    fun pause(schedule: Schedule, paused: Boolean) {
        _state.update { s -> s.copy(schedules = s.schedules.map { if (it.id == schedule.id) it.copy(enabled = !paused) else it }) }
        viewModelScope.launch {
            try {
                val saved = getApplication<Application>().api().pauseSchedule(schedule.id, paused)
                _state.update { s -> s.copy(schedules = s.schedules.map { if (it.id == saved.id) saved else it }) }
            } catch (e: Exception) {
                _state.update { s ->
                    s.copy(
                        schedules = s.schedules.map { if (it.id == schedule.id) schedule else it },
                        error = getApplication<Application>().explain(e),
                    )
                }
            }
        }
    }
}

@Composable
fun ScheduledScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onModels: () -> Unit, model: ScheduledViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        model.shown()
        onPauseOrDispose { model.stop() }
    }
    ScheduledContent(state, onBack = onBack, onOpen = onOpen, onNew = onNew, onModels = onModels, onPause = model::pause, onRetry = model::load)
}

/**
 * Scheduled tasks: one card each, with the rule in words, the last run's status and the next
 * run, and a switch that pauses it. The card's words give; the switch keeps its size.
 */
@Composable
fun ScheduledContent(
    state: ScheduledState,
    onBack: () -> Unit = {},
    onOpen: (String) -> Unit = {},
    onNew: () -> Unit = {},
    onModels: () -> Unit = {},
    onPause: (Schedule, Boolean) -> Unit = { _, _ -> },
    onRetry: () -> Unit = {},
) {
    val palette = LocalPalette.current
    Scaffold(
        containerColor = palette.bg,
        topBar = {
            BackBar(stringResource(R.string.scheduled), onBack) {
                if (!state.unsupported) {
                    IconButton(onClick = onModels) { Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.schedule_models)) }
                }
            }
        },
        floatingActionButton = {
            if (!state.unsupported) {
                ExtendedFloatingActionButton(
                    onClick = onNew,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.schedule_new)) },
                    containerColor = palette.accent,
                    contentColor = palette.accentInk,
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRetry, modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.unsupported -> Message(stringResource(R.string.scheduled_unsupported))

                state.schedules.isEmpty() && state.error != null -> Message(state.error, retry = onRetry)

                state.schedules.isEmpty() && !state.loading -> Message(stringResource(R.string.scheduled_empty))

                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    state.error?.let { item { Text(it, color = palette.danger, style = MaterialTheme.typography.bodyMedium) } }
                    items(state.schedules, key = { it.id }) { s -> ScheduleCard(s, onOpen = { onOpen(s.id) }, onPause = { onPause(s, it) }) }
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(schedule: Schedule, onOpen: () -> Unit, onPause: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = palette.surfaceRaised,
        contentColor = palette.ink,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    schedule.title.ifBlank { schedule.instruction },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                schedule.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    val shown = if (schedule.running) "running" else schedule.lastRun?.status
                    shown?.let { StatusChip(it, schedule.lastRun?.missed ?: 0, schedule.lastRun?.waitingFor) }
                    val next = when {
                        schedule.paused -> stringResource(R.string.schedule_paused)
                        else -> ScheduleLogic.moment(schedule.nextRun)?.let { stringResource(R.string.schedule_next, it) }
                    }
                    next?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = if (shown != null) 8.dp else 0.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = !schedule.paused, onCheckedChange = { on -> onPause(!on) })
        }
    }
}

/** A run's status in words, on its tone's soft colour. */
@Composable
fun StatusChip(status: String, missed: Int = 0, waitingFor: String? = null) {
    val palette = LocalPalette.current
    val (ink, soft) = toneColours(palette, ScheduleLogic.tone(status))
    val words = when (status) {
        "ok" -> stringResource(R.string.run_ok)
        "silent" -> stringResource(R.string.run_silent)
        "unchanged" -> stringResource(R.string.run_unchanged)
        "failed" -> stringResource(R.string.run_failed)
        "missed" -> stringResource(R.string.run_missed, maxOf(missed, 1).toString())
        "skipped" -> stringResource(R.string.run_skipped)
        "waiting" -> stringResource(if (waitingFor == "device") R.string.run_waiting_computer else R.string.run_waiting)
        "running" -> stringResource(R.string.run_running)
        else -> status
    }
    Box(Modifier.background(soft, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(words, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun toneColours(palette: Palette, tone: Tone): Pair<Color, Color> = when (tone) {
    Tone.Good -> palette.success to palette.successSoft
    Tone.Bad -> palette.danger to palette.dangerSoft
    Tone.Waiting -> palette.warning to palette.warningSoft
    Tone.Quiet, Tone.Neutral -> palette.inkMuted to palette.surfaceActive
}

@Composable
internal fun BackBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    val palette = LocalPalette.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.bg, scrolledContainerColor = palette.bg),
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
        actions = { actions() },
    )
}

@Composable
internal fun Message(text: String, retry: (() -> Unit)? = null) {
    val palette = LocalPalette.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Schedule, contentDescription = null, tint = palette.inkFaint, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = palette.inkMuted, textAlign = TextAlign.Center)
        retry?.let { TextButton(onClick = it) { Text(stringResource(R.string.retry)) } }
    }
}

// --- One schedule -----------------------------------------------------------------------------

data class ScheduleState(
    val schedule: Schedule? = null,
    val runs: List<ScheduleRun> = emptyList(),
    val more: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    /** The models scheduled work may run on: what tells two with one id apart by their connection. */
    val models: List<SchedulingModel> = emptyList(),
)

class ScheduleViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(ScheduleState())
    val state = _state.asStateFlow()
    private var id: String? = null

    fun open(id: String) {
        this.id = id
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val api = getApplication<Application>().api()
                val schedule = api.schedule(id)
                val runs = runCatching { api.scheduleRuns(id) }.getOrNull()
                _state.update { it.copy(schedule = schedule, runs = runs?.runs.orEmpty(), more = runs?.more == true, loading = false) }
                runCatching { api.schedulingModels() }.onSuccess { m -> _state.update { it.copy(models = m.models) } }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = getApplication<Application>().explain(e)) }
            }
        }
    }

    private var moreRead: Job? = null

    /** The runs before the last row: one read at a time, and no run twice ([appended]). */
    fun more() {
        if (moreRead?.isActive == true) return
        val schedule = _state.value.schedule ?: return
        val last = _state.value.runs.lastOrNull() ?: return
        moreRead = viewModelScope.launch {
            runCatching { getApplication<Application>().api().scheduleRuns(schedule.id, last.id) }
                .onSuccess { page -> _state.update { it.copy(runs = appended(it.runs, page.runs) { row -> row.id }, more = page.more) } }
        }
    }

    fun runNow() = act { api, s ->
        val run = api.runScheduleNow(s.id)
        _state.update { st ->
            st.copy(runs = listOf(run) + st.runs.filter { it.id != run.id }, notice = getApplication<Application>().getString(R.string.schedule_started))
        }
    }

    fun pause(paused: Boolean) = act { api, s -> _state.update { it.copy(schedule = api.pauseSchedule(s.id, paused)) } }

    fun delete(then: () -> Unit) = act { api, s ->
        api.deleteSchedule(s.id)
        then()
    }

    fun clear() = _state.update { it.copy(error = null, notice = null) }

    private fun act(block: suspend (ApiClient, Schedule) -> Unit) {
        val schedule = _state.value.schedule ?: return
        viewModelScope.launch {
            try {
                block(getApplication<Application>().api(), schedule)
            } catch (e: Exception) {
                _state.update { it.copy(error = getApplication<Application>().explain(e)) }
            }
        }
    }
}

@Composable
fun ScheduleScreen(
    id: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenRun: (String) -> Unit,
    onOpenReport: (String) -> Unit = {},
    model: ScheduleViewModel = viewModel(key = "schedule-$id"),
) {
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LifecycleResumeEffect(id) {
        model.open(id)
        onPauseOrDispose { }
    }
    LaunchedEffect(state.error, state.notice) {
        (state.notice ?: state.error.takeIf { state.schedule != null })?.let {
            snackbar.showSnackbar(it)
            model.clear()
        }
    }
    ScheduleContent(
        state,
        snackbar = snackbar,
        onBack = onBack,
        onEdit = { onEdit(id) },
        onDelete = { model.delete(onBack) },
        onRunNow = model::runNow,
        onPause = model::pause,
        onOpenRun = { run -> onOpenRun(run.id) },
        onOpenReport = onOpenReport,
        onMore = model::more,
    )
}

/**
 * One schedule: what it does and when, Run now and Pause side by side (equal halves), the next
 * runs, and its history -- each run's status, when, the model that ran it and why, the first
 * lines of its result; a run opens its result in full.
 */
@Composable
fun ScheduleContent(
    state: ScheduleState,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRunNow: () -> Unit = {},
    onPause: (Boolean) -> Unit = {},
    onOpenRun: (ScheduleRun) -> Unit = {},
    onOpenReport: (String) -> Unit = {},
    onMore: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val schedule = state.schedule
    var deleting by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = palette.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            BackBar(schedule?.title?.ifBlank { null } ?: stringResource(R.string.scheduled), onBack) {
                if (schedule != null) {
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit)) }
                    IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete)) }
                }
            }
        },
    ) { padding ->
        if (schedule == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.loading) CircularProgressIndicator() else state.error?.let { Message(it) }
            }
        } else {
            ScheduleBody(state, schedule, padding, onRunNow, onPause, onOpenRun, onOpenReport, onMore)
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.schedule_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    onDelete()
                }) { Text(stringResource(R.string.delete), color = palette.danger) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ScheduleBody(
    state: ScheduleState,
    schedule: Schedule,
    padding: PaddingValues,
    onRunNow: () -> Unit,
    onPause: (Boolean) -> Unit,
    onOpenRun: (ScheduleRun) -> Unit,
    onOpenReport: (String) -> Unit,
    onMore: () -> Unit,
) {
    val palette = LocalPalette.current
    LazyColumn(
        Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceRaised, contentColor = palette.ink, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(schedule.description.orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    }
                    Text(schedule.instruction, style = MaterialTheme.typography.bodyMedium)
                    val facts = listOfNotNull(
                        stringResource(R.string.schedule_type) + ": " +
                            stringResource(if (schedule.agentic) R.string.schedule_agentic else R.string.schedule_chat),
                        // An Agentic schedule with no model of its own runs on the folder's usual one.
                        stringResource(
                            R.string.schedule_model,
                            state.models.saidWithConnection(schedule.modelRef, schedule.model)
                                ?: stringResource(if (schedule.agentic) R.string.schedule_folder_model else R.string.schedule_first_free_model),
                        ),
                        modeWords(schedule.mode),
                        notifyWords(schedule),
                    )
                    if (facts.isNotEmpty()) {
                        Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = palette.inkFaint)
                    }
                    schedule.runsOn?.let { on -> ComputerLine(on, away = schedule.lastRun?.computerAway == true) }
                    schedule.watch?.target?.takeIf { it.isNotBlank() }?.let { url ->
                        Text(
                            stringResource(if (schedule.watch?.kind == "command") R.string.schedule_watching_command else R.string.schedule_watching) + ": " +
                                url,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkFaint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onRunNow, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.schedule_run_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = { onPause(!schedule.paused) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(if (schedule.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (schedule.paused) R.string.schedule_resume else R.string.schedule_pause),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val next = ScheduleLogic.upcoming(schedule.nextRuns)
        if (next.isNotEmpty() && !schedule.paused) {
            item { Header(stringResource(R.string.schedule_next_runs)) }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = palette.surfaceRaised, contentColor = palette.ink, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        next.forEach {
                            Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }
        item { Header(stringResource(R.string.schedule_history)) }
        if (state.runs.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.schedule_no_runs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkMuted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        items(state.runs, key = { it.id }) { run ->
            RunRow(run, schedule.runsOn, onOpen = { onOpenRun(run) }, onOpenReport = onOpenReport, models = state.models)
        }
        if (state.more) item { LaunchedEffect(state.runs.size) { onMore() } }
    }
}

@Composable
private fun notifyWords(schedule: Schedule): String? = when (schedule.notify) {
    "always" -> stringResource(R.string.notify_always)

    // "When…" with the person's own words (spec 3.8.0); a server before it said "matters".
    "when" -> stringResource(
        R.string.notify_when_words,
        schedule.notifyWhen.ifBlank {
            schedule.notifyDefault.ifBlank { stringResource(R.string.notify_when_default) }
        },
    )

    "matters" -> stringResource(R.string.notify_matters)

    "never" -> stringResource(R.string.notify_never)

    else -> null
}

@Composable
private fun modeWords(mode: String): String? = when (mode) {
    "fresh" -> stringResource(R.string.mode_fresh)
    "continue" -> stringResource(R.string.mode_continue)
    else -> null
}

/**
 * Where a schedule runs: Computer: its name · the folder there · the mode, and "not linked now"
 * in the waiting colour when its last run found it away. The folder gives first.
 */
@Composable
private fun ComputerLine(on: RunsOn, away: Boolean) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Computer, contentDescription = null, tint = palette.inkFaint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        val parts = listOfNotNull(
            stringResource(R.string.schedule_computer) + ": " + on.deviceName.ifBlank { on.device },
            on.cwd.takeIf { it.isNotBlank() },
            agentModeWords(on.mode),
        )
        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = palette.inkFaint, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (away) {
        Text(
            on.deviceName.ifBlank { on.device } + ": " + stringResource(R.string.schedule_computer_away),
            style = MaterialTheme.typography.bodySmall,
            color = palette.warning,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A run's own line for where it ran: the computer and the folder there. The folder gives first. */
@Composable
private fun RanOnLine(on: RanOn) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Computer, contentDescription = stringResource(R.string.schedule_computer), tint = palette.inkFaint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            listOf(on.deviceName.ifBlank { stringResource(R.string.schedule_computer_gone) }, on.cwd).filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = palette.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A run row's line: the computer's name, and "not linked now" when the run found it away. */
@Composable
private fun ComputerName(on: RunsOn, away: Boolean) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Computer, contentDescription = stringResource(R.string.schedule_computer), tint = palette.inkFaint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            on.deviceName.ifBlank {
                on.device
            },
            style = MaterialTheme.typography.bodySmall,
            color = palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (away) {
            Text(
                " · " + stringResource(R.string.schedule_computer_away),
                style = MaterialTheme.typography.bodySmall,
                color = palette.warning,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun agentModeWords(mode: String): String? = when (mode) {
    "manual" -> stringResource(R.string.mode_manual)
    "edit" -> stringResource(R.string.mode_edit)
    "auto" -> stringResource(R.string.mode_auto)
    else -> null
}

@Composable
internal fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = LocalPalette.current.accent,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp),
    )
}

/**
 * A run: its status (a fixed column, so the times line up), when, the model, and the first
 * lines of its result (model output: plain text, never markup) or why it failed or waits. The
 * whole row opens the run.
 */
@Composable
private fun RunRow(run: ScheduleRun, runsOn: RunsOn?, onOpen: () -> Unit, onOpenReport: (String) -> Unit = {}, models: List<SchedulingModel> = emptyList()) {
    val palette = LocalPalette.current
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceRaised,
        contentColor = palette.ink,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(112.dp)) { StatusChip(run.status, run.missed, run.waitingFor) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ScheduleLogic.moment(run.startedAt ?: run.dueAt) ?: "—", style = MaterialTheme.typography.bodyMedium)
                // Where the run ran (its own word, spec 3.9.0), else which computer it was for --
                // and whether that was away.
                val ran = run.ranOn?.takeIf { it.device.isNotBlank() }
                when {
                    ran != null -> RanOnLine(ran)
                    runsOn != null -> ComputerName(runsOn, away = run.computerAway)
                }
                RunFacts(run, maxLines = 2, models = models)
                run.reportId?.let { report -> ReportLink(onClick = { onOpenReport(report) }) }
            }
        }
    }
}

/** A run that filed a report: the way to it, a tap target of its own inside the run's row. */
@Composable
internal fun ReportLink(onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).heightIn(min = 40.dp).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Summarize, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.run_open_report), style = MaterialTheme.typography.labelLarge, color = palette.accent)
    }
}

/** Under a run's time: the model and why, what it is doing or the trouble, then its note (or the result's first lines). */
@Composable
internal fun RunFacts(run: ScheduleRun, maxLines: Int = Int.MAX_VALUE, withPreview: Boolean = true, models: List<SchedulingModel> = emptyList()) {
    val palette = LocalPalette.current
    // Which connection ran it, where the run says so and two models here share the id.
    val name = models.saidWithConnection(run.model.ref, run.model.label)
    val from = run.model.switchedFrom
    val why = runModelWhy(run.model.reason)
    val model = when {
        name == null -> null
        run.model.reason == "switched" && from != null -> stringResource(R.string.run_model_instead, name, from)
        why != null -> name + " · " + stringResource(why)
        else -> name
    }
    model?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    // A run under way says what it is doing, in the words every client uses (spec 3.4.0).
    if (run.status == "waiting" || run.status == "running") {
        progressLineOf(run.progress)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = palette.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (run.status == "waiting") {
        ScheduleLogic.moment(run.retryAt)?.let {
            Text(stringResource(R.string.run_retry_at, it), style = MaterialTheme.typography.bodySmall, color = palette.warning, maxLines = 1)
        }
    }
    run.error?.text?.takeIf { it.isNotBlank() }?.let {
        val tone = if (run.status == "waiting") palette.inkMuted else palette.danger
        Text(it, style = MaterialTheme.typography.bodySmall, color = tone, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
    // The run's own line for the history (spec 3.8.0): what it found, or why it filed no report.
    // A model's words: plain text. A server before it sends the result's first lines instead.
    if (run.note.isNotBlank()) {
        Text(run.note, style = MaterialTheme.typography.bodySmall, color = palette.ink, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    } else if (withPreview && run.preview.isNotBlank()) {
        Text(run.preview, style = MaterialTheme.typography.bodySmall, color = palette.ink, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * How a run's model was chosen, where that is worth a word (spec 3.9.0): the folder's usual
 * one, the person's default where the folder had none, or a continued conversation's own. A
 * pinned model needs none, and a switched one has its own sentence.
 */
fun runModelWhy(reason: String?): Int? = when (reason) {
    "directory" -> R.string.run_model_directory
    "default" -> R.string.run_model_default
    "session" -> R.string.run_model_session
    else -> null
}

// --- Create and edit ------------------------------------------------------------------------

data class EditState(
    val words: String = "",
    val compiled: ScheduleCompiled? = null,
    val compiling: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val unsupported: Boolean = false,
    /** Notify when (spec 3.8.0): `always`, `when` or `never`, and the person's words for `when` (empty: the default). */
    val notify: String = "when",
    val notifyWhen: String = "",
    /** Whether the instance has Reports (LLeMbas 2.0.0-beta.12): an older one is neither shown nor sent "notify when". */
    val reports: Boolean = false,
    /** The server's default condition in the account's language, when it said one. */
    val notifyDefault: String = "",
    /** Editing: the schedule was read, so the form shows what it really has; or reading it failed, and nothing may be saved over it. */
    val loaded: Boolean = false,
    val loadFailed: Boolean = false,
    /** The person chose a "notify when" themselves. */
    val notifyTouched: Boolean = false,
    /** The type (spec 3.9.0): Agentic runs on [device], in [cwd]; Chat on the server. */
    val agentic: Boolean = false,
    /** The linked computers, and -- for a schedule being edited -- its own, linked now or not. */
    val devices: List<LinkedDevice> = emptyList(),
    val device: String = "",
    val cwd: String = "",
    /** The agent's mode on the computer: `manual`, `edit` or `auto`. */
    val agentMode: String = "edit",
    /** How long an approval waits, in minutes, as typed; empty: the instance's own. */
    val wait: String = "",
    /** An Agentic schedule's model; empty: the folder's usual model. */
    val model: String = "",
    /** [model] is the schedule's own `model_ref` as read: looked up as a ref alone ([modelInfo]). A pick is not. */
    val modelIsRef: Boolean = false,
    /** The models scheduled work may run on (`GET /schedules/models`): never an interactive-only one. */
    val models: List<SchedulingModel> = emptyList(),
    /** The person changed the type or one of its fields themselves. */
    val whereTouched: Boolean = false,
    /** What the schedule being edited was when it was read: Agentic or Chat. */
    val wasAgentic: Boolean = false,
    /** Where the schedule being edited ran, its model and its watched command, as they were read: a save says only what differs. */
    val readWhere: WhereToRun.Computer? = null,
    val readModel: String = "",
    val readWatch: WatchCommand = WatchCommand("", null),
    /** An Agentic schedule's watched command (empty: none), and the seconds it may take, as typed. */
    val watchCommand: String = "",
    val watchTimeout: String = "",
)

/** The agent modes, narrowest first. */
val AGENT_MODES = listOf("manual", "edit", "auto")

/**
 * The modes the form offers for a computer whose widest is [maxMode]: none wider than it
 * (every one where it names none, as an older computer does), and the mode the schedule
 * already has ([current]) whatever the computer says now -- it lowers it itself.
 */
fun modesOffered(maxMode: String, current: String): List<String> {
    val widest = AGENT_MODES.indexOf(maxMode).takeIf { it >= 0 } ?: AGENT_MODES.lastIndex
    return AGENT_MODES.filterIndexed { i, mode -> i <= widest || mode == current }
}

/** Where the form says the schedule runs, as a save would say it. */
val EditState.computer: WhereToRun.Computer get() = WhereToRun.Computer(device, cwd.trim(), agentMode, waitMinutes)

/** The watched command as the form holds it: the seconds only between 1 and 600, and only with a command. */
val EditState.watched: WatchCommand
    get() = watchCommand.trim().let { command -> WatchCommand(command, watchTimeout.trim().toIntOrNull()?.takeIf { command.isNotEmpty() && it in 1..600 }) }

/** An Agentic schedule that watches a command is being made a Chat one: the command cannot go with it. */
val EditState.dropsWatch: Boolean get() = !agentic && wasAgentic && readWatch.command.isNotEmpty()

/** Agentic is offered only while one of the person's computers accepts scheduled work. */
val EditState.agenticOffered: Boolean get() = devices.any { it.scheduled }

/** The computer chosen, when it is one of those listed. */
val EditState.chosenDevice: LinkedDevice? get() = devices.firstOrNull { it.id == device }

/** An approval's wait as a number of minutes, or null for the instance's own (empty, or not a number). */
val EditState.waitMinutes: Int? get() = wait.trim().toIntOrNull()?.takeIf { it > 0 }

/** What an Agentic schedule still lacks before it can be saved: a computer and a full path. */
val EditState.whereComplete: Boolean get() = !agentic || (device.isNotBlank() && cwd.isNotBlank())

/**
 * Where a save says the schedule runs -- its type. A new schedule says a computer when it is
 * Agentic and nothing otherwise (the server's own default is Chat). An edit says only what
 * the form knows and what differs from what it read: nothing where the schedule could not be
 * read, nothing for a schedule whose computer, folder, mode and wait are as they were (so its
 * words can be put right while its computer is not linked), and "the server" only when an
 * Agentic schedule was made a Chat one.
 */
fun whereToSend(state: EditState, editing: Boolean): WhereToRun = when {
    editing && !state.loaded -> WhereToRun.Leave
    state.agentic -> state.computer.takeUnless { editing && it == state.readWhere } ?: WhereToRun.Leave
    editing && state.wasAgentic -> WhereToRun.Server
    else -> WhereToRun.Leave
}

/**
 * The model a save says, or null for none: an Agentic schedule's, when it is new and one was
 * chosen, or when it differs from the one read (the empty one is then said too: back to the
 * folder's usual model). A Chat schedule's model is not this form's to change.
 */
fun modelToSend(state: EditState, editing: Boolean): String? = when {
    !state.agentic || (editing && !state.loaded) -> null
    editing -> state.model.takeIf { it != state.readModel }
    else -> state.model.ifBlank { null }
}

/**
 * The watched command a save says, or null for none: an Agentic schedule's when it differs
 * from the one read (an emptied field is said: watch nothing), a new one's when one was
 * written -- and "watch nothing" for a schedule made Chat that watched a command, which the
 * server would otherwise refuse.
 */
fun watchToSend(state: EditState, editing: Boolean): WatchCommand? = when {
    editing && !state.loaded -> null
    state.agentic -> state.watched.takeIf { if (editing) it != state.readWatch else it.command.isNotEmpty() }
    state.dropsWatch -> WatchCommand("", null)
    else -> null
}

/** The form's model among the models offered: by its ref alone where the schedule itself said one. */
val EditState.modelInfo: SchedulingModel? get() = models.named(model, modelIsRef)

/** A schedule as the form holds where it runs; what the person changed meanwhile stays changed. */
fun EditState.read(s: Schedule): EditState {
    val on = s.runsOn
    val known = devices.any { it.id == on?.device }
    val watch = s.watch?.takeIf { it.kind == "command" }?.let { WatchCommand(it.command.ifBlank { it.target }.trim(), it.timeoutS) } ?: WatchCommand("", null)
    return copy(
        wasAgentic = on != null,
        readWhere = on?.let {
            WhereToRun.Computer(it.device, it.cwd.trim(), it.mode.ifBlank { "edit" }, it.approvalWaitMinutes?.takeIf { minutes -> minutes > 0 })
        },
        readModel = s.modelKey.orEmpty(),
        readWatch = watch,
        // Its own computer is in the list also when it is not linked now, so it can stay chosen.
        devices = if (on == null || known) devices else devices + LinkedDevice(id = on.device, name = on.deviceName),
        agentic = if (whereTouched) agentic else on != null,
        device = if (whereTouched || on == null) device else on.device,
        cwd = if (whereTouched || on == null) cwd else on.cwd,
        agentMode = if (whereTouched || on == null) agentMode else on.mode.ifBlank { agentMode },
        wait = if (whereTouched || on == null) wait else on.approvalWaitMinutes?.toString().orEmpty(),
        // A Chat schedule's own model too: made Agentic, it is shown as the model it keeps.
        // By its connection where the server says it: the form then ticks the right one of two with one id.
        model = if (whereTouched) model else s.modelKey.orEmpty(),
        modelIsRef = if (whereTouched) modelIsRef else !s.modelRef.isNullOrBlank(),
        watchCommand = if (whereTouched) watchCommand else watch.command,
        watchTimeout = if (whereTouched) watchTimeout else watch.timeoutS?.toString().orEmpty(),
    )
}

/** The linked computers as the form lists them, keeping a schedule's own that is not among them. */
fun EditState.listed(linked: List<LinkedDevice>): EditState {
    val own = devices.filter { mine -> linked.none { it.id == mine.id } && mine.id == device }
    val all = linked + own
    // A new Agentic schedule starts on the first computer that accepts scheduled work.
    return copy(devices = all, device = device.ifBlank { all.firstOrNull { it.scheduled }?.id.orEmpty() })
}

/**
 * The `notify` a save sends, or null for none: only to an instance with Reports, and when
 * [editing] only what the form really knows -- the schedule's own value once it was read, or the
 * person's choice. A form that could not read the schedule must not write its default over an
 * "every run" or a "never".
 */
fun notifyToSend(state: EditState, editing: Boolean): String? = when {
    !state.reports -> null
    !editing -> state.notify
    state.loaded || state.notifyTouched -> state.notify
    else -> null
}

class ScheduleEditViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(EditState())
    val state = _state.asStateFlow()
    private var editing: String? = null
    private var started = false

    /** Begin: empty for a new schedule, the words a schedule was made from for one being edited. */
    fun start(id: String?) {
        if (started) return
        started = true
        editing = id
        // "Notify when" belongs to an instance that files reports; one that has no such route
        // would refuse the new values, so it is asked first.
        viewModelScope.launch {
            val has = runCatching { getApplication<Application>().api().reports(unread = true) }.isSuccess
            _state.update { it.copy(reports = has) }
        }
        // The type's choices: the computers (Agentic is offered while one accepts scheduled
        // work) and the models a schedule may run on. Either may be missing on an older server.
        viewModelScope.launch {
            runCatching { getApplication<Application>().api().devices() }.onSuccess { linked -> _state.update { it.listed(linked) } }
        }
        viewModelScope.launch {
            runCatching { getApplication<Application>().api().schedulingModels() }.onSuccess { m -> _state.update { it.copy(models = m.models) } }
        }
        if (id == null) return
        viewModelScope.launch {
            runCatching { getApplication<Application>().api().schedule(id) }.onSuccess { s ->
                _state.update {
                    it.read(s).copy(
                        words = s.request.ifBlank { s.instruction },
                        // What the person chose while it was read stays chosen.
                        notify = if (it.notifyTouched) it.notify else notifyChoice(s.notify),
                        notifyWhen = if (it.notifyTouched) it.notifyWhen else s.notifyWhen,
                        notifyDefault = s.notifyDefault,
                        loaded = true,
                    )
                }
            }.onFailure { e ->
                // Not read: said, and Save waits -- the form would write its own defaults over the schedule.
                _state.update { it.copy(loadFailed = true, error = getApplication<Application>().explain(e)) }
            }
        }
    }

    fun words(text: String) = _state.update { it.copy(words = text, compiled = null) }

    fun notify(value: String) = _state.update { it.copy(notify = notifyChoice(value), notifyTouched = true) }

    fun notifyWhen(text: String) = _state.update { it.copy(notifyWhen = text, notifyTouched = true) }

    /** A change to the type or one of its fields: the person's, so a schedule read later does not undo it. */
    fun where(change: (EditState) -> EditState) = _state.update { change(it).copy(whereTouched = true, error = null) }

    /** The chosen computer, asked for a directory (`""`: its places), for the folder picker. */
    suspend fun directories(path: String): DeviceDirectory {
        val device = _state.value.device.ifBlank { return DeviceDirectory(code = "device_not_linked") }
        return getApplication<Application>().api().deviceDirectories(device, path)
    }

    /** The server reads the words: the title, the instruction, the rule and the next runs. */
    fun preview() {
        val words = _state.value.words.trim()
        if (words.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(compiling = true, error = null) }
            try {
                val compiled = getApplication<Application>().api().compileSchedule(words)
                _state.update { it.copy(compiled = compiled, compiling = false) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(compiling = false, unsupported = e.unsupported(), error = if (e.unsupported()) null else getApplication<Application>().explain(e))
                }
            }
        }
    }

    fun save(then: (String) -> Unit) {
        val compiled = _state.value.compiled?.takeIf { it.savable } ?: return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                val now = _state.value
                val saved = getApplication<Application>().api().saveSchedule(
                    compiled,
                    now.words.trim(),
                    editing,
                    notify = notifyToSend(now, editing = editing != null),
                    notifyWhen = now.notifyWhen,
                    where = whereToSend(now, editing = editing != null),
                    model = modelToSend(now, editing = editing != null),
                    watch = watchToSend(now, editing = editing != null),
                )
                then(saved.id)
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = getApplication<Application>().explain(e)) }
            }
        }
    }
}

@Composable
fun ScheduleEditScreen(
    id: String?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    model: ScheduleEditViewModel = viewModel(key = "schedule-edit-${id ?: "new"}"),
) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(id) { model.start(id) }
    ScheduleEditContent(
        state,
        editing = id != null,
        onBack = onBack,
        onWords = model::words,
        onPreview = model::preview,
        onSave = { model.save(onSaved) },
        onNotify = model::notify,
        onNotifyWhen = model::notifyWhen,
        onWhere = model::where,
        directories = model::directories,
    )
}

/**
 * A schedule in words: the person says when and what, the server reads it, and the preview
 * shows what it understood -- the title, the rule in words, the instruction, the next five runs
 * -- before anything is saved. When it could not make out all of it, it says why, and Save
 * waits for words it can. Save stays at the foot, out of the way of the keyboard.
 */
@Composable
fun ScheduleEditContent(
    state: EditState,
    editing: Boolean,
    onBack: () -> Unit = {},
    onWords: (String) -> Unit = {},
    onPreview: () -> Unit = {},
    onSave: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    onNotifyWhen: (String) -> Unit = {},
    onWhere: ((EditState) -> EditState) -> Unit = {},
    directories: suspend (String) -> DeviceDirectory = { DeviceDirectory() },
) {
    val palette = LocalPalette.current
    Scaffold(
        containerColor = palette.bg,
        topBar = { BackBar(stringResource(if (editing) R.string.schedule_edit else R.string.schedule_new), onBack) },
        bottomBar = {
            Box(Modifier.background(palette.bg).navigationBarsPadding().imePadding().padding(16.dp)) {
                Button(
                    onClick = onSave,
                    enabled = state.compiled?.savable == true && !state.saving && !state.loadFailed && state.whereComplete,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.save)) }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The type comes first: it decides where the task runs and what else the form asks.
            // Not until a schedule being edited has been read: a choice made before would be the form's guess.
            TypeChoice(state, onWhere, ready = !editing || state.loaded)
            if (state.agentic) OnComputer(state, onWhere, directories)
            Text(stringResource(R.string.schedule_words_hint), style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted)
            OutlinedTextField(
                value = state.words,
                onValueChange = onWords,
                minLines = 3,
                placeholder = { Text(stringResource(R.string.schedule_words_example)) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = onPreview,
                enabled = state.words.isNotBlank() && !state.compiling,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                if (state.compiling) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.schedule_preview))
            }
            if (state.unsupported) Text(stringResource(R.string.scheduled_unsupported), color = palette.inkMuted)
            state.error?.let { Text(it, color = palette.danger, style = MaterialTheme.typography.bodyMedium) }
            state.compiled?.let { Understood(it) }
            if (state.reports) NotifyWhen(state.notify, state.notifyWhen, state.notifyDefault, onNotify, onNotifyWhen)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * The type (spec 3.9.0): Chat runs on the server, Agentic on one of the person's computers, each
 * with one line saying what that means. Agentic cannot be chosen while no computer accepts
 * scheduled work, and says so; one that is Agentic already stays shown as it is.
 */
@Composable
private fun TypeChoice(state: EditState, onWhere: ((EditState) -> EditState) -> Unit, ready: Boolean = true) {
    val palette = LocalPalette.current
    val offered = ready && (state.agenticOffered || state.agentic)
    Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceRaised, contentColor = palette.ink, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.schedule_type),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent,
                    modifier = Modifier.weight(1f),
                )
                // The schedule is still being read: its type is not known yet, and not to be chosen.
                // (Not in a preview or a screenshot: an animation that never ends never lets the picture be taken.)
                if (!ready && !state.loadFailed && !LocalInspectionMode.current) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            }
            ChoiceRow(
                selected = ready && !state.agentic,
                enabled = ready,
                title = stringResource(R.string.schedule_chat),
                line = stringResource(R.string.schedule_chat_line),
                onClick = { onWhere { it.copy(agentic = false) } },
            )
            ChoiceRow(
                selected = ready && state.agentic,
                enabled = offered,
                title = stringResource(R.string.schedule_agentic),
                line = stringResource(if (offered || !ready) R.string.schedule_agentic_line else R.string.schedule_agentic_unavailable),
                onClick = { onWhere { it.copy(agentic = true) } },
            )
            if (state.dropsWatch) {
                Text(
                    stringResource(R.string.schedule_chat_drops_watch),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.warning,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** One choice of a few: the radio button keeps its size, the words give. The whole row is the target. */
@Composable
private fun ChoiceRow(selected: Boolean, title: String, line: String?, onClick: () -> Unit, enabled: Boolean = true) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(
            enabled = enabled,
            onClick = onClick,
        ).heightIn(min = 56.dp).padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) palette.ink else palette.inkFaint)
            line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.inkMuted) }
        }
    }
}

/**
 * An Agentic schedule's own fields: the computer, the folder there (the picker, or a typed
 * path), the mode, how long an approval waits, and the model -- the folder's usual one unless
 * another is chosen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnComputer(state: EditState, onWhere: ((EditState) -> EditState) -> Unit, directories: suspend (String) -> DeviceDirectory) {
    val palette = LocalPalette.current
    var browsing by remember { mutableStateOf(false) }
    var choosingModel by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceRaised, contentColor = palette.ink, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp)) {
            FieldLabel(stringResource(R.string.schedule_computer))
            state.devices.forEach { d ->
                // A computer that does not accept scheduled work cannot be chosen; the one the
                // schedule already has stays shown, whatever it says now.
                val mine = d.id == state.device
                ChoiceRow(
                    selected = mine,
                    enabled = d.scheduled || mine,
                    title = d.label,
                    line = if (d.scheduled) null else stringResource(R.string.schedule_computer_refuses),
                    onClick = { onWhere { it.copy(device = d.id) } },
                )
            }
            Text(
                stringResource(R.string.schedule_computer_hint),
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkMuted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            FieldLabel(stringResource(R.string.schedule_folder))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.cwd,
                    onValueChange = { text -> onWhere { it.copy(cwd = text) } },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.directory_path)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { browsing = true }, enabled = state.device.isNotBlank()) {
                    Icon(Icons.Filled.Folder, contentDescription = stringResource(R.string.directory_browse), tint = palette.accent)
                }
            }

            FieldLabel(stringResource(R.string.schedule_agent_mode))
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Only the modes the chosen computer allows, and the one the schedule has.
                modesOffered(state.chosenDevice?.maxMode.orEmpty(), state.agentMode).forEach { value ->
                    FilterChip(
                        selected = state.agentMode == value,
                        onClick = { onWhere { it.copy(agentMode = value) } },
                        label = { Text(agentModeWords(value) ?: value) },
                    )
                }
            }
            Text(
                stringResource(R.string.schedule_agent_mode_hint),
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkMuted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            FieldLabel(stringResource(R.string.schedule_approval_wait))
            OutlinedTextField(
                value = state.wait,
                onValueChange = { text -> onWhere { it.copy(wait = text.filter(Char::isDigit).take(4)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = { Text(stringResource(R.string.schedule_approval_wait_hint)) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )

            FieldLabel(stringResource(R.string.schedule_watching_command))
            OutlinedTextField(
                value = state.watchCommand,
                onValueChange = { text -> onWhere { it.copy(watchCommand = text.take(1000)) } },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.schedule_watch_command_hint)) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            if (state.watchCommand.isNotBlank()) {
                FieldLabel(stringResource(R.string.schedule_watch_timeout))
                OutlinedTextField(
                    value = state.watchTimeout,
                    onValueChange = { text -> onWhere { it.copy(watchTimeout = text.filter(Char::isDigit).take(3)) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(stringResource(R.string.schedule_watch_timeout_hint)) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }

            FieldLabel(stringResource(R.string.model))
            Row(
                Modifier.fillMaxWidth().clickable { choosingModel = true }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        state.modelInfo?.titleAmong(state.models)
                            ?: state.model.ifBlank { stringResource(R.string.schedule_folder_model) },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(stringResource(R.string.schedule_folder_model_hint), style = MaterialTheme.typography.bodySmall, color = palette.inkMuted)
                }
                Spacer(Modifier.width(12.dp))
                Icon(Icons.Filled.Tune, contentDescription = null, tint = palette.inkMuted)
            }
        }
    }
    if (browsing) {
        DirectoryPicker(
            title = state.chosenDevice?.label ?: stringResource(R.string.schedule_folder),
            initial = state.cwd,
            load = directories,
            onPick = { path ->
                onWhere { it.copy(cwd = path) }
                browsing = false
            },
            onDismiss = { browsing = false },
        )
    }
    if (choosingModel) {
        AlertDialog(
            onDismissRequest = { choosingModel = false },
            title = { Text(stringResource(R.string.model)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // A row of the list is picked by its key; the schedule's own model stays the ref it was read as.
                    val pick: (String, Boolean) -> Unit = { id, isRef ->
                        onWhere { it.copy(model = id, modelIsRef = isRef) }
                        choosingModel = false
                    }
                    ChoiceRow(selected = state.model.isBlank(), title = stringResource(R.string.schedule_folder_model), line = null, onClick = {
                        pick("", false)
                    })
                    // The schedule's own model stays offered where the instance no longer lists it: the server says why on Save.
                    val own = state.model.takeIf { m -> m.isNotBlank() && state.modelInfo == null }
                    own?.let { ChoiceRow(selected = true, title = it, line = null, onClick = { pick(it, state.modelIsRef) }) }
                    // A schedule that says its connection ticks that row or none; one that says only an id, the first with it.
                    val chosen = state.modelInfo?.key
                    state.models.distinctBy { it.key }.forEach { m ->
                        ChoiceRow(selected = chosen == m.key, title = m.titleAmong(state.models), line = null, onClick = { pick(m.key, false) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingModel = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = LocalPalette.current.accent,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/**
 * Notify when: every run, when the person's own words hold, or never -- each with one line
 * saying what it does. A report is what tells the person; a run without one is a line in the
 * task's history. "When…" opens a field with the default already in it.
 */
@Composable
private fun NotifyWhen(notify: String, words: String, default: String, onNotify: (String) -> Unit, onWords: (String) -> Unit) {
    val palette = LocalPalette.current
    val choices = listOf(
        Triple("always", R.string.notify_every_run, R.string.notify_every_run_line),
        Triple("when", R.string.notify_when_option, R.string.notify_when_line),
        Triple("never", R.string.notify_never_option, R.string.notify_never_line),
    )
    Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceRaised, contentColor = palette.ink, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(
                stringResource(R.string.notify_when),
                style = MaterialTheme.typography.labelLarge,
                color = palette.accent,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            choices.forEach { (value, title, line) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onNotify(value) }.heightIn(min = 56.dp).padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = notify == value, onClick = { onNotify(value) })
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(line), style = MaterialTheme.typography.bodySmall, color = palette.inkMuted)
                    }
                }
                if (value == "when" && notify == "when") {
                    val usual = default.ifBlank { stringResource(R.string.notify_when_default) }
                    OutlinedTextField(
                        // Empty is allowed and means the default, which stands there as the placeholder.
                        value = words,
                        onValueChange = onWords,
                        label = { Text(stringResource(R.string.notify_when_label)) },
                        placeholder = { Text(usual) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }
}

/** What the server made of the words. The title and instruction are a model's: plain text. */
@Composable
private fun Understood(c: ScheduleCompiled) {
    val palette = LocalPalette.current
    Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceRaised, contentColor = palette.ink, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.schedule_understood), style = MaterialTheme.typography.labelLarge, color = palette.accent)
            c.reason?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.warning) }
            if (c.title.isNotBlank()) Text(c.title, style = MaterialTheme.typography.titleMedium)
            c.description?.takeIf { it.isNotBlank() }?.let { words ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(words, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
            if (c.instruction.isNotBlank()) Text(c.instruction, style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted)
            val next = ScheduleLogic.upcoming(c.nextRuns)
            if (next.isNotEmpty()) {
                Text(
                    stringResource(R.string.schedule_next_runs),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
                next.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
