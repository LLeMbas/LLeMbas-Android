@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package eu.llembas.android.ui.signin

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.llembas.android.BuildConfig
import eu.llembas.android.R
import eu.llembas.android.api.Address
import eu.llembas.android.api.ApiException
import eu.llembas.android.api.Discovery
import eu.llembas.android.api.Doorstep
import eu.llembas.android.api.ServerFit
import eu.llembas.android.api.address
import eu.llembas.android.api.fit
import eu.llembas.android.api.minClient
import eu.llembas.android.api.olderThan
import eu.llembas.android.api.onOrigin
import eu.llembas.android.auth.Instance
import eu.llembas.android.lembas
import eu.llembas.android.ui.explain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** Where the sign-in is. The token arrives once, by device code, as `lembas login` gets it. */
sealed interface SignInState {
    data object Address : SignInState
    data object Finding : SignInState
    data class Code(val userCode: String, val verify: String) : SignInState
    data class Failed(val message: String) : SignInState
    data object Done : SignInState
}

/**
 * The sentence for a server this app will not work with, or null when it fits. Each reason has
 * its own, and each says which side is the old one: another service is not "an older LLeMbas".
 */
fun refusal(fit: ServerFit): Int? = when (fit) {
    ServerFit.FITS -> null
    ServerFit.NOT_LEMBAS -> R.string.signin_not_lembas
    ServerFit.TOO_OLD -> R.string.signin_too_old
    ServerFit.TOO_NEW -> R.string.signin_too_new
}

/**
 * Whether the instance [found] describes asks for a newer app than [version]: the version it
 * needs, or null. Asked only of a LLeMbas instance -- what another service says is not a rule.
 */
fun newerAppNeeded(found: Discovery, version: String): String? = found.minClient()?.takeIf { found.service == "lembas" && olderThan(version, it) }

/**
 * Why this app will not work with the instance [found] describes, in words, or null when it
 * will. An instance that names an oldest version for this app, above [version], says so with
 * both versions -- "update the app" -- before anything else is asked of it.
 */
fun Context.unfit(found: Discovery, version: String = BuildConfig.VERSION_NAME): String? {
    newerAppNeeded(found, version)?.let { needed -> return getString(R.string.signin_app_too_old, needed, version) }
    return refusal(fit(found))?.let { getString(it) }
}

/** The sentence for an address that cannot be used as it was typed, or null for one that can (or for none yet). */
fun refusal(read: Address): Int? = when (read) {
    is Address.Base, Address.Empty -> null
    Address.NeedsHttps -> R.string.address_needs_https
    Address.NotHttp, Address.Unreadable -> R.string.address_unreadable
}

/**
 * The sentence a poll's `error` ends the sign-in with, or null while it goes on (still waiting,
 * or asked to wait longer). Each end by its real reason: only an expired code is "expired".
 */
fun pollEnd(error: String?): Int? = when (error) {
    "authorization_pending", "slow_down" -> null
    "access_denied" -> R.string.signin_denied
    "expired_token" -> R.string.signin_expired
    else -> R.string.signin_failed
}

class SignInViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<SignInState>(SignInState.Address)
    val state = _state.asStateFlow()
    private var polling: Job? = null

    fun start(typed: String) {
        // The address is read before anything is asked: what is wrong with it is said at this step.
        val read = address(typed)
        val base = (read as? Address.Base)?.url
        if (base == null) {
            refusal(read)?.let { said ->
                polling?.cancel()
                _state.value = SignInState.Failed(getApplication<Application>().getString(said))
            }
            return
        }
        polling?.cancel()
        polling = viewModelScope.launch {
            _state.value = SignInState.Finding
            val doorstep = Doorstep()
            try {
                val found = doorstep.discover(base)
                getApplication<Application>().unfit(found)?.let { said ->
                    _state.value = SignInState.Failed(said)
                    return@launch
                }
                // The sign-in goes to the address that was typed and to no other host: where the
                // document names its doors elsewhere (a proxy that does not pass the address on),
                // that is said, rather than a code asked of a host the person never named.
                val doors = found.login.device
                if (!onOrigin(base, doors.code) || !onOrigin(base, doors.token)) {
                    val named = doors.code.ifBlank { found.baseUrl }
                    _state.value = SignInState.Failed(getApplication<Application>().getString(R.string.signin_other_origin, named))
                    return@launch
                }
                val device = getApplication<Application>().getString(R.string.device_name)
                val code = doorstep.deviceCode(found.login.device.code, device, "${Build.MANUFACTURER} ${Build.MODEL}")
                _state.value = SignInState.Code(code.userCode, code.verificationUriComplete.ifEmpty { code.verificationUri })
                var interval = code.interval.coerceAtLeast(2) * 1000L
                val until = System.currentTimeMillis() + code.expiresIn * 1000L
                // What last went wrong with a poll, if the code runs out with nothing better to say.
                var trouble: Exception? = null
                while (System.currentTimeMillis() < until) {
                    delay(interval)
                    val answer = try {
                        doorstep.deviceToken(found.login.device.token, code.deviceCode).also { trouble = null }
                    } catch (e: ApiException) {
                        // "Too many requests" is asked again, later; a server in trouble (5xx) may
                        // be back before the code runs out. Any other answer ends the sign-in.
                        if (e.status == 429) {
                            interval = maxOf(interval + 5000L, (e.retryAfter ?: 0L) * 1000L)
                        } else if (e.status < 500) {
                            throw e
                        }
                        trouble = e
                        continue
                    } catch (e: IOException) {
                        // The phone was away for a moment (the browser came to the front, the
                        // network changed): the approval may still come, so the next poll asks.
                        trouble = e
                        continue
                    }
                    when {
                        answer.accessToken != null -> {
                            val account = answer.account
                            getApplication<Application>().lembas.instances.add(
                                base = base,
                                said = found.baseUrl,
                                name = found.name,
                                email = account?.email.orEmpty(),
                                token = answer.accessToken,
                            )
                            _state.value = SignInState.Done
                            return@launch
                        }

                        answer.error == "slow_down" -> interval += 5000L

                        else -> pollEnd(answer.error)?.let { said ->
                            _state.value = SignInState.Failed(getApplication<Application>().getString(said, answer.error.orEmpty()))
                            return@launch
                        }
                    }
                }
                val last = trouble
                _state.value = SignInState.Failed(
                    if (last != null) getApplication<Application>().explain(last) else getApplication<Application>().getString(R.string.signin_expired),
                )
            } catch (e: CancellationException) {
                // Given up (Cancel, or a new start): not a failure, and nothing to say.
                throw e
            } catch (e: Exception) {
                _state.value = SignInState.Failed(getApplication<Application>().explain(e))
            }
        }
    }

    fun reset() {
        polling?.cancel()
        _state.value = SignInState.Address
    }

    /** A sign-in that was finished the last time this page was up starts from the address again. */
    fun fresh() {
        if (_state.value == SignInState.Done) _state.value = SignInState.Address
    }
}

