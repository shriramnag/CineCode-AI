package ai.antigem.ui.browser

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Official AndroidX Browser (`CustomTabsClient`) integration for CineCode-AI.
 *
 * Binds to `com.android.chrome` (or fallback Custom Tabs provider), warms up the authentic
 * Chrome engine, pre-warms `flow.google.com` + `accounts.google.com`, and opens dark Material You
 * Chrome Custom Tabs in-app so the user's real Chrome Google Pro session & 1,050+ credits load cleanly.
 */
object ChromeCustomTabHelper {
    private const val CHROME_PKG = "com.android.chrome"

    private val _isBound = MutableStateFlow(false)
    val isBound: StateFlow<Boolean> = _isBound.asStateFlow()

    private val _boundPackage = MutableStateFlow("")
    val boundPackage: StateFlow<String> = _boundPackage.asStateFlow()

    @Volatile
    private var client: CustomTabsClient? = null
    @Volatile
    private var session: CustomTabsSession? = null
    @Volatile
    private var connection: CustomTabsServiceConnection? = null
    @Volatile
    private var appCtx: Context? = null

    fun resolveChromePackage(context: Context): String? {
        val pm = context.packageManager
        val chromeInstalled = runCatching {
            val probe = Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION).setPackage(CHROME_PKG)
            pm.resolveService(probe, 0) != null
        }.getOrDefault(false)
        if (chromeInstalled) return CHROME_PKG
        return CustomTabsClient.getPackageName(context, listOf(CHROME_PKG))
            ?: CustomTabsClient.getPackageName(context, null)
    }

    fun warmUp(context: Context) {
        val app = context.applicationContext
        appCtx = app
        if (_isBound.value && client != null) {
            prefetchFlowUrls()
            return
        }
        val pkg = resolveChromePackage(app) ?: return
        _boundPackage.value = pkg
        val conn = object : CustomTabsServiceConnection() {
            override fun onCustomTabsServiceConnected(name: ComponentName, customTabsClient: CustomTabsClient) {
                client = customTabsClient
                _isBound.value = true
                runCatching { customTabsClient.warmup(0L) }
                session = runCatching { customTabsClient.newSession(null) }.getOrNull()
                prefetchFlowUrls()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                client = null
                session = null
                _isBound.value = false
            }
        }
        connection = conn
        runCatching { CustomTabsClient.bindCustomTabsService(app, pkg, conn) }
    }

    fun unbind() {
        val app = appCtx ?: return
        val conn = connection ?: return
        runCatching { app.unbindService(conn) }
        connection = null
        client = null
        session = null
        _isBound.value = false
    }

    fun openUrl(context: Context, rawUrl: String?, toolbarColorInt: Int = 0xFF141923.toInt()): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        val safeUrl = if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            trimmed
        } else {
            BrowserIdentity.DEFAULT_FLOW_URL
        }
        val pkg = resolveChromePackage(context)
        if (session == null) warmUp(context)

        val colorParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColorInt)
            .setNavigationBarColor(toolbarColorInt)
            .setSecondaryToolbarColor(toolbarColorInt)
            .build()

        val customTabsIntent = CustomTabsIntent.Builder(session)
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
            .setDefaultColorSchemeParams(colorParams)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .build()

        if (!pkg.isNullOrBlank()) {
            customTabsIntent.intent.setPackage(pkg)
        }
        if (context !is android.app.Activity) {
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            customTabsIntent.launchUrl(context, Uri.parse(safeUrl))
        }.isSuccess
    }

    private fun prefetchFlowUrls() {
        val s = session ?: return
        runCatching {
            val extras = listOf(
                Bundle().apply { putParcelable(CustomTabsService.KEY_URL, Uri.parse("https://accounts.google.com")) },
                Bundle().apply { putParcelable(CustomTabsService.KEY_URL, Uri.parse("https://myaccount.google.com")) }
            )
            s.mayLaunchUrl(Uri.parse(BrowserIdentity.DEFAULT_FLOW_URL), null, extras)
        }
    }
}
