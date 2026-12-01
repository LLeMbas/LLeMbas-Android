package eu.llembas.android.api

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit

/** One server-sent event: its name and its data. */
data class Frame(val event: String, val data: String)

/**
 * Follow a reply: the stream's frames, and when the connection drops before `close`, the same
 * stream opened again after a pause -- the one schedule of [Reconnect]. Nothing is replayed or
 * deduplicated: the server's first pass after a reconnect is the whole state, which is exactly
 * what [LiveReply.apply] wants.
 *
 * A refusal (a 4xx: the chat was deleted, the token signed out) ends the flow with the error;
 * only a broken connection is retried, and a 429, which is "later" rather than "no" -- and each
 * opening after the first is a new request, so it waits for its `turn` (the gate: nothing new is
 * asked behind a lock).
 *
 * Silence is a broken connection too. Every stream this app follows (a reply's, the person's
 * events, a chat's activity) is sent a keepalive by the server at least every 15 seconds, so a
 * connection that says nothing for [SILENCE_SECONDS] is dead without having said so -- a phone
 * that changed network, a proxy that dropped it -- and is opened again like any other.
 */
class StreamClient(private val api: ApiClient) {
    private val http = api.http.newBuilder().readTimeout(SILENCE_SECONDS, TimeUnit.SECONDS).build()

    fun follow(chatId: String, messageId: String, turn: suspend () -> Unit = {}): Flow<Frame> = reopened(turn) { once(api.streamRequest(chatId, messageId)) }

    /**
     * Follow an events route that ends itself now and then (`close` after a while, as the
     * activity panel's does): opened again at once after a `close`, and after a pause
     * ([Reconnect]) when the connection drops or closes without a frame. It runs until
     * its collector stops; a refusal (4xx) ends it with the error. Each opening, the first
     * too, waits for its [turn].
     */
    fun watch(turn: suspend () -> Unit = {}, request: () -> Request): Flow<Frame> = flow {
        val schedule = Reconnect()
        while (true) {
            var closed = false
            var said = false
            var refused: ApiException? = null
            var since: Long? = null
            var slowed = 0L
            // Every opening is a request of its own: it waits for its turn (the gate).
            turn()
            once(request()).collect { result ->
                when (result) {
                    is Outcome.Event -> {
                        if (result.frame.event == "close") {
                            closed = true
                        } else {
                            said = true
                            if (since == null) since = monotonicMs()
                            emit(result.frame)
                        }
                    }

                    is Outcome.Refused -> refused = result.error

                    is Outcome.Slowed -> slowed = result.seconds

                    is Outcome.Dropped -> Unit
                }
            }
            refused?.let { throw it }
            // A route that closes after it has said something is opened again at once. One
            // that closes having said nothing waits as a dropped one does: a server that only
            // ever answers `close` must not be asked in a tight loop.
            if (reopenAtOnce(closed, said)) continue
            delay(schedule.pause(healthyMs = since?.let { monotonicMs() - it } ?: 0L, retryAfterMs = slowed * 1000L))
        }
    }

    private fun once(request: Request): Flow<Outcome> = callbackFlow {
        val source = EventSources.createFactory(http).newEventSource(
            request,
            object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    trySend(Outcome.Event(Frame(type ?: "message", data)))
                    if (type == "close") close()
                }

                override fun onClosed(eventSource: EventSource) {
                    close()
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    val code = response?.code ?: 0
                    if (code == 429) {
                        // "Later", not "no": opened again, after what the server asked for.
                        trySend(Outcome.Slowed(retryAfterSeconds(response?.header("Retry-After")) ?: 0L))
                    } else if (code in 400..499) {
                        trySend(Outcome.Refused(ApiException(code, response?.let { detail(it) } ?: "Refused ($code).")))
                    } else {
                        trySend(Outcome.Dropped)
                    }
                    close()
                }
            },
        )
        awaitClose { source.cancel() }
    }

    companion object {
        /**
         * How long a stream may say nothing before it counts as broken. The server's keepalive
         * comes every 15 seconds on each of the three routes followed here; three of them missed
         * is not a slow server.
         */
        const val SILENCE_SECONDS = 45L
    }
}

/** A clock that only goes forward, in milliseconds: for how long a connection lasted. */
fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

/**
 * What one opening of a stream gave: a frame, a refusal (4xx), a "too many requests" (429, with
 * the seconds its `Retry-After` asked for, 0 when it named none), or a connection that broke.
 */
sealed interface Outcome {
    data class Event(val frame: Frame) : Outcome
    data class Refused(val error: ApiException) : Outcome
    data class Slowed(val seconds: Long) : Outcome
    data object Dropped : Outcome
}

/**
 * A reply's stream, [open]ed again whenever it ends before `close`: after a pause by [schedule]
 * (1 second doubling to 60, jittered, and short again only after a connection that held for half
 * a minute by [clock]), and after its [turn] -- every opening but the first is a request nobody
 * is waiting for at that moment, so it asks first whether it may start. A refusal ends the flow
 * with the error.
 */
fun reopened(turn: suspend () -> Unit, schedule: Reconnect = Reconnect(), clock: () -> Long = ::monotonicMs, open: () -> Flow<Outcome>): Flow<Frame> = flow {
    while (true) {
        var closed = false
        var refused: ApiException? = null
        var since: Long? = null
        var slowed = 0L
        open().collect { result ->
            when (result) {
                is Outcome.Event -> {
                    if (since == null) since = clock()
                    emit(result.frame)
                    if (result.frame.event == "close") closed = true
                }

                is Outcome.Refused -> refused = result.error

                is Outcome.Slowed -> slowed = result.seconds

                is Outcome.Dropped -> Unit
            }
        }
        refused?.let { throw it }
        if (closed) return@flow
        delay(schedule.pause(healthyMs = since?.let { clock() - it } ?: 0L, retryAfterMs = slowed * 1000L))
        turn()
    }
}

/** Whether an events route that ended is opened again without a pause: only one that [closed] itself after it [said] something. */
fun reopenAtOnce(closed: Boolean, said: Boolean): Boolean = closed && said
