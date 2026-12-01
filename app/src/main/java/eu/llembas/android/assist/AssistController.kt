package eu.llembas.android.assist

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.SystemClock
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import eu.llembas.android.MainActivity
import eu.llembas.android.R
import eu.llembas.android.api.ApiClient
import eu.llembas.android.api.ApiException
import eu.llembas.android.api.Card
import eu.llembas.android.api.CardAnswer
import eu.llembas.android.api.LiveReply
import eu.llembas.android.api.MediaFor
import eu.llembas.android.api.ModelInfo
import eu.llembas.android.api.Step
import eu.llembas.android.api.StreamClient
import eu.llembas.android.api.named
import eu.llembas.android.lembas
import eu.llembas.android.notify.NotificationAccess
import eu.llembas.android.notify.NotificationReader
import eu.llembas.android.push.Notifications
import eu.llembas.android.ui.explain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream

/** One question asked in the sheet and its answer: written now ([reply]), or read back ([earlier]). */
data class AssistTurn(val question: String, val reply: LiveReply? = null, val earlier: List<Step> = emptyList()) {
    val steps: List<Step> get() = reply?.finished?.steps ?: reply?.shown ?: earlier
    val writing: Boolean get() = reply != null && reply.finished == null && !reply.closed
}

/**
 * A question that waits for the phone to be unlocked: its [text], or -- heard where the instance
 * writes speech down -- its recording ([wav]), which stays on the phone until then.
 */
class Held(val text: String, val wav: ByteArray?, val spoken: Boolean)

/** Whether the instance answers: being asked, yes, or no (and why). */
enum class Connection { Checking, Online, Offline }

/** The last chat the assistant made, offered to be continued. */
data class LastAssist(val chatId: String, val title: String, val at: Long)

data class AssistUiState(
    val signedIn: Boolean = true,
    val instanceName: String = "",
    val connection: Connection = Connection.Checking,
    val models: List<ModelInfo> = emptyList(),
    val modelId: String? = null,
    /** [modelId] is a continued chat's own `model_ref`: looked up as a ref alone, never as an id. */
    val modelIsRef: Boolean = false,
    val listening: Boolean = false,
    /** The words heard so far, while listening and while the last of them is written down. */
    val heard: String = "",
    /** How loud the microphone hears it, 0..1. */
    val level: Float = 0f,
    val busy: Boolean = false,
    val turns: List<AssistTurn> = emptyList(),
    val chatId: String? = null,
    val error: String? = null,
    /** Whether the screen goes with the question. Off until the person turns it on, every time. */
    val includeScreen: Boolean = false,
    val screenText: Boolean = false,
    val screenshot: Bitmap? = null,
    val last: LastAssist? = null,
    /** Whether a spoken question is answered aloud too. */
    val voiceReply: Boolean = true,
    /** Whether the instance can read aloud (its text-to-speech, for this account). */
    val canSpeak: Boolean = false,
    val speaking: Boolean = false,
    /** Whether anything can turn speech into words: the instance's speech-to-text, or the phone's. */
    val canListen: Boolean = true,
    /**
     * A spoken conversation: after each spoken answer is read aloud, the sheet listens again --
     * until the person says stop, taps End, types, or says nothing.
     */
    val conversation: Boolean = false,
    /** Whether the person let the assistant read the notifications when asked (Settings and Android both). */
    val canReadNotifications: Boolean = false,
    /**
     * A question that waits for the phone to be unlocked: typed over the lock screen, or heard
     * there by the phone's own recogniser -- the person's own words and nothing from the
     * account. Asked once the phone is unlocked.
     */
    val waiting: String = "",
    /**
     * A question heard over the lock screen that waits as a recording, on the phone: the
     * instance writes speech down, and nothing goes to the instance while the phone is locked.
     */
    val waitingRecording: Boolean = false,
) {
    /** Whether a question waits for the unlock, as words or as a recording. */
    val held: Boolean get() = waiting.isNotBlank() || waitingRecording

    val screenAvailable: Boolean get() = screenText || screenshot != null
    val modelInfo: ModelInfo? get() = models.named(modelId, modelIsRef)
    val empty: Boolean get() = turns.isEmpty()
}

