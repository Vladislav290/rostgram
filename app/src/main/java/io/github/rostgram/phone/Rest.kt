package io.github.rostgram.phone

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Td
import io.github.rostgram.core.TdError
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** How the app behaves while it is not on the screen. The less it is connected, the longer the battery lasts. */
enum class Background {
    /** Always connected: messages and calls come at once. */
    Always,

    /** Connected, but while the battery is saved as [Seldom]. */
    Smart,

    /** Looks for messages about four times an hour. Calls do not come. */
    Seldom,

    /** Nothing until the app is opened. */
    Never;

    companion object {
        /** What the setting means at this moment. */
        val now: Background get() = when (val asked = entries.getOrElse(Prefs.background) { Smart }) {
            Smart -> if (Prefs.saving) Seldom else Always
            else -> asked
        }
    }
}

object Rest {
    private const val JOB = 11
    private const val QUARTER = 15 * 60_000L
    private var sleep: Job? = null

    /** The network was closed because nobody looks. */
    @Volatile
    private var asleep = false

    /** After every change of the setting, of the battery saver and of the accounts. */
    fun follow(context: Context) {
        KeepService.follow(context)
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (Background.now != Background.Seldom || Td.accounts.value.none { it.ready }) jobs.cancel(JOB)
        else if (jobs.getPendingJob(JOB) == null) jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(context, LookJob::class.java)).setPeriodic(QUARTER).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
        )
    }

    fun shown() {
        sleep?.cancel()
        sleep = null
        if (asleep) Td.act { wake() }
    }

    suspend fun wake() {
        asleep = false
        Td.route()
    }

    /** Off the screen the connection is held for one more minute: people often come right back. */
    fun hidden(after: Long = 60_000) {
        sleep?.cancel()
        if (Background.now == Background.Always) return
        sleep = Td.scope.launch {
            delay(after)
            while (Calls.now.value != null) delay(5_000)
            asleep = true
            for (line in Td.accounts.value) Td.call(line) { TdApi.SetNetworkType(TdApi.NetworkTypeNone()) }
        }
    }
}

/** The short look for new messages. */
class LookJob : JobService() {
    private var look: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (Notes.visible) return false
        look = Td.scope.launch {
            try {
                Rest.wake()
                delay(40_000)
            } catch (_: TdError) {
                // The database is still opening, the next look comes in a quarter of an hour.
            }
            if (!Notes.visible) Rest.hidden(0)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        look?.cancel()
        if (!Notes.visible) Rest.hidden(0)
        return false
    }
}
