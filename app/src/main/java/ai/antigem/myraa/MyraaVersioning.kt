package ai.antigem.myraa

import android.content.Context

/**
 * Custom modular MYRAA versioning engine.
 *
 * Enforces the strict patch-rollover rule:
 * patch builds increment sequentially up to `vX.Y.100`, and the build following `vX.Y.100`
 * advances the minor version cleanly to `vX.(Y+1).000`.
 *
 * Kept decoupled from `version.json` / OTA Gradle checks so locked updater infrastructure stays intact.
 */
object MyraaVersioning {
    private const val PREFS_NAME = "myraa_versioning_prefs"
    private const val PREF_CURRENT_VERSION = "myraa_module_version"

    /** Baseline version synced with CineCode-AI v2.0.6-beta.16 -> next MYRAA module milestone v2.0.017. */
    const val DEFAULT_BASELINE = "v2.0.017"
    const val MAX_PATCH_BEFORE_MINOR_ROLLOVER = 100

    data class SemanticCustomVersion(
        val major: Int,
        val minor: Int,
        val patch: Int
    ) : Comparable<SemanticCustomVersion> {
        init {
            require(major >= 0) { "major must be non-negative" }
            require(minor >= 0) { "minor must be non-negative" }
            require(patch in 0..MAX_PATCH_BEFORE_MINOR_ROLLOVER) {
                "patch must be between 0 and $MAX_PATCH_BEFORE_MINOR_ROLLOVER"
            }
        }

        /** Formats strictly as `vX.Y.PPP` with 3-digit zero-padded patch (`000`..`100`). */
        fun format(): String = "v$major.$minor.${patch.toString().padStart(3, '0')}"

        /** Advances by one patch build: `vX.Y.100` rolls over to `vX.(Y+1).000`. */
        fun nextPatch(): SemanticCustomVersion {
            return if (patch >= MAX_PATCH_BEFORE_MINOR_ROLLOVER) {
                SemanticCustomVersion(major = major, minor = minor + 1, patch = 0)
            } else {
                SemanticCustomVersion(major = major, minor = minor, patch = patch + 1)
            }
        }

        override fun compareTo(other: SemanticCustomVersion): Int {
            if (major != other.major) return major.compareTo(other.major)
            if (minor != other.minor) return minor.compareTo(other.minor)
            return patch.compareTo(other.patch)
        }
    }

    private val VERSION_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d{1,3})$""", RegexOption.IGNORE_CASE)

    fun parse(raw: String?): SemanticCustomVersion? {
        val trimmed = raw?.trim().orEmpty()
        val m = VERSION_REGEX.matchEntire(trimmed) ?: return null
        val major = m.groupValues[1].toIntOrNull() ?: return null
        val minor = m.groupValues[2].toIntOrNull() ?: return null
        val patch = m.groupValues[3].toIntOrNull() ?: return null
        if (patch !in 0..MAX_PATCH_BEFORE_MINOR_ROLLOVER) return null
        return SemanticCustomVersion(major, minor, patch)
    }

    fun incrementVersionString(raw: String?): String {
        val parsed = parse(raw) ?: parse(DEFAULT_BASELINE)!!
        return parsed.nextPatch().format()
    }

    fun getCurrentVersion(context: Context): String {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = sp.getString(PREF_CURRENT_VERSION, DEFAULT_BASELINE)
        return parse(stored)?.format() ?: DEFAULT_BASELINE
    }

    fun bumpStoredVersion(context: Context): String {
        val next = incrementVersionString(getCurrentVersion(context))
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_CURRENT_VERSION, next)
            .apply()
        return next
    }

    fun setStoredVersion(context: Context, version: String): Boolean {
        val parsed = parse(version) ?: return false
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_CURRENT_VERSION, parsed.format())
            .apply()
        return true
    }
}
