package eu.llembas.android.ui

import android.content.Context
import eu.llembas.android.R
import eu.llembas.android.api.ApiException
import eu.llembas.android.api.NotLembas
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException

/** What went wrong between the phone and an instance, as the kinds a person can tell apart. */
enum class Trouble {
    /** The instance said no, or answered with an error: its own sentence, or its number. */
    ANSWERED,

    /** No way to it: no network, a name that does not resolve, a refused connection. */
    UNREACHABLE,

    /** It was reached and did not answer in time. */
    TIMEOUT,

    /** Its certificate is not one this phone trusts. */
    NOT_TRUSTED,

    /** The address is plain http, which this app does not speak. */
    NEEDS_HTTPS,

    /** Something answers there, and it is no LLeMbas instance. */
    NOT_LEMBAS,

    /** None of these: the failure's own message is all there is. */
    OTHER,
}

/** Which [Trouble] a failure is. Pure, so the cases are a table in a test. */
fun trouble(e: Throwable): Trouble = when {
    e is ApiException -> Trouble.ANSWERED

    e is NotLembas -> Trouble.NOT_LEMBAS

    untrusted(e) -> Trouble.NOT_TRUSTED

    e is UnknownHostException || e is ConnectException || e is NoRouteToHostException -> Trouble.UNREACHABLE

    // OkHttp's own timeouts are an InterruptedIOException saying "timeout".
    e is SocketTimeoutException || (e is InterruptedIOException && e.message == "timeout") -> Trouble.TIMEOUT

    // Android's network policy refusing cleartext: "CLEARTEXT communication to … not permitted".
    e is UnknownServiceException && e.message.orEmpty().contains("CLEARTEXT", ignoreCase = true) -> Trouble.NEEDS_HTTPS

    else -> Trouble.OTHER
}

/**
 * A failure in words a person can act on, one sentence for each kind of [Trouble]. The server's
 * refusal is its own sentence (a 403 says what is not allowed, and signs nobody out); an answer
 * without one is said with its number -- "the server answered 502" is never "cannot be reached"
 * and never "not a LLeMbas instance". A phone that cannot reach the instance at all, one that
 * waited in vain, and a certificate the phone does not trust each say so, the last with what to
 * do about it.
 */
fun Context.explain(e: Throwable): String = when (trouble(e)) {
    Trouble.ANSWERED -> e.message?.ifBlank { null } ?: getString(R.string.server_answered, ((e as? ApiException)?.status ?: 0).toString())
    Trouble.UNREACHABLE -> getString(R.string.offline)
    Trouble.TIMEOUT -> getString(R.string.timed_out)
    Trouble.NOT_TRUSTED -> getString(R.string.not_trusted)
    Trouble.NEEDS_HTTPS -> getString(R.string.address_needs_https)
    Trouble.NOT_LEMBAS -> getString(R.string.signin_not_lembas)
    Trouble.OTHER -> e.message?.ifBlank { null } ?: e.javaClass.simpleName
}

/** Whether a failure means "the instance cannot be reached" rather than "it said no". */
fun unreachable(e: Throwable): Boolean = e is UnknownHostException || e is ConnectException || e is SocketTimeoutException || e is NoRouteToHostException

/**
 * Whether a failure is a certificate this phone does not trust: no authority the phone knows
 * signed it, it is out of date, or the name on it is another host's. Looked for down the
 * causes, where the platform puts it under the handshake's failure -- a handshake that failed
 * for another reason (no protocol in common) is not this.
 */
fun untrusted(e: Throwable): Boolean {
    var at: Throwable? = e
    var depth = 0
    while (at != null && depth < 8) {
        if (at is SSLPeerUnverifiedException || at is CertificateException || at is CertPathValidatorException) return true
        at = at.cause
        depth++
    }
    return false
}