@Composable
fun SignInScreen(onDone: () -> Unit = {}, onCancel: (() -> Unit)? = null, model: SignInViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == SignInState.Done) onDone() }
    LaunchedEffect(Unit) { model.fresh() }
    var address by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val knownBases by context.lembas.instances.instances.collectAsState(initial = emptyList())
    val distinctBases = knownBases.map { it.base }.distinct()
    Column(
        // It scrolls: a long sentence about a certificate, large type and the keyboard up must not push Continue out of reach.
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.signin_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        when (val s = state) {
            SignInState.Address, is SignInState.Failed -> {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(R.string.signin_address)) },
                    placeholder = { Text("llm.example.org") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (address.isNotBlank()) model.start(address) }),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                )
                if (distinctBases.isNotEmpty() && onCancel != null) {
                    Row(
                        modifier = Modifier.widthIn(max = 420.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        distinctBases.forEach { base ->
                            OutlinedButton(onClick = { address = base }) {
                                Text(base.removePrefix("https://").removePrefix("http://"))
                            }
                        }
                    }
                }
                if (s is SignInState.Failed) {
                    Text(s.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.widthIn(max = 420.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onCancel != null) {
                        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                    }
                    Button(onClick = { model.start(address) }, enabled = address.isNotBlank()) {
                        Text(stringResource(R.string.signin_continue))
                    }
                }
            }

            SignInState.Finding, SignInState.Done -> CircularProgressIndicator()

            is SignInState.Code -> CodeStep(s, onCancel = { model.reset() })
        }
    }
}

/** The code to approve in the browser, and the way there. Laid out by the column it is put in. */
@Composable
private fun CodeStep(code: SignInState.Code, onCancel: () -> Unit) {
    val context = LocalContext.current
    Text(stringResource(R.string.signin_code_intro), modifier = Modifier.widthIn(max = 420.dp))
    Text(code.userCode, fontFamily = FontFamily.Monospace, fontSize = 32.sp, style = MaterialTheme.typography.headlineLarge)
    Button(onClick = { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(code.verify)) }) {
        Text(stringResource(R.string.signin_open_browser))
    }
    CircularProgressIndicator()
    OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
}

/**
 * The instance signed this phone out (it refused the token: revoked there, or expired). Shown
 * over the instance's pages, which stay as they were underneath -- what was being written is
 * still there after the sign-in. One step back in: the address is known, so "Sign in again"
 * goes straight to the code. The other instances stay a tap away, and this one can be removed.
 */
@Composable
fun SignedOutScreen(
    instance: Instance,
    others: List<Instance>,
    onUse: (Instance) -> Unit,
    onRemove: () -> Unit,
    model: SignInViewModel = viewModel(key = "signed-out:" + instance.id),
) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.fresh() }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            // It scrolls: several other instances, large type or a small screen must not push a button out of reach.
            modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.signed_out, instance.name.ifBlank { instance.base }),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 420.dp),
            )
            when (val s = state) {
                SignInState.Address, is SignInState.Failed -> {
                    if (s is SignInState.Failed) {
                        Text(s.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.widthIn(max = 420.dp))
                    }
                    Button(onClick = { model.start(instance.base) }) { Text(stringResource(R.string.signed_out_again)) }
                    others.forEach { other ->
                        OutlinedButton(onClick = { onUse(other) }) {
                            Text(stringResource(R.string.signed_out_use, other.name.ifBlank { other.base }))
                        }
                    }
                    TextButton(onClick = onRemove) { Text(stringResource(R.string.signed_out_remove)) }
                }

                SignInState.Finding, SignInState.Done -> CircularProgressIndicator()

                is SignInState.Code -> CodeStep(s, onCancel = { model.reset() })
            }
        }
    }
}
