package eu.llembas.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import eu.llembas.android.api.Chat
import eu.llembas.android.api.Folder
import eu.llembas.android.api.safeId
import eu.llembas.android.auth.Instance
import eu.llembas.android.auth.Prefs
import eu.llembas.android.push.Notifications
import eu.llembas.android.push.Push
import eu.llembas.android.ui.chat.ChatScreen
import eu.llembas.android.ui.files.FileCache
import eu.llembas.android.ui.files.FilesScreen
import eu.llembas.android.ui.home.ArchivedScreen
import eu.llembas.android.ui.home.ChatsViewModel
import eu.llembas.android.ui.home.DrawerActions
import eu.llembas.android.ui.home.DrawerContent
import eu.llembas.android.ui.memory.MemoryScreen
import eu.llembas.android.ui.reports.ReportScreen
import eu.llembas.android.ui.reports.ReportsScreen
import eu.llembas.android.ui.scheduled.RunScreen
import eu.llembas.android.ui.scheduled.ScheduleEditScreen
import eu.llembas.android.ui.scheduled.ScheduleScreen
import eu.llembas.android.ui.scheduled.ScheduledScreen
import eu.llembas.android.ui.scheduled.SchedulingModelsScreen
import eu.llembas.android.ui.settings.McpScreen
import eu.llembas.android.ui.settings.SettingsScreen
import eu.llembas.android.ui.signin.SignInScreen
import eu.llembas.android.ui.signin.SignedOutScreen
import eu.llembas.android.ui.theme.LembasTheme
import eu.llembas.android.update.ReleaseCheck
import eu.llembas.android.wake.WakeBootReceiver
import eu.llembas.android.wake.WakeEngine
import eu.llembas.android.wake.WakeWordService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private data class Loaded(val instance: Instance?)

/** Where a notification (or the assistant, or a share) asked the app to open. */
private data class Opening(val chat: String?, val schedule: String?, val run: String? = null, val instance: String? = null, val report: String? = null)

