package eu.llembas.android.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * The server's `/api/v2` shapes. Mirrors `api/v2/serialise.py` on the server; every class here
 * is exercised against the pinned `contract/` files by `ContractTest`, so a field the
 * server renamed fails a test here rather than on a phone.
 *
 * Unknown fields are ignored: adding a field is not a new API version, and an older app must
 * keep reading a newer server.
 */
val LembasJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = false
}

@Serializable
data class Discovery(
    val service: String = "",
    val version: String = "",
    val name: String = "",
    @SerialName("base_url") val baseUrl: String = "",
    /** The device link's protocol: 3 from LLeMbas 2.0 on, which is what this app needs. */
    val protocol: Int = 0,
    val protocols: List<Int> = emptyList(),
    @SerialName("app_api") val appApi: Int = 0,
    val login: Login = Login(),
    val scopes: List<String> = emptyList(),
    /**
     * The oldest version of each client the instance works with, by product (`{"android": "1.0.0"}`).
     * Kept as whatever the document says -- read through [minClient], so that a shape this app
     * does not expect is "says nothing", never "not a LLeMbas instance".
     */
    @SerialName("min_clients") val minClients: JsonElement? = null,
) {
    @Serializable
    data class Login(val device: DeviceLogin = DeviceLogin())

    @Serializable
    data class DeviceLogin(val code: String = "", val token: String = "", val verify: String = "")
}

@Serializable
data class DeviceCode(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri") val verificationUri: String = "",
    @SerialName("verification_uri_complete") val verificationUriComplete: String = "",
    val interval: Int = 5,
    @SerialName("expires_in") val expiresIn: Int = 600,
)

@Serializable
data class DeviceToken(
    @SerialName("access_token") val accessToken: String? = null,
    val scope: String = "",
    val error: String? = null,
    val account: Account? = null,
)

@Serializable
data class Account(val id: String = "", val name: String = "", val email: String = "")

@Serializable
data class Me(
    val api: Int = 0,
    val version: String = "",
    val account: Account = Account(),
    val language: String = "",
    val theme: String = "",
    @SerialName("default_model") val defaultModel: String? = null,
    val permissions: Map<String, Boolean> = emptyMap(),
    val services: Map<String, Boolean> = emptyMap(),
) {
    /**
     * The language the app follows by default (`i18n.for_user`: the account's choice, else the
     * instance's); null when the server said none, so a kept earlier answer stands.
     */
    val accountLanguage: String? get() = language.ifBlank { null }

    /**
     * The instance's speech-to-text, through the server (the assistant's LLeMbas voice input):
     * true or false as the server said it, null when it did not say.
     */
    val speechToText: Boolean? get() = services["stt"]

    val hasSpeechToText: Boolean get() = speechToText == true

    /** The instance's text-to-speech (the assistant's voice reply, Read aloud). */
    val hasTextToSpeech: Boolean get() = services["tts"] == true

    /** The instance makes pictures for this person (`image_generate`, in a chat). */
    val hasImages: Boolean get() = services["images"] == true
}

@Serializable
data class ModelInfo(
    val id: String,
    val name: String = "",
    val vision: Boolean = false,
    val tools: Boolean = false,
    val efforts: List<String> = emptyList(),
    /** Whether the model's server stops thinking when asked: only then is `off` a level. */
    @SerialName("thinking_switch") val thinkingSwitch: Boolean = false,
    /** The levels a chat offers, in order (harness spec 3.2.0): `off` first when switchable. */
    val levels: List<String> = emptyList(),
    /** The level a chat starts at when none was chosen. */
    val effort: String = "",
    /** How the level is chosen: `none`, `switch` (Thinking on or off) or `slider`. */
    val control: String = "",
    /** How many requests the model's server answers at once; null for no stated limit. */
    val parallel: Int? = null,
    val context: Int = 0,
    /** The picture's path on the instance (`/api/v2/models/images/…`), read with the token. */
    val image: String? = null,
    val default: Boolean = false,
    /** Whether a new chat on this model is offered subagents (server 2.0.0-beta.7); null from an older one. */
    val subagents: SubagentsOffer? = null,
    /** On a connection whose terms allow interactive use only: never a schedule's model. */
    @SerialName("interactive_only") val interactiveOnly: Boolean = false,
    /**
     * The model's one unambiguous name, `provider/id` (server 2.0.0-beta.14): two connections may
     * serve one [id], which alone names only the first of them. Empty from an older server.
     */
    val ref: String = "",
    val provider: String = "",
    /** The connection's name, for telling two models with one [id] apart. */
    val connection: String = "",
    /**
     * What the model is for (server 2.0.0-beta.17): `chat`, or a word for something a chat cannot
     * start on (`embedding`, and later `image`, `video`, …). A server that does not say it offers
     * only models to chat with.
     */
    val capability: String = CHAT,
) {
    /** Whether a chat can be on it: the one capability this app's pickers offer. An unknown word is not one. */
    val forChat: Boolean get() = capability == CHAT

    /** What this model is chosen, kept and sent by: its [ref], or its [id] from a server without refs. */
    val key: String get() = ref.ifBlank { id }

    /**
     * The levels, for a server that says them; an older one said only `efforts`, offered after
     * an `off` that meant "the model's default" -- as the app showed it before.
     */
    val offered: List<String> get() = levels.ifEmpty { if (efforts.isEmpty()) emptyList() else listOf("off") + efforts }

    /** Which control the composer draws, by the server's word or, from an older one, by the count. */
    val levelControl: String
        get() = control.takeIf { it in CONTROLS } ?: when {
            offered.size <= 1 -> "none"
            offered.size == 2 && "off" in offered -> "switch"
            else -> "slider"
        }

    /** The level in force: [chosen] when this model offers it, else its start level. */
    fun level(chosen: String?): String =
        chosen?.takeIf { it in offered } ?: effort.takeIf { it in offered } ?: offered.firstOrNull { it != "off" } ?: offered.firstOrNull().orEmpty()

    /** For the Thinking switch: the level that is "on" (the one that is not `off`). */
    val onLevel: String get() = offered.firstOrNull { it != "off" } ?: effort

    /**
     * Whether a new chat on this model is offered subagents: the server's word
     * (`subagents.offered`) when it says it. An older server did not, and then the app guesses
     * from the model alone: it serves two requests at once (`parallel` ≥ 2, or no stated
     * limit) and takes tools.
     */
    val mayHaveTeam: Boolean get() = subagents?.offered ?: (tools && (parallel == null || parallel >= 2))

    companion object {
        val CONTROLS = setOf("none", "switch", "slider")
        const val CHAT = "chat"
    }
}

