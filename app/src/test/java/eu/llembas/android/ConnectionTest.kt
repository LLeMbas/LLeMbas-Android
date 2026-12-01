package eu.llembas.android

import eu.llembas.android.api.Address
import eu.llembas.android.api.ApiClient
import eu.llembas.android.api.ApiException
import eu.llembas.android.api.Doorstep
import eu.llembas.android.api.Frame
import eu.llembas.android.api.LembasJson
import eu.llembas.android.api.NotLembas
import eu.llembas.android.api.Outcome
import eu.llembas.android.api.Reconnect
import eu.llembas.android.api.RefusedTokens
import eu.llembas.android.api.ServerFit
import eu.llembas.android.api.StreamClient
import eu.llembas.android.api.USER_AGENT
import eu.llembas.android.api.address
import eu.llembas.android.api.fit
import eu.llembas.android.api.refusedToken
import eu.llembas.android.api.reopened
import eu.llembas.android.api.retryAfterSeconds
import eu.llembas.android.api.userAgent
import eu.llembas.android.auth.Instance
import eu.llembas.android.auth.InstanceLogic
import eu.llembas.android.ui.Trouble
import eu.llembas.android.ui.signin.pollEnd
import eu.llembas.android.ui.signin.refusal
import eu.llembas.android.ui.trouble
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.security.cert.CertPathValidatorException
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * How this app connects to an instance, by the rules every LLeMbas client keeps: one way to read
 * an address, one name on every request, one meaning of a refused token, one reconnect schedule,
 * and a sentence of its own for each thing that can go wrong.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTest {
    private lateinit var server: MockWebServer
    private var heardBefore: ((String) -> Unit)? = null

    @Before
    fun up() {
        server = MockWebServer().apply { start() }
        heardBefore = RefusedTokens.heard
    }

    @After
    fun down() {
        RefusedTokens.heard = heardBefore
        server.shutdown()
    }

    private fun base() = server.url("/").toString().trimEnd('/')

    private fun client(token: String = "lmb_test") = ApiClient(base(), token)

    // --- The address ---------------------------------------------------------------------------

    @Test
    fun anAddressIsReadByTheOneRule() {
        val cases = listOf(
            " Example.org " to Address.Base("https://example.org"),
            "HTTPS://Example.org/" to Address.Base("https://example.org"),
            "https://example.org/chat?x=1#y" to Address.Base("https://example.org"),
            "example.org:8443/" to Address.Base("https://example.org:8443"),
            "https://example.org:443" to Address.Base("https://example.org"),
            "http://example.org" to Address.NeedsHttps,
            "ftp://example.org" to Address.NotHttp,
            "" to Address.Empty,
            // The same rule, a little further: only blanks, an http address in capitals, no host, a port that is none.
            "   " to Address.Empty,
            "HTTP://Example.org:8080/x" to Address.NeedsHttps,
            "https://" to Address.Unreadable,
            "example.org:port" to Address.Unreadable,
            "llm.example.org/some/page/" to Address.Base("https://llm.example.org"),
        )
        for ((typed, expected) in cases) assertEquals("\"$typed\"", expected, address(typed))
    }

    @Test
    fun anAddressThatCannotBeUsedIsSaidAtTheAddressStep() {
        assertEquals(R.string.address_needs_https, refusal(Address.NeedsHttps))
        assertEquals(R.string.address_unreadable, refusal(Address.NotHttp))
        assertEquals(R.string.address_unreadable, refusal(Address.Unreadable))
        assertNull(refusal(Address.Empty))
        assertNull(refusal(Address.Base("https://example.org")))
    }

    // --- Who asks ------------------------------------------------------------------------------

    @Test
    fun theAppNamesItselfWithItsVersion() {
        assertEquals("llembas-android/1.2.3-beta.4", userAgent("1.2.3-beta.4"))
        assertEquals(userAgent(BuildConfig.VERSION_NAME), USER_AGENT)
    }

    @Test
    fun everyRequestCarriesTheAppsName() = runTest {
        server.enqueue(MockResponse().setBody("""{"api":2,"account":{"name":"Frodo","email":"f@shire.test"}}"""))
        client().me()
        assertEquals(USER_AGENT, server.takeRequest().getHeader("User-Agent"))
        // The calls without a token too: finding the instance.
        server.enqueue(MockResponse().setBody("""{"service":"lembas"}"""))
        Doorstep().discover(base())
        assertEquals(USER_AGENT, server.takeRequest().getHeader("User-Agent"))
    }

    @Test
    fun theSignInNamesTheSameProgram() = runTest {
        server.enqueue(MockResponse().setBody("""{"device_code":"d","user_code":"ABCD-EFGH"}"""))
        Doorstep().deviceCode(server.url("/api/device/code").toString(), "LLeMbas for Android", "Maker Model")
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("\"client_id\":\"$USER_AGENT\""))
    }

    // --- A refused token -------------------------------------------------------------------------

    @Test
    fun onlyTheInstancesOwnRefusalNamesAToken() {
        val challenge = "Bearer realm=\"lembas\""
        assertEquals("lmb_a", refusedToken(401, challenge, "Bearer lmb_a"))
        // Not allowed is not signed out; nor is "slow down", nor a server in trouble.
        assertNull(refusedToken(403, challenge, "Bearer lmb_a"))
        assertNull(refusedToken(429, challenge, "Bearer lmb_a"))
        assertNull(refusedToken(500, challenge, "Bearer lmb_a"))
        // A 401 passed on from elsewhere (a provider behind the instance) has no challenge of the instance's.
        assertNull(refusedToken(401, null, "Bearer lmb_a"))
        assertNull(refusedToken(401, "Basic realm=\"proxy\"", "Bearer lmb_a"))
        assertNull(refusedToken(401, "Bearer realm=\"other\"", "Bearer lmb_a"))
        // A request that carried no token signs nobody out.
        assertNull(refusedToken(401, challenge, null))
        assertNull(refusedToken(401, challenge, "Bearer "))
    }

    @Test
    fun aRefusedTokenIsHeardWithThatTokenOnAnyRequest() = runTest {
        val heard = CopyOnWriteArrayList<String>()
        RefusedTokens.heard = { token -> heard += token }
        val said = """{"detail":"That token is not valid, has expired or was revoked."}"""
        server.enqueue(MockResponse().setResponseCode(401).setHeader("WWW-Authenticate", "Bearer realm=\"lembas\"").setBody(said))
        try {
            client("lmb_revoked").me()
            fail("a 401 must throw")
        } catch (e: ApiException) {
            assertEquals(401, e.status)
            assertEquals("That token is not valid, has expired or was revoked.", e.message)
        }
        assertEquals(listOf("lmb_revoked"), heard.toList())
        // A 403 is the server's sentence and nothing more.
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"detail":"This token was not given the app scope."}"""))
        try {
            client("lmb_narrow").me()
            fail("a 403 must throw")
        } catch (e: ApiException) {
            assertEquals("This token was not given the app scope.", e.message)
        }
        // A 401 that is not the instance's own (no challenge) signs nobody out.
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key provided."}}"""))
        try {
            client("lmb_fine").me()
            fail("a 401 must throw")
        } catch (e: ApiException) {
            assertEquals(401, e.status)
        }
        assertEquals(listOf("lmb_revoked"), heard.toList())
    }

    @Test
    fun aRefusalSignsOutThatInstanceAndTouchesNothingElse() {
        val home = Instance(id = "alice@https://home.example", base = "https://home.example", name = "Home", email = "alice", sealedToken = "t1")
        val work = Instance(id = "bob@https://work.example", base = "https://work.example", name = "Work", email = "bob", sealedToken = "t2")
        val after = InstanceLogic.afterRefusal(listOf(home, work)) { it.sealedToken == "t2" }
        assertEquals(listOf(home, work.copy(signedOut = true)), after)
        // A token that is nobody's any more (signed in again meanwhile, or removed) changes nothing.
        assertNull(InstanceLogic.afterRefusal(listOf(home, work)) { it.sealedToken == "gone" })
        // Said twice, written once.
        assertNull(InstanceLogic.afterRefusal(after!!) { it.sealedToken == "t2" })
        // The signed-out one keeps its place as the one in use and as the default: nothing is promoted over it.
        assertEquals(work.copy(signedOut = true), InstanceLogic.pickActive(after, work.id, work.id))
        // Signing in again replaces the entry under the same id, signed in, and the default stays whose it was.
        val again = work.copy(sealedToken = "t9")
        val (list, active, default) = InstanceLogic.afterAdd(after, again, home.id)
        assertEquals(listOf(home, again), list)
        assertFalse(list.last().signedOut)
        assertEquals(work.id, active)
        assertEquals(home.id, default)
    }

    @Test
    fun anInstanceStoredBeforeTheMarkIsSignedIn() {
        val stored = """[{"id":"alice@https://home.example","base":"https://home.example","name":"Home","email":"alice","sealedToken":"t1"}]"""
        val read = LembasJson.decodeFromString(ListSerializer(Instance.serializer()), stored)
        assertFalse(read.single().signedOut)
        val marked = LembasJson.encodeToString(ListSerializer(Instance.serializer()), listOf(read.single().copy(signedOut = true)))
        assertTrue(LembasJson.decodeFromString(ListSerializer(Instance.serializer()), marked).single().signedOut)
    }

    @Test
    fun theEventsLineIsTheTokensNotOnlyTheInstances() {
        assertEquals(eventsKey("alice@https://home.example", "sealed-a"), eventsKey("alice@https://home.example", "sealed-a"))
        assertNotEquals(eventsKey("alice@https://home.example", "sealed-a"), eventsKey("alice@https://home.example", "sealed-b"))
        assertNotEquals(eventsKey("alice@https://home.example", "sealed-a"), eventsKey("bob@https://home.example", "sealed-a"))
    }

    // --- Streams ---------------------------------------------------------------------------------

    @Test
    fun aSilentStreamCountsAsBrokenWithinAMinute() {
        // The server's keepalive comes every 15 seconds: silence for three of them is a dead connection.
        assertTrue(StreamClient.SILENCE_SECONDS in 45L..60L)
    }

    @Test
    fun thePauseDoublesFromOneSecondToSixty() {
        val schedule = Reconnect { 0.5 }
        val pauses = (1..9).map { schedule.pause(healthyMs = 0) }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L), pauses)
    }

    @Test
    fun thePauseIsJitteredByAFifthEachWay() {
        assertEquals(800L, Reconnect { 0.0 }.pause(healthyMs = 0))
        assertEquals(1_200L, Reconnect { 1.0 }.pause(healthyMs = 0))
        // A source that strays outside 0..1 does not stretch the pause further.
        assertEquals(800L, Reconnect { -3.0 }.pause(healthyMs = 0))
        assertEquals(1_200L, Reconnect { 7.0 }.pause(healthyMs = 0))
        val drawn = Reconnect()
        repeat(50) {
            val pause = drawn.pause(healthyMs = Reconnect.HEALTHY_MS)
            assertTrue("$pause", pause in 800L..1_200L)
        }
    }

    @Test
    fun thePauseIsShortAgainOnlyAfterHalfAMinuteOfHealth() {
        val schedule = Reconnect { 0.5 }
        assertEquals(1_000L, schedule.pause(healthyMs = 0))
        assertEquals(2_000L, schedule.pause(healthyMs = 0))
        // It opened and said something, and broke again soon: the pause goes on growing.
        assertEquals(4_000L, schedule.pause(healthyMs = 29_999))
        assertEquals(1_000L, schedule.pause(healthyMs = 30_000))
        assertEquals(2_000L, schedule.pause(healthyMs = 5))
    }

    @Test
    fun aRetryAfterIsHonouredWhenItIsTheLongerWait() {
        assertEquals(10_000L, Reconnect { 0.5 }.pause(healthyMs = 0, retryAfterMs = 10_000))
        // The schedule's own pause, when that is longer.
        val grown = Reconnect { 0.5 }
        repeat(5) { grown.pause(healthyMs = 0) }
        assertEquals(32_000L, grown.pause(healthyMs = 0, retryAfterMs = 10_000))
        // An hour asked for is looked at again within five minutes.
        assertEquals(Reconnect.MOST_ASKED_MS, Reconnect { 0.5 }.pause(healthyMs = 0, retryAfterMs = 3_600_000))
        assertEquals(30L, retryAfterSeconds("30"))
        assertEquals(5L, retryAfterSeconds(" 5 "))
        assertNull(retryAfterSeconds(null))
        assertNull(retryAfterSeconds("-1"))
        assertNull(retryAfterSeconds("Wed, 21 Oct 2015 07:28:00 GMT"))
    }

    @Test
    fun aStreamThatKeepsBreakingIsOpenedAgainEverMoreSlowly() = runTest {
        var opened = 0
        val at = mutableListOf<Long>()
        val frames = reopened(turn = {}, schedule = Reconnect { 0.5 }, clock = { 0L }) {
            opened++
            at += currentTime
            // One frame and gone, three times: by the clock no connection lasted at all.
            if (opened <= 3) flow<Outcome> { emit(Outcome.Event(Frame("tail", "{}"))) } else flow<Outcome> { emit(Outcome.Event(Frame("close", "{}"))) }
        }.toList()
        assertEquals(listOf("tail", "tail", "tail", "close"), frames.map { it.event })
        assertEquals(listOf(0L, 1_000L, 3_000L, 7_000L), at)
    }

    @Test
    fun aStreamThatHeldIsOpenedAgainAfterOneSecond() = runTest {
        var opened = 0
        var now = 0L
        val at = mutableListOf<Long>()
        reopened(turn = {}, schedule = Reconnect { 0.5 }, clock = { now }) {
            opened++
            at += currentTime
            when (opened) {
                // Broke at once, twice: 1 second, then 2.
                1, 2 -> flow<Outcome> { emit(Outcome.Dropped) }

                // Then held for half a minute before it broke: 1 second again, not 4.
                3 -> flow<Outcome> {
                    emit(Outcome.Event(Frame("tail", "{}")))
                    now += 30_000L
                    emit(Outcome.Dropped)
                }

                // "Too many requests", come back in 7 seconds: that is the wait.
                4 -> flow<Outcome> { emit(Outcome.Slowed(7)) }

                else -> flow<Outcome> { emit(Outcome.Event(Frame("close", "{}"))) }
            }
        }.toList()
        assertEquals(listOf(0L, 1_000L, 3_000L, 4_000L, 11_000L), at)
    }

    // --- What went wrong, in its own words -----------------------------------------------------

    @Test
    fun eachKindOfTroubleIsToldApart() {
        assertEquals(Trouble.UNREACHABLE, trouble(UnknownHostException("llm.example.org")))
        assertEquals(Trouble.UNREACHABLE, trouble(ConnectException("Connection refused")))
        assertEquals(Trouble.TIMEOUT, trouble(SocketTimeoutException("timeout")))
        assertEquals(Trouble.TIMEOUT, trouble(InterruptedIOException("timeout")))
        val untrusted = SSLHandshakeException("java.security.cert.CertPathValidatorException: Trust anchor for certification path not found.")
        untrusted.initCause(CertPathValidatorException("Trust anchor for certification path not found."))
        assertEquals(Trouble.NOT_TRUSTED, trouble(untrusted))
        assertEquals(Trouble.NOT_TRUSTED, trouble(SSLPeerUnverifiedException("Hostname llm.example.org not verified")))
        // A handshake that failed for another reason is not a matter of trust.
        assertEquals(Trouble.OTHER, trouble(SSLHandshakeException("Handshake failed")))
        val cleartext = UnknownServiceException("CLEARTEXT communication to llm.example.org not permitted by network security policy")
        assertEquals(Trouble.NEEDS_HTTPS, trouble(cleartext))
        assertEquals(Trouble.NOT_LEMBAS, trouble(NotLembas()))
        // Whatever the server answered is the server's answer: never "unreachable", never "not LLeMbas".
        assertEquals(Trouble.ANSWERED, trouble(ApiException(502, "")))
        assertEquals(Trouble.ANSWERED, trouble(ApiException(403, "This token was not given the app scope.")))
        assertEquals(Trouble.OTHER, trouble(IOException("unexpected end of stream")))
    }

    @Test
    fun anAddressWithoutTheDocumentIsNotLembasAndAServerInTroubleIsItsNumber() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("Not Found"))
        try {
            Doorstep().discover(base())
            fail("a 404 is not a LLeMbas instance")
        } catch (e: NotLembas) {
            // As it should be.
        }
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>Bad Gateway</html>"))
        try {
            Doorstep().discover(base())
            fail("a 502 must throw")
        } catch (e: ApiException) {
            assertEquals(502, e.status)
        }
        // A page where the document should be: something else answers there.
        server.enqueue(MockResponse().setBody("<html>Welcome</html>"))
        try {
            Doorstep().discover(base())
            fail("a page is not a LLeMbas instance")
        } catch (e: NotLembas) {
            // As it should be.
        }
        // Another service's document is read, and refused by what it says.
        server.enqueue(MockResponse().setBody("""{"service":"other"}"""))
        assertEquals(ServerFit.NOT_LEMBAS, fit(Doorstep().discover(base())))
    }

    @Test
    fun eachReasonAServerDoesNotFitHasItsOwnSentence() {
        assertNull(refusal(ServerFit.FITS))
        assertEquals(R.string.signin_not_lembas, refusal(ServerFit.NOT_LEMBAS))
        // The direction is the sentence's whole point: an old server is not "update the app".
        assertEquals(R.string.signin_too_old, refusal(ServerFit.TOO_OLD))
        assertEquals(R.string.signin_too_new, refusal(ServerFit.TOO_NEW))
    }

    @Test
    fun aPollEndsByItsRealReason() {
        assertNull(pollEnd("authorization_pending"))
        assertNull(pollEnd("slow_down"))
        assertEquals(R.string.signin_denied, pollEnd("access_denied"))
        assertEquals(R.string.signin_expired, pollEnd("expired_token"))
        // Anything else is not "the code expired".
        assertEquals(R.string.signin_failed, pollEnd("invalid_grant"))
        assertEquals(R.string.signin_failed, pollEnd(null))
    }

    @Test
    fun aPollIsReadByWhatTheServerSaid() = runTest {
        val url = server.url("/api/device/token").toString()
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"authorization_pending"}"""))
        assertEquals("authorization_pending", Doorstep().deviceToken(url, "d").error)
        server.enqueue(MockResponse().setBody("""{"access_token":"lmb_new","account":{"email":"frodo@example.org"}}"""))
        assertEquals("lmb_new", Doorstep().deviceToken(url, "d").accessToken)
        // A proxy's page while the server restarts: the server's number, to be asked again.
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>Bad Gateway</html>"))
        try {
            Doorstep().deviceToken(url, "d")
            fail("a 502 must throw")
        } catch (e: ApiException) {
            assertEquals(502, e.status)
            assertNull(e.retryAfter)
        }
        // "Too many requests" carries how long to wait.
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "7").setBody("""{"detail":"Slow down."}"""))
        try {
            Doorstep().deviceToken(url, "d")
            fail("a 429 must throw")
        } catch (e: ApiException) {
            assertEquals(429, e.status)
            assertEquals(7L, e.retryAfter)
            assertEquals("Slow down.", e.message)
        }
    }

    @Test
    fun tooManySignInsIsTheServersOwnSentence() = runTest {
        val said = """{"error":"slow_down","error_description":"Too many device logins from this address."}"""
        server.enqueue(MockResponse().setResponseCode(429).setBody(said))
        try {
            Doorstep().deviceCode(server.url("/api/device/code").toString(), "LLeMbas for Android", "Maker Model")
            fail("a 429 must throw")
        } catch (e: ApiException) {
            assertEquals(429, e.status)
            assertEquals("Too many device logins from this address.", e.message)
        }
    }
}