class MainActivity : ComponentActivity() {
    /** A chat or a schedule a notification, the assistant or a share asked to open; consumed once. */
    private val opening = mutableStateOf<Opening?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.getStringExtra(Notifications.EXTRA_INSTANCE).isNullOrBlank()) {
            lifecycleScope.launch { lembas.instances.resetToDefault() }
        }
        take(intent)
        followLanguage()
        // At most once a day, and only while Settings › About says so (update/ReleaseCheck.kt).
        lifecycleScope.launch { runCatching { ReleaseCheck(this@MainActivity).daily() } }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent {
            val prefs by lembas.instances.prefs.collectAsState(initial = Prefs())
            LembasTheme(prefs.theme) {
                Surface(Modifier.fillMaxSize()) { Root(opening.value) { opening.value = null } }
            }
        }
    }

    /**
     * A wake word that is on, but whose service the phone stopped, listens again -- each time the
     * app comes to the screen, which is also when a microphone permission given or taken in the
     * system's settings is noticed ([WakeWordService.start] says which it is).
     */
    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            if (WakeEngine.AVAILABLE && lembas.instances.prefs.first().wakeWord) WakeWordService.start(this@MainActivity)
        }
    }

    /**
     * Keep the app in the language Settings › Language says: the account's by default. A
     * language chosen for the app in the system's own settings (Android 13+) since the app last
     * set one is the person's choice, and is kept as such.
     */
    private fun followLanguage() {
        lifecycleScope.launch {
            val store = lembas.instances
            val system = AppLanguage.systemChoice(this@MainActivity)
            if (system != null && system != AppLanguage.applied(this@MainActivity).orEmpty()) {
                store.savePrefs { it.copy(language = system.ifEmpty { AppLanguage.PHONE }) }
            }
            store.prefs
                .map { AppLanguage.effective(it.language, it.accountLanguage) }
                .distinctUntilChanged()
                .collect { AppLanguage.apply(applicationContext, it, this@MainActivity) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent?) {
        // "Tap to listen again" after a restart: the app is on screen now, so the microphone
        // service may start.
        if (intent?.getBooleanExtra(WakeBootReceiver.EXTRA_RESUME, false) == true) {
            lifecycleScope.launch { if (lembas.instances.prefs.first().wakeWord) WakeWordService.start(this@MainActivity) }
        }
        // Extras are whatever the sender put there (this activity can be started from outside):
        // only ids that look like ids go on to become routes.
        val chat = safeId(intent?.getStringExtra(Notifications.EXTRA_CHAT))
        val schedule = safeId(intent?.getStringExtra(Notifications.EXTRA_SCHEDULE))
        val run = safeId(intent?.getStringExtra(Notifications.EXTRA_RUN))
        val instance = intent?.getStringExtra(Notifications.EXTRA_INSTANCE)
        val report = safeId(intent?.getStringExtra(Notifications.EXTRA_REPORT))
        if (chat == null && schedule == null && report == null) return
        opening.value = Opening(chat, schedule, run, instance, report)
        // A notification from another of the person's instances: that one comes into use, and
        // its pages (keyed by the instance) open what was asked.
        if (instance != null) {
            lifecycleScope.launch {
                if (lembas.instances.active.first()?.id != instance && Push.instance(this@MainActivity, instance) != null) {
                    lembas.instances.use(instance)
                }
            }
        }
    }

    @Composable
    private fun Root(open: Opening?, opened: () -> Unit) {
        // null while the store is read; then the instance in use, which may be none.
        val loaded by remember { lembas.instances.active.map { Loaded(it) } }.collectAsState(initial = null)
        val instance = loaded?.instance
        when {
            loaded == null -> Box(Modifier.fillMaxSize())
            instance == null -> SignInScreen()
            else -> key(instance.id) { Signed(instance, open, opened) }
        }
    }

    /**
     * The instance in use: its pages, and over them the way back in when the instance signed
     * this phone out (it refused the token). The pages stay underneath as they were -- a message
     * half written is there again after the sign-in -- and ask the instance nothing meanwhile
     * (no client is handed out for a signed-out instance). An instance that was signed out
     * before its pages were ever up has none to keep: they are made after the sign-in.
     */
    @Composable
    private fun Signed(instance: Instance, open: Opening?, opened: () -> Unit) {
        val scope = rememberCoroutineScope()
        var up by rememberSaveable { mutableStateOf(false) }
        if (!instance.signedOut && !up) SideEffect { up = true }
        Box(Modifier.fillMaxSize()) {
            if (up || !instance.signedOut) Home(instance, open, opened)
            if (instance.signedOut) {
                val all by lembas.instances.instances.collectAsState(initial = emptyList())
                SignedOutScreen(
                    instance = instance,
                    others = all.filter { it.id != instance.id },
                    onUse = { other ->
                        scope.launch {
                            lembas.instances.use(other.id)
                            FileCache.clear(this@MainActivity)
                        }
                    },
                    onRemove = {
                        scope.launch {
                            Push.disable(this@MainActivity, instance)
                            lembas.instances.remove(instance.id)
                            // The copies of the account's files this phone held go with it.
                            FileCache.clear(this@MainActivity)
                        }
                    },
                )
            }
        }
    }

    /**
     * The signed-in app: a new chat first, as the AI apps open, with every chat, Files,
     * Scheduled and Settings in the navigation drawer. A chat or a new chat is a top-level
     * page (opening one replaces the last; Back leaves the app); Files, Scheduled and
     * Settings open over it and Back returns.
     */
    @Composable
    private fun Home(instance: Instance, open: Opening?, opened: () -> Unit) {
        val nav = rememberNavController()
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        // One list per instance: what was read of one instance (its chats, its badge, whether it
        // was refused as too old) is never shown, or held against, another after a switch.
        val chats: ChatsViewModel = viewModel(key = "chats:" + instance.id)
        val list by chats.state.collectAsStateWithLifecycle()
        val instances by lembas.instances.instances.collectAsState(initial = emptyList())
        val defaultInstance by lembas.instances.defaultInstance.collectAsState(initial = null)
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        val current = entry?.arguments?.getString("id")?.takeIf { route == "chat/{id}" }
        val top: (String) -> Unit = { target ->
            scope.launch { drawer.close() }
            nav.navigate(target) {
                popUpTo(nav.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
        val over: (String) -> Unit = { target ->
            scope.launch { drawer.close() }
            nav.navigate(target)
        }
        // The account's language, which the app follows unless Settings › Language says
        // otherwise. Read once per instance in use; kept, so the next start has it at once.
        LaunchedEffect(instance.id) {
            val cached = lembas.instances.prefs.first().forInstance(instance.id).accountLanguage
            if (cached.isNotBlank()) {
                lembas.instances.savePrefs { it.copy(accountLanguage = cached) }
            }
            runCatching { lembas.instances.clientFor(instance).me() }.onSuccess { me ->
                me.accountLanguage?.let { language ->
                    lembas.instances.savePrefs { p ->
                        p.withInstance(instance.id) { it.copy(accountLanguage = language) }.copy(accountLanguage = language)
                    }
                }
            }
        }
        // The list is read again each time the drawer opens, so a new title or a finished
        // reply's dot is there without a pull.
        // While it is open the list follows the replies; closed, nothing reads it.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(drawer.isOpen) {
            chats.shown(drawer.isOpen)
            if (drawer.isOpen) {
                chats.load()
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { chats.watchRunning() }
            }
        }
        // The chat on screen: the end of its reply is not something new in the list.
        LaunchedEffect(current) { chats.open = current }
        // The badge on Reports follows the instance while the app is in front.
        LaunchedEffect(instance.id) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { chats.watchReports() } }
        LaunchedEffect(open) {
            open?.let {
                // Meant for another instance: left for that one's pages, once it is in use.
                if (it.instance != null && it.instance != instance.id) return@let
                when {
                    it.chat != null -> top("chat/${it.chat}")

                    it.report != null -> over("report/${it.report}")

                    it.schedule != null -> {
                        over("schedule/${it.schedule}")
                        it.run?.let { run -> over("schedule/${it.schedule}/run/$run") }
                    }
                }
                opened()
            }
        }
        val actions = remember {
            object : DrawerActions {
                override fun newChat() = top("new")

                override fun newAgentChat() = top("new-agent")

                override fun open(chatId: String) = top("chat/$chatId")

                override fun archive(chat: Chat) = chats.archive(chat)

                override fun pin(chat: Chat, pinned: Boolean) = chats.pin(chat, pinned)

                override fun move(chat: Chat, folderId: String?) = chats.move(chat, folderId)

                override fun newFolder(name: String, then: Chat?) = chats.newFolder(name, then)

                override fun renameFolder(folder: Folder, name: String) = chats.renameFolder(folder, name)

                override fun toggleFolder(folder: Folder) = chats.toggleFolder(folder)

                override fun deleteFolder(folder: Folder) = chats.deleteFolder(folder)

                override fun files() = over("files")

                override fun scheduled() = over("scheduled")

                override fun reports() = over("reports")

                override fun archived() = over("archived")

                override fun memory() = over("memory")

                override fun settings() = over("settings")

                override fun useInstance(instance: Instance) {
                    scope.launch {
                        drawer.close()
                        lembas.instances.use(instance.id)
                        FileCache.clear(this@MainActivity)
                    }
                }

                override fun addInstance() = over("add")

                override fun more() = chats.more()

                override fun retry() = chats.load()

                override fun search(query: String) = chats.search(query)
            }
        }
        // The title of each report whose conversation was opened, by its chat: what that chat's bar says.
        val reportTitles = remember { mutableStateMapOf<String, String>() }
        val menu: () -> Unit = { scope.launch { drawer.open() } }
        val filesAt: (String) -> Unit = { folder -> over("files-at/" + Uri.encode(folder)) }
        ModalNavigationDrawer(
            drawerState = drawer,
            // The drawer opens by a swipe only from a chat: elsewhere the swipe is Back's.
            gesturesEnabled = drawer.isOpen || route == "new" || route == "new-agent" || route == "chat/{id}",
            drawerContent = {
                DrawerContent(
                    list,
                    current,
                    listOf(instance.name, instance.email).filter { it.isNotBlank() }.joinToString(" · "),
                    actions,
                    instances = instances,
                    activeInstance = instance,
                    defaultInstanceId = defaultInstance?.id,
                )
            },
        ) {
            NavHost(nav, startDestination = "new") {
                composable("new") {
                    ChatScreen(
                        chatId = null,
                        onKind = { agent -> if (agent) top("new-agent") },
                        onMenu = menu,
                        onNewChat = { top("new") },
                        onLeave = { top("new") },
                        onOpened = { id -> top("chat/$id") },
                        onFiles = filesAt,
                    )
                }
                composable("new-agent") {
                    ChatScreen(
                        chatId = null,
                        agent = true,
                        onKind = { agent -> if (!agent) top("new") },
                        onMenu = menu,
                        onNewChat = { top("new") },
                        onLeave = { top("new") },
                        onOpened = { id -> top("chat/$id") },
                    )
                }
                composable("chat/{id}") { e ->
                    ChatScreen(
                        chatId = e.arguments?.getString("id"),
                        onMenu = menu,
                        onNewChat = { top("new") },
                        onLeave = { top("new") },
                        onFiles = filesAt,
                    )
                }
                composable("files") { FilesScreen(onBack = { nav.popBackStack() }) }
                // Files at a folder: where a generated file's "Open in Files" leads.
                composable("files-at/{at}") { e -> FilesScreen(onBack = { nav.popBackStack() }, start = e.arguments?.getString("at")) }
                composable("mcp") { McpScreen(onBack = { nav.popBackStack() }) }
                composable("archived") {
                    ArchivedScreen(onBack = { nav.popBackStack() }, onOpen = { top("chat/$it") }, onRestored = { chats.load() })
                }
                composable("memory") { MemoryScreen(onBack = { nav.popBackStack() }) }
                composable("reports") { ReportsScreen(onBack = { nav.popBackStack() }, onOpen = { over("report/$it") }) }
                composable("report/{id}") { e ->
                    ReportScreen(
                        e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onReply = { chat, title ->
                            reportTitles[chat] = title
                            over("report-chat/$chat")
                        },
                    )
                }
                // A report's conversation: the ordinary chat screen, entered from the report and
                // left back to it. It is not among the chats (the server keeps it under Reports),
                // so nothing here puts it into the drawer's list either.
                composable("report-chat/{id}") { e ->
                    val id = e.arguments?.getString("id")
                    ChatScreen(
                        chatId = id,
                        onMenu = { nav.popBackStack() },
                        onNewChat = { top("new") },
                        onLeave = { nav.popBackStack() },
                        report = reportTitles[id].orEmpty(),
                        onFiles = filesAt,
                    )
                }
                composable("scheduled") {
                    ScheduledScreen(
                        onBack = { nav.popBackStack() },
                        onOpen = { over("schedule/$it") },
                        onNew = { over("schedule-new") },
                        onModels = { over("scheduled-models") },
                    )
                }
                composable("scheduled-models") {
                    SchedulingModelsScreen(onBack = { nav.popBackStack() })
                }
                composable("schedule/{id}") { e ->
                    val id = e.arguments?.getString("id").orEmpty()
                    ScheduleScreen(
                        id,
                        onBack = { nav.popBackStack() },
                        onEdit = { over("schedule-edit/$it") },
                        onOpenRun = { run -> over("schedule/$id/run/$run") },
                        onOpenReport = { report -> over("report/$report") },
                    )
                }
                composable("schedule/{id}/run/{run}") { e ->
                    RunScreen(
                        e.arguments?.getString("id").orEmpty(),
                        e.arguments?.getString("run").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onOpenChat = { top("chat/$it") },
                        onOpenReport = { over("report/$it") },
                    )
                }
                composable("schedule-new") {
                    ScheduleEditScreen(null, onBack = { nav.popBackStack() }, onSaved = { id ->
                        nav.navigate("schedule/$id") { popUpTo("schedule-new") { inclusive = true } }
                    })
                }
                composable("schedule-edit/{id}") { e ->
                    ScheduleEditScreen(e.arguments?.getString("id"), onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() })
                }
                composable("settings") {
                    SettingsScreen(onBack = { nav.popBackStack() }, onAddInstance = { over("add") }, onMcp = { over("mcp") })
                }
                // Signing in to one more instance makes it the one in use, which starts a
                // fresh navigation for it (the `key` above).
                composable("add") { SignInScreen(onDone = { nav.popBackStack() }, onCancel = { nav.popBackStack() }) }
            }
        }
    }
}