/** The models a chat can be on, of a list: what every model picker and the assistant's model setting offer. */
fun List<ModelInfo>.forChat(): List<ModelInfo> = filter { it.forChat }

/**
 * The model a name means, in a list: by its `ref`, else the first with that `id` -- which is
 * what a bare id names on the server too. So a name kept from before refs (a setting, a chat's
 * `model`, a schedule's) still finds its model.
 */
fun List<ModelInfo>.named(name: String?): ModelInfo? {
    if (name.isNullOrBlank()) return null
    return firstOrNull { it.ref == name } ?: firstOrNull { it.id == name }
}

/**
 * The model a kept name means when it is known how the name was said. A name the server said as
 * a `model_ref` ([isRef]) is looked up as a ref and nothing else: an id may itself hold a slash
 * (a model of an aggregator, `openai/gpt`), so a ref whose model has left the list could
 * otherwise "find" another connection's model that happens to be called that. A name of
 * unknown kind -- a setting, a pick -- goes through [named].
 */
fun List<ModelInfo>.named(name: String?, isRef: Boolean): ModelInfo? = if (isRef) firstOrNull { !name.isNullOrBlank() && it.ref == name } else named(name)

/**
 * The model a chat, a reply or a schedule is on, in a list. The server says the id (`model`) and,
 * where it knows it, which connection serves it (`model_ref`). With a [ref] the model is the one
 * with that ref and no other: one that is not in the list is no model here, never "the first
 * with that id" -- that would name the wrong connection. Without one (an older server, or a
 * connection that is gone) the bare [id] is all there is.
 */
fun List<ModelInfo>.serving(ref: String?, id: String?): ModelInfo? = if (ref.isNullOrBlank()) named(id) else firstOrNull { it.ref == ref }

/** What such a thing's model is kept and sent by: its [ref] where the server says one, else its [id]; null for neither. */
fun modelKey(ref: String?, id: String?): String? = ref?.ifBlank { null } ?: id?.ifBlank { null }

/**
 * The quiet line under a reply: the model's [id] as before, and its connection only where the
 * reply says which one ([ref]) and another model here shares the id. Null when there is no id.
 */
fun List<ModelInfo>.replyModel(ref: String?, id: String?): String? {
    val said = id?.ifBlank { null } ?: return null
    val model = firstOrNull { !ref.isNullOrBlank() && it.ref == ref } ?: return said
    return twinTitle(said, model.connection, count { it.id == model.id } > 1)
}

/** A model's name in a list of [all]: with its connection where another model there shares its id. */
fun ModelInfo.titleAmong(all: List<ModelInfo>): String = twinTitle(name.ifBlank { id }, connection, all.count { it.id == id } > 1)

/** "Name · Connection" for a model one of two that share an id ([twin]), where the connection has a name; else the name. */
fun twinTitle(name: String, connection: String, twin: Boolean): String = if (twin && connection.isNotBlank()) "$name · $connection" else name

@Serializable
data class ModelList(
    val models: List<ModelInfo> = emptyList(),
    /** The instance's cap on a chat's subagents (server 2.0.0-beta.7); null from an older one. */
    @SerialName("subagents_cap") val subagentsCap: Int? = null,
    /** With `kind=agent` (spec 3.4.0 §14): whether a new agent chat may have subagents. */
    @SerialName("agent_subagents") val agentSubagents: AgentSubagents? = null,
    /** With `kind=agent`, a device and a directory (spec 3.9.0): the model a new agent chat there starts on. */
    val start: StartModel? = null,
) {
    /** The same answer with only the models a chat can be on. */
    fun forChat(): ModelList = if (models.all { it.forChat }) this else copy(models = models.forChat())
}

/**
 * A new agent chat's Subagents fact (`/models?kind=agent&device=`): [offered] where the instance
 * and the person allow them; [deviceRuns] whether the chosen device runs them (it lists `agents`
 * and `tree`), null while it is not linked or none was named.
 */
@Serializable
data class AgentSubagents(val offered: Boolean = false, @SerialName("device_runs") val deviceRuns: Boolean? = null)