/**
 * What the sheet can do. Every method does nothing by default, so the screenshot tests can draw
 * the sheet with no controller behind it.
 */
interface AssistActions {
    fun listen() {}
    fun heard() {}
    fun type() {}
    fun ask(question: String) {}
    fun includeScreen(on: Boolean) {}
    fun quick(prompt: String) {}
    fun continueLast() {}
    fun newChat() {}
    fun pickModel(id: String) {}
    fun voiceReply(on: Boolean) {}
    fun readAloud() {}
    fun stopReading() {}
    fun endConversation() {}
    fun summariseNotifications() {}
    fun answerCard(card: Card, answer: CardAnswer) {}
}

/**
 * The assistant: take a question -- spoken or typed -- start a chat with it on the instance (or
 * carry on the one this sheet is in), and stream the answer back into the sheet. Shared by the
 * voice-interaction session (power button, assist gesture) and [AssistActivity] (the tile, the
 * shortcut, the lock-screen path), so both behave the same.
 *
 * A chat it makes is an ordinary one: in the list on the phone and on the web afterwards, and
 * "Open in app" continues it there. Settings' "assistant chats are temporary" makes them
 * temporary instead.
 *
 * Speech in is Settings › Voice input: the instance's speech-to-text (the words are written down
 * a moment behind, from the recording so far, and a pause in speech sends it), or the phone's
 * own recogniser (the words as they are said). Speech out is the instance's text-to-speech.
 */
