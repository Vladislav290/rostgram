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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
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

/** What the list of accounts shows of one of them. */
data class Face(val id: Long, val name: String, val color: Int, val photo: String?)

/** One account: its own TDLib with a folder and a key of its own. */
class Line(val slot: Int) {
    @Volatile
    internal var client: Client? = null
    val auth = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val link = MutableStateFlow<TdApi.ConnectionState>(TdApi.ConnectionStateConnecting())
    val face = MutableStateFlow<Face?>(null)
    val unread = MutableStateFlow(0)
    val ready get() = auth.value is TdApi.AuthorizationStateReady
}

/** The lines to TDLib. Updates of all accounts come one after another on the same thread. */
object Td {
    const val MOST = 5

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** These follow the account that is on the screen. */
    val auth = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val link = MutableStateFlow<TdApi.ConnectionState>(TdApi.ConnectionStateConnecting())
    val slot = MutableStateFlow(0)
    val accounts = MutableStateFlow<List<Line>>(emptyList())
    val troubles = MutableSharedFlow<String>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile
    var active = Line(0)
        private set

    private lateinit var root: File
    private lateinit var vault: Vault
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(TdApi.Update) -> Unit>()
    private val all = java.util.concurrent.CopyOnWriteArrayList<(Line, TdApi.Update) -> Unit>()

    /** What was begun under one account goes on under it, even if the person changes to another meanwhile. */
    private class Under(val line: Line) : AbstractCoroutineContextElement(Under) {
        companion object Key : CoroutineContext.Key<Under>
    }

    /** Updates of the account on the screen. */
    fun listen(listener: (TdApi.Update) -> Unit) {
        listeners += listener
    }

    /** Updates of every account. */
    fun listenAll(listener: (Line, TdApi.Update) -> Unit) {
        all += listener
    }

    /**
     * The library is big and the security chip that opens the keys is slow: both work aside, or the first screen would wait
     * for them. [before] runs ahead of everything that could open a connection.
     */
    fun open(context: Context, vault: Vault, before: () -> Unit) {
        root = context.noBackupFilesDir
        this.vault = vault
        val slots = Prefs.accounts.split(',').mapNotNull { it.toIntOrNull() }.distinct().ifEmpty { listOf(0) }
        accounts.value = slots.map(::Line)
        active = accounts.value.firstOrNull { it.slot == Prefs.account } ?: accounts.value.first()
        slot.value = active.slot
        scope.launch(Dispatchers.IO) {
            before()
            Phrases.open(vault, active.slot)
            // The Java side of TDLib does not load the library itself.
            for (name in listOf("c++_shared", "cryptox", "sslx", "tdjni")) System.loadLibrary(name)
            // TDLib writes phone numbers and texts into its log: only its fatal errors are let through.
            Client.execute(TdApi.SetLogVerbosityLevel(0))
            accounts.value.forEach(::start)
        }
    }

    private fun folder(slot: Int) = File(root, if (slot == 0) "td" else "td$slot")

    private fun start(line: Line) = synchronized(line) {
        line.client = Client.create({ if (it is TdApi.Update) take(line, it) }, { report(it) }, { report(it) })
    }

    private fun report(error: Throwable) {
        Log.e("Td", "handler failed", error)
    }

    private fun give(update: TdApi.Update) {
        for (listener in listeners) {
            try {
                listener(update)
            } catch (error: Exception) {
                Log.e("Td", "update ${update.javaClass.simpleName} failed", error)
            }
        }
    }