/**
 * Whether subagents are offered (harness spec 3.3.0, `subagents.md` §4): [offered] when
 * subagents are on and at least one model could serve; [namedOnly] when only a model the person
 * names in the chat could -- the chat's own serves one request at a time -- and the setting then
 * says so. [cap] is the instance's most, on a chat (not on a model).
 */
@Serializable
data class SubagentsOffer(val offered: Boolean = false, @SerialName("named_only") val namedOnly: Boolean = false, val cap: Int? = null)

@Serializable
data class Folder(
    val id: String,
    val name: String = "",
    @SerialName("parent_id") val parentId: String? = null,
    val kind: String = "",
    val position: Int = 0,
    val collapsed: Boolean = false,
)

@Serializable
data class FolderEnvelope(val folder: Folder)

/**
 * One hit of `GET /api/v2/search`: a chat (by [id]), a file (by [path]) or a memory. [snippet] is
 * plain text -- a chat's may be model output -- and [marks] the `[start, end)` ranges matched in it.
 */
@Serializable
data class SearchHit(
    val kind: String = "",
    val id: String? = null,
    val title: String = "",
    val snippet: String = "",
    val marks: List<List<Int>> = emptyList(),
    val archived: Boolean = false,
    val agent: Boolean = false,
    val path: String? = null,
)

@Serializable
data class SearchGroup(val kind: String = "", val more: Boolean = false, val hits: List<SearchHit> = emptyList())

@Serializable
data class SearchResults(
    val q: String = "",
    @SerialName("in") val within: String = "",
    val offered: List<String> = emptyList(),
    val results: List<SearchGroup> = emptyList(),
) {
    fun hits(kind: String): List<SearchHit> = results.firstOrNull { it.kind == kind }?.hits.orEmpty()
}

/** One app release the server recommends (`GET /api/v2/apps`), with the page its files are on. */
@Serializable
data class AppRelease(
    val version: String = "",
    val tag: String = "",
    val channel: String = "",
    val page: String = "",
    /** The release's other builds, for an updater that installs its own kind: `{url, sha256}` each, where the server knows them. */
    val notifications: AppBuild? = null,
    val fdroid: AppBuild? = null,
)

/** One APK of a release: where it is and its SHA-256. */
@Serializable
data class AppBuild(val url: String = "", val sha256: String = "")

/** What `@` offers from the server (`GET /api/v2/mentions`): an earlier `attachment` by [id], a `file` of the tree by [path], or a `url`. */
@Serializable
data class Mention(val kind: String = "", val id: String = "", val path: String = "", val url: String = "", val name: String = "", val detail: String = "")

@Serializable
data class Mentions(val items: List<Mention> = emptyList())

/** A file or directory on a linked device, by its [path] from the chat's directory ([kind] `file` or `dir`). */
@Serializable
data class DeviceFile(val path: String = "", val kind: String = "", val name: String = "")

/** What `@` offers in an agent chat (`GET /devices/{id}/files`): the device's files; one that cannot answer offers none and may say why. */
@Serializable
data class DeviceFiles(val files: List<DeviceFile> = emptyList(), val error: String = "", val device: String = "")

@Serializable
data class ServerChannel(val version: String = "", val channel: String = "")

/**
 * Which release of each app goes with this server: a stable server names only a stable app, a
 * beta server the newer of the app's stable and beta. Null for an app it recommends none of.
 */
@Serializable
data class AppsInfo(val server: ServerChannel = ServerChannel(), val apps: Map<String, AppRelease?> = emptyMap()) {
    val android: AppRelease? get() = apps["android"]
}

/** A data group: whose records a memory is kept among. */
@Serializable
data class DataGroup(val id: String = "", val name: String = "")

/**
 * One memory (`/api/v2/memories`, Settings › Memory on the web): its text, who wrote it (`user`
 * or `model` -- a model's is model output, drawn as plain text), and its data group.
 */
@Serializable
data class Memory(
    val id: String,
    val content: String = "",
    val author: String = "",
    @SerialName("data_group") val dataGroup: DataGroup = DataGroup(),
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    val byModel: Boolean get() = author == "model"
}

@Serializable
data class MemoryList(val memories: List<Memory> = emptyList(), val groups: List<DataGroup> = emptyList())

@Serializable
data class MemoryEnvelope(val memory: Memory)

@Serializable
data class FolderList(val folders: List<Folder> = emptyList())

@Serializable
data class Device(@SerialName("token_id") val tokenId: String? = null, val directory: String = "")

@Serializable
data class LinkedDevice(
    val id: String,
    val name: String = "",
    val host: String = "",
    val platform: String = "",
    /** Whether the device accepts scheduled work: only then may an Agentic schedule belong to it. */
    val scheduled: Boolean = false,
    /** The widest mode the device lets a scheduled run have; empty where it accepts none. */
    @SerialName("max_mode") val maxMode: String = "",
    /** Whether the device remembers the model last used in a directory (spec 3.9.0). */
    @SerialName("directory_model") val directoryModel: Boolean = false,
    /** Whether the device hands its files over the link at all (spec 3.11.0, `fs`). Parsed; no screen reads it yet. */
    val files: Boolean = false,
    /** False where its highest mode is plan: its files can be read and not changed. */
    @SerialName("files_writable") val filesWritable: Boolean = false,
    /** Whether the device lets files that run code (git's own, an agent's configuration) be changed from here. */
    @SerialName("files_that_run_code") val filesThatRunCode: Boolean = false,
) {
    /** What to call it: its name, else its host. */
    val label: String get() = name.ifBlank { host.ifBlank { id } }
}

