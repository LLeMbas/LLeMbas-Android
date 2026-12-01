package eu.llembas.android.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The app API this app reads: 2, the server's 2.0 (no canvas, no `knowledge_bases`, the `show`
 * card and its route, and the person's files). A server with a newer one is told about, not
 * guessed at; one with an older one is refused, because 1 has neither the show route nor the
 * files this app opens -- a 2.0 `dev` server from before the files routes still said 1.
 */
const val APP_API = 2

/**
 * The device-link protocol of LLeMbas 2.0. This app is built for 2.0 -- the file tree, the
 * access levels, the `show` card -- and a 1.x server (protocol 1 or 2) is refused with a
 * sentence rather than half-working. The protocol, not the version string, is the test: a
 * server's `dev` branch says 1.7.x until its first beta, and the protocol is what 2.0 raised on
 * purpose so that old clients can tell.
 */
const val MIN_PROTOCOL = 3

/** Whether this app can work with a server, from its discovery document. */
enum class ServerFit { FITS, NOT_LEMBAS, TOO_OLD, TOO_NEW }

fun fit(found: Discovery): ServerFit {
    val protocol = maxOf(found.protocol, found.protocols.maxOrNull() ?: 0)
    return when {
        found.service != "lembas" -> ServerFit.NOT_LEMBAS
        protocol < MIN_PROTOCOL || found.appApi < APP_API || "app" !in found.scopes -> ServerFit.TOO_OLD
        found.appApi > APP_API -> ServerFit.TOO_NEW
        else -> ServerFit.FITS
    }
}

/** This app's name among the products a discovery document's `min_clients` lists. */
const val PRODUCT = "android"

/** The oldest version of [product] the instance says it works with, or null: nothing said, or not in words this app reads. */
fun Discovery.minClient(product: String = PRODUCT): String? {
    val said = (minClients as? JsonObject)?.get(product) as? JsonPrimitive ?: return null
    return said.takeIf { it.isString }?.content?.trim()?.ifEmpty { null }
}

private val VERSION = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-beta\.(\d+))?""")

/**
 * A version as numbers that compare: `1.2.3` or `1.2.3-beta.4`, a release above every beta of
 * itself. Whatever follows is a build's own mark (`-debug.12`, a flavour) and is left off. Null
 * for what is no such version.
 */
fun versionNumbers(text: String): List<Int>? {
    val match = VERSION.find(text.trim()) ?: return null
    val (major, minor, patch, beta) = match.destructured
    val parts = listOf(major.toIntOrNull(), minor.toIntOrNull(), patch.toIntOrNull(), if (beta.isEmpty()) Int.MAX_VALUE else beta.toIntOrNull())
    return if (parts.any { it == null }) null else parts.filterNotNull()
}

/**
 * Whether the version [mine] is older than [needed]. By numbers, never as text: `1.0.0-beta.10`
 * is newer than `1.0.0-beta.9`, and `1.0.0` newer than both. False when either cannot be read:
 * a document that says nonsense locks nobody out.
 */
fun olderThan(mine: String, needed: String): Boolean {
    val own = versionNumbers(mine) ?: return false
    val least = versionNumbers(needed) ?: return false
    for (i in own.indices) if (own[i] != least[i]) return own[i] < least[i]
    return false
}
