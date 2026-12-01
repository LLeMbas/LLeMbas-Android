package eu.llembas.android.api

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * What a typed address is, by the one rule every LLeMbas client reads an address with: trimmed;
 * `https://` when no scheme was typed (a scheme is read whatever its case); http and https only;
 * the scheme, the host in lower case and a port that is not the scheme's own are kept; a path, a
 * query, a fragment and a trailing slash are dropped.
 *
 * This app talks https only (Android's network policy of the app forbids cleartext), so an
 * `http://` address is its own answer: said in words where the address is typed, not as a
 * library's error three steps later.
 */
sealed interface Address {
    /** An instance's base URL: `https://host` or `https://host:port`, nothing after it. */
    data class Base(val url: String) : Address

    /** Nothing was typed. */
    data object Empty : Address

    /** `http://…`: an address the rule accepts and this app cannot use. */
    data object NeedsHttps : Address

    /** Another scheme (`ftp://…`): no LLeMbas client reads it. */
    data object NotHttp : Address

    /** Not an address at all (no host, a port that is no number). */
    data object Unreadable : Address
}

private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://")

/** [typed] as an [Address]. Pure: nothing is looked up, nothing is asked. */
fun address(typed: String): Address {
    val text = typed.trim()
    if (text.isEmpty()) return Address.Empty
    val scheme = SCHEME.find(text)?.groupValues?.get(1)?.lowercase()
    val rest = if (scheme == null) text else text.substring(text.indexOf("://") + 3)
    return when (scheme) {
        null, "https" -> {
            val url = "https://$rest".toHttpUrlOrNull() ?: return Address.Unreadable
            val base = url.newBuilder().username("").password("").encodedPath("/").query(null).fragment(null).build()
            Address.Base(base.toString().trimEnd('/'))
        }

        "http" -> Address.NeedsHttps

        else -> Address.NotHttp
    }
}
