package ai.antigem.myraa

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Lightweight atomic process-local execution gate for CineCode-AI.
 *
 * - Keeps ONE active execution lease across Voice, Chat, Screen Action, and MCP tools so two
 *   background actions never collide.
 * - User pause ALWAYS wins until explicit [resume] is called.
 * - User-initiated Voice/Chat barge-in preempts stale background MCP/Overlay tasks in <1 ms.
 * - Bounded receipt history (zero prompts, zero secrets, zero background threads).
 */
enum class ExecutionOwner(val displayName: String) {
    VOICE_TASK("Voice task"),
    CHAT_TASK("Chat task"),
    SCREEN_ACTION("Screen action"),
    MCP_TOOL("MCP tool"),
    OVERLAY_ACTION("Overlay action")
}

enum class RunReceiptKind(val title: String) {
    ADMITTED("Admitted"),
    COMPLETED("Completed"),
    BLOCKED_USER_PAUSED("Blocked (user paused)"),
    BLOCKED_BUSY("Blocked (busy)"),
    PREEMPTED("Replaced by user request"),
    USER_PAUSE("Paused by user"),
    USER_RESUME("Resumed by user")
}

enum class ControlReadiness(val badgeText: String) {
    READY("Ready"),
    PAUSED_BY_USER("Paused"),
    NEEDS_ACCESSIBILITY("Enable Screen Reader"),
    KEY_OR_PROVIDER_MISSING("Add API Key");

    companion object {
        fun evaluate(
            userPaused: Boolean,
            accessibilityReady: Boolean,
            hasEnabledProvider: Boolean
        ): ControlReadiness = when {
            userPaused -> PAUSED_BY_USER
            !hasEnabledProvider -> KEY_OR_PROVIDER_MISSING
            !accessibilityReady -> NEEDS_ACCESSIBILITY
            else -> READY
        }
    }
}

data class ExecutionLease internal constructor(
    internal val nonce: UUID,
    val runId: UUID,
    val runNumber: Long,
    val owner: ExecutionOwner
)

data class ExecutionReceipt(
    val timestampMs: Long,
    val kind: RunReceiptKind,
    val owner: ExecutionOwner,
    val note: String = ""
)

data class ExecutionGateSnapshot(
    val activeOwner: ExecutionOwner? = null,
    val activeRunNumber: Long? = null,
    val userPaused: Boolean = false,
    val receipts: List<ExecutionReceipt> = emptyList()
) {
    val isBusy: Boolean get() = activeOwner != null
    val canStartBackground: Boolean get() = !isBusy && !userPaused
}

object ExecutionControlGate {
    private const val MAX_RECEIPTS = 48
    private const val MAX_NOTE_LEN = 48

    private val lock = ReentrantLock()
    private var nextRunNumber = 1L
    private var activeLease: ExecutionLease? = null
    private var userPaused = false
    private val receipts = ArrayDeque<ExecutionReceipt>(MAX_RECEIPTS)

    private val _snapshot = MutableStateFlow(ExecutionGateSnapshot())
    val snapshot: StateFlow<ExecutionGateSnapshot> = _snapshot.asStateFlow()

    /**
     * Attempts to acquire the atomic execution lease.
     * Direct user turns (`VOICE_TASK` / `CHAT_TASK`) may preempt stale background `MCP_TOOL` /
     * `OVERLAY_ACTION` leases when [allowUserPreempt] is true.
     */
    fun tryAcquire(
        owner: ExecutionOwner,
        allowUserPreempt: Boolean = (owner == ExecutionOwner.VOICE_TASK || owner == ExecutionOwner.CHAT_TASK),
        nowMs: Long = System.currentTimeMillis()
    ): ExecutionLease? = lock.withLock {
        val isBackground = owner == ExecutionOwner.MCP_TOOL || owner == ExecutionOwner.OVERLAY_ACTION
        if (userPaused && isBackground) {
            recordLocked(RunReceiptKind.BLOCKED_USER_PAUSED, owner, "Paused by user", nowMs)
            publishLocked()
            return null
        }
        val existing = activeLease
        if (existing != null) {
            val existingIsBackground = existing.owner == ExecutionOwner.MCP_TOOL || existing.owner == ExecutionOwner.OVERLAY_ACTION
            if (allowUserPreempt && !isBackground && existingIsBackground) {
                recordLocked(RunReceiptKind.PREEMPTED, existing.owner, "Preempted by ${owner.displayName}", nowMs)
                activeLease = null
            } else {
                recordLocked(RunReceiptKind.BLOCKED_BUSY, owner, "Busy with ${existing.owner.displayName}", nowMs)
                publishLocked()
                return null
            }
        }
        val lease = ExecutionLease(
            nonce = UUID.randomUUID(),
            runId = UUID.randomUUID(),
            runNumber = nextRunNumber++,
            owner = owner
        )
        activeLease = lease
        recordLocked(RunReceiptKind.ADMITTED, owner, "#${lease.runNumber}", nowMs)
        publishLocked()
        lease
    }

    /** Releases the lease only if caller still holds the exact nonce (prevents stale unlock bugs). */
    fun release(lease: ExecutionLease?, note: String = "", nowMs: Long = System.currentTimeMillis()): Boolean = lock.withLock {
        if (lease == null || activeLease?.nonce != lease.nonce) return false
        activeLease = null
        recordLocked(RunReceiptKind.COMPLETED, lease.owner, note, nowMs)
        publishLocked()
        true
    }

    /** Explicit user pause: immediately clears any background lock and blocks future background actions. */
    fun pauseByUser(nowMs: Long = System.currentTimeMillis()) = lock.withLock {
        userPaused = true
        val prev = activeLease
        if (prev != null && (prev.owner == ExecutionOwner.MCP_TOOL || prev.owner == ExecutionOwner.OVERLAY_ACTION)) {
            activeLease = null
            recordLocked(RunReceiptKind.PREEMPTED, prev.owner, "User pause", nowMs)
        }
        recordLocked(RunReceiptKind.USER_PAUSE, ExecutionOwner.CHAT_TASK, "", nowMs)
        publishLocked()
    }

    fun resumeByUser(nowMs: Long = System.currentTimeMillis()) = lock.withLock {
        userPaused = false
        recordLocked(RunReceiptKind.USER_RESUME, ExecutionOwner.CHAT_TASK, "", nowMs)
        publishLocked()
    }

    fun resetForTest() = lock.withLock {
        activeLease = null
        userPaused = false
        nextRunNumber = 1L
        receipts.clear()
        publishLocked()
    }

    private fun recordLocked(kind: RunReceiptKind, owner: ExecutionOwner, note: String, nowMs: Long) {
        if (receipts.size >= MAX_RECEIPTS) receipts.removeFirst()
        receipts.addLast(
            ExecutionReceipt(
                timestampMs = nowMs,
                kind = kind,
                owner = owner,
                note = note.trim().take(MAX_NOTE_LEN)
            )
        )
    }

    private fun publishLocked() {
        _snapshot.value = ExecutionGateSnapshot(
            activeOwner = activeLease?.owner,
            activeRunNumber = activeLease?.runNumber,
            userPaused = userPaused,
            receipts = receipts.toList()
        )
    }
}
