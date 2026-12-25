package ai.antigem.ui.browser

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.webkit.WebSettings
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.net.URI
import java.net.URLEncoder

/**
 * How the in-app browser presents itself to websites.
 *
 * Google's sign-in risk checks compare the User-Agent string, the Sec-CH-UA client hints and the
 * X-Requested-With header with each other and with earlier sessions. A browser that looks like
 * plain Chrome, the same way every launch, passes far more often than one with random or
 * contradicting markers. Phones still differ from each other the same way real Chrome installs do:
 * by Chrome version (from each phone's WebView) and by device model (in high-entropy client hints).
 */
object BrowserIdentity {
    private const val WEBVIEW_BRAND = "Android WebView"
    private const val CHROME_BRAND = "Google Chrome"
    const val DEFAULT_FLOW_URL = "https://flow.google.com"
    const val MANAGE_ACCOUNT_URL = "https://myaccount.google.com"

    /** Set when the WebView advertises USER_AGENT_METADATA but reading/writing it still throws. */
    @Volatile
    private var clientHintsUnavailable = false

    /** Pages where nothing may be injected and no DevTools session may be attached. */
    fun isGoogleSignInUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull()
            ?: runCatching { Uri.parse(url).host?.lowercase() }.getOrNull()
            ?: return false
        return host == "accounts.youtube.com" ||
            host == "myaccount.google.com" ||
            host == "ogs.google.com" ||
            host == "gds.google.com" ||
            host == "oauth2.googleapis.com" ||
            Regex("""^accounts\.google\.[a-z.]+$""").matches(host)
    }

    /** True for Google Identity, Account Management, and Flow hosts that stay strictly locked inside the in-app browser. */
    fun isStrictInAppGoogleDomain(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (isGoogleSignInUrl(url)) return true
        val host = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull()
            ?: runCatching { Uri.parse(url).host?.lowercase() }.getOrNull()
            ?: return false
        return host == "flow.google.com" ||
            host == "labs.google" ||
            host == "labs.google.com" ||
            host == "apis.google.com" ||
            host == "policies.google.com"
    }

    /** Removes WebView marker (`; wv`) so Google OAuth sees a clean mobile Chrome User-Agent. */
    fun sanitizeChromeUserAgent(rawUa: String): String =
        rawUa.replace("; wv)", ")")
            .replace("; wv;", ";")
            .replace("; wv", "")
            .trim()

    /** Builds a clean Google Account Chooser URL (`prompt=select_account`) preserving the target Flow/Labs URL. */
    fun buildGoogleAccountChooserUrl(continueUrl: String?, forceSelectAccount: Boolean = true): String {
        val raw = continueUrl?.trim().orEmpty()
        val safeContinue = if (raw.startsWith("https://") || raw.startsWith("http://")) raw else DEFAULT_FLOW_URL
        val encoded = URLEncoder.encode(safeContinue, "UTF-8")
        val promptParam = if (forceSelectAccount) "&prompt=select_account" else ""
        return "https://accounts.google.com/AccountChooser?continue=$encoded$promptParam"
    }

    /** Targets a specific Gmail account via Google's official AccountChooser `Email` parameter. */
    fun buildTargetedGoogleChooserUrl(
        email: String?,
        continueUrl: String? = DEFAULT_FLOW_URL,
        forceSelectAccount: Boolean = true
    ): String {
        val cleanEmail = email?.trim().orEmpty()
        if (cleanEmail.isBlank()) return buildGoogleAccountChooserUrl(continueUrl, forceSelectAccount = true)
        val raw = continueUrl?.trim().orEmpty()
        val safeContinue = if (raw.startsWith("https://") || raw.startsWith("http://")) raw else DEFAULT_FLOW_URL
        val encodedContinue = URLEncoder.encode(safeContinue, "UTF-8")
        val encodedEmail = URLEncoder.encode(cleanEmail, "UTF-8")
        val promptParam = if (forceSelectAccount) "&prompt=select_account" else ""
        return "https://accounts.google.com/AccountChooser?Email=$encodedEmail&continue=$encodedContinue$promptParam"
    }

    /** Official Google AddSession flow for adding another Gmail account side-by-side inside WebView. */
    fun buildAddAnotherAccountUrl(continueUrl: String? = DEFAULT_FLOW_URL, email: String? = null): String {
        val raw = continueUrl?.trim().orEmpty()
        val safeContinue = if (raw.startsWith("https://") || raw.startsWith("http://")) raw else DEFAULT_FLOW_URL
        val emailParam = email?.trim()?.takeIf { it.contains('@') }
            ?.let { "&Email=${URLEncoder.encode(it, "UTF-8")}" }
            .orEmpty()
        return "https://accounts.google.com/AddSession?continue=${URLEncoder.encode(safeContinue, "UTF-8")}$emailParam"
    }

    /**
     * Extracts a safe in-app `https://` fallback URL from Android `intent://` redirects targeting
     * Google sign-in or Google Flow so the user never gets kicked out to an external browser.
     */
    fun extractInAppFallbackUrl(rawUri: String?): String? {
        val trimmed = rawUri?.trim().orEmpty()
        if (!trimmed.startsWith("intent://", ignoreCase = true)) return null
        val fallbackMatch = Regex("""(?:^|;)S\.browser_fallback_url=([^;]+)""").find(trimmed)
        if (fallbackMatch != null) {
            val decoded = runCatching { java.net.URLDecoder.decode(fallbackMatch.groupValues[1], "UTF-8") }.getOrNull()
            if (!decoded.isNullOrBlank() && isStrictInAppGoogleDomain(decoded)) return decoded
        }
        val stripped = trimmed.removePrefix("intent://")
        val authorityAndPath = stripped.substringBefore("#Intent;")
        val httpsCandidate = "https://$authorityAndPath"
        return if (isStrictInAppGoogleDomain(httpsCandidate)) httpsCandidate else null
    }

    /** Rewrites a Flow / Google Labs URL to target a specific multi-login `authuser` slot (0, 1, 2...). */
    fun buildGoogleFlowAuthUserUrl(rawUrl: String?, authUserIndex: Int): String {
        val idx = authUserIndex.coerceIn(0, 9)
        val trimmed = rawUrl?.trim().orEmpty()
        val base = if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) trimmed else DEFAULT_FLOW_URL
        val parsed = runCatching { URI(base) }.getOrNull() ?: return "$DEFAULT_FLOW_URL/?authuser=$idx"
        val keptParams = parsed.rawQuery
            ?.split('&')
            ?.filter { it.isNotBlank() && !it.startsWith("authuser=", ignoreCase = true) }
            .orEmpty()
        val newQuery = (keptParams + "authuser=$idx").joinToString("&")
        return URI(
            parsed.scheme,
            parsed.rawAuthority,
            parsed.rawPath?.ifBlank { "/" } ?: "/",
            newQuery,
            parsed.rawFragment
        ).toString()
    }

    /** WebView's own metadata, captured from the first WebView before anything was overridden. */
    @Volatile
    private var defaultMetadata: UserAgentMetadata? = null

    fun chromeFullVersion(userAgent: String): String {
        Regex("""Chrome/(\d+\.\d+\.\d+\.\d+)""").find(userAgent)?.groupValues?.get(1)?.let { return it }
        Regex("""Chrome/(\d+)""").find(userAgent)?.groupValues?.get(1)?.let { return "$it.0.0.0" }
        return "0.0.0.0"
    }

    fun currentWebViewVersion(context: Context): String {
        val pkgVer = runCatching {
            androidx.webkit.WebViewCompat.getCurrentWebViewPackage(context)?.versionName?.trim()
        }.getOrNull()
        if (!pkgVer.isNullOrBlank()) return pkgVer
        val fromUa = chromeFullVersion(WebSettings.getDefaultUserAgent(context))
        return if (fromUa != "0.0.0.0") fromUa else ""
    }

    /** Human-readable live engine summary showing Play Store auto-updated WebView & Chrome versions. */
    fun currentEngineSummary(context: Context): String {
        val wvPkg = runCatching {
            androidx.webkit.WebViewCompat.getCurrentWebViewPackage(context)
        }.getOrNull()
        val wvLabel = wvPkg?.packageName ?: "system.webview"
        val wvVer = wvPkg?.versionName?.takeIf { it.isNotBlank() } ?: currentWebViewVersion(context).ifBlank { "unknown" }
        val chromeVer = installedChromeVersion(context)
        return "WebView $wvVer ($wvLabel) · Chrome $chromeVer"
    }

    /** Reads the exact installed Google Chrome (`com.android.chrome`) version string, falling back cleanly to WebView UA. */
    fun installedChromeVersion(context: Context): String {
        val pkgVersion = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo("com.android.chrome", PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo("com.android.chrome", 0)
            }
            info.versionName?.trim()
        }.getOrNull()
        if (!pkgVersion.isNullOrBlank() && Regex("""^\d+\.\d+\.\d+\.\d+$""").matches(pkgVersion)) {
            return pkgVersion
        }
        val wvVer = currentWebViewVersion(context)
        if (wvVer.isNotBlank()) return wvVer
        val fromUa = chromeFullVersion(WebSettings.getDefaultUserAgent(context))
        return if (fromUa != "0.0.0.0") fromUa else "131.0.0.0"
    }

    /** Matches WebView's real Chromium major version so User-Agent & Sec-CH-UA headers never conflict. */
    private fun chromeMajorVersion(context: Context): String {
        val uaMajor = chromeFullVersion(WebSettings.getDefaultUserAgent(context)).substringBefore('.')
        if (uaMajor != "0" && uaMajor.isNotBlank()) return uaMajor
        val pkgMajor = installedChromeVersion(context).substringBefore('.')
        return pkgMajor.ifBlank { "131" }
    }

    /**
     * Clean Android Chrome User-Agent aligned with WebView's Client Hints version and `; wv` stripped.
     */
    fun mobileUserAgent(context: Context): String {
        val mobile = if (WebSettings.getDefaultUserAgent(context).contains(" Mobile")) " Mobile" else ""
        return sanitizeChromeUserAgent(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${chromeMajorVersion(context)}.0.0.0$mobile Safari/537.36"
        )
    }

    /** The UA Chrome for Android sends for "Desktop site". */
    fun desktopUserAgent(context: Context): String =
        sanitizeChromeUserAgent(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${chromeMajorVersion(context)}.0.0.0 Safari/537.36"
        )

    /** True when client hints (header and navigator.userAgentData) can be set natively. */
    fun canSetClientHints() = !clientHintsUnavailable && WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)

    /** Applies the UA string, matching client hints and the X-Requested-With removal to one WebView. */
    fun applyTo(settings: WebSettings, context: Context, desktop: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            runCatching { WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet()) }
        }
        if (canSetClientHints()) {
            runCatching {
                val base = defaultMetadata ?: WebSettingsCompat.getUserAgentMetadata(settings).also { defaultMetadata = it }
                WebSettingsCompat.setUserAgentMetadata(settings, chromeMetadata(base, desktop))
            }.onFailure {
                clientHintsUnavailable = true
            }
        }
        settings.userAgentString = if (desktop) desktopUserAgent(context) else mobileUserAgent(context)
    }

    /**
     * WebView's metadata with "Android WebView" renamed to "Google Chrome". The GREASE brand,
     * versions and brand order stay as WebView generated them, which is the same list Chrome of
     * this version sends.
     */
    private fun chromeMetadata(base: UserAgentMetadata, desktop: Boolean): UserAgentMetadata {
        val brands = base.brandVersionList.map { brand ->
            if (brand.brand == WEBVIEW_BRAND) UserAgentMetadata.BrandVersion.Builder(brand).setBrand(CHROME_BRAND).build() else brand
        }.toMutableList()
        if (brands.none { it.brand == CHROME_BRAND }) {
            brands.firstOrNull { it.brand == "Chromium" }?.let {
                brands.add(UserAgentMetadata.BrandVersion.Builder(it).setBrand(CHROME_BRAND).build())
            }
        }
        val builder = UserAgentMetadata.Builder(base).setBrandVersionList(brands)
        if (desktop) {
            builder.setPlatform("Linux").setPlatformVersion("").setArchitecture("x86").setBitness(64)
                .setModel("").setMobile(false).setWow64(false)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA_FORM_FACTORS)) {
            builder.setFormFactors(listOf(if (desktop) UserAgentMetadata.FORM_FACTOR_DESKTOP else UserAgentMetadata.FORM_FACTOR_MOBILE))
        }
        return builder.build()
    }
}