@Serializable
data class DeviceList(val devices: List<LinkedDevice> = emptyList())

@Serializable
data class Chat(
    val id: String,
    val kind: String = "chat",
    val title: String = "",
    val model: String = "",
    /** Which connection serves [model] (`provider/model`); null from an older server, or when that connection is gone. */
    @SerialName("model_ref") val modelRef: String? = null,
    @SerialName("folder_id") val folderId: String? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val temporary: Boolean = false,
    val unread: Boolean = false,
    val running: Boolean = false,
    val mode: String = "",
    val effort: String? = null,
    val device: Device? = null,
    /** An agent chat's session on its device (`lembas -s <id>` continues it); null until opened. */
    @SerialName("device_session_id") val deviceSessionId: String? = null,
    @SerialName("parent_chat_id") val parentChatId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("system_prompt") val systemPrompt: String? = null,
    /** What may be done to this chat (`rename`, `delete`, `archive`, `pin`, `folder`); null from a server that does not say: everything. */
    val controls: List<String>? = null,
    /** The report this chat continues (`kind` `report`): such a chat lives under Reports, not among the chats. */
    val report: ChatReport? = null,
    val plan: JsonObject? = null,
    /** The team's size: how many agents, its own included, the chat may have. */
    val agents: AgentsSetting? = null,
    /** Whether this chat is offered subagents, and the cap (server 2.0.0-beta.7); null from an older one. */
    val subagents: SubagentsOffer? = null,
) {
    val isAgent: Boolean get() = kind == "agent"

    /** The chat's model as it is looked up and sent: its ref, else its id. */
    val modelKey: String? get() = modelKey(modelRef, model)

    fun allows(control: String): Boolean = controls?.contains(control) ?: true
}

/** The report a chat continues: its id and title. */
@Serializable
data class ChatReport(val id: String = "", val title: String = "")

/** A chat's `agents {min, max}` (harness spec 3.2.0): `1 ≤ min ≤ max ≤` the instance's cap. */
@Serializable
data class AgentsSetting(val min: Int = 1, val max: Int = 4) {
    companion object {
        /** The spec's default cap; an instance may set it lower, and then refuses past it (422). */
        const val CAP = 32
    }
}

@Serializable
data class ChatPage(val chats: List<Chat> = emptyList(), val more: Boolean = false)

@Serializable
data class ChatDetail(val chat: Chat, val messages: List<Message> = emptyList(), val more: Boolean = false, val live: String? = null)

/**
 * `GET /events`, frame `reply`: a reply started in the chat [chatId] -- whoever started it, this
 * app's own too -- and, with [live] false, that it is over (`event_reply_end.json`): once per
 * reply, however it ended; a reply shorter than the news of its start is said by that one frame
 * alone. [messageId] is the reply's row. An event, not a state: a start is said once (and, on a
 * connection just opened, for every reply being written then), an end once and never again.
 */
@Serializable
data class ReplyFrame(@SerialName("chat_id") val chatId: String = "", @SerialName("message_id") val messageId: String = "", val live: Boolean = false)

@Serializable
data class MessagePage(val messages: List<Message> = emptyList(), val more: Boolean = false)

@Serializable
data class Unread(val unread: List<String> = emptyList())

