package ai.antigem.myraa

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ai.antigem.MainActivity
import ai.antigem.data.security.AppIntentKey

/**
 * Android Quick Settings tile ("MYRAA") giving 1-tap voice/assistant access from anywhere.
 *
 * - If MYRAA background mode is active, immediately triggers hands-free listening via
 *   [MyraaBackgroundService.talkNow] (after unlocking if on lock screen).
 * - Otherwise launches [MainActivity] directly into the MYRAA 3D HUD via signed intent.
 */
class MyraaTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        MyraaAgentMonitor.ensureStarted(this)
        qsTile?.apply {
            val bgActive = MyraaAgentMonitor.backgroundModeEnabled.value
            state = if (bgActive || MyraaAgentMonitor.isGeminiLiveConnected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "MYRAA"
            if (Build.VERSION.SDK_INT >= 29) {
                subtitle = when {
                    bgActive -> "टैप कर बोलें"
                    MyraaAgentMonitor.isGeminiLiveConnected -> "लाइव सक्रिय"
                    else -> "मायरा खोलें"
                }
            }
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        MyraaAgentMonitor.ensureStarted(this)
        if (MyraaAgentMonitor.backgroundModeEnabled.value) {
            val trigger = { MyraaBackgroundService.talkNow(applicationContext) }
            if (isLocked) unlockAndRun { trigger() } else trigger()
            return
        }
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MyraaBackgroundService.EXTRA_OPEN_MYRAA, true)
        AppIntentKey.sign(this, intent, AppIntentKey.MYRAA_OPEN)
        if (isLocked) {
            unlockAndRun { open(intent, 79) }
        } else {
            open(intent, 79)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open(intent: Intent, code: Int) {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    code,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
