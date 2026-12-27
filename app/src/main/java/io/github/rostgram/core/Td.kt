package io.github.rostgram.core

import android.content.Context
import android.util.Log
import io.github.rostgram.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TdError(val code: Int, message: String) : Exception(message) {
    /** Words for the person instead of the server's. */
    val human: String
        get() = when {
            message == "PHONE_NUMBER_INVALID" -> say("Такого номера нет, проверь его", "There is no such number")
            message == "PHONE_CODE_INVALID" -> say("Код не подошёл", "The code is wrong")
            message == "PHONE_CODE_EXPIRED" -> say("Код устарел, попроси новый", "The code is too old, ask for a new one")
            message == "PASSWORD_HASH_INVALID" -> say("Пароль не подошёл", "The password is wrong")
            message == "PHONE_NUMBER_BANNED" -> say("Telegram заблокировал этот номер", "Telegram has banned this number")
            message.orEmpty().startsWith("Too Many Requests") || code == 429 -> {
                val wait = message.orEmpty().filter(Char::isDigit).toIntOrNull()
                if (wait == null) say("Слишком часто, подожди немного", "Too often, wait a little")
                else say("Слишком часто, подожди ${human(wait)}", "Too often, wait ${human(wait)}")
            }
            message == "USER_PRIVACY_RESTRICTED" -> say("Так разрешили не всем, это настройка собеседника", "The person's privacy settings do not allow it")
            else -> message.orEmpty()
        }

    private fun human(seconds: Int) = when {
        seconds < 90 -> say("$seconds с", "$seconds s")
        seconds < 5400 -> say("${seconds / 60} мин", "${seconds / 60} min")
        else -> say("${seconds / 3600} ч", "${seconds / 3600} h")
    }
}

/** The line to TDLib. Updates come one after another on its own thread. */
object Td {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val auth = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val link = MutableStateFlow<TdApi.ConnectionState>(TdApi.ConnectionStateConnecting())
    val troubles = MutableSharedFlow<String>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private lateinit var files: File
    private lateinit var vault: Vault
    private var client: Client? = null
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(TdApi.Update) -> Unit>()

    fun listen(listener: (TdApi.Update) -> Unit) {
        listeners += listener
    }

    fun open(context: Context, vault: Vault) {
        files = File(context.noBackupFilesDir, "td")
        this.vault = vault
        // The Java side of TDLib does not load the library itself.
        for (name in listOf("c++_shared", "cryptox", "sslx", "tdjni")) System.loadLibrary(name)
        // TDLib writes phone numbers and texts into its log: only its fatal errors are let through.
        Client.execute(TdApi.SetLogVerbosityLevel(0))
        start()
    }

    private fun start() {
        client = Client.create({ if (it is TdApi.Update) take(it) }, { report(it) }, { report(it) })
    }

    private fun report(error: Throwable) {
        Log.e("Td", "handler failed", error)
    }

    private fun take(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> state(update.authorizationState)
            is TdApi.UpdateConnectionState -> link.value = update.state
        }
        for (listener in listeners) {
            try {
                listener(update)
            } catch (error: Exception) {
                Log.e("Td", "update ${update.javaClass.simpleName} failed", error)
            }
        }
    }

    private fun state(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> scope.launch { introduce() }
            // Another account can have the same chats: a key of the old one must not be used for them.
            is TdApi.AuthorizationStateLoggingOut -> Phrases.clear()
            is TdApi.AuthorizationStateClosed -> {
                // After leaving the account TDLib starts from an empty place.
                start()
            }
        }
        auth.value = state
    }

    private suspend fun introduce() {
        // TDLib keeps this one until it has the parameters and runs it first, so with Tor on nothing goes around it.
        // There is no answer before that: waiting for it here would never end.
        if (Prefs.tor) client?.send(TdApi.SetNetworkType(TdApi.NetworkTypeNone()), {}, { report(it) })
        try {
            ask(
                TdApi.SetTdlibParameters().apply {
                    databaseDirectory = File(files, "db").path
                    filesDirectory = File(files, "files").path
                    databaseEncryptionKey = vault.database()
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = true
                    apiId = BuildConfig.API_ID
                    apiHash = BuildConfig.API_HASH
                    systemLanguageCode = java.util.Locale.getDefault().language.ifEmpty { "en" }
                    // Not the model of the phone, but the name that the person has chosen.
                    deviceModel = Prefs.deviceName.ifBlank { "Android" }
                    systemVersion = "Android"
                    applicationVersion = "RostGram ${BuildConfig.VERSION_NAME}"
                },
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            Log.e("Td", "parameters refused", error)
            troubles.tryEmit(say("База не открылась: ${error.message}", "The database did not open: ${error.message}"))
            return
        }
        option("online", TdApi.OptionValueBoolean(false))
        option("disable_contact_registered_notifications", TdApi.OptionValueBoolean(true))
        option("disable_sent_scheduled_message_notifications", TdApi.OptionValueBoolean(true))
        option("ignore_background_updates", TdApi.OptionValueBoolean(false))
        option("notification_group_count_max", TdApi.OptionValueInteger(12))
        option("notification_group_size_max", TdApi.OptionValueInteger(8))
        route()
    }

    suspend fun option(name: String, value: TdApi.OptionValue) = call { TdApi.SetOption(name, value) }

    /** Sends everything through Tor, or straight, as the setting says. */
    suspend fun route() {
        val known = call { TdApi.GetProxies() }?.proxies.orEmpty().filter { it.proxy.server == "127.0.0.1" && it.proxy.port == TorLink.PORT }
        if (Prefs.tor) {
            // A name of its own gives a way of its own through Tor.
            val name = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            val added = call { TdApi.AddProxy(TdApi.Proxy("127.0.0.1", TorLink.PORT, TdApi.ProxyTypeSocks5(name, name)), true, "Tor") }
            if (added == null) {
                call { TdApi.SetNetworkType(TdApi.NetworkTypeNone()) }
                troubles.tryEmit(say("Tor не включился, сеть закрыта", "Tor did not start, the network is closed"))
                return
            }
            known.filter { it.id != added.id }.forEach { call { TdApi.RemoveProxy(it.id) } }
        } else {
            known.forEach { call { TdApi.RemoveProxy(it.id) } }
        }
        call { TdApi.SetNetworkType(TdApi.NetworkTypeOther()) }
    }

    /** The answer, or TdError. */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T : TdApi.Object> ask(function: TdApi.Function<T>): T = suspendCancellableCoroutine { waiting ->
        val line = client
        if (line == null) {
            waiting.resumeWithException(TdError(500, "closed"))
            return@suspendCancellableCoroutine
        }
        line.send(function, { answer ->
            if (!waiting.isActive) return@send
            if (answer is TdApi.Error) waiting.resumeWithException(TdError(answer.code, answer.message)) else waiting.resume(answer as T)
        }, { error -> if (waiting.isActive) waiting.resumeWithException(error) })
    }

    /** The same, when a failure changes nothing. */
    suspend fun <T : TdApi.Object> call(function: () -> TdApi.Function<T>): T? = try {
        ask(function())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (BuildConfig.DEBUG) Log.w("Td", "refused: ${error.message}")
        null
    }

    /** Something the person has pressed: a failure is shown. */
    fun act(block: suspend CoroutineScope.() -> Unit) = scope.launch {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: TdError) {
            troubles.tryEmit(error.human)
        } catch (error: Exception) {
            Log.w("Td", "action failed", error)
            troubles.tryEmit(error.message ?: say("Не вышло", "It did not work"))
        }
    }
}