class AssistController(
    private val context: Context,
    private val scope: CoroutineScope,
    /**
     * Whether the phone is locked, asked each time it matters. While it is, nothing goes to the
     * instance from here: no question, no recording to write down, not even "which models".
     */
    private val locked: () -> Boolean = { context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true },
) : AssistActions {
    private val _state = MutableStateFlow(AssistUiState())
    val state = _state.asStateFlow()
    private val recorder = Recorder(scope)
    private val phone = PhoneRecognizer(context)
    private val speaker = Speaker(context)
    private val route = HeadsetRoute(context)
    private var following: Job? = null
    private var hearing: Job? = null

    /** The ear for the end of speech, while the instance's speech-to-text listens. */
    private var ear: EndOfSpeech? = null
    private var usingPhone = false
    private var screenText: String? = null
    private var stt: Boolean? = null

    /** The instance this assistant sheet speaks to (the default instance). */
    private var targetId: String? = null

    /** The account's own default model, as the instance said it: what "Instance default" means. */
    private var accountDefault: String? = null

    /**
     * The model a new chat starts on (Settings › Assistant › Assistant model). The sheet's
     * [AssistUiState.modelId] is the model of the chat it is in, which for a continued chat is
     * that chat's own; a new chat goes back to this one.
     */
    private var newChatModel: String? = null

    /** The question that waits for the unlock ([hold]). */
    private var held: Held? = null

    /** Whether the question that waits was spoken. */
    val heldSpoken: Boolean get() = held?.spoken == true

    /** When the phone's recogniser last gave a sign of somebody speaking (elapsed ms). */
    private var phoneActiveAt = 0L

    /** What the phone itself knows: Settings, the instance's name. */
    private val local: Job

    /** What the instance says -- its models, what it offers: asked only once the phone is unlocked. */
    private var remote: Job? = null

    init {
        local = scope.launch {
            loadLocal()
            if (!locked()) askInstance()
        }
        scope.launch { speaker.playing.collect { on -> _state.update { it.copy(speaking = on) } } }
        // Settings changed the assistant's model while this sheet lives: the next new chat has it.
        scope.launch {
            context.lembas.instances.prefs.map { it.forInstance(targetId).assistantModel }.distinctUntilChanged().drop(1).collect { chosen ->
                ready()
                newChatModel = assistantModelFor(chosen, accountDefault, _state.value.models) ?: chosen.ifBlank { null }
                _state.update { if (it.chatId == null) it.copy(modelId = newChatModel, modelIsRef = false) else it }
            }
        }
    }

    /** Everything known: Settings, and -- unless the phone is locked -- what the instance says. */
    private suspend fun ready() {
        local.join()
        if (!locked()) askInstance().join()
    }

    /** Ask the instance what it has, once. */
    private fun askInstance(): Job = remote ?: scope.launch { loadRemote() }.also { remote = it }

    /** The choices kept in Settings, and which instance: nothing here leaves the phone. */
    private suspend fun loadLocal() {
        val store = context.lembas.instances
        val instance = store.default()
        targetId = instance?.id
        val prefs = store.prefs.first()
        val own = prefs.forInstance(instance?.id)
        _state.update {
            it.copy(
                // An instance that signed this phone out is "not signed in" here: the sheet says
                // to sign in in the app, and asks that instance nothing.
                signedIn = instance != null && !instance.signedOut,
                instanceName = instance?.name?.ifBlank { instance.base }.orEmpty(),
                voiceReply = prefs.readAloudSpoken,
                canReadNotifications = prefs.notificationSummaries && NotificationAccess.granted(context),
                last = own.lastAssistChat.takeIf { id -> id.isNotBlank() && !prefs.assistantTemporary }
                    ?.let { id -> LastAssist(id, own.lastAssistTitle, own.lastAssistAt) },
            )
        }
        // Until the instance has said what it has, the choice in Settings stands as it is: a
        // question asked while the list could not be read still goes to the chosen model.
        newChatModel = own.assistantModel.ifBlank { null }
    }

    /** The instance's models and what it offers this account. */
    private suspend fun loadRemote() {
        val store = context.lembas.instances
        val prefs = store.prefs.first()
        val instance = store.default()?.takeUnless { it.signedOut } ?: return
        targetId = instance.id
        val api = store.clientFor(instance)
        val own = prefs.forInstance(instance.id)
        try {
            val me = api.me()
            val models = api.models()
            stt = me.speechToText
            accountDefault = me.defaultModel
            val chosen = assistantModelFor(own.assistantModel, me.defaultModel, models)
            newChatModel = chosen
            _state.update {
                it.copy(
                    connection = Connection.Online,
                    models = models,
                    modelId = it.modelId ?: chosen,
                    canSpeak = me.hasTextToSpeech,
                    canListen = me.hasSpeechToText || PhoneRecognizer.available(context),
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(connection = Connection.Offline, error = context.explain(e)) }
        }
    }

    /**
     * The sheet came up. It starts listening at once -- the microphone first, as an assistant
     * opens -- unless Settings says not to or the microphone is not allowed yet (that needs an
     * activity to ask). [listen] is a way in that means to speak -- the wake word, a headset's
     * voice button -- and listens regardless.
     *
     * Over the lock screen only such a way in listens, and what it hears is held for the unlock
     * ([hold]), never asked from there; the microphone opens without waiting for the instance.
     */
    fun opened(listen: Boolean = false) {
        scope.launch {
            if (locked()) {
                local.join()
                val s = _state.value
                if (listen && s.signedIn && !s.listening && !s.held && micAllowed()) listen()
                return@launch
            }
            ready()
            val prefs = context.lembas.instances.prefs.first()
            val s = _state.value
            if (s.signedIn && (listen || prefs.assistantListens) && s.canListen && !s.listening && micAllowed()) {
                if (listen || s.empty) listen()
            }
        }
    }

    /**
     * Keep [question] until the phone is unlocked ([unlocked]); it takes the place of one that
     * waited already. With the phone not locked there is nothing to wait for.
     */
    fun hold(question: Held) {
        if (question.text.isBlank() && question.wav == null) return
        held = question
        _state.update { it.copy(waiting = question.text, waitingRecording = question.wav != null, conversation = false) }
        if (!locked()) unlocked()
    }

    /** The question that waits, taken away from here: to be handed to another sheet. */
    fun takeHeld(): Held? {
        val waited = held
        held = null
        _state.update { it.copy(waiting = "", waitingRecording = false) }
        return waited
    }

    /**
     * The phone is unlocked: the instance is asked what it has, and the question that waited is
     * asked now -- a recording is written down first. Does nothing while the phone is still locked.
     */
    fun unlocked() {
        if (locked()) return
        askInstance()
        val waited = takeHeld() ?: return
        val wav = waited.wav
        if (wav == null) {
            ask(waited.text, spoken = waited.spoken)
            return
        }
        scope.launch {
            try {
                _state.update { it.copy(busy = true, error = null) }
                val text = context.lembas.instances.defaultClient()?.transcribe(wav, media = mediaFor())?.text.orEmpty()
                _state.update { it.copy(busy = false) }
                if (text.isNotBlank()) ask(text, spoken = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = context.explain(e)) }
            }
        }
    }

    /**
     * The screen went off: the microphone and the voice stop, whatever the lock says -- nobody
     * is looking, and a phone that is about to lock must not go on listening or talking.
     */
    fun screenOff() {
        speaker.stop()
        if (_state.value.listening) type()
        _state.update { it.copy(conversation = false) }
    }

    /**
     * The phone locked while the sheet was up: as [screenOff], and the answer being written is
     * no longer followed. Whatever is asked from now on waits for the unlock ([ask]).
     */
    fun lockedNow() {
        screenOff()
        following?.cancel()
        _state.update { it.copy(busy = false) }
    }

    /** Open at the last assistant chat, once it is known which that is. */
    fun continueWhenReady() {
        scope.launch {
            ready()
            if (_state.value.last != null) continueLast() else opened()
        }
    }

    fun micAllowed(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun offerScreen(text: String?, image: Bitmap?) {
        if (!text.isNullOrBlank()) screenText = text.take(MAX_SCREEN_CHARS)
        _state.update { it.copy(screenText = screenText != null, screenshot = image ?: it.screenshot) }
    }

    override fun includeScreen(on: Boolean) = _state.update { it.copy(includeScreen = on) }

    // --- Speech in ---------------------------------------------------------------------------

    /** Which recogniser: the one Settings names, else whichever this phone and instance have. */
    private suspend fun phoneEngine(): Boolean {
        val wanted = context.lembas.instances.prefs.first().voiceInput
        return usePhoneRecognizer(wanted, PhoneRecognizer.available(context), stt)
    }

    @android.annotation.SuppressLint("MissingPermission")
    override fun listen() {
        if (_state.value.listening || !micAllowed()) return
        speaker.stop()
        hearing?.cancel()
        _state.update { it.copy(listening = true, heard = "", level = 0f, error = null) }
        hearing = scope.launch {
            usingPhone = phoneEngine()
            // A headset's microphone when one is there: the conversation can go on in the ear.
            val headset = route.microphone()
            if (usingPhone) {
                phone.start(
                    onPartial = { words ->
                        phoneActiveAt = SystemClock.elapsedRealtime()
                        _state.update { it.copy(heard = words) }
                    },
                    onActive = { phoneActiveAt = SystemClock.elapsedRealtime() },
                    onLevel = { l -> _state.update { it.copy(level = l) } },
                    onResult = { words ->
                        _state.update { it.copy(listening = false, level = 0f, heard = "") }
                        if (words.isNotBlank()) askOrStop(words) else endConversation()
                    },
                    onFail = { code ->
                        val quiet = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        _state.update {
                            it.copy(
                                listening = false,
                                level = 0f,
                                conversation = false,
                                error = if (quiet) null else context.getString(R.string.assist_recogniser_failed),
                            )
                        }
                    },
                )
                watchPhone()
            } else {
                recorder.preferred = headset
                ear = EndOfSpeech(TICK_MS)
                recorder.start()
                launch { recorder.level.collect { l -> _state.update { it.copy(level = l) } } }
                launch { writeDownAsSaid() }
                // Nothing said is nothing sent: a speech-to-text model asked to write down
                // silence tends to invent a sentence.
                if (untilQuiet()) heard() else type()
            }
        }
    }

    /**
     * The instance's speech-to-text takes a whole recording, so words "as they are said" are the
     * recording so far, written down again every moment -- one request at a time, only when half
     * a second more has been said, not past the first minute -- and not before the microphone
     * has heard anything above the room: silence written down is an invented sentence. Never
     * while the phone is locked: the recording stays on the phone until it is unlocked.
     */
    private suspend fun writeDownAsSaid() {
        val api = context.lembas.instances.defaultClient() ?: return
        var sent = 0f
        while (scope.isActive) {
            delay(PARTIAL_EVERY_MS)
            val seconds = recorder.seconds
            if (seconds - sent < 0.5f || seconds > 60f || ear?.heardSomething != true || locked()) continue
            sent = seconds
            val words = runCatching { api.transcribe(recorder.snapshot(), media = mediaFor()).text }.getOrNull()
            if (!words.isNullOrBlank() && _state.value.listening) _state.update { it.copy(heard = words) }
        }
    }

    /**
     * Wait for a pause after speech (true) -- or for nothing said at all, which gives up (false).
     * [EndOfSpeech] decides, from the microphone's level against the room's own and the words
     * written down so far.
     */
    private suspend fun untilQuiet(): Boolean {
        val ear = ear ?: return false
        while (true) {
            delay(TICK_MS)
            // Over the lock screen no words are written down: the level alone decides.
            when (ear.tick(recorder.level.value, _state.value.heard)) {
                EndOfSpeech.Verdict.Said -> return true
                EndOfSpeech.Verdict.Nothing -> return false
                EndOfSpeech.Verdict.Listening -> Unit
            }
        }
    }

    /**
     * The phone's recogniser finds the end of speech itself -- and is watched all the same
     * ([phoneWatch]): one that never calls back would leave the sheet listening for good.
     */
    private suspend fun watchPhone() {
        var waited = 0L
        var words = ""
        var sameFor = 0L
        var asked = false
        val began = SystemClock.elapsedRealtime()
        phoneActiveAt = 0L
        while (_state.value.listening) {
            delay(TICK_MS)
            waited += TICK_MS
            val heard = _state.value.heard
            if (heard != words) {
                words = heard
                sameFor = 0
            } else {
                sameFor += TICK_MS
            }
            // Since it last gave a sign of somebody speaking; never, and it is as long as it has listened.
            val silentFor = if (phoneActiveAt >= began) SystemClock.elapsedRealtime() - phoneActiveAt else waited
            when (phoneWatch(waited, heard.isNotBlank(), sameFor, silentFor)) {
                PhoneWatch.Wait -> Unit

                PhoneWatch.Finish -> if (!asked) {
                    asked = true
                    phone.finish()
                }

                PhoneWatch.Take -> {
                    phone.stop()
                    _state.update { it.copy(listening = false, level = 0f, heard = "") }
                    askOrStop(heard)
                    return
                }

                PhoneWatch.GiveUp -> {
                    phone.stop()
                    _state.update { it.copy(listening = false, level = 0f, heard = "", conversation = false) }
                    return
                }
            }
        }
    }

    /** Stop listening, write down what was said, and ask it. */
    override fun heard() {
        if (!_state.value.listening) return
        if (usingPhone) {
            phone.finish()
            return
        }
        hearing?.cancel()
        hearing = null
        scope.launch {
            val wav = recorder.stop()
            _state.update { it.copy(listening = false, level = 0f) }
            if (wav.size <= 44 + Recorder.RATE / 2) {
                _state.update { it.copy(heard = "") }
                return@launch
            }
            // Over the lock screen nothing goes to the instance, a recording to write down
            // included: it waits on the phone, and is written down and asked on the unlock.
            if (locked()) {
                _state.update { it.copy(heard = "") }
                hold(Held("", wav, spoken = true))
                return@launch
            }
            try {
                _state.update { it.copy(busy = true) }
                val text = context.lembas.instances.defaultClient()?.transcribe(wav, media = mediaFor())?.text.orEmpty()
                _state.update { it.copy(busy = false, heard = "") }
                if (text.isNotBlank()) askOrStop(text) else endConversation()
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, heard = "", error = context.explain(e)) }
            }
        }
    }

    /**
     * Stop listening and keep nothing: the person would rather type -- or said nothing at all.
     * Either ends a spoken conversation.
     */
    override fun type() {
        hearing?.cancel()
        hearing = null
        phone.stop()
        scope.launch { recorder.stop() }
        _state.update { it.copy(listening = false, heard = "", level = 0f, conversation = false) }
    }

    /** What was said: in a conversation, "stop" (or the like) ends it; anything else is asked. */
    private fun askOrStop(words: String) {
        if (locked()) return hold(Held(words, null, spoken = true))
        val phrases = context.getString(R.string.assist_stop_words).split("|")
        if (_state.value.conversation && isStopPhrase(words, phrases)) endConversation() else ask(words, spoken = true)
    }

    override fun endConversation() {
        _state.update { it.copy(conversation = false) }
    }

    // --- Asking ------------------------------------------------------------------------------

    override fun ask(question: String) = ask(question, spoken = false)

    override fun quick(prompt: String) {
        _state.update { it.copy(includeScreen = true) }
        ask(prompt, spoken = false)
    }

    /** The sheet's "Summarise my notifications": the notifications up now go with the question. */
    override fun summariseNotifications() = ask(context.getString(R.string.assist_notifications_prompt), spoken = false, notifications = true)

    /**
     * Ask [question]. With the phone locked it is not asked but held for the unlock, whoever
     * called: this is the one door to the instance, and it is shut while the phone is locked.
     */
    fun ask(question: String, spoken: Boolean, notifications: Boolean = false) {
        if (question.isBlank()) return
        if (locked()) return hold(Held(question, null, spoken))
        if (_state.value.listening) type()
        following?.cancel()
        following = scope.launch {
            val turn = AssistTurn(question)
            _state.update { it.copy(busy = true, turns = it.turns + turn, error = null) }
            // A spoken question, answered aloud, opens a conversation (Settings › Assistant).
            val talking = spoken && context.lembas.instances.prefs.first().assistantConversation &&
                _state.value.voiceReply && _state.value.canSpeak
            _state.update { it.copy(conversation = talking) }
            try {
                val store = context.lembas.instances
                val instance = store.default()?.takeUnless { it.signedOut } ?: throw ApiException(401, context.getString(R.string.assist_signed_out))
                targetId = instance.id
                val api = store.clientFor(instance)
                val prefs = store.prefs.first()
                // A question typed the moment the sheet opened: the model is known first.
                ready()
                val now = _state.value
                val withScreen = now.includeScreen
                val attachments = buildList {
                    if (withScreen) now.screenshot?.let { shot -> add(api.upload("screen.png", "image/png", png(shot), now.chatId).id) }
                }
                // The notifications, when asked for by the chip or by name ("my notifications") --
                // read now, only while unlocked (NotificationAccess.read), and for this question only.
                val phrases = context.getString(R.string.assist_notifications_phrases).split("|")
                val notices = if (now.canReadNotifications && (notifications || NotificationReader.asksAbout(question, phrases))) {
                    NotificationReader.asText(NotificationAccess.read(context)).ifBlank { NO_NOTIFICATIONS }
                } else {
                    null
                }
                val text = buildString {
                    append(question)
                    if (withScreen && screenText != null) append("\n\n---\nOn my screen:\n\n$screenText")
                    if (notices != null) append("\n\n---\nMy notifications:\n\n$notices")
                }
                // The screen goes with one question, not every one after it.
                _state.update { it.copy(includeScreen = false) }
                val chatId = now.chatId
                val replyId: String
                val inChat: String
                if (chatId != null) {
                    val sent = api.sendMessage(chatId, text, attachments)
                    inChat = chatId
                    replyId = sent.reply?.id ?: return@launch
                } else {
                    val made = api.createChat(text, attachments, model = now.modelId ?: newChatModel, temporary = prefs.assistantTemporary)
                    inChat = made.chat.id
                    replyId = made.reply?.id ?: return@launch
                    _state.update { it.copy(chatId = inChat) }
                    if (!prefs.assistantTemporary) {
                        store.savePrefs { p ->
                            p.withInstance(targetId) {
                                it.copy(lastAssistChat = inChat, lastAssistTitle = question.take(120), lastAssistAt = System.currentTimeMillis())
                            }
                        }
                    }
                }
                var live = LiveReply(replyId)
                // To `done`, which is the end of the reply: the stream may stay open after it for
                // the chat's name, and a spoken answer must not wait for that.
                StreamClient(api).follow(inChat, replyId).transformWhile { frame ->
                    emit(frame)
                    frame.event != "done"
                }.collect { frame ->
                    live = live.apply(frame.event, frame.data)
                    _state.update { s -> s.copy(turns = s.turns.dropLast(1) + turn.copy(reply = live), busy = live.finished == null) }
                }
                // A new chat is named by a model after `done`. The name the sheet offers the chat
                // under next time is fetched in the background, for a bounded while -- never by
                // holding the reply's stream open, and never before the answer is spoken.
                if (live.titlePending && !prefs.assistantTemporary) nameLater(api, inChat, live.title.orEmpty())
                val heardAll = if (spoken && _state.value.voiceReply && _state.value.canSpeak && live.finished != null && live.cards.isEmpty()) {
                    speak(spokenWords(live.finished?.steps.orEmpty()))
                } else {
                    false
                }
                // The answer was heard to the end: listen for the next thing said. Stopped, a
                // card waiting, or nothing to read: the conversation ends there.
                if (_state.value.conversation && heardAll && micAllowed() && !locked()) listen() else endConversation()
            } catch (e: Exception) {
                _state.update { it.copy(error = context.explain(e), conversation = false) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /**
     * The chat's name once a model has given it: asked for a few times over [TITLE_WAIT_MS], then
     * left -- the name made from the prompt stands, and the app's list has the real one anyway.
     */
    private fun nameLater(api: ApiClient, chatId: String, provisional: String) {
        scope.launch {
            withTimeoutOrNull(TITLE_WAIT_MS) {
                while (true) {
                    delay(TITLE_ASK_MS)
                    val title = runCatching { api.chat(chatId).chat.title }.getOrNull().orEmpty()
                    if (title.isNotBlank() && title != provisional) {
                        context.lembas.instances.savePrefs { p ->
                            if (p.forInstance(targetId).lastAssistChat == chatId) {
                                p.withInstance(targetId) { it.copy(lastAssistTitle = title.take(120)) }
                            } else {
                                p
                            }
                        }
                        _state.update { s -> s.copy(last = s.last?.let { l -> if (l.chatId == chatId) l.copy(title = title.take(120)) else l }) }
                        break
                    }
                }
            }
        }
    }

    /** Carry on the last chat the assistant made: its last exchange shown, the next question sent to it. */
    override fun continueLast() {
        val last = _state.value.last ?: return
        scope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val api = context.lembas.instances.defaultClient() ?: return@launch
                val detail = api.chat(last.chatId)
                val question = detail.messages.lastOrNull { it.isUser }
                val answer = detail.messages.lastOrNull { !it.isUser }
                val turns = if (question != null) listOf(AssistTurn(question.text.orEmpty(), earlier = answer?.steps.orEmpty())) else emptyList()
                val own = detail.chat.modelKey
                _state.update {
                    it.copy(
                        chatId = last.chatId,
                        turns = turns,
                        modelId = own ?: it.modelId,
                        modelIsRef = if (own != null) !detail.chat.modelRef.isNullOrBlank() else it.modelIsRef,
                        last = null,
                    )
                }
            } catch (e: Exception) {
                // A chat deleted since is simply not offered again.
                if (e is ApiException && e.status == 404) {
                    context.lembas.instances.savePrefs { p ->
                        p.withInstance(targetId) { it.copy(lastAssistChat = "", lastAssistTitle = "", lastAssistAt = 0) }
                    }
                    _state.update { it.copy(last = null) }
                } else {
                    _state.update { it.copy(error = context.explain(e)) }
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** A phone action's card, answered in the sheet: what the phone did (spec 3.6.0). */
    override fun answerCard(card: Card, answer: CardAnswer) {
        val chat = _state.value.chatId ?: return
        scope.launch {
            try {
                context.lembas.instances.defaultClient()?.answer(chat, card.id, answer)
            } catch (e: ApiException) {
                // First answer wins: a 409 is somebody answering elsewhere already.
                if (e.status != 409) _state.update { it.copy(error = context.explain(e)) }
            } catch (e: Exception) {
                _state.update { it.copy(error = context.explain(e)) }
            }
        }
    }

    override fun newChat() {
        following?.cancel()
        speaker.stop()
        // And on the assistant's own model again, not the one of the chat that was continued.
        _state.update {
            it.copy(
                chatId = null,
                turns = emptyList(),
                error = null,
                busy = false,
                conversation = false,
                modelId = newChatModel ?: it.modelId,
                modelIsRef =
                newChatModel == null && it.modelIsRef,
            )
        }
    }

    /** The model: for the chat this sheet is in, changed at once; for a new one, kept for next time. */
    override fun pickModel(id: String) {
        newChatModel = id
        _state.update { it.copy(modelId = id, modelIsRef = false) }
        scope.launch {
            context.lembas.instances.savePrefs { p -> p.withInstance(targetId) { it.copy(assistantModel = id) } }
            val chat = _state.value.chatId ?: return@launch
            runCatching { context.lembas.instances.defaultClient()?.updateChat(chat, JsonObject(mapOf("model" to JsonPrimitive(id)))) }
                .onFailure { e -> _state.update { it.copy(error = context.explain(e)) } }
        }
    }

    // --- Speech out --------------------------------------------------------------------------

    override fun voiceReply(on: Boolean) {
        if (!on) speaker.stop()
        _state.update { it.copy(voiceReply = on) }
        scope.launch { context.lembas.instances.savePrefs { it.copy(readAloudSpoken = on) } }
    }

    override fun readAloud() {
        val steps = _state.value.turns.lastOrNull()?.steps ?: return
        scope.launch { speak(spokenWords(steps)) }
    }

    /** Stop the voice -- and, in a conversation, the listening that would follow it. */
    override fun stopReading() = speaker.stop()

    /**
     * Which chat the sheet's speech is for: the chat it is in, else the model its next chat
     * starts on. That a fallback answered is not said here: the sheet may be over the lock.
     */
    private fun mediaFor(): MediaFor = _state.value.let { MediaFor.of(it.chatId, it.modelId ?: newChatModel) }

    /** Read [words] aloud; true when they were heard to the end. */
    private suspend fun speak(words: String): Boolean {
        // Never aloud over the lock screen: an answer is the account's.
        if (words.isBlank() || locked()) return false
        return try {
            val api = context.lembas.instances.defaultClient() ?: return false
            speaker.playToEnd(api.speech(words, mediaFor()).audio)
        } catch (e: Exception) {
            _state.update { it.copy(error = context.explain(e)) }
            false
        }
    }

    /** Carry on in the app, at this chat. The caller starts it: a session and an activity
     *  start activities differently. */
    fun appIntent(): Intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .apply {
            _state.value.chatId?.let { putExtra(Notifications.EXTRA_CHAT, it) }
            targetId?.let { putExtra(Notifications.EXTRA_INSTANCE, it) }
        }

    fun close() {
        following?.cancel()
        hearing?.cancel()
        speaker.stop()
        phone.stop()
        route.release()
        // Not in a coroutine: the scope may be cancelled already, and the microphone must be let go.
        recorder.stopNow()
        held = null
    }

    private suspend fun png(bitmap: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    companion object {
        const val MAX_SCREEN_CHARS = 8_000
        private const val NO_NOTIFICATIONS = "(none)"

        /** How long, and how often, a new chat's name is asked for after its first reply. */
        private const val TITLE_WAIT_MS = 20_000L
        private const val TITLE_ASK_MS = 4_000L

        // Listening: how often the end of speech is looked for (EndOfSpeech has the rules and
        // their numbers), and how often the recording so far is written down.
        private const val TICK_MS = EndOfSpeech.TICK_MS
        private const val PARTIAL_EVERY_MS = 1_200L

        /**
         * The model a new assistant chat starts on: the one [chosen] in Settings while the
         * instance still has it; else ("Instance default", or a model that is gone) the
         * account's default, the instance's, or its first.
         */
        fun assistantModelFor(chosen: String, accountDefault: String?, models: List<ModelInfo>): String? {
            // By ref, or -- a choice saved before refs, the account's default -- by id: either
            // way what comes back is the row's own unambiguous name.
            return (models.named(chosen) ?: models.named(accountDefault) ?: models.firstOrNull { it.default } ?: models.firstOrNull())?.key
        }

        /** A reply's words, for a voice: its text steps, without the markup. */
        fun spokenWords(steps: List<Step>): String = plain(steps.filter { it.kind == "text" }.joinToString("\n\n") { it.markdown.orEmpty() })

        /** Markdown as something a voice can read: no fences, marks or link targets. */
        fun plain(markdown: String): String = markdown
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace(Regex("[*_`#>|~]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
