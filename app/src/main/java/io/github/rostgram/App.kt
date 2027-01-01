package io.github.rostgram

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.allowRgb565
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Files
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Send
import io.github.rostgram.core.Store
import io.github.rostgram.core.Talk
import io.github.rostgram.core.Td
import io.github.rostgram.core.TorLink
import io.github.rostgram.core.Tunnel
import io.github.rostgram.core.Vault
import io.github.rostgram.phone.Rest
import io.github.rostgram.phone.Notes
import io.github.rostgram.ui.Links
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class App : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // The tests open the parts they need themselves.
        if (System.getProperty("robolectric.pixelCopyRenderMode") != null) {
            Prefs.open(this)
            return
        }
        Prefs.open(this)
        followSaver()
        Links.attach(this)
        val vault = Vault(this)
        Send.open(this)
        Notes.open(this)
        Store.start()
        Files.start()
        Talk.start()
        Calls.open(this)
        TorLink.open(this)
        Td.open(this, vault) {
            Tunnel.open(this, vault)
            io.github.rostgram.core.Guard.look()
        }
        Td.scope.launch { combine(Td.auth, Td.accounts) { _, _ -> }.collect { Rest.follow(this@App) } }
    }

    /** Pictures take at most a small part of the memory, they are on the disk anyway. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.08).build() }
        .allowRgb565(true)
        .build()

    /** The app has left the screen or the phone is short of memory. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < TRIM_MEMORY_UI_HIDDEN) return
        SingletonImageLoader.get(this).memoryCache?.clear()
        Files.trim()
    }

    private fun followSaver() {
        val power = getSystemService(PowerManager::class.java)
        Prefs.phoneSaves = power.isPowerSaveMode
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    Prefs.phoneSaves = power.isPowerSaveMode
                    Rest.follow(this@App)
                }
            },
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }
}
