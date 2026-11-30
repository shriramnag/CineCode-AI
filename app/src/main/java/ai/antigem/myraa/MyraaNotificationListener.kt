package ai.antigem.myraa

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import java.util.ArrayDeque
import java.util.Locale

/**
 * Optional notification reader for MYRAA inside CineCode-AI.
 * Buffers only the last 20 non-sensitive notifications in memory while Android Notification Access is granted by the user.
 */
class MyraaNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n: Notification = sbn?.notification ?: return
        val title = n.extras?.getCharSequence(NotificationCompat.EXTRA_TITLE, "")?.toString().orEmpty()
        val text = n.extras?.getCharSequence(NotificationCompat.EXTRA_TEXT, "")?.toString().orEmpty()
        val combined = "$title: $text".trim()
        if (combined.length < 2 || containsSensitiveCode(combined)) return
        synchronized(RECENT) {
            RECENT.addFirst(if (combined.length > 500) combined.substring(0, 500) else combined)
            while (RECENT.size > 20) {
                RECENT.removeLast()
            }
        }
    }

    companion object {
        private val RECENT = ArrayDeque<String>()

        fun recent(limit: Int): List<String> {
            synchronized(RECENT) {
                return RECENT.take(limit)
            }
        }

        private fun containsSensitiveCode(value: String): Boolean {
            val s = value.lowercase(Locale.ROOT)
            return s.contains("otp") ||
                s.contains("one-time password") ||
                s.contains("verification code") ||
                s.contains("security code") ||
                s.matches(Regex(".*\\b\\d{4,8}\\b.*(login|verify|authentication).*?"))
        }
    }
}
