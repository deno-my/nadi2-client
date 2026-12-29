package com.nadi2.client.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nadi2.client.data.auth.AndroidKeystoreSecureStore
import com.nadi2.client.data.prefs.SharedPreferencesLocalPreferences
import com.nadi2.client.data.auth.DeepLinkBrowserAuthLauncher
import com.nadi2.client.data.auth.DeepLinkInbox
import com.nadi2.client.ui.AppInFront
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.Nadi2Environment

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val environment = AppEnvironment.get(applicationContext)
        lifecycle.addObserver(AppEnvironment.front.observer { isChangingConfigurations })
        deliverLink(intent)
        setContent { Nadi2App(environment) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deliverLink(intent)
    }

    /** The browser returns from sign-in to `nadi2app://auth/callback`, which opens this activity again. */
    private fun deliverLink(intent: Intent?) {
        val link = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        if (link.startsWith("nadi2app:", ignoreCase = true)) AppEnvironment.inbox.deliver(link)
    }
}

/** One environment per process, so a sign-in in progress survives the activity being recreated. */
private object AppEnvironment {
    val inbox = DeepLinkInbox()
    val front = AppInFront()

    @Volatile
    private var environment: Nadi2Environment? = null

    fun get(context: Context): Nadi2Environment = environment ?: synchronized(this) {
        environment ?: Nadi2Environment(
            secureStore = AndroidKeystoreSecureStore(context),
            browser = DeepLinkBrowserAuthLauncher(inbox) { url -> openInBrowser(context, url) },
            preferences = SharedPreferencesLocalPreferences(context),
            notifications = front.notifications,
            browserSignInAvailable = debuggable(context),
            canChangeServer = debuggable(context),
        ).also { environment = it }
    }

    private fun debuggable(context: Context): Boolean = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun openInBrowser(context: Context, url: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
