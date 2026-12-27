package io.github.rostgram

import android.app.Application
import io.github.rostgram.call.Calls
import io.github.rostgram.core.Files
import io.github.rostgram.core.Phrases
import io.github.rostgram.core.Prefs
import io.github.rostgram.core.Send
import io.github.rostgram.core.Store
import io.github.rostgram.core.Talk
import io.github.rostgram.core.Td
import io.github.rostgram.core.TorLink
import io.github.rostgram.core.Vault
import io.github.rostgram.phone.KeepService
import io.github.rostgram.phone.Notes
import io.github.rostgram.ui.Links
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // The tests open the parts they need themselves.
        if (System.getProperty("robolectric.pixelCopyRenderMode") != null) {
            Prefs.open(this)
            return
        }
        Prefs.open(this)
        Links.attach(this)
        val vault = Vault(this)
        Phrases.open(vault)
        Send.open(this)
        Notes.open(this)
        Store.start()
        Files.start()
        Talk.start()
        Calls.open(this)
        TorLink.open(this)
        Td.open(this, vault)
        Td.scope.launch { Td.auth.collect { KeepService.follow(this@App) } }
    }
}
