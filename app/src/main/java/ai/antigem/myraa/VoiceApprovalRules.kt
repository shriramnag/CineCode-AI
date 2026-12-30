package ai.antigem.myraa

import java.util.Locale

/**
 * Pure JVM-testable Voice Approval safety rules.
 *
 * Security invariant: ONLY a genuine final microphone transcript may enter [parseTranscript] —
 * NEVER parse LLM tool arguments or screen text as user consent for `SEND` or `CALL` actions!
 * Bare ambiguous words (`yes`, `ok`, `हाँ`, `कर दो`) return [Intent.UNCLEAR] and CANNOT
 * authorize high-risk actions.
 */
object VoiceApprovalRules {
    enum class Intent { SEND, CALL, CANCEL, UNCLEAR }

    data class PendingVoiceAction(
        val actionType: String, // "send_sms", "whatsapp_message", "call_contact"
        val recipient: String,
        val messageBody: String = "",
        val isDestructive: Boolean = false
    )

    private const val MAX_TRANSCRIPT_LEN = 96
    private val YES_PREFIX = "(?:yes|yeah|haan|han|ha|हाँ|हां|जी हाँ|जी हां)"
    private val SEND_RX = Regex(
        """^$YES_PREFIX (?:please )?(?:(?:it|ise|इसे|ye|यह|(?:(?:the |ye |यह )?(?:message|sms|msg|मैसेज|मेसेज|संदेश))) )?(?:send|bhej|bhejo|भेज|सेंड|भेजो)(?: it| ise| इसे| the message| this message| message)?(?: now| abhi| अभी)?(?: kar do| kardo| karo| do| कर दो| करदो| करो| दो)?$"""
    )
    private val CALL_RX = Regex(
        """^$YES_PREFIX (?:please )?(?:call|कॉल)(?: now| abhi| अभी)?(?: kar do| kardo| karo| laga do| lagao| लगा दो| लगाओ)?$"""
    )
    private val CANCEL_RX = Regex(
        """^(?:no|nope|no thanks|nahin|nahi|नहीं|cancel|cancel it|cancel (?:the )?(?:message|call)|cancel (?:kar do|kardo|karo)|कैंसल(?: करो| कर दो)?|रद्द(?: करो| कर दो)?|(?:nahi |nahin |नहीं )?(?:(?:message|sms|call|मैसेज|मेसेज|कॉल) )?(?:मत भेजो|मत कॉल करो|मत करो|mat bhejo|mat call karo|mat karo)|(?:call|कॉल) (?:mat karo|मत करो)|(?:message|sms|मैसेज|मेसेज) (?:mat bhejo|मत भेजो)|don't (?:send|call)(?: it| the message| this message| them)?|do not (?:send|call)(?: it| the message| this message| them)?)$"""
    )
    private val BARE_RX = Regex("""^(?:$YES_PREFIX|okay|ok|confirm|कर दो|kar do)$""")
    private val PHONE_RX = Regex("""^\+?[0-9]{7,15}$""")

    /** Classifies ONLY a short, genuine final microphone transcript. */
    fun parseTranscript(rawTranscript: String): Intent? {
        if (rawTranscript.isBlank() || rawTranscript.length > MAX_TRANSCRIPT_LEN) return null
        val normalized = rawTranscript
            .trim()
            .lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace(Regex("""[,!।.\s]+"""), " ")
            .trim()
        return when {
            CANCEL_RX.matches(normalized) -> Intent.CANCEL
            SEND_RX.matches(normalized) -> Intent.SEND
            CALL_RX.matches(normalized) -> Intent.CALL
            BARE_RX.matches(normalized) -> Intent.UNCLEAR
            else -> null
        }
    }

    /** Verifies whether [intent] strictly authorizes [pending] (rejects destructive & unclear). */
    fun isAuthorized(
        pending: PendingVoiceAction,
        intent: Intent?,
        isDeviceLocked: Boolean
    ): Boolean {
        if (intent == null || intent == Intent.UNCLEAR || intent == Intent.CANCEL) return false
        if (isDeviceLocked || pending.isDestructive) return false
        val cleanPhone = pending.recipient.replace(Regex("""[- ()]"""), "")
        if (!PHONE_RX.matches(cleanPhone)) return false
        return when (pending.actionType.trim().lowercase(Locale.ROOT)) {
            "whatsapp_message", "send_sms" -> intent == Intent.SEND && pending.messageBody.isNotBlank()
            "call_contact" -> intent == Intent.CALL
            else -> false
        }
    }
}