@Serializable
data class Attachment(
    val id: String,
    val name: String = "",
    val mime: String = "",
    val size: Long = 0,
    val kind: String = "",
    val image: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class AttachmentEnvelope(val attachment: Attachment)

@Serializable
data class Metrics(
    @SerialName("prompt_tokens") val promptTokens: Int = 0,
    @SerialName("completion_tokens") val completionTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0,
    @SerialName("context_tokens") val contextTokens: Int = 0,
    @SerialName("context_limit") val contextLimit: Int = 0,
    val estimated: Boolean = false,
    @SerialName("elapsed_ms") val elapsedMs: Long = 0,
    val rounds: Int = 1,
    @SerialName("thinking_ms") val thinkingMs: Long = 0,
    val percent: Int = 0,
    @SerialName("tok_s") val tokPerSecond: Double = 0.0,
)

/**
 * How a call is drawn (`display.md`): its [kind], the one short [title], the facts after it as
 * [chips] (an edit's `+N −M`, a non-zero `exit N`, the hits), and from spec 3.7.0 its [state]
 * (running, done, failed, denied), the [duration] of a finished call as the spec writes it, and
 * the tool's name as a person reads it ([label]). The last three are empty from an older server.
 */
@Serializable
data class ToolBlock(
    val kind: String = "tool",
    val title: String = "",
    val chips: List<String> = emptyList(),
    val added: Int = 0,
    val removed: Int = 0,
    val state: String = "",
    val duration: String = "",
    val label: String = "",
)

/** One tool call. What the tool wrote varies by tool, so the free-form parts stay JSON. */
@Serializable
data class ToolCall(
    val id: String? = null,
    val name: String = "",
    val kind: String? = null,
    val status: String? = null,
    val args: JsonElement? = null,
    val query: String? = null,
    val purpose: String? = null,
    val why: String? = null,
    val text: String? = null,
    val error: String? = null,
    val detail: JsonElement? = null,
    val results: JsonElement? = null,
    val diff: String? = null,
    val exit: Int? = null,
    val hits: Int? = null,
    /** How long the call took, in milliseconds (spec 3.7.0: `tool_end`'s `ms`); null where it was not kept. */
    val ms: Long? = null,
    val path: String? = null,
    val truncated: Boolean = false,
    val job: JsonElement? = null,
    val children: List<ToolCall>? = null,
    /** The `show` tool's card: a file put in front of the person. Never its text. */
    val show: ShowCard? = null,
    /** `image_generate`'s picture: the server's own attachment, by id, and its size. */
    val image: GeneratedImage? = null,
    /** The file the call made (a picture, video, music, a 3D model), which is in the person's Files. */
    val media: GeneratedMedia? = null,
    /** A generation that takes minutes: the job the call started, as it was when the call returned. */
    @SerialName("media_job") val mediaJob: MediaJobRef? = null,
    val block: ToolBlock = ToolBlock(),
)

/**
 * A picture the instance made (`event["image"]`): an attachment of the chat's owner, fetched
 * with the token from `GET /api/v2/attachments/{id}` and nowhere else. Its size is known before
 * it loads, so the space it takes does not jump.
 */
@Serializable
data class GeneratedImage(val id: String = "", val width: Int = 0, val height: Int = 0)

/**
 * What a `show` call put in front of the person (`event["show"]`, harness spec 3.0.0): the
 * file's name and where it is, never its contents -- the viewer fetches those. A file from the
 * chat's own tree names its node and version; a file a linked device sent names the copy the
 * server kept (`shown_id`), with the tree's two ids empty.
 */
@Serializable
data class ShowCard(
    val path: String = "",
    val name: String = "",
    /** `markdown`, `code`, `text` or `html`; anything else is read as `text`. */
    val kind: String = "text",
    val language: String = "",
    val line: Int = 0,
    @SerialName("node_id") val nodeId: String = "",
    @SerialName("version_id") val versionId: String = "",
    val sha: String = "",
    val size: Long = 0,
    val mime: String = "",
    val source: String = "",
    @SerialName("shown_id") val shownId: String = "",
) {
    /** The kind the viewer draws: an unknown one is plain text, never something richer. */
    val viewKind: String get() = if (kind in VIEW_KINDS) kind else "text"

    /** Which file, as the server's viewer routes take it: the device's copy, or node and version. */
    val query: List<Pair<String, String>>
        get() = if (shownId.isNotEmpty()) listOf("shown" to shownId) else listOf("node" to nodeId, "version" to versionId)

    companion object {
        val VIEW_KINDS = setOf("markdown", "code", "text", "html")
    }
}

// --- The person's files (`GET /files`, `GET /files/content`) ----------------------------------

/** One entry of a directory: `kind` is `file`, `dir` or `mount`. */
@Serializable
data class FileEntry(
    val name: String = "",
    val path: String = "",
    val kind: String = "file",
    /**
     * What the file is, read by the server from its name and its own bytes: `markdown`, `code`,
     * `text`, `html`, `image`, `svg`, `pdf`, `audio`, `video`, `table`, `notebook`, `model3d`,
     * `archive` or `binary`. Null for a folder, and from a server that does not say it.
     */
    @SerialName("file_kind") val fileKind: String? = null,
    val size: Long = 0,
    val mime: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    /** A directory or a mount: something to open as a listing, not in the viewer. */
    val isFolder: Boolean get() = kind == "dir" || kind == "mount"
}

/** A directory, through the person's own access. `parent` is null at `/`. */
@Serializable
data class FileListing(
    val path: String = "/",
    val parent: String? = null,
    val entries: List<FileEntry> = emptyList(),
    /** After a copy: the new entry, under the name the server gave it (a taken name is numbered). */
    val copied: FileEntry? = null,
)

/** Why a file's text did not come: `reason` is `not_text` or `too_large`; `message` says it. */
@Serializable
data class Withheld(val reason: String = "", val message: String = "")

/**
 * A file's text, as the explorer's viewer reads it. An HTML file is its source, never rendered;
 * a file that is not text or is over 1 MB has an empty [text] and says why in [withheld].
 */
@Serializable
data class FileContent(
    val path: String = "",
    val name: String = "",
    val size: Long = 0,
    val mime: String = "",
    val kind: String = "text",
    /** What the file is ([FileEntry.fileKind]); null from a server that does not say it. */
    @SerialName("file_kind") val fileKind: String? = null,
    /** Whether the person may change it; null from a server that does not say (then: no editing). */
    val writable: Boolean? = null,
    val language: String = "",
    /** What the file holds now: sent back as a save's `base`, so a save over somebody else's change is refused. */
    val sha: String = "",
    val text: String = "",
    val withheld: Withheld? = null,
    /** What is inside an archive, as far as the instance lists it; null for every other kind and from a server that does not say. */
    val archive: ArchiveListing? = null,
) {
    /** The kind the viewer draws, by the `show` card's rule: anything unknown is plain text. */
    val viewKind: String get() = if (kind in ShowCard.VIEW_KINDS) kind else "text"
}

@Serializable
data class SteerNote(val id: String = "", val text: String = "")

/** One step of a reply: `thinking`, `text`, `tools`, `steer` or `page`. */
@Serializable
data class Step(
    val index: Int = 0,
    val kind: String,
    val open: Boolean = false,
    val text: String? = null,
    val label: String? = null,
    val markdown: String? = null,
    /** A `page` step's title (spec 3.8.0): the page itself is not sent to a client that does not draw it. */
    val title: String? = null,
    /** A `text` step's pages (spec 3.8.0): where it has any, [text] is its markdown with each page as the one line `[page: Title]`. */
    val pages: List<StepPage> = emptyList(),
    val calls: List<ToolCall> = emptyList(),
    val messages: List<SteerNote> = emptyList(),
)

/**
 * A reply's end when it did not finish: `stopped` with `person`, `steps`, `budget` or no reason,
 * or `failed` with the error's first line. [text] is the line in the account's language; the app
 * writes its own from [phase] and [reason], in the app's language.
 */
@Serializable
data class MessageEnd(val phase: String = "", val reason: String = "", val text: String = "")

/** A page in a reply's text: its title (the page itself is fetched by its digest, by a client that draws pages). */
@Serializable
data class StepPage(val title: String = "", val digest: String = "")

/**
 * What a client that draws no pages shows of a `text` step: the server's own text where the step
 * has pages (each page its one line), else the markdown as it is.
 */
val Step.shownMarkdown: String get() = text?.takeIf { pages.isNotEmpty() && it.isNotBlank() } ?: markdown.orEmpty()

@Serializable
data class Message(
    val id: String,
    val role: String,
    @SerialName("created_at") val createdAt: String? = null,
    val complete: Boolean = true,
    val stopped: Boolean = false,
    val error: String? = null,
    /** How a reply that did not finish ended (spec 3.7.0); null for one that finished, or from an older server. */
    val end: MessageEnd? = null,
    val queued: Boolean = false,
    val machine: Boolean = false,
    val origin: String = "",
    val model: String? = null,
    /** Which connection wrote this reply (see [Chat.modelRef]). */
    @SerialName("model_ref") val modelRef: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val text: String? = null,
    val steps: List<Step> = emptyList(),
    val plan: JsonObject? = null,
    val metrics: Metrics? = null,
    /** A prompt queued behind a running reply: `{phase: queued, since, ahead}`; null otherwise. */
    val progress: Progress? = null,
) {
    val isUser: Boolean get() = role == "user"
}

@Serializable
data class Turn(val message: Message? = null, val reply: Message? = null)

/** The answer to discarding a waiting message: the row that is gone, by its id. */
@Serializable
data class Discarded(val id: String = "", val discarded: Boolean = false)

@Serializable
data class NewChat(val chat: Chat, val message: Message? = null, val reply: Message? = null)

@Serializable
data class ChatEnvelope(val chat: Chat)

@Serializable
data class Option(val label: String, val description: String = "", val recommended: Boolean = false)

@Serializable
data class CardItem(
    val index: Int = 0,
    val key: String,
    val kind: String,
    val tool: String = "",
    val title: String = "",
    val header: String = "",
    val detail: String = "",
    val reason: String = "",
    val purpose: String = "",
    val options: List<Option> = emptyList(),
    val multiple: Boolean = false,
    @SerialName("free_text") val freeText: Boolean = true,
    /** An approval: whether "Always allow" is offered beside "Allow once" (spec 3.7.0). An older server says nothing, and offered it always. */
    val always: Boolean = true,
    val editable: Boolean = false,
    val plan: JsonObject? = null,
    @SerialName("mode_choice") val modeChoice: Boolean = false,
    val job: String = "",
    /** The tree subagent asking (spec 3.4.0), for a call nobody in the tree may allow; null otherwise. */
    val subagent: CardSubagent? = null,
    /**
     * A `phone_action` card's action (spec 3.6.0, `phone.md` §2): `action`, `summary` and the
     * action's own fields, as the server checked them. Carried out by `actions/ActionRunner`.
     */
    val phone: JsonObject? = null,
    /** An edit's changes, one per file (`contract/event_ask_edit.json`); empty on a card without them. */
    val diffs: List<FileDiff> = emptyList(),
)

/**
 * What an edit would do to one file, on its approval card: [oldText] is null for a file that is
 * made, [deleted] marks one that goes. Both texts are a model's and a file's words: drawn as
 * text by the app's own diff view (`api/Diff.kt`), never rendered.
 */
@Serializable
data class FileDiff(
    val path: String = "",
    @SerialName("old_text") val oldText: String? = null,
    @SerialName("new_text") val newText: String = "",
    val deleted: Boolean = false,
) {
    /** A file that does not exist yet. */
    val made: Boolean get() = oldText == null && !deleted
}

/**
 * A person's two models for an editor (`GET /editor`, `contract/editor.json`): parsed so the
 * shape is pinned; this app has no screen for them.
 */
@Serializable
data class EditorModels(val autocomplete: Autocomplete = Autocomplete(), val main: Main = Main()) {
    /** [source]: `person`, `instance` or null with no model. [allowed]: the refs an administrator allows, null for any. */
    @Serializable
    data class Autocomplete(val model: String? = null, val source: String? = null, val allowed: List<String>? = null)

    @Serializable
    data class Main(val model: String? = null)
}

@Serializable
data class CardSubagent(val id: String = "", val name: String = "", val position: String = "")

@Serializable
data class Card(
    val id: String,
    val kind: String,
    val why: String = "",
    val dismissable: Boolean = false,
    @SerialName("expires_in") val expiresIn: Int? = null,
    val items: List<CardItem> = emptyList(),
)

@Serializable
data class Plan(val title: String = "", val summary: String = "", val phases: List<Phase> = emptyList(), val steps: List<String> = emptyList()) {
    @Serializable
    data class Phase(val id: String = "", val title: String = "", val status: String = "", val tasks: List<Task> = emptyList())

    @Serializable
    data class Task(val id: String = "", val text: String = "", val status: String = "todo", val note: String = "")
}

@Serializable
data class Job(
    val id: String,
    val kind: String = "",
    val state: String = "",
    val description: String = "",
    val agent: String = "",
    val seconds: Int = 0,
    val command: String = "",
)

/** The answer to a card, as the page's form says it (see `api/v2/chats.py:answer`). */
@Serializable
data class CardAnswer(
    /** A phone card's answer: what the phone did once the person confirmed or declined. */
    val result: PhoneResult? = null,
    val verdict: String = "",
    val reason: String = "",
    val choices: Map<String, List<String>> = emptyMap(),
    val texts: Map<String, String> = emptyMap(),
    val asks: Map<String, String> = emptyMap(),
)

@Serializable
data class PhoneResult(val status: String, val message: String = "")

@Serializable
data class PushKey(val key: String = "", val registered: Boolean = false)

@Serializable
data class Transcript(val text: String = "")

/**
 * Which chat a recording or a reading is for: the chat's own id, or -- for a chat that does not
 * exist yet -- the model it will be on. The instance serves it from that model's connection
 * where the connection has speech models of its own; with neither ([DEFAULT]) from its default.
 * Never both: a chat that exists says its model itself.
 */
data class MediaFor(val chatId: String? = null, val chatModel: String? = null) {
    companion object {
        /** No chat: another app's dictation. */
        val DEFAULT = MediaFor()

        fun of(chatId: String?, model: String?): MediaFor = when {
            !chatId.isNullOrBlank() -> MediaFor(chatId = chatId)
            !model.isNullOrBlank() -> MediaFor(chatModel = model)
            else -> DEFAULT
        }
    }
}

/** A recording written down; [fallback] names the source that answered when the chat's own did not. */
data class Heard(val text: String, val fallback: String? = null)

/** Words as sound (mp3); [fallback] as [Heard]'s. */
class Spoken(val audio: ByteArray, val fallback: String? = null)

// --- The stream's frames -----------------------------------------------------------------
@Serializable
data class Tail(val thinking: String = "", val text: String = "", val label: String = "")

@Serializable
data class StepsFrame(val steps: List<Step> = emptyList(), val tail: Tail = Tail())

@Serializable
data class SteeredFrame(val ids: List<String> = emptyList())

/**
 * The `status` frame: the free [text] every server sends, and beside it from harness spec 3.4.0
 * the structured [progress] (`progress.md`) -- null when the session is doing nothing, or from
 * an older server. A client that reads [progress] draws it and ignores [text].
 */
@Serializable
data class StatusFrame(val text: String = "", val progress: Progress? = null)

/** The `tree` frame (spec 3.4.0): the subagent tree, once there is one, whenever it changes. */
@Serializable
data class TreeFrame(val tree: SubagentTree? = null)

@Serializable
data class AskFrame(val cards: List<Card> = emptyList())

@Serializable
data class JobsFrame(val jobs: List<Job> = emptyList())

@Serializable
data class DoneFrame(val message: Message, val chat: DoneChat = DoneChat(), val next: String? = null) {
    /**
     * [titlePending]: a model is still naming the chat, so [title] is the one made from the
     * prompt and a `title` frame may follow before `close`. `done` is the end of the reply all
     * the same.
     */
    @Serializable
    data class DoneChat(val id: String = "", val title: String = "", @SerialName("title_pending") val titlePending: Boolean = false)
}

/** The `title` frame: the name a model gave the chat, after `done`. */
@Serializable
data class TitleFrame(val chat: DoneFrame.DoneChat = DoneFrame.DoneChat())

/** The push payload the server sends (services/push.py), as the app reads it. */
@Serializable
data class PushPayload(
    val title: String = "",
    val body: String = "",
    val url: String = "",
    val kind: String = "",
    @SerialName("chat_id") val chatId: String? = null,
    @SerialName("message_id") val messageId: String? = null,
    @SerialName("interaction_id") val interactionId: String? = null,
    val ask: String? = null,
    /**
     * A scheduled run's result or failure (`kind` `schedule` or `schedule_failed`,
     * services/schedule/notify.py): the ids, the run's [status], `private` [visibility] (the
     * text stays off the lock screen), the [actions] the notification may offer (`open`,
     * `pause`), and [ask] `pause` when it failed so often that it asks whether to pause it.
     */
    @SerialName("schedule_id") val scheduleId: String? = null,
    @SerialName("run_id") val runId: String? = null,
    /** A report was filed (`kind` `report`, spec 3.8.0): its id; [title] and [body] are its title and summary, [url] `/reports/{id}`. */
    @SerialName("report_id") val reportId: String? = null,
    /** A report's `normal` or `high`. */
    val importance: String? = null,
    val status: String? = null,
    val visibility: String? = null,
    val actions: List<String> = emptyList(),
    /**
     * The run's notification as the server wrote it (newer servers; the payload is encrypted end
     * to end): the task's name and the result's first lines, the lock-screen version, and the
     * actions' labels in the owner's language. Null from an older server: the fixed sentence then.
     */
    val notification: RunNotification? = null,
)

// --- The activity panel (`GET /chats/{chat}/activity`) -------------------------------------

/** How many background agents are in each state, and the three sums the strip shows. */
@Serializable
data class ActivitySummary(
    val queued: Int = 0,
    val working: Int = 0,
    val waiting: Int = 0,
    val done: Int = 0,
    val stopped: Int = 0,
    val error: Int = 0,
    val active: Int = 0,
    val finished: Int = 0,
    val total: Int = 0,
)

/** An agent's latest step: the tool it called and on what. */
@Serializable
data class AgentStep(val tool: String = "", val label: String = "", val title: String = "", val error: Boolean = false, val running: Boolean = false)

/**
 * One background agent: a team's member (`kind` member, [id] its name) or a job (`kind` job;
 * [type] `subagent` or `command`), with its own subagents in [children]. [role], [brief] and
 * [text] are a model's words: shown as text, never as anything richer.
 */
@Serializable
data class ActivityAgent(
    val kind: String = "",
    val id: String = "",
    val type: String = "",
    val name: String = "",
    val role: String = "",
    val brief: String = "",
    val state: String = "",
    val seconds: Int = 0,
    val started: String = "",
    val model: String = "",
    val agent: String = "",
    val manager: String? = null,
    val depth: Int = 0,
    val lead: Boolean = false,
    val step: AgentStep? = null,
    val text: String = "",
    val steps: Int = 0,
    val tools: Int = 0,
    val stoppable: Boolean = false,
    val transcript: Boolean = false,
    val children: List<ActivityAgent> = emptyList(),
) {
    /** Still to come back: queued, working or waiting. */
    val isActive: Boolean get() = state in ACTIVE

    companion object {
        val ACTIVE = setOf("queued", "working", "waiting")
    }
}

/** One message in a team's room. [text] is a model's: rendered as untrusted markdown. */
@Serializable
data class RoomMessage(
    val n: Int = 0,
    val from: String = "",
    val to: List<String> = emptyList(),
    val text: String = "",
    val report: Boolean = false,
    val created: String = "",
)

@Serializable
data class ActivityTeam(
    val min: Int = 1,
    val max: Int = 1,
    val size: Int = 0,
    val goal: String = "",
    val room: List<RoomMessage> = emptyList(),
    val cursor: Int = 0,
)

/** One category of the context: `messages`, `system`, `memory`, … and `free`. */
@Serializable
data class ContextPart(val key: String = "", val tokens: Int = 0, val percent: Double? = null)

@Serializable
data class ContextUse(
    val used: Int = 0,
    val limit: Int = 0,
    val percent: Double? = null,
    val measured: Boolean = false,
    val threshold: Int = 0,
    /**
     * The compaction facts (server 2.0.0-beta.7): whether the chat compacts by itself, how many
     * tokens before it does (null: never, or not known), and whether Compact can run now.
     * Null from an older server; the app then works the first two out from [threshold].
     */
    @SerialName("auto_compact") val autoCompact: Boolean? = null,
    @SerialName("until_compact") val untilCompact: Int? = null,
    val compactable: Boolean? = null,
    @SerialName("tools_count") val toolsCount: Int = 0,
    @SerialName("mcp_count") val mcpCount: Int = 0,
    val categories: List<ContextPart> = emptyList(),
)

/** A file the chat or its agents wrote: lines added and removed when known. */
@Serializable
data class Output(
    val path: String = "",
    val name: String = "",
    val writes: Int = 0,
    val created: Boolean = false,
    val added: Int? = null,
    val removed: Int? = null,
    val at: String = "",
)

/** Everything the activity panel shows. [version] changes whenever any of it but the elapsed time does. */
@Serializable
data class Activity(
    val version: String = "",
    val summary: ActivitySummary = ActivitySummary(),
    val agents: List<ActivityAgent> = emptyList(),
    val team: ActivityTeam? = null,
    @SerialName("team_offered") val teamOffered: Boolean = false,
    /** The same fact by the word a person reads (server 2.0.0-beta.7). */
    @SerialName("subagents_offered") val subagentsOffered: Boolean? = null,
    val context: ContextUse? = null,
    val outputs: List<Output> = emptyList(),
    val plan: JsonObject? = null,
)

@Serializable
data class ActivityEnvelope(val activity: Activity)

/** The events route's frame: what changed is fetched with `GET /activity`. */
@Serializable
data class ActivityFrame(val version: String = "", val summary: ActivitySummary = ActivitySummary())

/** A tool call in an agent's conversation: its name and what it was on. */
@Serializable
data class TurnTool(val name: String = "", val title: String = "", val isError: Boolean = false)

/** One turn of a background agent's conversation. `machine`: a message the system gave it. */
@Serializable
data class AgentTurn(
    val role: String = "",
    val text: String = "",
    val machine: Boolean = false,
    val tools: List<TurnTool> = emptyList(),
    val error: String = "",
    val running: Boolean = false,
)

@Serializable
data class AgentDetail(val agent: ActivityAgent, val transcript: List<AgentTurn> = emptyList())

@Serializable
data class Stopped(val stopped: List<String> = emptyList())

/** One agent of a team's tree (`GET /chats/{chat}/team`). */
@Serializable
data class TeamAgent(
    val name: String = "",
    val manager: String? = null,
    val role: String = "",
    val state: String = "",
    val model: String = "",
    val agent: String = "",
    val lead: Boolean = false,
    val depth: Int = 0,
)

@Serializable
data class TeamView(
    val offered: Boolean = false,
    val min: Int = 1,
    val max: Int = 1,
    val size: Int = 0,
    val parallel: Int? = null,
    val goal: String = "",
    val agents: List<TeamAgent> = emptyList(),
    val room: List<RoomMessage> = emptyList(),
    val cursor: Int = 0,
)

@Serializable
data class TeamEnvelope(val team: TeamView)
