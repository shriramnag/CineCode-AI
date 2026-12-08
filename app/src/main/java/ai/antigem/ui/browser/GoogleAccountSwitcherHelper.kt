package ai.antigem.ui.browser

import android.Manifest
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Device Google Account discovery + Switcher state helper.
 *
 * Uses Android `GET_ACCOUNTS` (when permitted) + official `AccountManager.newChooseAccountIntent`
 * (with `selectedAccount = null` so EVERY Gmail on the phone is always listed for selection),
 * plus manual multi-email storage so the user can view, add, and join multiple Gmail IDs cleanly.
 */
object GoogleAccountSwitcherHelper {
    private const val PREFS_NAME = "cinecode_google_account_hub"
    private const val PREF_EMAILS = "saved_google_emails"
    private const val PREF_ACTIVE_EMAIL = "active_google_email"

    data class GoogleAccountEntry(
        val email: String,
        val displayName: String,
        val initials: String,
        val authUserIndex: Int,
        val isSelected: Boolean
    )

    fun hasDeviceAccountsPermission(context: Context): Boolean {
        val getAcc = ContextCompat.checkSelfPermission(context, Manifest.permission.GET_ACCOUNTS) ==
            PackageManager.PERMISSION_GRANTED
        val readContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        return getAcc || readContacts
    }

    /**
     * Official system Android Google account chooser Intent.
     * Intentionally passes `selectedAccount = null` and `alwaysPromptForAccount = true` (Bundle / flag)
     * so Android ALWAYS shows ALL device Gmail accounts plus "+ Add account" instead of skipping with 1 ID.
     */
    @Suppress("DEPRECATION")
    fun buildAndroidGooglePickerIntent(): Intent =
        AccountManager.newChooseAccountIntent(
            null,
            null,
            arrayOf("com.google"),
            true,
            "CineCode-AI के लिए अपना Google खाता चुनें",
            null,
            null,
            null
        )

    fun getActiveEmail(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREF_ACTIVE_EMAIL, "")
            .orEmpty()
            .trim()

    fun setActiveEmail(context: Context, email: String) {
        val clean = email.trim()
        if (!clean.contains('@')) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = sp.getString(PREF_EMAILS, "").orEmpty()
            .split('\n')
            .map { it.trim() }
            .filter { it.contains('@') }
            .toMutableList()
        if (saved.none { it.equals(clean, ignoreCase = true) }) {
            saved.add(clean)
        }
        sp.edit()
            .putString(PREF_ACTIVE_EMAIL, clean)
            .putString(PREF_EMAILS, saved.joinToString("\n"))
            .apply()
    }

    fun addManualEmail(context: Context, rawEmail: String): Boolean {
        val clean = rawEmail.trim()
        if (!clean.contains('@') || clean.startsWith("@") || clean.endsWith("@")) return false
        setActiveEmail(context, clean)
        return true
    }

    fun loadAccounts(context: Context): List<GoogleAccountEntry> {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedEmails = sp.getString(PREF_EMAILS, "").orEmpty()
            .split('\n')
            .map { it.trim() }
            .filter { it.contains('@') }

        val systemEmails = runCatching {
            AccountManager.get(context).getAccountsByType("com.google")
                .mapNotNull { it.name?.trim()?.takeIf { e -> e.contains('@') } }
        }.getOrDefault(emptyList())

        val active = getActiveEmail(context)
        val merged = mergeAccountEmails(systemEmails, storedEmails)
        if (merged != storedEmails) {
            sp.edit().putString(PREF_EMAILS, merged.joinToString("\n")).apply()
        }
        return toAccountEntries(merged, activeEmail = active)
    }

    // ---- Pure JVM-testable formatting & merging helpers ----

    fun mergeAccountEmails(systemEmails: List<String>, savedEmails: List<String>): List<String> {
        val seen = LinkedHashMap<String, String>()
        for (raw in systemEmails + savedEmails) {
            val clean = raw.trim()
            if (!clean.contains('@')) continue
            val key = clean.lowercase(Locale.ROOT)
            if (!seen.containsKey(key)) seen[key] = clean
        }
        return seen.values.toList()
    }

    fun deriveDisplayNameAndInitials(email: String): Pair<String, String> {
        val local = email.substringBefore('@').trim()
        val tokens = local.split('.', '_', '-', '+')
            .map { it.trim().replace(Regex("\\d+$"), "") }
            .filter { it.isNotEmpty() }
        val display = if (tokens.isNotEmpty()) {
            tokens.take(2).joinToString(" ") { part ->
                part.replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) }
            }
        } else {
            local.ifBlank { "Google" }
        }
        val initials = when {
            tokens.size >= 2 -> "${tokens[0].first().uppercaseChar()}${tokens[1].first().uppercaseChar()}"
            local.length >= 2 -> "${local[0].uppercaseChar()}${local[1].uppercaseChar()}"
            local.isNotEmpty() -> local[0].uppercaseChar().toString()
            else -> "G"
        }
        return display to initials
    }

    fun toAccountEntries(emails: List<String>, activeEmail: String): List<GoogleAccountEntry> {
        val effectiveActive = activeEmail.takeIf { it.isNotBlank() } ?: emails.firstOrNull().orEmpty()
        return emails.mapIndexed { idx, email ->
            val (name, initials) = deriveDisplayNameAndInitials(email)
            GoogleAccountEntry(
                email = email,
                displayName = name,
                initials = initials,
                authUserIndex = idx,
                isSelected = email.equals(effectiveActive, ignoreCase = true)
            )
        }
    }
}