    private fun take(line: Line, update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> state(line, update.authorizationState)
            is TdApi.UpdateConnectionState -> {
                line.link.value = update.state
                if (line === active) link.value = update.state
            }
            is TdApi.UpdateUser -> if (update.user.id == line.face.value?.id) face(line, update.user)
            is TdApi.UpdateUnreadMessageCount -> if (update.chatList is TdApi.ChatListMain) line.unread.value = update.unreadUnmutedCount
        }
        for (listener in all) {
            try {
                listener(line, update)
            } catch (error: Exception) {
                Log.e("Td", "update ${update.javaClass.simpleName} failed", error)
            }
        }
        if (line === active) give(update)
        if ((update as? TdApi.UpdateAuthorizationState)?.authorizationState is TdApi.AuthorizationStateClosed) ended(line)
    }

    private fun state(line: Line, state: TdApi.AuthorizationState) {
        line.auth.value = state
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> scope.launch(Under(line)) { introduce(line) }
            is TdApi.AuthorizationStateReady -> {
                save()
                scope.launch(Under(line)) { call { TdApi.GetMe() }?.let { face(line, it) } }
            }
            // Another account can have the same chats: a key of the old one must not be used for them.
            is TdApi.AuthorizationStateLoggingOut -> if (line === active) Phrases.clear() else Phrases.erase(line.slot)
        }
        if (line === active) auth.value = state
    }

    private fun face(line: Line, me: TdApi.User) {
        val old = line.face.value
        line.face.value = Face(me.id, "${me.firstName} ${me.lastName}".trim(), me.accentColorId, old?.photo)
        val small = me.profilePhoto?.small
        if (small == null) {
            line.face.value = line.face.value?.copy(photo = null)
            return
        }
        scope.launch(Under(line)) {
            val path = call { TdApi.DownloadFile(small.id, 16, 0, 0, true) }?.local?.path?.ifEmpty { null } ?: return@launch
            line.face.value = line.face.value?.copy(photo = path)
        }
    }

    /** Only accounts that are signed in are remembered. */
    private fun save() {
        val slots = accounts.value.filter { it.ready }.map { it.slot }
        // While the others are still opening nothing is forgotten.
        val known = Prefs.accounts.split(',').mapNotNull { it.toIntOrNull() }.filter { old -> accounts.value.any { it.slot == old } }
        Prefs.accounts = (known + slots).distinct().joinToString(",")
        if (active.ready) Prefs.account = active.slot
        if (active.ready) Prefs.inside = true
    }

    /** The account was left, or signing in was given up. */
    private fun ended(line: Line) {
        line.client = null
        line.face.value = null
        line.unread.value = 0
        val others = accounts.value.filter { it !== line }
        if (others.isEmpty()) {
            Prefs.inside = false
            // After leaving the last account TDLib starts from an empty place.
            start(line)
            return
        }
        accounts.value = others
        save()
        Phrases.erase(line.slot)
        vault.forget(vault.database(line.slot))
        Peeked.forget(line.slot)
        Mask.forget(line.slot)
        scope.launch(Dispatchers.IO) { folder(line.slot).deleteRecursively() }
        if (line === active) use(others.first())
    }

    /** One more account. The person signs in to it like to the first one. */
    fun add() {
        accounts.value.firstOrNull { !it.ready && it !== active && it.auth.value !is TdApi.AuthorizationStateClosed && it.face.value == null && it.slot !in Prefs.accounts.split(',').mapNotNull(String::toIntOrNull) }?.let { return use(it) }
        if (accounts.value.size >= MOST) return
        val line = Line((0..MOST).first { free -> accounts.value.none { it.slot == free } })
        scope.launch(Dispatchers.IO) {
            // Rests of an account that was left here before.
            folder(line.slot).deleteRecursively()
            vault.forget(vault.database(line.slot))
            Phrases.erase(line.slot)
            accounts.value += line
            start(line)
            use(line)
        }
    }

    /** Back from signing in to an account that works. */
    fun giveUp() {
        val line = active
        if (line.ready) return
        val back = accounts.value.firstOrNull { it.ready } ?: return
        use(back) { line.client?.send(TdApi.Close(), {}, { report(it) }) }
    }

    /** Puts another account on the screen. The screens start empty and get everything that TDLib already knows. */
    fun use(line: Line, then: () -> Unit = {}) {
        if (line === active) return then()
        val client = synchronized(line) { line.client } ?: return
        // The answer comes on the thread of the updates, so none of them is lost or comes twice in between.
        client.send(TdApi.GetCurrentState(), { answer ->
            give(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateClosed()))
            active = line
            Locks.shut()
            Phrases.open(vault, line.slot)
            (answer as? TdApi.Updates)?.updates?.forEach { if (it !is TdApi.UpdateAuthorizationState) give(it) }
            link.value = line.link.value
            slot.value = line.slot
            auth.value = line.auth.value
            line.auth.value?.let { give(TdApi.UpdateAuthorizationState(it)) }
            save()
            then()
        }, { report(it) })
    }
    private suspend fun introduce(line: Line) {
        // TDLib keeps this one until it has the parameters and runs it first, so with Tor on nothing goes around it.
        // There is no answer before that: waiting for it here would never end.
        val client = synchronized(line) { line.client }
        // Closed also without Tor: the time zone must not be told before it is changed below.
        client?.send(TdApi.SetNetworkType(TdApi.NetworkTypeNone()), {}, { report(it) })
        val told = Mask.of(line.slot)
        try {
            ask(
                TdApi.SetTdlibParameters().apply {
                    databaseDirectory = File(folder(line.slot), "db").path
                    filesDirectory = File(folder(line.slot), "files").path
                    databaseEncryptionKey = vault.key(line.slot)
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = true
                    apiId = BuildConfig.API_ID
                    apiHash = BuildConfig.API_HASH
                    systemLanguageCode = told.language
                    // Not the real phone, see Mask.
                    deviceModel = told.model
                    systemVersion = told.system
                    applicationVersion = "RostGram ${BuildConfig.VERSION_NAME}"
                },
            )
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            Log.e("Td", "parameters refused", error)
            troubles.tryEmit(say("База не открылась: ${error.message}", "The database did not open: ${error.message}"))
            return
        }
        if (Prefs.mask) option("utc_time_offset", TdApi.OptionValueInteger(0))
        option("online", TdApi.OptionValueBoolean(false))
        option("disable_contact_registered_notifications", TdApi.OptionValueBoolean(true))
        option("disable_sent_scheduled_message_notifications", TdApi.OptionValueBoolean(true))
        option("ignore_background_updates", TdApi.OptionValueBoolean(false))
        // Messages of closed chats leave the memory after a minute, they stay in the database.
        option("message_unload_delay", TdApi.OptionValueInteger(60))
        option("use_storage_optimizer", TdApi.OptionValueBoolean(true))
        keepFiles()
        option("notification_group_count_max", TdApi.OptionValueInteger(12))
        option("notification_group_size_max", TdApi.OptionValueInteger(8))
        direct()
    }

    /** TDLib itself looks once a day for files that were not opened for so long. */
    suspend fun keepFiles() = option("storage_max_time_from_last_access", TdApi.OptionValueInteger((if (Prefs.keepDays > 0) Prefs.keepDays else 3650) * 86_400L))

    /** After a change of the setting: for all accounts and at once. */
    suspend fun tidy() {
        for (line in accounts.value) withContext(Under(line)) {
            keepFiles()
            if (Prefs.keepDays > 0) call { TdApi.OptimizeStorage(-1, Prefs.keepDays * 86_400, -1, -1, null, null, null, false, 0) }
        }
    }

    suspend fun option(name: String, value: TdApi.OptionValue) = call { TdApi.SetOption(name, value) }

    /** Sends everything of all accounts through Tor, a server, or straight, as the settings say. See [Gate]. */
    suspend fun route() {
        for (line in accounts.value) withContext(Under(line)) { direct() }
    }

    private suspend fun direct() {
        val known = call { TdApi.GetProxies() }?.proxies.orEmpty()
        val wanted = Gate.telegram()
        val added = wanted?.let { call { TdApi.AddProxy(it, true, "RostGram") } }
        if (added == null && Gate.closed) {
            // Nothing leaves until the way that was asked for is there.
            call { TdApi.SetNetworkType(TdApi.NetworkTypeNone()) }
            return
        }
        known.filter { it.id != added?.id }.forEach { call { TdApi.RemoveProxy(it.id) } }
        call { TdApi.SetNetworkType(TdApi.NetworkTypeOther()) }
    }

    /** The answer, or TdError. */
    suspend fun <T : TdApi.Object> ask(function: TdApi.Function<T>, on: Line? = null): T {
        val own = on ?: currentCoroutineContext()[Under]?.line
        val line = own ?: active
        val answer = send(line, function)
        // An answer of another account must not get into the screens of this one.
        if (own == null && line !== active) throw TdError(500, "closed")
        return answer
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : TdApi.Object> send(line: Line, function: TdApi.Function<T>): T = suspendCancellableCoroutine { waiting ->
        val client = line.client
        if (client == null) {
            waiting.resumeWithException(TdError(500, "closed"))
            return@suspendCancellableCoroutine
        }
        client.send(function, { answer ->
            if (!waiting.isActive) return@send
            if (answer is TdApi.Error) waiting.resumeWithException(TdError(answer.code, answer.message)) else waiting.resume(answer as T)
        }, { error -> if (waiting.isActive) waiting.resumeWithException(error) })
    }

    /** The same, when a failure changes nothing. */
    suspend fun <T : TdApi.Object> call(on: Line? = null, function: () -> TdApi.Function<T>): T? = try {
        ask(function(), on)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (BuildConfig.DEBUG) Log.w("Td", "refused: ${error.message}")
        null
    }

    /** Something the person has pressed: a failure is shown. */
    fun act(block: suspend CoroutineScope.() -> Unit) = scope.launch(Under(active)) {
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
