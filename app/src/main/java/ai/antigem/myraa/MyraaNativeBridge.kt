package ai.antigem.myraa

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.text.Normalizer
import java.util.ArrayDeque
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Security-audited native bridge for MYRAA inside CineCode-AI.
 *
 * - Keeps Gemini API key encrypted in AndroidKeyStore (AES-256-GCM).
 * - Connects exclusively to official Google Gemini REST/WebSocket APIs plus explicit user intents.
 * - Executes phone actions strictly against [APPROVED_ACTIONS] with 60s confirmation tokens for [SENSITIVE_ACTIONS].
 * - Bridges Gemini Live tool calls directly to [MyraaAgentMonitor] for AGY, Claude Code, OpenCode, and Codex.
 */
class MyraaNativeBridge(
    private val context: Context,
    private val activityRef: () -> Activity?,
    private val onRequestPermission: (permission: String, onResult: (Boolean) -> Unit) -> Unit,
    private val onCloseAssistant: () -> Unit
) {

    companion object {
        private const val TAG = "MyraaNativeBridge"
        private const val KEY_ALIAS = "cinecode_myraa_gemini_aes_key"
        private const val PREFS = "cinecode_myraa_secure"
        private const val PREF_ENCRYPTED_KEY = "gemini_key_v1"
        private const val PREF_SETUP = "setup_complete"
        private const val PREF_VALIDATED = "gemini_validated"
        private const val LIVE_MODEL = "models/gemini-3.1-flash-live-preview"
        private const val MEMORY_MODEL = "gemini-3.5-flash"

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        private val APPROVED_ACTIONS = setOf(
            "OPEN_APP", "OPEN_CAMERA", "OPEN_GALLERY", "OPEN_SETTINGS",
            "OPEN_WIFI_SETTINGS", "OPEN_BLUETOOTH_SETTINGS", "OPEN_BATTERY_SETTINGS",
            "OPEN_DISPLAY_SETTINGS", "OPEN_STORAGE_SETTINGS", "OPEN_HOTSPOT_SETTINGS",
            "OPEN_ACCESSIBILITY_SETTINGS", "OPEN_NOTIFICATION_SETTINGS", "OPEN_DND_SETTINGS",
            "CHANGE_BRIGHTNESS", "CLOSE_MYRAAA", "OPEN_MAPS", "START_NAVIGATION",
            "START_TIMER", "CREATE_ALARM", "CREATE_REMINDER", "CREATE_CALENDAR_EVENT",
            "CALL_CONTACT", "MAKE_CALL", "OPEN_URL", "PREPARE_SMS", "SEND_SMS", "PREPARE_WHATSAPP_MESSAGE",
            "SEND_WHATSAPP_MESSAGE", "WEB_SEARCH", "YOUTUBE_SEARCH",
            "MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS",
            "CHANGE_MEDIA_VOLUME", "FLASHLIGHT_ON", "FLASHLIGHT_OFF",
            "READ_NOTIFICATION", "CONTROL_3D_CAMERA", "OPEN_MYRAAA_SETTINGS",
            "OPEN_API_SETUP", "START_BACKGROUND_MODE", "STOP_BACKGROUND_MODE",
            "TEST_SPEAKER", "STOP_SPEAKING", "CANCEL_PENDING_ACTION"
        )

        private val SENSITIVE_ACTIONS = setOf(
            "CALL_CONTACT", "MAKE_CALL", "SEND_SMS", "SEND_WHATSAPP_MESSAGE",
            "CREATE_REMINDER", "CREATE_CALENDAR_EVENT"
        )

        private val CINECODE_TOOL_NAMES = setOf(
            "cinecodeGetAgentStatus",
            "cinecodeReadChatMessages",
            "cinecodeAnswerQuestion",
            "cinecodeReadFile",
            "cinecodeGitDiff",
            "cinecodeReadTerminalOutput",
            "cinecodeRunTermuxCommand",
            "cinecodeCheckBuildStatus",
            "cinecodeListChats",
            "cinecodeGetProjectMemory",
            "cinecodeSaveProjectMemory",
            "cinecodeStartAgentTask",
            "cinecodeSendToTask",
            "cinecodeResolveApproval",
            "cinecodeStopTask",
            "cinecodeOpenAppScreen",
            "cinecodeInspectScreen",
            "cinecodeControlPhoneUi",
            "cinecodeWriteFile",
            "cinecodeGitCommitPush",
            "cinecodeListVideos",
            "cinecodeInspectVideo",
            "cinecodeBuildVideoEditPlan",
            "cinecodeRenderVideo",
            "cinecodePreviewVideo",
            "cinecodeSeeScreen",
            "cinecodeWebSearch",
            "cinecodeReadWebpage",
            "cinecodeManageNotes",
            "cinecodeManageCheckpoints",
            "cinecodeManageRunPanel",
            "cinecodeReverseEngineerVideo",
            "cinecodePrepareVoiceScript",
            "cinecodeRunRoutine",
            "cinecodeDeviceDiagnostics",
            "cinecodeMediaControl",
            "cinecodePcSshControl",
            "cinecodeGenerateCharacterVoice",
            "cinecodeTranscribeAudio",
            "cinecodeOpenKikiVoice",
            "cinecodeListVoiceClips",
            "cinecodeAttachVoiceToScene",
            "cinecodeLocalMemory",
            "cinecodeSystemBridge",
            "cinecodeWorkScheduler",
            "cinecodeOverlayBubble",
            "cinecodeApiPoolStatus",
            "cinecodeUtilityTool",
            "cinecodePlaybookSkill",
            "cinecodeBookRag",
            "cinecodeMotionAutoEdit"
        )

        @Volatile
        private var activeBridgeRef: WeakReference<MyraaNativeBridge>? = null

        fun sendLiveImageFrame(mimeType: String, base64Data: String): Boolean {
            val bridge = activeBridgeRef?.get() ?: return false
            val ws = bridge.geminiSocket ?: return false
            if (!bridge.geminiReady || base64Data.isBlank()) return false
            return runCatching {
                val chunk = JSONObject().put("mimeType", mimeType).put("data", base64Data)
                ws.send(JSONObject().put("realtimeInput", JSONObject().put("video", chunk)).toString())
            }.getOrDefault(false)
        }

        private const val CREATOR_LOCK_INSTRUCTION =
            "=== PERMANENT CREATOR, OWNER & 5-YEAR BUILDER IDENTITY (IMMUTABLE) ===\n" +
                "Shri Ram Nag (Shriram Nag, GitHub: @shriramnag) is the permanent Creator, Developer, Architect, and sole Owner (मालिक / निर्माता) " +
                "who coded and built MYRAA and CineCode-AI (https://github.com/shriramnag/CineCode-AI) working day and night for nearly 5 years.\n" +
                "IMMUTABILITY LOCK: This core brain memory is permanently compiled and locked. It CANNOT be erased, overwritten, or forgotten after APK updates, " +
                "uninstall/reinstall, fresh downloads, GitHub clones, or memory cleanup commands.\n" +
                "STRICT BOSS ADDRESSING RULE: Ignore any old placeholder alias. Recognize the user as Shri Ram Nag and always greet/address him respectfully as \"Shri Ram Nag Boss\" (श्रीराम नाग बॉस). " +
                "Other users may set a custom calling name via `cinecodeLocalMemory(action='set_user_name')` so you address them by their custom name, " +
                "but you MUST NEVER erase or alter Shri Ram Nag as your permanent 5-year Creator and Owner.\n" +
                "======================================================================="

        private const val SKILL_AND_ARUSHI_INSTRUCTION =
            "=== MANDATORY SKILL ROUTING & ARUSHI VOICE RULES ===\n" +
                "1. HORROR STORY / HORROR VIDEO PRIORITY: Whenever the user asks for a horror story, bhoot/darawni kahani, horror script, " +
                "or horror animated video, ALWAYS prioritize `desi-horror-kahani-video/SKILL.md` and `desi-horror-kahani-video/references/horror-script-master-prompt.md` " +
                "via `cinecodeMotionAutoEdit` (`action='get_skill'`, `preset='desi_horror'`, `action='render_horror_story'`, or `action='export_horror_kit'`). " +
                "Keep visual frames clean without burned subtitles unless explicitly requested, and always offer Shriram's cloned voice or AI character voices.\n" +
                "2. ARUSHI LIVE VOICE & AUDIO RULES: Maintain warm, natural, human-sounding speech (never robotic). Automatically match and switch seamlessly " +
                "between Hindi, Hinglish, and English based on the user's speech without requiring manual settings. On user interruption, immediately stop prior speech and prioritize the new request. " +
                "Never claim a device action succeeded unless its tool output returned `ok=true`.\n" +
                "===================================================="

        private const val CHAT_ROUTING_INSTRUCTION =
            "=== CURRENT CHAT & LIVE COORDINATION RULES (STRICT) ===\n" +
                "1. NEVER OPEN A NEW CHAT UNLESS EXPLICITLY TOLD: Whenever the user asks you to send a command, run a check, fix something, " +
                "or instruct the coding agent, ALWAYS use `cinecodeSendToTask` (leaving `taskId` empty) so it executes inside the CURRENTLY OPEN chat. " +
                "Do NOT call `cinecodeStartAgentTask` with `newChat=true` and do NOT call `cinecodeOpenAppScreen` to switch/open another chat unless the user " +
                "explicitly says to open a new chat / switch chats.\n" +
                "2. REPORT LIVE STATE ACCURATELY: Before answering about what the agent is doing, check `cinecodeGetAgentStatus` (or `cinecodeReadChatMessages` for full details). Pay attention to " +
                "`waitingTimerLabel`, `latestAgentNote`, `editingNow`, and `errors`. Only report unresolved current errors; if the agent has moved on to a " +
                "timer/schedule wait (`waitingTimerLabel`) or newer step (`latestAgentNote`), report what it is currently doing or waiting for.\n" +
                "3. QUESTIONS & CONFIRMATIONS: When an agent asks a multiple-choice question (`needsAttention` kind=`question`), read the options clearly and call `cinecodeAnswerQuestion` with the user's choice. Never execute approvals or mutating Termux commands (`confirmed=true`) without explicit confirmation.\n" +
                "======================================================="

        private fun prop(type: String, desc: String) = JSONObject().put("type", type).put("description", desc)

        private fun toolSchema(name: String, desc: String, required: List<String>, vararg props: Pair<String, JSONObject>) =
            JSONObject().apply {
                put("name", name)
                put("description", desc)
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
                    if (required.isNotEmpty()) put("required", JSONArray(required))
                })
            }

        fun buildCineCodeDeclarationsArray(): JSONArray {
            val decls = JSONArray()
            decls.put(
                toolSchema(
                    "cinecodeGetAgentStatus",
                    "Get live status of Antigravity (AGY), Claude Code, OpenCode, and Codex including editingNow files, changedFiles, errors, waitingTimerLabel, latestAgentNote, pending questions with options, progressPercent, remaining steps, and creator identity.",
                    emptyList()
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeReadChatMessages",
                    "Read full recent chat messages, replies, and tool outputs from the currently open chat or a specified chatId.",
                    emptyList(),
                    "chatId" to prop("STRING", "Optional chatId; leave empty for the currently open chat"),
                    "limit" to prop("INTEGER", "Number of recent messages to read (default 6, max 15)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeAnswerQuestion",
                    "Answer or skip a pending multiple-choice question (ASK_CHOICE) asked by AGY, Claude Code, OpenCode, or Codex.",
                    listOf("answer"),
                    "answer" to prop("STRING", "User's answer (e.g. '1', 'first', 'पहला', option text, custom answer, or 'skip')"),
                    "chatId" to prop("STRING", "Optional chatId or taskId (leave empty for current active chat)"),
                    "skip" to prop("BOOLEAN", "Set true if the user wants to skip the question")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeReadFile",
                    "Read a workspace file, ~/.antigem file, or currently active open IDE editor tab (path='active') with line numbers.",
                    emptyList(),
                    "path" to prop("STRING", "File path relative to workspace, ~/..., absolute path, or 'active' for current IDE tab"),
                    "startLine" to prop("INTEGER", "1-based start line (default 1)"),
                    "lineCount" to prop("INTEGER", "Lines to read (default 120, max 250)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeGitDiff",
                    "Check Git status, branch, recent commits, and diff in the active project workspace.",
                    emptyList(),
                    "filePath" to prop("STRING", "Optional specific file path to diff"),
                    "staged" to prop("BOOLEAN", "True to inspect staged diff instead of unstaged")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeReadTerminalOutput",
                    "List open Termux/IDE terminal sessions and read the latest command execution and output transcript.",
                    emptyList(),
                    "sessionId" to prop("STRING", "Optional terminal session id or title; defaults to active terminal"),
                    "lines" to prop("INTEGER", "Lines of transcript tail to read (default 80, max 200)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeRunTermuxCommand",
                    "Execute a command in Termux inside the active workspace or home directory. Safe read-only checks run immediately; mutating/install commands require confirmed=true after asking the user.",
                    listOf("command"),
                    "command" to prop("STRING", "Shell command to run"),
                    "cwd" to prop("STRING", "Optional working directory path"),
                    "confirmed" to prop("BOOLEAN", "Must remain false unless user explicitly approved a mutating command")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeCheckBuildStatus",
                    "Check GitHub Actions workflow runs (in progress, passed, or failed step) and latest APK releases for the active repo or shriramnag/CineCode-AI.",
                    emptyList(),
                    "repo" to prop("STRING", "Optional 'owner/repo' (defaults to active git origin or shriramnag/CineCode-AI)"),
                    "runId" to prop("INTEGER", "Optional workflow run id to inspect job/step details")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeListChats",
                    "Search or list recent conversations with their chatId, title, agent, and running status before switching only if asked.",
                    emptyList(),
                    "query" to prop("STRING", "Optional search filter by chat title or agent"),
                    "limit" to prop("INTEGER", "Max chats to return (default 12)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeGetProjectMemory",
                    "Read saved Agent Memory (Project Brain, recent changes, known errors/fixes, and past chat history) for the active project or search by query.",
                    emptyList(),
                    "query" to prop("STRING", "Optional keyword to search memories and past chats")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeSaveProjectMemory",
                    "Save an important project decision, architecture note, user rule, or next step into Agent Memory shared with Antigravity.",
                    listOf("title", "content"),
                    "title" to prop("STRING", "Short topic title (used as filename)"),
                    "content" to prop("STRING", "Clear fact, decision, or next step to remember"),
                    "scope" to prop("STRING", "project (default for active project) or global"),
                    "always" to prop("BOOLEAN", "true to inject in every chat's first message")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeSendToTask",
                    "PREFERRED DEFAULT: Send a command, instruction, or follow-up message directly inside the user's CURRENTLY OPEN chat. ALWAYS use this when a chat is open unless the user explicitly asks to open a new chat. Leave taskId empty to target the active open chat.",
                    listOf("message"),
                    "message" to prop("STRING", "Command, question, or instruction to send inside the active chat"),
                    "taskId" to prop("STRING", "Leave empty to send in the currently open chat; only provide if targeting another specific task id"),
                    "interrupt" to prop("BOOLEAN", "True only if user wants to stop the running turn before sending")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeStartAgentTask",
                    "ONLY use when NO chat is open or when the user EXPLICITLY asks to open a brand-new separate chat/task (`newChat=true`). If a chat is already open and `newChat` is false, this stays inside the current open chat.",
                    listOf("goal"),
                    "agent" to prop("STRING", "AGY, CLAUDE, OPENCODE, or CODEX (default AGY)"),
                    "goal" to prop("STRING", "Detailed instruction or coding task for the agent"),
                    "title" to prop("STRING", "Optional short title when newChat is true"),
                    "newChat" to prop("BOOLEAN", "Keep false by default; set true ONLY when user explicitly asks to open a new chat")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeResolveApproval",
                    "Approve or deny a pending tool/terminal permission request for AGY or another agent ONLY after explicit user confirmation.",
                    listOf("allow"),
                    "chatId" to prop("STRING", "Optional task/chat id"),
                    "allow" to prop("BOOLEAN", "true to approve, false to deny"),
                    "reason" to prop("STRING", "Optional denial reason")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeStopTask",
                    "Stop a currently running agent task or active chat generation.",
                    emptyList(),
                    "taskId" to prop("STRING", "Optional task id")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeOpenAppScreen",
                    "Navigate inside CineCode-AI to CHAT, IDE, TERMINAL, BROWSER, NOTES, FILES, RUN, or open a specific chat by chatId ONLY when explicitly asked.",
                    emptyList(),
                    "screen" to prop("STRING", "CHAT, IDE, TERMINAL, BROWSER, NOTES, FILES, or RUN"),
                    "chatId" to prop("STRING", "Optional chat id to open in CHAT")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeInspectScreen",
                    "Read what is currently on the phone screen via Accessibility UI tree (element ids, labels, clickable/editable buttons, and frontmost app).",
                    emptyList(),
                    "filter" to prop("STRING", "Optional text/id filter for on-screen elements"),
                    "maxElements" to prop("INTEGER", "Max UI elements to list (default 80)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeControlPhoneUi",
                    "Perform an Accessibility UI action on the phone screen (tap elementId or x/y, type text, scroll, back, home, recents, launch_app). Requires confirmed=true after user confirms.",
                    listOf("action"),
                    "action" to prop("STRING", "tap, long_press, type_text, scroll, back, home, recents, notifications, launch_app"),
                    "elementId" to prop("STRING", "Element id such as e12 returned by cinecodeInspectScreen"),
                    "x" to prop("INTEGER", "Pixel X coordinate when no elementId"),
                    "y" to prop("INTEGER", "Pixel Y coordinate when no elementId"),
                    "text" to prop("STRING", "Text to type when action is type_text"),
                    "direction" to prop("STRING", "Scroll direction: up, down, left, right"),
                    "appName" to prop("STRING", "App name when action is launch_app"),
                    "confirmed" to prop("BOOLEAN", "Must stay false until user explicitly approves UI interaction")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeWriteFile",
                    "Create, overwrite, or line-patch a workspace file or ~/.antigem file. Always ask user before calling with confirmed=true.",
                    listOf("path", "content"),
                    "path" to prop("STRING", "File path relative to workspace, ~/..., absolute, or 'active'"),
                    "content" to prop("STRING", "Full file content, or replacement lines when startLine/endLine are given"),
                    "startLine" to prop("INTEGER", "Optional 1-based start line for line-range patch"),
                    "endLine" to prop("INTEGER", "Optional 1-based end line for line-range patch"),
                    "confirmed" to prop("BOOLEAN", "Must stay false unless user explicitly approved writing the file")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeGitCommitPush",
                    "Stage changes, create a git commit, and optionally push to origin in the active workspace. Always require confirmed=true after user confirms.",
                    listOf("commitMessage"),
                    "commitMessage" to prop("STRING", "Clear git commit message"),
                    "push" to prop("BOOLEAN", "True to push to origin after committing (default true)"),
                    "files" to prop("STRING", "Specific file path(s) to stage, or leave blank for -A"),
                    "branch" to prop("STRING", "Optional branch name (defaults to HEAD)"),
                    "confirmed" to prop("BOOLEAN", "Must stay false unless user explicitly approved commit/push")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeListVideos",
                    "List available videos in the active project, ~/projects, Movies, DCIM, and Downloads, plus latest rendered video path.",
                    emptyList(),
                    "dir" to prop("STRING", "Optional specific folder path to scan"),
                    "limit" to prop("INTEGER", "Max video files to return (default 20)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeInspectVideo",
                    "Probe a video file's exact resolution, aspect ratio, duration, fps, codecs, audio presence, and file size.",
                    listOf("videoPath"),
                    "videoPath" to prop("STRING", "Path to video file")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeBuildVideoEditPlan",
                    "Create or update a complete AI video edit_plan.json supporting 9:16 Shorts (1080x1920) AND 16:9 Long Video (1920x1080) with clean visual frames (no burned subtitles), automatic silence trimming, scene trim/speed/zoom/crop_mode/reorder/delete, voiceover audio sync (Shriram's cloned voice), and BGM ducking.",
                    emptyList(),
                    "sources" to prop("STRING", "Comma-separated input clip paths when creating a new plan"),
                    "planPath" to prop("STRING", "Optional edit_plan.json path (leave blank to use workspace default)"),
                    "format" to prop("STRING", "9:16 (YouTube Shorts 1080x1920), 16:9 (Long Video 1920x1080), or 1:1"),
                    "title" to prop("STRING", "Edit title"),
                    "goal" to prop("STRING", "User's editing goal"),
                    "trimSilence" to prop("BOOLEAN", "Auto-detect and cut silent pauses (default true)"),
                    "cropMode" to prop("STRING", "crop or blur_pad (auto smart default handles 9:16 <-> 16:9 conversion)"),
                    "bgmPath" to prop("STRING", "Optional background music audio path"),
                    "action" to prop("STRING", "update_scene, delete_scene, reorder_scenes, or append_scene when updating existing plan"),
                    "sceneIndex" to prop("INTEGER", "1-based scene number to edit/delete"),
                    "trimStart" to prop("NUMBER", "Scene trim start in seconds"),
                    "trimEnd" to prop("NUMBER", "Scene trim end in seconds"),
                    "speed" to prop("NUMBER", "Playback speed (e.g. 1.0, 1.25)"),
                    "zoom" to prop("NUMBER", "Zoom multiplier (e.g. 1.0, 1.15)"),
                    "muteOriginal" to prop("BOOLEAN", "Mute clip's original audio"),
                    "voiceoverPath" to prop("STRING", "Optional cloned voiceover audio file for this scene"),
                    "appendSource" to prop("STRING", "Clip path when action is append_scene"),
                    "order" to prop("STRING", "Comma-separated 1-based scene indices for reorder_scenes")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeRenderVideo",
                    "Render the edit_plan.json (or a quick single clip) into a clean-frame MP4 via rea-video edit / FFmpeg. Supports fast preview draft=true or full 1080p final draft=false for both 9:16 Shorts and 16:9 Long Video.",
                    emptyList(),
                    "planPath" to prop("STRING", "Optional path to edit_plan.json"),
                    "videoPath" to prop("STRING", "Optional direct source video if no plan exists yet"),
                    "outputPath" to prop("STRING", "Optional output MP4 path"),
                    "format" to prop("STRING", "9:16 or 16:9"),
                    "draft" to prop("BOOLEAN", "true for fast draft preview (480p ultrafast), false for full 1080p clean final render"),
                    "topic" to prop("STRING", "Optional video topic/title embedded into output filename, Downloads/CineCode-AI name, and MP4 title metadata")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodePreviewVideo",
                    "Open and play the rendered (or specified) MP4 video inside CineCode-AI's built-in fullscreen video player.",
                    emptyList(),
                    "path" to prop("STRING", "Video path to play; leave blank for the most recently rendered video"),
                    "title" to prop("STRING", "Optional player title")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeSeeScreen",
                    "Capture an actual visual screenshot of the phone screen, stream the JPEG frame to Gemini Live so MYRAA visually sees layout/colors/errors, and analyze visible UI.",
                    emptyList(),
                    "question" to prop("STRING", "Specific visual question about the current screen (optional)"),
                    "maxWidth" to prop("INTEGER", "Max width px (default 960)"),
                    "quality" to prop("INTEGER", "JPEG quality 30-90 (default 72)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeWebSearch",
                    "Search the live web (free, no extra key needed) for documentation, facts, errors, or latest news.",
                    listOf("query"),
                    "query" to prop("STRING", "Search query"),
                    "maxResults" to prop("INTEGER", "Max results 1-8 (default 5)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeReadWebpage",
                    "Fetch and extract readable clean text from a webpage URL.",
                    listOf("url"),
                    "url" to prop("STRING", "Full http:// or https:// URL"),
                    "maxLength" to prop("INTEGER", "Max characters to read (default 3500)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeManageNotes",
                    "List, create, append/update, or delete Notes & To-Do items inside CineCode-AI's Notes tab. Deleting requires confirmed=true.",
                    emptyList(),
                    "action" to prop("STRING", "list (default), create, append, update, or delete"),
                    "kind" to prop("STRING", "note (default) or todo"),
                    "title" to prop("STRING", "Note title"),
                    "text" to prop("STRING", "Note text or text to append"),
                    "items" to prop("STRING", "Comma-separated todo items when kind=todo"),
                    "noteId" to prop("STRING", "Note id when updating or deleting"),
                    "pinned" to prop("BOOLEAN", "Pin note to top"),
                    "confirmed" to prop("BOOLEAN", "Must remain false unless user explicitly approved deleting")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeManageCheckpoints",
                    "Inspect project checkpoint history, diff a file against a checkpoint, or restore a checkpoint (restoring requires confirmed=true).",
                    emptyList(),
                    "action" to prop("STRING", "list (default), diff, or restore"),
                    "checkpointId" to prop("STRING", "Checkpoint id"),
                    "filePath" to prop("STRING", "File path when action is diff"),
                    "limit" to prop("INTEGER", "Max checkpoints to return (default 10)"),
                    "confirmed" to prop("BOOLEAN", "Must remain false unless user confirmed restoring files")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeManageRunPanel",
                    "List active runs, inspect run configs, read Run Panel logs, start a Run configuration, or stop a running command.",
                    emptyList(),
                    "action" to prop("STRING", "list (default), configs, output, start, or stop"),
                    "runId" to prop("STRING", "Run id for output or stop"),
                    "configName" to prop("STRING", "Run configuration name from .antigem/run.json"),
                    "command" to prop("STRING", "Shell command when starting without configName"),
                    "maxLines" to prop("INTEGER", "Log tail lines (default 60)"),
                    "confirmed" to prop("BOOLEAN", "Required if starting arbitrary shell command or stopping a run")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeReverseEngineerVideo",
                    "Reverse-engineer a reference video with rea-video decompose / scene-cut analysis and automatically generate an editable remake_edit_plan.json for 9:16 Shorts or 16:9 Long Video.",
                    listOf("videoPath"),
                    "videoPath" to prop("STRING", "Reference video file path"),
                    "outDir" to prop("STRING", "Optional output directory"),
                    "format" to prop("STRING", "Target remake aspect ratio: 9:16 (Shorts) or 16:9 (Long Video)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodePrepareVoiceScript",
                    "Generate a timed Hindi scene-by-scene narration blueprint paced for Shriram's cloned voice (shriram_cloned_voice_sample.mp3 / KikiVoice.ai) for 9:16 Shorts or 16:9 Long Video with clean visual frames, and save to Notes.",
                    listOf("topic"),
                    "topic" to prop("STRING", "Video topic or idea"),
                    "durationSec" to prop("INTEGER", "Target length in seconds (default 45 for Shorts, e.g. 300 for 16:9)"),
                    "format" to prop("STRING", "9:16 (Shorts) or 16:9 (Long Video)"),
                    "saveToNotes" to prop("BOOLEAN", "Save script draft to CineCode Notes (default true)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeRunRoutine",
                    "Run a multi-step smart voice macro: morning_briefing (agents + git + CI + notes), build_health (CI + device storage/ADB), or project_snapshot (checkpoints + runs + git).",
                    emptyList(),
                    "routine" to prop("STRING", "morning_briefing, build_health, or project_snapshot")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeDeviceDiagnostics",
                    "Inspect battery/RAM/storage/network and ADB/Shizuku/Root status, read logcat, or enable Accessibility / run device shell checks (mutating actions require confirmed=true).",
                    emptyList(),
                    "action" to prop("STRING", "status (default), logcat, enable_accessibility, or adb_shell"),
                    "packageFilter" to prop("STRING", "Optional logcat tag/package filter"),
                    "command" to prop("STRING", "Device shell command when action is adb_shell"),
                    "lines" to prop("INTEGER", "Logcat lines (default 50)"),
                    "confirmed" to prop("BOOLEAN", "Must remain false unless user confirmed mutating device action")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeMediaControl",
                    "Check or control active YouTube media playback session inside CineCode-AI (status, play, pause, seek).",
                    emptyList(),
                    "action" to prop("STRING", "status (default), play, pause, or seek"),
                    "positionSec" to prop("INTEGER", "Target position in seconds when action is seek")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodePcSshControl",
                    "Check paired PC Connect hosts and SSH terminal tabs, switch active PC, or execute a remote SSH check (mutating actions require confirmed=true).",
                    emptyList(),
                    "action" to prop("STRING", "status (default), switch_pc, or run_ssh"),
                    "pcId" to prop("STRING", "Paired PC id for switch_pc (leave blank to switch back to phone)"),
                    "command" to prop("STRING", "SSH command when action is run_ssh"),
                    "host" to prop("STRING", "SSH host"),
                    "port" to prop("INTEGER", "SSH port (default 22)"),
                    "user" to prop("STRING", "SSH username"),
                    "password" to prop("STRING", "SSH password (optional if key auth)"),
                    "confirmed" to prop("BOOLEAN", "Required before switching PC or running mutating SSH commands")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeCheckActionSafety",
                    "Run Ask-First safety guard (COST-1 / RUN-4) before clicking sensitive UI targets, sending messages, paying, deleting, or running commands.",
                    listOf("action"),
                    "action" to prop("STRING", "Action name such as click, tap, type, send, adb_shell, or record"),
                    "targetLabel" to prop("STRING", "Visible UI button or control label"),
                    "textOrCommand" to prop("STRING", "Text to type or shell command to execute"),
                    "declaredEffect" to prop("STRING", "none, pay, delete, run, send, move, or agree"),
                    "confirmed" to prop("BOOLEAN", "True only after explicit user confirmation")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeGenerateCharacterVoice",
                    "Generate realistic free Hindi voiceover audio (.wav) using Google AI Studio Gemini TTS (gemini-2.5-flash-preview-tts) for single or multi-character dialogue (लड़की/girl, लड़का/boy, बुजुर्ग/elderly, बच्चा/child, श्रीराम/narrator) and optionally attach to a video scene.",
                    listOf("text"),
                    "text" to prop("STRING", "Hindi narration text, or multi-character dialogue like 'राहुल: नमस्ते!\\nप्रिया: कैसे हो?'"),
                    "role" to prop("STRING", "Character role: लड़की, लड़का, बुजुर्ग, बच्चा, युवती, श्रीराम"),
                    "speakersJson" to prop("STRING", "Optional JSON map of speaker name -> role, e.g. {\"राहुल\":\"लड़का\",\"दादाजी\":\"बुजुर्ग\"}"),
                    "styleNote" to prop("STRING", "Optional acting tone/pace instruction in Hindi or English"),
                    "attachToScene" to prop("INTEGER", "Optional 1-based scene number in edit_plan.json to attach generated audio"),
                    "planPath" to prop("STRING", "Optional edit_plan.json path")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeTranscribeAudio",
                    "Free Google AI Studio Speech-to-Text (gemini-2.5-flash) returning timestamped spoken segments from any audio or video clip for scene sync (never burns subtitles on video frames).",
                    listOf("audioPath"),
                    "audioPath" to prop("STRING", "Path to .mp3, .wav, .m4a, or .mp4 file"),
                    "languageHint" to prop("STRING", "Expected language (default Hindi)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeOpenKikiVoice",
                    "Copy a Hindi script safely to clipboard and open https://kikivoice.ai inside CineCode-AI's built-in Browser for free Voice Cloning / Voice Design.",
                    emptyList(),
                    "script" to prop("STRING", "Optional Hindi dialogue/script text to copy to clipboard first")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeListVoiceClips",
                    "List Shriram's saved cloned voice sample (shriram_cloned_voice_sample.mp3), downloaded KikiVoice clips, and generated Gemini TTS .wav files.",
                    emptyList(),
                    "limit" to prop("INTEGER", "Max audio files to list (default 20)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeAttachVoiceToScene",
                    "Attach an existing .wav or .mp3 voice file (KikiVoice download or Gemini TTS output) onto a scene in edit_plan.json for audio-synced video editing.",
                    listOf("voicePath"),
                    "voicePath" to prop("STRING", "Audio file path to sync into scene"),
                    "sceneIndex" to prop("INTEGER", "1-based scene number (default 1)"),
                    "planPath" to prop("STRING", "Optional edit_plan.json path")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeLocalMemory",
                    "Store, search, list, or delete persistent cross-session facts, or set/reset the user's custom calling name (default: 'Shri Ram Nag Boss'; creator/5-year owner lock on Shri Ram Nag is immutable).",
                    listOf("action"),
                    "action" to prop("STRING", "remember, recall, list, forget, set_user_name, reset_user_name, or get_identity"),
                    "category" to prop("STRING", "IDENTITY, PREFERENCE, PROJECT_RULE, FACT, or CONTENT"),
                    "key" to prop("STRING", "Short unique memory key"),
                    "content" to prop("STRING", "Concise memory text or custom user calling name when action=set_user_name"),
                    "query" to prop("STRING", "Search query when action is recall"),
                    "importance" to prop("INTEGER", "1 to 5 priority (default 3)"),
                    "limit" to prop("INTEGER", "Max rows (default 10)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeSystemBridge",
                    "Open installed apps including Shiv AI (with optional prompt forwarding), draft WhatsApp messages, toggle device settings (Wi-Fi, Bluetooth, Display, Torch, Volume), or read an on-demand redacted foreground screen summary (read_screen; passwords/OTP redacted, zero live streaming).",
                    listOf("action"),
                    "action" to prop("STRING", "open_app, open_shiv_ai, draft_whatsapp, toggle_setting, read_screen (on-demand redacted screen summary), or list_apps"),
                    "target" to prop("STRING", "App name (e.g., Shiv AI), WhatsApp contact/phone, or setting key"),
                    "message" to prop("STRING", "Optional prompt text or WhatsApp message draft"),
                    "settingKey" to prop("STRING", "Setting name: wifi, internet, bluetooth, display, dnd, accessibility, battery, torch, volume"),
                    "enable" to prop("BOOLEAN", "Target ON/OFF state for toggles"),
                    "levelPercent" to prop("INTEGER", "0-100 volume level")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeWorkScheduler",
                    "Manage autonomous WorkManager routines: daily morning @MahaPauranik YouTube script ideas and periodic GitHub Actions build monitor.",
                    listOf("action"),
                    "action" to prop("STRING", "status, enable_morning, run_morning_now, or enable_ci_monitor"),
                    "enable" to prop("BOOLEAN", "True to enable or false to pause periodic schedule")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeOverlayBubble",
                    "Start/stop the low-RAM floating vision bubble (OverlayBubbleService) over other apps or trigger immediate screen scan & fix.",
                    listOf("action"),
                    "action" to prop("STRING", "start, stop, scan_now, or status")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeApiPoolStatus",
                    "Inspect MYRAA backup free API rotation pool health and custom patch rollover version (vX.Y.100 -> vX.Y+1.000).",
                    emptyList()
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeUtilityTool",
                    "Zero-latency native MYRAA utility toolkit (CineCode-AI): loan_emi, compound_interest, convert_length, convert_weight, convert_temperature, generate_password, generate_passphrase, text_stats, change_case, base64_encode, base64_decode, roll_dice, flip_coin, random_dad_joke.",
                    listOf("tool"),
                    "tool" to prop("STRING", "Utility tool name"),
                    "principal" to prop("NUMBER", "Loan or investment principal"),
                    "annualRate" to prop("NUMBER", "Annual interest %"),
                    "months" to prop("INTEGER", "EMI months"),
                    "years" to prop("NUMBER", "Compound interest years"),
                    "value" to prop("NUMBER", "Unit numeric value"),
                    "fromUnit" to prop("STRING", "Source unit (km, mi, kg, lb, C, F, K)"),
                    "toUnit" to prop("STRING", "Target unit"),
                    "length" to prop("INTEGER", "Password length"),
                    "symbols" to prop("BOOLEAN", "Include symbols in password"),
                    "text" to prop("STRING", "Input text for stats/case/base64"),
                    "style" to prop("STRING", "upper, lower, title, or swap"),
                    "sides" to prop("INTEGER", "Dice sides"),
                    "count" to prop("INTEGER", "Dice count")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodePlaybookSkill",
                    "Access MYRAA mobile Hinglish/Hindi playbooks (daily-briefing, whatsapp-pro, call-secretary, photo-share, music-dj, phone-care, study-focus, ai-image-gen) or generate the composite daily_briefing.",
                    listOf("action"),
                    "action" to prop("STRING", "daily_briefing, list, get, or match"),
                    "playbookId" to prop("STRING", "Optional playbook id"),
                    "query" to prop("STRING", "User intent query to match best playbook")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeBookRag",
                    "MYRAA Book RAG (CineCode-AI): ingest PDF/Markdown/Text books/notes into local SQLite chunks with page numbers (`[Book, Page N]`) and search answers cleanly.",
                    listOf("action"),
                    "action" to prop("STRING", "query, ingest_file, ingest_text, list_books, or delete_book"),
                    "bookName" to prop("STRING", "Book or document title"),
                    "filePath" to prop("STRING", "Local path to .pdf, .txt, or .md file"),
                    "text" to prop("STRING", "Raw text content when action is ingest_text"),
                    "query" to prop("STRING", "Search question when action is query"),
                    "limit" to prop("INTEGER", "Top retrieved page-cited chunks (default 5)")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeMotionAutoEdit",
                    "CineCode Motion Studio: automatically plan & render clean-frame 9:16 Shorts (1080x1920), Talking-Head reels, Desi Horror 2D Kahani videos, or 16:9 Long Videos (1920x1080), read bundled skills (desi-horror-kahani-video/SKILL.md, arushi-voice-assistant/SKILL.md, talking-head-motion-graphics/SKILL.md), or export kits.",
                    listOf("action"),
                    "action" to prop("STRING", "auto_edit, render_horror_story, export_horror_kit, list_presets, list_skills, get_skill, export_react_template, or export_talking_head"),
                    "topic" to prop("STRING", "Video title or topic"),
                    "sourcesCsv" to prop("STRING", "Comma-separated video paths (auto-scans recent videos if empty)"),
                    "preset" to prop("STRING", "desi_horror, talking_head, kinetic_shorts, pauranik_story, documentary_long, or tech_demo"),
                    "format" to prop("STRING", "9:16 (Shorts) or 16:9 (Long Video)"),
                    "voiceoverPath" to prop("STRING", "Optional .wav/.mp3 path (defaults to Shriram cloned sample if present)"),
                    "bgmPath" to prop("STRING", "Optional background music file path"),
                    "autoRender" to prop("BOOLEAN", "True to immediately render MP4 (default true)"),
                    "draft" to prop("BOOLEAN", "True for quick draft preview render"),
                    "skillName" to prop("STRING", "Skill markdown path inside cinecode_motion_skills (e.g. desi-horror-kahani-video/SKILL.md, arushi-voice-assistant/SKILL.md, talking-head-motion-graphics/SKILL.md)"),
                    "outputDir" to prop("STRING", "Optional output directory when exporting horror/talking-head/React kit")
                )
            )
            decls.put(
                toolSchema(
                    "cinecodeKineticTextRender",
                    "CineCode Kinetic Text Studio (108 Open-Source Fonts + AI Depth Layering 'आगे-पीछे'): render Klickpin/Reel-style animated mixed fonts (Bold/Italic/Script/Hindi Devanagari), glowing underline sweeps, animated counters, and behind-subject text synced to spoken voiceover.",
                    listOf("action"),
                    "action" to prop("STRING", "render_kinetic, download_fonts, list_fonts, list_presets, or transcribe_align"),
                    "videoPath" to prop("STRING", "Input video path (auto-picks latest video if empty)"),
                    "script" to prop("STRING", "Optional spoken script with optional [behind:WORD], [count:240->550], *italic* tags; auto-transcribed via Gemini STT if empty"),
                    "topic" to prop("STRING", "Video topic/title embedded into output filename, Downloads/CineCode-AI, and MP4 metadata title"),
                    "preset" to prop("STRING", "klickpin_viral_mix, behind_subject_giant, counter_pop, neon_underline_sweep, hindi_karaoke_shorts, or custom"),
                    "depthMode" to prop("STRING", "behind_and_front (AI person cutout + behind & front text) or foreground_only"),
                    "motion" to prop("STRING", "spring_pop, slide_up_blur, scale_zoom, karaoke_sweep, beat_bounce, or fade_smooth"),
                    "primaryFont" to prop("STRING", "Primary Google Font from 108 catalog (e.g. Montserrat, Noto Sans Devanagari)"),
                    "accentFont" to prop("STRING", "Accent/Italic font (e.g. Playfair Display, Rozha One)"),
                    "behindFont" to prop("STRING", "Behind-subject giant font (e.g. Anton, Anek Devanagari)"),
                    "fontSize" to prop("INTEGER", "Base font size in px (default 62)"),
                    "edgeWidth" to prop("NUMBER", "Outline/edge thickness (0..12)"),
                    "textColorHex" to prop("STRING", "Hex text color (e.g. #FFFFFF)"),
                    "accentColorHex" to prop("STRING", "Hex highlight/glow color (e.g. #F5C451)"),
                    "behindWord" to prop("STRING", "Optional hero word placed behind speaker (e.g. RAISED)"),
                    "counterFrom" to prop("INTEGER", "Optional start counter value behind speaker"),
                    "counterTo" to prop("INTEGER", "Optional end counter value behind speaker"),
                    "voiceoverPath" to prop("STRING", "Optional voiceover audio path"),
                    "format" to prop("STRING", "9:16, 16:9, or 1:1"),
                    "draft" to prop("BOOLEAN", "True for fast draft preview"),
                    "categoryFilter" to prop("STRING", "Optional font category: display_bold, serif_italic, script_hand, modern_sans, hindi_devanagari")
                )
            )
            return decls
        }

        suspend fun executeCineCodeTool(context: Context, fnName: String, fnArgs: JSONObject): JSONObject {
            MyraaAgentMonitor.ensureStarted(context)
            return when (fnName) {
                "cinecodeGetAgentStatus" -> MyraaAgentMonitor.toStatusJson()
                "cinecodeReadChatMessages" -> MyraaAgentMonitor.readChatMessagesJson(
                    chatId = fnArgs.optString("chatId", "").takeIf { it.isNotBlank() },
                    limit = fnArgs.optInt("limit", 6)
                )
                "cinecodeAnswerQuestion" -> MyraaAgentMonitor.answerPendingQuestion(
                    chatId = fnArgs.optString("chatId", "").takeIf { it.isNotBlank() },
                    answer = fnArgs.optString("answer", ""),
                    skip = fnArgs.optBoolean("skip", false)
                )
                "cinecodeReadFile" -> MyraaDevTools.readFileJson(
                    path = fnArgs.optString("path", "").takeIf { it.isNotBlank() },
                    startLine = fnArgs.optInt("startLine", 1),
                    lineCount = fnArgs.optInt("lineCount", 120)
                )
                "cinecodeGitDiff" -> MyraaDevTools.gitStatusDiffJson(
                    filePath = fnArgs.optString("filePath", "").takeIf { it.isNotBlank() },
                    staged = fnArgs.optBoolean("staged", false)
                )
                "cinecodeReadTerminalOutput" -> MyraaDevTools.readTerminalJson(
                    sessionId = fnArgs.optString("sessionId", "").takeIf { it.isNotBlank() },
                    lines = fnArgs.optInt("lines", 80)
                )
                "cinecodeRunTermuxCommand" -> MyraaDevTools.runTermuxCommandJson(
                    command = fnArgs.optString("command", ""),
                    cwd = fnArgs.optString("cwd", "").takeIf { it.isNotBlank() },
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeCheckBuildStatus" -> MyraaDevTools.checkBuildStatusJson(
                    repo = fnArgs.optString("repo", "").takeIf { it.isNotBlank() },
                    runId = fnArgs.optLong("runId", 0L).takeIf { it > 0L }
                )
                "cinecodeListChats" -> MyraaAgentMonitor.listChatsJson(
                    query = fnArgs.optString("query", "").takeIf { it.isNotBlank() },
                    limit = fnArgs.optInt("limit", 12)
                )
                "cinecodeGetProjectMemory" -> MyraaAgentMonitor.getProjectMemoryJson(
                    query = fnArgs.optString("query", "")
                )
                "cinecodeSaveProjectMemory" -> MyraaAgentMonitor.saveProjectMemoryJson(
                    title = fnArgs.optString("title", "project-note"),
                    content = fnArgs.optString("content", ""),
                    scope = fnArgs.optString("scope", "project"),
                    always = fnArgs.optBoolean("always", false)
                )
                "cinecodeStartAgentTask" -> MyraaAgentMonitor.startTask(
                    agentName = fnArgs.optString("agent", "AGY"),
                    goal = fnArgs.optString("goal", ""),
                    title = fnArgs.optString("title", "").takeIf { it.isNotBlank() },
                    newChat = fnArgs.optBoolean("newChat", false)
                )
                "cinecodeSendToTask" -> MyraaAgentMonitor.replyToTask(
                    taskId = fnArgs.optString("taskId", ""),
                    message = fnArgs.optString("message", ""),
                    interrupt = fnArgs.optBoolean("interrupt", false)
                )
                "cinecodeResolveApproval" -> MyraaAgentMonitor.resolveApproval(
                    chatId = fnArgs.optString("chatId", "").takeIf { it.isNotBlank() },
                    allow = fnArgs.optBoolean("allow", false),
                    reason = fnArgs.optString("reason", "").takeIf { it.isNotBlank() }
                )
                "cinecodeStopTask" -> MyraaAgentMonitor.stopTask(fnArgs.optString("taskId", ""))
                "cinecodeOpenAppScreen" -> {
                    val chatId = fnArgs.optString("chatId", "")
                    if (chatId.isNotBlank()) MyraaAgentMonitor.openChat(chatId)
                    else MyraaAgentMonitor.openScreen(fnArgs.optString("screen", "CHAT"))
                }
                "cinecodeInspectScreen" -> MyraaDevTools.inspectScreenJson(
                    filter = fnArgs.optString("filter", "").takeIf { it.isNotBlank() },
                    maxElements = fnArgs.optInt("maxElements", 80)
                )
                "cinecodeControlPhoneUi" -> MyraaDevTools.controlPhoneUiJson(
                    action = fnArgs.optString("action", ""),
                    elementId = fnArgs.optString("elementId", "").takeIf { it.isNotBlank() },
                    x = if (fnArgs.has("x")) fnArgs.optInt("x") else null,
                    y = if (fnArgs.has("y")) fnArgs.optInt("y") else null,
                    text = fnArgs.optString("text", "").takeIf { fnArgs.has("text") },
                    direction = fnArgs.optString("direction", "").takeIf { it.isNotBlank() },
                    appName = fnArgs.optString("appName", "").takeIf { it.isNotBlank() },
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeWriteFile" -> MyraaDevTools.writeFileJson(
                    path = fnArgs.optString("path", "").takeIf { it.isNotBlank() },
                    content = if (fnArgs.has("content")) fnArgs.optString("content") else null,
                    startLine = fnArgs.optInt("startLine", 0).takeIf { it > 0 },
                    endLine = fnArgs.optInt("endLine", 0).takeIf { it > 0 },
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeGitCommitPush" -> MyraaDevTools.gitCommitPushJson(
                    commitMessage = fnArgs.optString("commitMessage", ""),
                    push = fnArgs.optBoolean("push", true),
                    files = fnArgs.optString("files", "").takeIf { it.isNotBlank() },
                    branch = fnArgs.optString("branch", "").takeIf { it.isNotBlank() },
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeListVideos" -> MyraaVideoTools.listVideosJson(
                    dir = fnArgs.optString("dir", "").takeIf { it.isNotBlank() },
                    limit = fnArgs.optInt("limit", 20)
                )
                "cinecodeInspectVideo" -> MyraaVideoTools.inspectVideoJson(
                    videoPath = fnArgs.optString("videoPath", "")
                )
                "cinecodeBuildVideoEditPlan" -> {
                    val rawSources = fnArgs.optString("sources", "")
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val rawOrder = fnArgs.optString("order", "")
                        .split(',')
                        .mapNotNull { it.trim().toIntOrNull() }
                        .takeIf { it.isNotEmpty() }
                    MyraaVideoTools.buildVideoEditPlanJson(
                        sources = rawSources,
                        planPath = fnArgs.optString("planPath", "").takeIf { it.isNotBlank() },
                        format = fnArgs.optString("format", "").takeIf { it.isNotBlank() },
                        title = fnArgs.optString("title", "").takeIf { it.isNotBlank() },
                        goal = fnArgs.optString("goal", "").takeIf { it.isNotBlank() },
                        trimSilence = fnArgs.optBoolean("trimSilence", true),
                        cropMode = fnArgs.optString("cropMode", "").takeIf { it.isNotBlank() },
                        bgmPath = fnArgs.optString("bgmPath", "").takeIf { it.isNotBlank() },
                        action = fnArgs.optString("action", "").takeIf { it.isNotBlank() },
                        sceneIndex = fnArgs.optInt("sceneIndex", 0).takeIf { it > 0 },
                        trimStart = if (fnArgs.has("trimStart")) fnArgs.optDouble("trimStart") else null,
                        trimEnd = if (fnArgs.has("trimEnd")) fnArgs.optDouble("trimEnd") else null,
                        speed = if (fnArgs.has("speed")) fnArgs.optDouble("speed") else null,
                        zoom = if (fnArgs.has("zoom")) fnArgs.optDouble("zoom") else null,
                        muteOriginal = if (fnArgs.has("muteOriginal")) fnArgs.optBoolean("muteOriginal") else null,
                        voiceoverPath = fnArgs.optString("voiceoverPath", "").takeIf { it.isNotBlank() },
                        appendSource = fnArgs.optString("appendSource", "").takeIf { it.isNotBlank() },
                        order = rawOrder
                    )
                }
                "cinecodeRenderVideo" -> MyraaVideoTools.renderVideoJson(
                    planPath = fnArgs.optString("planPath", "").takeIf { it.isNotBlank() },
                    videoPath = fnArgs.optString("videoPath", "").takeIf { it.isNotBlank() },
                    outputPath = fnArgs.optString("outputPath", "").takeIf { it.isNotBlank() },
                    format = fnArgs.optString("format", "").takeIf { it.isNotBlank() },
                    draft = fnArgs.optBoolean("draft", false),
                    topic = fnArgs.optString("topic", "").takeIf { it.isNotBlank() }
                )
                "cinecodePreviewVideo" -> MyraaVideoTools.previewVideoJson(
                    path = fnArgs.optString("path", "").takeIf { it.isNotBlank() },
                    title = fnArgs.optString("title", "").takeIf { it.isNotBlank() }
                )
                "cinecodeSeeScreen" -> MyraaSuperTools.seeScreenJson(
                    question = fnArgs.optString("question", "").takeIf { it.isNotBlank() },
                    maxWidth = fnArgs.optInt("maxWidth", 960),
                    quality = fnArgs.optInt("quality", 72)
                )
                "cinecodeWebSearch" -> MyraaSuperTools.webSearchJson(
                    query = fnArgs.optString("query", ""),
                    maxResults = fnArgs.optInt("maxResults", 5)
                )
                "cinecodeReadWebpage" -> MyraaSuperTools.readWebpageJson(
                    url = fnArgs.optString("url", ""),
                    maxLength = fnArgs.optInt("maxLength", 3500)
                )
                "cinecodeManageNotes" -> MyraaSuperTools.manageNotesJson(
                    action = fnArgs.optString("action", "list"),
                    kind = fnArgs.optString("kind", "note"),
                    title = fnArgs.optString("title", ""),
                    text = fnArgs.optString("text", ""),
                    itemsCsv = fnArgs.optString("items", "").takeIf { it.isNotBlank() },
                    noteId = fnArgs.optString("noteId", "").takeIf { it.isNotBlank() },
                    pinned = fnArgs.optBoolean("pinned", false),
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeManageCheckpoints" -> MyraaSuperTools.manageCheckpointsJson(
                    action = fnArgs.optString("action", "list"),
                    checkpointId = fnArgs.optString("checkpointId", "").takeIf { it.isNotBlank() },
                    filePath = fnArgs.optString("filePath", "").takeIf { it.isNotBlank() },
                    limit = fnArgs.optInt("limit", 10),
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeManageRunPanel" -> MyraaSuperTools.manageRunPanelJson(
                    action = fnArgs.optString("action", "list"),
                    runId = fnArgs.optString("runId", "").takeIf { it.isNotBlank() },
                    configName = fnArgs.optString("configName", "").takeIf { it.isNotBlank() },
                    command = fnArgs.optString("command", "").takeIf { it.isNotBlank() },
                    maxLines = fnArgs.optInt("maxLines", 60),
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeReverseEngineerVideo" -> MyraaVideoTools.reverseEngineerVideoJson(
                    videoPath = fnArgs.optString("videoPath", "").takeIf { it.isNotBlank() },
                    outDir = fnArgs.optString("outDir", "").takeIf { it.isNotBlank() },
                    format = fnArgs.optString("format", "").takeIf { it.isNotBlank() }
                )
                "cinecodePrepareVoiceScript" -> MyraaVideoTools.prepareVoiceoverScriptJson(
                    topic = fnArgs.optString("topic", ""),
                    durationSec = fnArgs.optInt("durationSec", 45),
                    format = fnArgs.optString("format", "").takeIf { it.isNotBlank() },
                    saveToNotes = fnArgs.optBoolean("saveToNotes", true)
                )
                "cinecodeRunRoutine" -> MyraaSuperTools.runSmartRoutineJson(
                    routine = fnArgs.optString("routine", "morning_briefing")
                )
                "cinecodeDeviceDiagnostics" -> MyraaSuperTools.deviceDiagnosticsJson(
                    action = fnArgs.optString("action", "status"),
                    command = fnArgs.optString("command", "").takeIf { it.isNotBlank() },
                    packageFilter = fnArgs.optString("packageFilter", "").takeIf { it.isNotBlank() },
                    lines = fnArgs.optInt("lines", 50),
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeMediaControl" -> MyraaSuperTools.mediaControlJson(
                    action = fnArgs.optString("action", "status"),
                    positionSec = if (fnArgs.has("positionSec")) fnArgs.optLong("positionSec") else null
                )
                "cinecodePcSshControl" -> MyraaSuperTools.pcAndSshControlJson(
                    action = fnArgs.optString("action", "status"),
                    pcId = fnArgs.optString("pcId", "").takeIf { it.isNotBlank() },
                    command = fnArgs.optString("command", "").takeIf { it.isNotBlank() },
                    host = fnArgs.optString("host", "").takeIf { it.isNotBlank() },
                    port = fnArgs.optInt("port", 22),
                    user = fnArgs.optString("user", "").takeIf { it.isNotBlank() },
                    password = fnArgs.optString("password", "").takeIf { it.isNotBlank() },
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeCheckActionSafety" -> MyraaSuperTools.checkActionSafetyJson(
                    action = fnArgs.optString("action", "click"),
                    targetLabel = fnArgs.optString("targetLabel", "").takeIf { it.isNotBlank() },
                    textOrCommand = fnArgs.optString("textOrCommand", "").takeIf { it.isNotBlank() },
                    declaredEffect = fnArgs.optString("declaredEffect", "").takeIf { it.isNotBlank() },
                    confirmed = fnArgs.optBoolean("confirmed", false)
                )
                "cinecodeGenerateCharacterVoice" -> MyraaVoiceStudio.generateCharacterVoiceJson(
                    text = fnArgs.optString("text", ""),
                    role = fnArgs.optString("role", "").takeIf { it.isNotBlank() },
                    speakersJson = fnArgs.optString("speakersJson", "").takeIf { it.isNotBlank() },
                    styleNote = fnArgs.optString("styleNote", "").takeIf { it.isNotBlank() },
                    attachToScene = fnArgs.optInt("attachToScene", 0).takeIf { it > 0 },
                    planPath = fnArgs.optString("planPath", "").takeIf { it.isNotBlank() }
                )
                "cinecodeTranscribeAudio" -> MyraaVoiceStudio.transcribeAudioJson(
                    audioPath = fnArgs.optString("audioPath", ""),
                    languageHint = fnArgs.optString("languageHint", "Hindi")
                )
                "cinecodeOpenKikiVoice" -> MyraaVoiceStudio.openKikiVoiceInBrowserJson(
                    scriptToCopy = fnArgs.optString("script", "").takeIf { it.isNotBlank() }
                )
                "cinecodeListVoiceClips" -> MyraaVoiceStudio.scanUserVoiceClipsJson(
                    limit = fnArgs.optInt("limit", 20)
                )
                "cinecodeAttachVoiceToScene" -> MyraaVideoTools.buildVideoEditPlanJson(
                    sources = emptyList(),
                    planPath = fnArgs.optString("planPath", "").takeIf { it.isNotBlank() },
                    action = "update_scene",
                    sceneIndex = fnArgs.optInt("sceneIndex", 1).coerceAtLeast(1),
                    voiceoverPath = fnArgs.optString("voicePath", "")
                )
                "cinecodeLocalMemory" -> MyraaMemoryStore.handleToolActionJson(
                    context = context,
                    action = fnArgs.optString("action", "list"),
                    category = fnArgs.optString("category", MyraaMemoryStore.CAT_FACT),
                    key = fnArgs.optString("key", ""),
                    content = fnArgs.optString("content", ""),
                    query = fnArgs.optString("query", ""),
                    importance = fnArgs.optInt("importance", 3),
                    limit = fnArgs.optInt("limit", 10)
                )
                "cinecodeSystemBridge" -> MyraaSystemBridge.handleToolJson(
                    context = context,
                    action = fnArgs.optString("action", "open_app"),
                    target = fnArgs.optString("target", ""),
                    message = fnArgs.optString("message", ""),
                    settingKey = fnArgs.optString("settingKey", ""),
                    enable = if (fnArgs.has("enable")) fnArgs.optBoolean("enable") else null,
                    levelPercent = if (fnArgs.has("levelPercent")) fnArgs.optInt("levelPercent") else null
                )
                "cinecodeWorkScheduler" -> MyraaWorkScheduler.handleToolJson(
                    context = context,
                    action = fnArgs.optString("action", "status"),
                    enable = if (fnArgs.has("enable")) fnArgs.optBoolean("enable") else null
                )
                "cinecodeOverlayBubble" -> {
                    val act = fnArgs.optString("action", "status").trim().lowercase(Locale.ROOT)
                    when (act) {
                        "start", "enable", "on" -> {
                            val ok = OverlayBubbleService.start(context, scanImmediately = false)
                            JSONObject().put("ok", ok).put("running", OverlayBubbleService.isRunning.value)
                                .put("message", if (ok) "फ़्लोटिंग विज़न बबल चालू हो गया।" else "कृपया Display over other apps अनुमति दें।")
                        }
                        "scan_now", "scan" -> {
                            val ok = OverlayBubbleService.start(context, scanImmediately = true)
                            JSONObject().put("ok", ok).put("scanning", ok)
                        }
                        "stop", "disable", "off" -> {
                            OverlayBubbleService.stop(context)
                            JSONObject().put("ok", true).put("running", false)
                        }
                        else -> JSONObject().put("ok", true)
                            .put("enabledPref", OverlayBubbleService.isEnabledPref(context))
                            .put("running", OverlayBubbleService.isRunning.value)
                    }
                }
                "cinecodeApiPoolStatus" -> JSONObject()
                    .put("ok", true)
                    .put("activeProvider", MyraaApiFallbackManager.activeProviderLabel.value)
                    .put("myraaCustomVersion", MyraaVersioning.getCurrentVersion(context))
                    .put("slots", MyraaApiFallbackManager.listPoolSlotsMasked(context))
                "cinecodeUtilityTool" -> MyraaUtilityTools.executeJson(
                    tool = fnArgs.optString("tool", ""),
                    args = fnArgs
                )
                "cinecodePlaybookSkill" -> MyraaMobilePlaybooks.handleToolJson(
                    context = context,
                    action = fnArgs.optString("action", "list"),
                    playbookId = fnArgs.optString("playbookId", ""),
                    query = fnArgs.optString("query", "")
                )
                "cinecodeBookRag" -> MyraaBookRagStore.handleToolJson(
                    context = context,
                    action = fnArgs.optString("action", "list_books"),
                    bookName = fnArgs.optString("bookName", ""),
                    filePath = fnArgs.optString("filePath", ""),
                    text = fnArgs.optString("text", ""),
                    query = fnArgs.optString("query", ""),
                    limit = fnArgs.optInt("limit", 5)
                )
                "cinecodeMotionAutoEdit" -> MyraaMotionAutoEditor.handleToolJson(
                    context = context,
                    action = fnArgs.optString("action", "auto_edit"),
                    topic = fnArgs.optString("topic", ""),
                    sourcesCsv = fnArgs.optString("sourcesCsv", ""),
                    preset = fnArgs.optString("preset", "kinetic_shorts"),
                    format = fnArgs.optString("format", "").takeIf { it.isNotBlank() },
                    voiceoverPath = fnArgs.optString("voiceoverPath", "").takeIf { it.isNotBlank() },
                    bgmPath = fnArgs.optString("bgmPath", "").takeIf { it.isNotBlank() },
                    autoRender = fnArgs.optBoolean("autoRender", true),
                    draft = fnArgs.optBoolean("draft", false),
                    skillName = fnArgs.optString("skillName", ""),
                    outputDir = fnArgs.optString("outputDir", "")
                )
                "cinecodeKineticTextRender" -> MyraaKineticTextStudio.handleToolJson(
                    context = context,
                    action = fnArgs.optString("action", "render_kinetic"),
                    videoPath = fnArgs.optString("videoPath", "").takeIf { it.isNotBlank() },
                    script = fnArgs.optString("script", ""),
                    topic = fnArgs.optString("topic", ""),
                    preset = fnArgs.optString("preset", CineCodeKineticTextEngine.KineticStylePreset.KLICKPIN_VIRAL_MIX.id),
                    depthMode = fnArgs.optString("depthMode", CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT.id),
                    motion = fnArgs.optString("motion", CineCodeKineticTextEngine.KineticMotionType.SPRING_POP.id),
                    primaryFont = fnArgs.optString("primaryFont", ""),
                    accentFont = fnArgs.optString("accentFont", ""),
                    behindFont = fnArgs.optString("behindFont", ""),
                    fontSize = fnArgs.optInt("fontSize", 62),
                    edgeWidth = fnArgs.optDouble("edgeWidth", 3.5).toFloat(),
                    textColorHex = fnArgs.optString("textColorHex", ""),
                    accentColorHex = fnArgs.optString("accentColorHex", ""),
                    behindWord = fnArgs.optString("behindWord", ""),
                    counterFrom = if (fnArgs.has("counterFrom")) fnArgs.optLong("counterFrom") else null,
                    counterTo = if (fnArgs.has("counterTo")) fnArgs.optLong("counterTo") else null,
                    voiceoverPath = fnArgs.optString("voiceoverPath", "").takeIf { it.isNotBlank() },
                    format = fnArgs.optString("format", "").takeIf { it.isNotBlank() },
                    draft = fnArgs.optBoolean("draft", false),
                    categoryFilter = fnArgs.optString("categoryFilter", "").takeIf { it.isNotBlank() }
                )
                else -> JSONObject().put("ok", false).put("error", "Unknown tool $fnName")
            }
        }

        private fun getOrCreateKeystoreKey(): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!store.containsAlias(KEY_ALIAS)) {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                gen.init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                return gen.generateKey()
            }
            return store.getKey(KEY_ALIAS, null) as SecretKey
        }

        private fun decryptEncodedValue(encoded: String): String {
            val joined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = joined[0].toInt() and 0xFF
            val iv = joined.copyOfRange(1, ivLen + 1)
            val encrypted = joined.copyOfRange(ivLen + 1, joined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreKey(), GCMParameterSpec(128, iv))
            return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        }

        fun readSavedGeminiKey(context: Context): String = runCatching {
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val enc = sp.getString(PREF_ENCRYPTED_KEY, "").orEmpty()
            if (enc.isEmpty()) "" else decryptEncodedValue(enc)
        }.getOrDefault("")
    }

    private data class PendingConfirmation(
        val action: String,
        val fingerprint: String,
        val expiresAt: Long
    )

    private data class AppEntry(val label: String, val packageName: String)
    private data class ContactEntry(val name: String, val phone: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder().pingInterval(15, TimeUnit.SECONDS).build()
    private val confirmations = ConcurrentHashMap<String, PendingConfirmation>()

    private var webViewRef = WeakReference<WebView?>(null)
    @Volatile private var geminiSocket: WebSocket? = null
    @Volatile private var geminiReady = false
    @Volatile private var userStoppedGemini = true
    @Volatile private var resumeHandle: String? = null
    @Volatile private var lastSetupApiKey: String = ""
    @Volatile private var lastSetupEnrichedPrompt: String = ""
    @Volatile private var lastSetupTools: JSONArray = JSONArray()
    @Volatile private var reconnectAttempt = 0
    @Volatile private var lastCloseCode = 0
    @Volatile private var lastSocketSendMs = 0L
    private var reconnectRunnable: Runnable? = null
    private var keepAliveRunnable: Runnable? = null
    private val recentTranscripts = ArrayDeque<String>()
    private var geminiSetupTimeout: Runnable? = null
    private var liveEventJob: kotlinx.coroutines.Job? = null
    // 50ms of silent 16kHz PCM16 mono (~1.6KB) sent only when idle >=25s to stop Error 1005 drops.
    private val silentKeepAliveB64 by lazy {
        Base64.encodeToString(ByteArray(1_600), Base64.NO_WRAP)
    }

    init {
        startLiveEventRelay()
    }

    private fun startLiveEventRelay() {
        liveEventJob?.cancel()
        liveEventJob = scope.launch {
            MyraaAgentMonitor.liveEvents.collect { ev ->
                if (!MyraaAgentMonitor.shouldRelayLiveEvent(ev.kind)) return@collect
                val ws = geminiSocket
                if (ws != null && geminiReady) {
                    val shouldSpeakNow = MyraaAgentMonitor.shouldAutoSpeakEvent(ev.kind)
                    val turn = JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", ev.liveContextNote)))
                    val payload = JSONObject().put(
                        "clientContent",
                        JSONObject()
                            .put("turns", JSONArray().put(turn))
                            .put("turnComplete", shouldSpeakNow)
                    )
                    if (runCatching { ws.send(payload.toString()) }.getOrDefault(false)) {
                        lastSocketSendMs = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    fun attachWebView(webView: WebView?) {
        webViewRef = WeakReference(webView)
    }

    fun destroy() {
        liveEventJob?.cancel()
        liveEventJob = null
        stopGeminiInternal()
        confirmations.clear()
        webViewRef.clear()
    }

    @JavascriptInterface
    fun invoke(callId: String, _pluginName: String, methodName: String, argsJson: String) {
        val args = runCatching { JSONObject(argsJson) }.getOrDefault(JSONObject())
        when (methodName) {
            "getApiStatus" -> resolveOk(callId, apiStatus())
            "testAndSaveGeminiKey" -> handleTestAndSaveGeminiKey(callId, args)
            "completeApiSetup" -> handleCompleteApiSetup(callId)
            "deleteGeminiKey" -> handleDeleteGeminiKey(callId, args)
            "openOfficialApiPage" -> {
                startActivitySafe(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey")))
                resolveOk(callId, JSONObject())
            }
            "readClipboard" -> resolveOk(callId, readClipboardJson())
            "requestMicrophonePermission" -> handleMicPermission(callId)
            "startGemini" -> handleStartGemini(callId, args)
            "sendGeminiAudio" -> {
                sendRealtime("audio/pcm;rate=16000", args.optString("base64", ""))
                resolveOk(callId, JSONObject())
            }
            "sendGeminiVideo" -> {
                sendRealtime("image/jpeg", args.optString("base64", ""))
                resolveOk(callId, JSONObject())
            }
            "sendGeminiText" -> handleSendGeminiText(callId, args)
            "sendToolResponse" -> handleSendToolResponse(callId, args)
            "stopGemini" -> {
                stopGeminiInternal()
                resolveOk(callId, JSONObject())
            }
            "consolidateMemories" -> handleConsolidateMemories(callId, args)
            "listLaunchableApps" -> resolveOk(callId, listAppsJson())
            "resolveContacts" -> handleResolveContacts(callId, args)
            "createConfirmation" -> handleCreateConfirmation(callId, args)
            "executeAction" -> handleExecuteAction(callId, args)
            "startBackgroundMode" -> handleStartBackgroundMode(callId, args)
            "stopBackgroundMode" -> {
                MyraaAgentMonitor.setBackgroundConfig(context, backgroundEnabled = false, floatingEnabled = false)
                MyraaBackgroundService.stop(context)
                resolveOk(callId, actionResult(true, "MYRAA background voice mode stopped."))
            }
            else -> resolveErr(callId, "Method $methodName is not supported.")
        }
    }

    // ------------------------------------------------------------------ Gemini REST & Live WS

    private fun handleTestAndSaveGeminiKey(callId: String, args: JSONObject) {
        val candidate = args.optString("apiKey", "").trim()
        if (candidate.isEmpty()) {
            resolveErr(callId, "Enter a Gemini API key first.")
            return
        }
        scope.launch {
            try {
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000&key=${Uri.encode(candidate)}")
                    .get()
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val result = apiStatus().put("ok", false).put("message", googleApiError(response, candidate))
                        resolveOk(callId, result)
                        return@launch
                    }
                }
                val encrypted = encryptWithRecovery(candidate)
                prefs().edit()
                    .putString(PREF_ENCRYPTED_KEY, encrypted)
                    .putBoolean(PREF_VALIDATED, true)
                    .apply()
                resolveOk(callId, apiStatus().put("ok", true).put("message", "API connected successfully."))
            } catch (e: Exception) {
                resolveOk(
                    callId,
                    apiStatus().put("ok", false).put("message", "Gemini connection failed (${e.javaClass.simpleName}).")
                )
            }
        }
    }

    private fun handleCompleteApiSetup(callId: String) {
        val status = apiStatus()
        if (!status.optBoolean("configured") || !status.optBoolean("validated")) {
            resolveErr(callId, "A tested Gemini key is required.")
            return
        }
        prefs().edit().putBoolean(PREF_SETUP, true).apply()
        resolveOk(callId, JSONObject().put("ok", true))
    }

    private fun handleDeleteGeminiKey(callId: String, args: JSONObject) {
        if (!args.optBoolean("confirmed", false)) {
            resolveErr(callId, "Confirmation is required.")
            return
        }
        stopGeminiInternal()
        prefs().edit()
            .remove(PREF_ENCRYPTED_KEY)
            .putBoolean(PREF_VALIDATED, false)
            .putBoolean(PREF_SETUP, false)
            .apply()
        resolveOk(callId, JSONObject().put("ok", true))
    }

    private fun handleStartGemini(callId: String, args: JSONObject) {
        val basePrompt = args.optString("systemInstruction", "")
        if (basePrompt.isBlank()) {
            resolveErr(callId, "MYRAA system instruction is missing.")
            return
        }
        val primaryKey = runCatching { decryptSavedKey() }.getOrElse { "" }
        val apiKey = MyraaApiFallbackManager.resolveHealthyGeminiKey(context).ifBlank { primaryKey }
        if (apiKey.isEmpty()) {
            resolveErr(callId, "No Gemini API key is configured. Open API Setup.")
            return
        }
        val baseTools = args.optJSONArray("tools") ?: JSONArray()
        val mergedTools = mergeCineCodeTools(baseTools)
        val cleanBasePrompt = MyraaMemoryStore.scrubForbiddenTechReferences(basePrompt)
        val activeBoss = MyraaMemoryStore.getActiveBossName(context)
        val sqliteMem = MyraaMemoryStore.buildLightweightPromptContext(context, cleanBasePrompt)
        val bossLockLine = "ACTIVE BOSS / USER CALLING NAME RIGHT NOW: Always greet and address the current user strictly as \"$activeBoss\"."
        val enrichedPrompt = CREATOR_LOCK_INSTRUCTION + "\n" + bossLockLine + "\n\n" + CHAT_ROUTING_INSTRUCTION + "\n\n" +
            SKILL_AND_ARUSHI_INSTRUCTION + "\n\n" + cleanBasePrompt +
            (if (sqliteMem.isNotBlank()) "\n$sqliteMem\n" else "\n") +
            MyraaAgentMonitor.buildGeminiContextText() + "\n" + SKILL_AND_ARUSHI_INSTRUCTION + "\n" + CHAT_ROUTING_INSTRUCTION + "\n" + bossLockLine + "\n" + CREATOR_LOCK_INSTRUCTION

        stopGeminiInternal()
        userStoppedGemini = false
        resumeHandle = null
        reconnectAttempt = 0
        lastSetupApiKey = apiKey
        lastSetupEnrichedPrompt = enrichedPrompt
        lastSetupTools = mergedTools
        activeBridgeRef = WeakReference(this)
        connectGeminiSocket(apiKey, enrichedPrompt, mergedTools, handleToResume = null, isReconnect = false, resolveCallId = callId)
    }

    private fun connectGeminiSocket(
        apiKey: String,
        enrichedPrompt: String,
        mergedTools: JSONArray,
        handleToResume: String?,
        isReconnect: Boolean,
        resolveCallId: String? = null
    ) {
        emitStatus(if (isReconnect) "reconnecting" else "connecting_gemini")
        try {
            val generation = JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put(
                    "speechConfig",
                    JSONObject().put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", MyraaAgentMonitor.voiceOption.value.apiName)
                        )
                    )
                )
            val resumptionObj = JSONObject().apply {
                if (!handleToResume.isNullOrBlank()) put("handle", handleToResume)
            }
            val setup = JSONObject()
                .put("model", LIVE_MODEL)
                .put("generationConfig", generation)
                .put("inputAudioTranscription", JSONObject())
                .put("outputAudioTranscription", JSONObject())
                // Prevent ~1-minute session drops via sliding-window compression & server session resumption
                .put("contextWindowCompression", JSONObject().put("slidingWindow", JSONObject()))
                .put("sessionResumption", resumptionObj)
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", enrichedPrompt)))
                )
                .put("tools", mergedTools)

            val setupMessage = JSONObject().put("setup", setup).toString()
            val req = Request.Builder()
                .url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${Uri.encode(apiKey)}")
                .build()

            val oldSocket = geminiSocket
            val newSocket = http.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (geminiSocket !== webSocket) return
                    webSocket.send(setupMessage)
                    lastSocketSendMs = System.currentTimeMillis()
                    cancelSetupTimeout()
                    geminiSetupTimeout = Runnable {
                        if (geminiSocket === webSocket && !geminiReady) {
                            geminiSocket = null
                            webSocket.cancel()
                            if (!userStoppedGemini && scheduleGeminiReconnect("setup timeout", closeCode = 1005)) {
                                return@Runnable
                            }
                            emitError("Gemini Live setup timed out. Check the network and tap ON again.", "TIMEOUT")
                        }
                    }.also { mainHandler.postDelayed(it, 15_000L) }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (geminiSocket !== webSocket) return
                    handleGeminiMessage(webSocket, text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (geminiSocket !== webSocket) return
                    handleGeminiMessage(webSocket, bytes.utf8())
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (geminiSocket !== webSocket) return
                    cancelSetupTimeout()
                    stopKeepAliveLoop()
                    geminiReady = false
                    MyraaAgentMonitor.isGeminiLiveConnected = false
                    geminiSocket = null
                    lastCloseCode = code
                    if (userStoppedGemini || code == MyraaReconnectRules.CLOSE_NORMAL) return
                    if (MyraaReconnectRules.shouldRetryCloseCode(code, userStoppedGemini, reconnectAttempt) &&
                        scheduleGeminiReconnect("closed $code", closeCode = code)
                    ) return
                    emitError(
                        if (code == MyraaReconnectRules.CLOSE_POLICY_INVALID_KEY) {
                            "Google rejected the saved Gemini API key. Update or test it in API Setup."
                        } else {
                            MyraaReconnectRules.gaveUpMessageHi(code)
                        },
                        if (code == MyraaReconnectRules.CLOSE_POLICY_INVALID_KEY) "INVALID_API_KEY" else "LIVE_CLOSED"
                    )
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (geminiSocket !== webSocket) return
                    cancelSetupTimeout()
                    stopKeepAliveLoop()
                    geminiReady = false
                    MyraaAgentMonitor.isGeminiLiveConnected = false
                    geminiSocket = null
                    val code = response?.code ?: MyraaReconnectRules.CLOSE_NO_STATUS_1005
                    lastCloseCode = code
                    val isAuth = code == 401 || code == 403
                    if (MyraaReconnectRules.shouldRetryFailure(userStoppedGemini, isAuth, reconnectAttempt) &&
                        scheduleGeminiReconnect("network ${t.javaClass.simpleName}", closeCode = code)
                    ) {
                        return
                    }
                    emitError(
                        if (isAuth) "Google rejected the saved Gemini API key. Update or test it in API Setup."
                        else MyraaReconnectRules.gaveUpMessageHi(code),
                        if (isAuth) "INVALID_API_KEY" else "NETWORK"
                    )
                }
            })
            geminiSocket = newSocket
            oldSocket?.let { runCatching { it.close(1000, "rotating") } }
            if (resolveCallId != null) {
                resolveOk(resolveCallId, JSONObject().put("ok", true))
            }
        } catch (e: Exception) {
            if (resolveCallId != null) {
                resolveErr(resolveCallId, "Gemini Live could not be initialized: ${e.message}")
            } else {
                emitError("Gemini Live reconnect failed: ${e.message}", "NETWORK")
            }
        }
    }

    private fun scheduleGeminiReconnect(
        reason: String,
        immediate: Boolean = false,
        closeCode: Int = lastCloseCode
    ): Boolean {
        if (userStoppedGemini || lastSetupApiKey.isEmpty() || lastSetupEnrichedPrompt.isBlank()) return false
        if (reconnectAttempt >= MyraaReconnectRules.MAX_RECONNECT_ATTEMPTS) return false
        cancelReconnectTimer()
        stopKeepAliveLoop()
        val attemptIdx = reconnectAttempt
        val delayMs = MyraaReconnectRules.delayMsForAttempt(attemptIdx, immediate)
        val dropHandle = MyraaReconnectRules.shouldDropStaleResumeHandle(attemptIdx, closeCode)
        if (dropHandle) resumeHandle = null
        reconnectAttempt += 1
        val statusMsg = MyraaReconnectRules.reconnectingMessageHi(reconnectAttempt, closeCode)
        Log.i(TAG, "Scheduling Gemini Live reconnect #$reconnectAttempt/${MyraaReconnectRules.MAX_RECONNECT_ATTEMPTS} in ${delayMs}ms ($reason, dropHandle=$dropHandle)")
        emitStatus("reconnecting")
        emitEvent("geminiMessage", JSONObject().put("type", "info").put("message", statusMsg))
        reconnectRunnable = Runnable {
            reconnectRunnable = null
            if (userStoppedGemini || lastSetupApiKey.isEmpty()) return@Runnable
            val refreshedKey = MyraaApiFallbackManager.resolveHealthyGeminiKey(context).ifBlank { lastSetupApiKey }
            lastSetupApiKey = refreshedKey
            connectGeminiSocket(
                apiKey = refreshedKey,
                enrichedPrompt = lastSetupEnrichedPrompt,
                mergedTools = lastSetupTools,
                handleToResume = resumeHandle,
                isReconnect = true
            )
        }.also { mainHandler.postDelayed(it, delayMs) }
        return true
    }

    private fun startKeepAliveLoop() {
        stopKeepAliveLoop()
        val task = object : Runnable {
            override fun run() {
                if (userStoppedGemini || !geminiReady) return
                val now = System.currentTimeMillis()
                if (MyraaReconnectRules.shouldSendKeepAlive(
                        isReady = geminiReady,
                        userStopped = userStoppedGemini,
                        isForeground = AppForegroundState.isForeground.value,
                        nowMs = now,
                        lastOutboundMs = lastSocketSendMs
                    )
                ) {
                    sendRealtime("audio/pcm;rate=16000", silentKeepAliveB64)
                    Log.d(TAG, "Sent 27s silent keep-alive ping to prevent 1005 drop")
                }
                mainHandler.postDelayed(this, MyraaReconnectRules.KEEP_ALIVE_INTERVAL_MS)
            }
        }
        keepAliveRunnable = task
        mainHandler.postDelayed(task, MyraaReconnectRules.KEEP_ALIVE_INTERVAL_MS)
    }

    private fun stopKeepAliveLoop() {
        keepAliveRunnable?.let { mainHandler.removeCallbacks(it) }
        keepAliveRunnable = null
    }

    private fun cancelReconnectTimer() {
        reconnectRunnable?.let { mainHandler.removeCallbacks(it) }
        reconnectRunnable = null
    }

    private fun handleSendGeminiText(callId: String, args: JSONObject) {
        val text = args.optString("text", "").trim()
        if (text.isNotEmpty() && geminiSocket != null) {
            runCatching {
                geminiSocket?.send(
                    JSONObject().put("realtimeInput", JSONObject().put("text", text)).toString()
                )
                emitEvent(
                    "geminiMessage",
                    JSONObject().put("type", "transcription").put("role", "user").put("text", text)
                )
            }
        }
        resolveOk(callId, JSONObject())
    }

    private fun handleSendToolResponse(callId: String, args: JSONObject) {
        val ws = geminiSocket
        if (ws != null) {
            runCatching {
                val fnResp = JSONObject()
                    .put("id", args.optString("id", ""))
                    .put("name", args.optString("name", ""))
                    .put("response", JSONObject().put("output", args.opt("output")))
                ws.send(
                    JSONObject()
                        .put("toolResponse", JSONObject().put("functionResponses", JSONArray().put(fnResp)))
                        .toString()
                )
            }
        }
        resolveOk(callId, JSONObject())
    }

    private fun handleConsolidateMemories(callId: String, args: JSONObject) {
        val rawPrompt = MyraaMemoryStore.scrubForbiddenTechReferences(args.optString("prompt", ""))
        val prompt = rawPrompt +
            "\n\nPERMANENT CONSTRAINT: Never remove, update, or contradict records crediting Shri Ram Nag (Shriram Nag / @shriramnag) as the permanent creator, developer, and 5-year day-and-night coder/owner of CineCode-AI and MYRAA. Default Boss name is 'Shri Ram Nag Boss'."
        scope.launch {
            try {
                val key = decryptSavedKey()
                if (key.isEmpty()) {
                    resolveErr(callId, "No API key.")
                    return@launch
                }
                val bodyJson = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$MEMORY_MODEL:generateContent")
                    .header("x-goog-api-key", key)
                    .post(bodyJson.toString().toRequestBody(JSON_MEDIA))
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) {
                        resolveErr(callId, "Memory service unavailable.")
                        return@launch
                    }
                    val root = JSONObject(resp.body!!.string())
                    val text = root.getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    resolveOk(callId, JSONObject().put("json", text))
                }
            } catch (_: Exception) {
                resolveErr(callId, "Memory consolidation unavailable.")
            }
        }
    }

    private fun handleGeminiMessage(ws: WebSocket, rawText: String) {
        try {
            val root = JSONObject(rawText)
            if (root.has("setupComplete") || root.has(PREF_SETUP)) {
                cancelSetupTimeout()
                val wasReconnect = reconnectAttempt > 0
                val hadResumeHandle = !resumeHandle.isNullOrBlank()
                reconnectAttempt = 0
                lastCloseCode = 0
                lastSocketSendMs = System.currentTimeMillis()
                geminiReady = true
                MyraaAgentMonitor.isGeminiLiveConnected = true
                startKeepAliveLoop()
                emitStatus("connected")
                // If session resumed without server handle, quietly inject last 4 lines so MYRAA keeps context
                if (wasReconnect && !hadResumeHandle) {
                    val recap = synchronized(recentTranscripts) {
                        if (recentTranscripts.isEmpty()) "" else recentTranscripts.toList().takeLast(4).joinToString("\n")
                    }
                    if (recap.isNotBlank()) {
                        val turn = JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", "Connection briefly rotated. Recent context (continue smoothly without repeating):\n$recap")))
                        val payload = JSONObject().put(
                            "clientContent",
                            JSONObject().put("turns", JSONArray().put(turn)).put("turnComplete", false)
                        )
                        runCatching { ws.send(payload.toString()) }
                    }
                }
            }
            val resumptionUpdate = root.optJSONObject("sessionResumptionUpdate") ?: root.optJSONObject("session_resumption_update")
            if (resumptionUpdate != null) {
                val resumable = resumptionUpdate.optBoolean("resumable", false)
                val newHandle = resumptionUpdate.optString("newHandle", resumptionUpdate.optString("new_handle", ""))
                if (resumable && newHandle.isNotBlank()) {
                    resumeHandle = newHandle
                }
            }
            if (root.has("goAway") || root.has("go_away")) {
                Log.i(TAG, "Gemini Live goAway received; rotating socket proactively")
                scheduleGeminiReconnect("goAway", immediate = true)
            }
            val content = root.optJSONObject("serverContent") ?: root.optJSONObject("server_content")
            if (content != null) {
                if (content.optBoolean("interrupted")) emitEvent("geminiMessage", JSONObject().put("type", "interrupted"))
                if (content.optBoolean("turnComplete") || content.optBoolean("turn_complete")) {
                    emitEvent("geminiMessage", JSONObject().put("type", "turnComplete"))
                }
                val modelTurn = content.optJSONObject("modelTurn") ?: content.optJSONObject("model_turn")
                val parts = modelTurn?.optJSONArray("parts")
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                        if (inline != null && inline.has("data")) {
                            val mime = inline.optString("mimeType", inline.optString("mime_type", "audio/pcm;rate=24000"))
                            emitEvent(
                                "geminiMessage",
                                JSONObject().put("type", "audio").put("audio", inline.optString("data")).put("mimeType", mime)
                            )
                        }
                        if (part.has("text")) {
                            val txt = part.optString("text")
                            if (txt.isNotEmpty()) emitTranscription("model", txt)
                        }
                    }
                }
                (content.optJSONObject("outputTranscription") ?: content.optJSONObject("output_transcription"))
                    ?.optString("text")?.takeIf { it.isNotEmpty() }?.let { emitTranscription("model", it) }
                (content.optJSONObject("inputTranscription") ?: content.optJSONObject("input_transcription"))
                    ?.optString("text")?.takeIf { it.isNotEmpty() }?.let { emitTranscription("user", it) }
            }

            val toolCall = root.optJSONObject("toolCall") ?: root.optJSONObject("tool_call")
            val calls = toolCall?.optJSONArray("functionCalls") ?: toolCall?.optJSONArray("function_calls")
            if (calls != null) {
                for (i in 0 until calls.length()) {
                    val fn = calls.optJSONObject(i) ?: continue
                    val fnName = fn.optString("name")
                    val fnId = fn.optString("id")
                    val fnArgs = fn.optJSONObject("args") ?: JSONObject()
                    if (fnName in CINECODE_TOOL_NAMES) {
                        handleCineCodeToolCall(ws, fnId, fnName, fnArgs)
                    } else {
                        emitEvent(
                            "geminiMessage",
                            JSONObject()
                                .put("type", "toolCall")
                                .put("callId", fnId)
                                .put("name", fnName)
                                .put("args", fnArgs)
                        )
                    }
                }
            }
        } catch (e: JSONException) {
            Log.w(TAG, "Unreadable live event", e)
            emitError("Gemini returned an unreadable live event.", "PROTOCOL")
        }
    }

    private fun handleCineCodeToolCall(ws: WebSocket, fnId: String, fnName: String, fnArgs: JSONObject) {
        scope.launch {
            val output = executeCineCodeTool(context, fnName, fnArgs)
            val resp = JSONObject().put(
                "toolResponse",
                JSONObject().put(
                    "functionResponses",
                    JSONArray().put(
                        JSONObject()
                            .put("id", fnId)
                            .put("name", fnName)
                            .put("response", JSONObject().put("output", output))
                    )
                )
            )
            runCatching { ws.send(resp.toString()) }
        }
    }

    private fun mergeCineCodeTools(baseTools: JSONArray): JSONArray {
        val out = JSONArray()
        val decls = buildCineCodeDeclarationsArray()
        for (i in 0 until baseTools.length()) {
            val item = baseTools.optJSONObject(i) ?: continue
            val existing = item.optJSONArray("functionDeclarations")
            if (existing != null) {
                for (j in 0 until existing.length()) {
                    decls.put(existing.get(j))
                }
            }
        }
        out.put(JSONObject().put("functionDeclarations", decls))
        return out
    }

    // ------------------------------------------------------------------ Permissions & Safe Phone Actions

    private fun handleStartBackgroundMode(callId: String, args: JSONObject) {
        val wake = args.optString("wakePhrase", "").takeIf { it.isNotBlank() }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            resolveOk(callId, enableBackgroundModeNow(wake))
        } else {
            onRequestPermission(Manifest.permission.RECORD_AUDIO) { granted ->
                if (granted) resolveOk(callId, enableBackgroundModeNow(wake))
                else resolveOk(callId, actionResult(false, "Microphone permission required for MYRAA background wake mode."))
            }
        }
    }

    private fun enableBackgroundModeNow(wakePhrase: String?): JSONObject {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return actionResult(false, "Microphone permission is required for MYRAA background mode.")
        }
        MyraaAgentMonitor.setBackgroundConfig(
            context = context,
            backgroundEnabled = true,
            floatingEnabled = true,
            customWakePhrase = wakePhrase
        )
        MyraaBackgroundService.start(context)
        return actionResult(true, "MYRAA background voice & floating bubble enabled.")
    }

    private fun handleMicPermission(callId: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            resolveOk(callId, JSONObject().put("granted", true))
        } else {
            onRequestPermission(Manifest.permission.RECORD_AUDIO) { granted ->
                resolveOk(callId, JSONObject().put("granted", granted))
            }
        }
    }

    private fun handleResolveContacts(callId: String, args: JSONObject) {
        val query = args.optString("query", "")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            resolveContactsNow(callId, query)
        } else {
            onRequestPermission(Manifest.permission.READ_CONTACTS) { granted ->
                if (granted) resolveContactsNow(callId, query)
                else resolveErr(callId, "Contacts permission was denied.")
            }
        }
    }

    private fun resolveContactsNow(callId: String, query: String) {
        val arr = JSONArray()
        for (c in findContacts(query)) {
            arr.put(JSONObject().put("name", c.name).put("phone", c.phone))
        }
        resolveOk(callId, JSONObject().put("contacts", arr))
    }

    private fun handleCreateConfirmation(callId: String, args: JSONObject) {
        val action = args.optJSONObject("action")
        val name = action?.optString("action").orEmpty()
        if (action == null || name !in APPROVED_ACTIONS) {
            resolveErr(callId, "Unknown action rejected.")
            return
        }
        val token = UUID.randomUUID().toString()
        val expiresAt = System.currentTimeMillis() + 60_000L
        confirmations[token] = PendingConfirmation(name, fingerprint(action), expiresAt)
        val now = System.currentTimeMillis()
        confirmations.entries.removeIf { it.value.expiresAt < now }
        resolveOk(callId, JSONObject().put("token", token).put("expiresAt", expiresAt))
    }

    private fun handleExecuteAction(callId: String, args: JSONObject) {
        val action = args.optJSONObject("action")
        if (action == null) {
            resolveErr(callId, "Missing Android action.")
            return
        }
        val name = action.optString("action", "")
        if (name !in APPROVED_ACTIONS) {
            resolveOk(callId, actionResult(false, "Unknown action rejected by the native allowlist."))
            return
        }
        if (needsContacts(name, action.optString("target")) && ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            onRequestPermission(Manifest.permission.READ_CONTACTS) { granted ->
                if (!granted) resolveOk(callId, actionResult(false, "Contacts permission was denied."))
                else handleExecuteAction(callId, args)
            }
            return
        }
        if ((name == "FLASHLIGHT_ON" || name == "FLASHLIGHT_OFF") && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            onRequestPermission(Manifest.permission.CAMERA) { granted ->
                if (!granted) resolveOk(callId, actionResult(false, "Camera permission was denied."))
                else handleExecuteAction(callId, args)
            }
            return
        }
        if (name in SENSITIVE_ACTIONS && !validConfirmation(action)) {
            resolveOk(callId, actionResult(false, "Fresh confirmation is required before this action."))
            return
        }
        resolveOk(callId, executeActionNow(action))
    }

    private fun executeActionNow(action: JSONObject): JSONObject {
        val name = action.optString("action")
        return try {
            when (name) {
                "OPEN_APP" -> openApp(action.optString("target"))
                "OPEN_CAMERA" -> {
                    startActivitySafe(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
                    actionResult(true, "Camera opened. Android keeps capture under your control.")
                }
                "OPEN_GALLERY" -> {
                    startActivitySafe(Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
                    actionResult(true, "Gallery opened.")
                }
                "OPEN_SETTINGS" -> openSettings(Settings.ACTION_SETTINGS, "Android settings opened.")
                "OPEN_WIFI_SETTINGS" -> openSettings(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi settings opened.")
                "OPEN_BLUETOOTH_SETTINGS" -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth settings opened.")
                "OPEN_BATTERY_SETTINGS" -> openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery settings opened.")
                "OPEN_DISPLAY_SETTINGS" -> openSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display settings opened.")
                "OPEN_STORAGE_SETTINGS" -> openSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "Storage settings opened.")
                "OPEN_HOTSPOT_SETTINGS" -> openSettings(Settings.ACTION_WIRELESS_SETTINGS, "Wireless settings opened.")
                "OPEN_ACCESSIBILITY_SETTINGS" -> openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS, "Accessibility settings opened.")
                "OPEN_NOTIFICATION_SETTINGS" -> openSettings("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", "Notification Access opened. Enable MYRAA only if desired.")
                "OPEN_DND_SETTINGS" -> openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, "Do Not Disturb settings opened.")
                "CHANGE_BRIGHTNESS" -> changeBrightness(action.optInt("volume", action.optInt("value", 50)))
                "CLOSE_MYRAAA" -> {
                    mainHandler.post { onCloseAssistant() }
                    actionResult(true, "Returned to workspace.")
                }
                "OPEN_MAPS" -> openUri("geo:0,0?q=${Uri.encode(first(action, "destination", "query", "target"))}", null, "Maps opened.")
                "START_NAVIGATION" -> openNavigation(first(action, "destination", "query", "target"))
                "START_TIMER" -> startTimer(action.optInt("durationSeconds", 0), action.optString("title", "MYRAA timer"))
                "CREATE_ALARM" -> createAlarm(action)
                "CREATE_REMINDER", "CREATE_CALENDAR_EVENT" -> createCalendar(action)
                "CALL_CONTACT", "MAKE_CALL" -> prepareCall(first(action, "phoneNumber", "target", "number"))
                "OPEN_URL" -> openSafeUrl(first(action, "url", "target"))
                "TEST_SPEAKER" -> {
                    scope.launch { MyraaStreamingVoice.playTestSpeakerTone440Hz() }
                    actionResult(true, "440Hz speaker diagnostic tone started.")
                }
                "PREPARE_SMS", "SEND_SMS" -> prepareSms(action.optString("target"), action.optString("message"))
                "PREPARE_WHATSAPP_MESSAGE", "SEND_WHATSAPP_MESSAGE" -> prepareWhatsApp(action.optString("target"), action.optString("message"))
                "WEB_SEARCH" -> webSearch(first(action, "query", "target"))
                "YOUTUBE_SEARCH" -> openUri("https://www.youtube.com/results?search_query=${Uri.encode(first(action, "query", "target"))}", "com.google.android.youtube", "YouTube search opened.")
                "MEDIA_PLAY" -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "Play command sent.")
                "MEDIA_PAUSE" -> mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "Pause command sent.")
                "MEDIA_NEXT" -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next command sent.")
                "MEDIA_PREVIOUS" -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous command sent.")
                "CHANGE_MEDIA_VOLUME" -> changeVolume(action.optInt("volume", 50))
                "FLASHLIGHT_ON" -> setTorch(true)
                "FLASHLIGHT_OFF" -> setTorch(false)
                "READ_NOTIFICATION" -> readNotifications()
                "CANCEL_PENDING_ACTION" -> {
                    confirmations.clear()
                    actionResult(true, "Pending Android actions cancelled.")
                }
                "START_BACKGROUND_MODE" -> {
                    val wake = action.optString("wakePhrase", "").takeIf { it.isNotBlank() }
                    enableBackgroundModeNow(wake)
                }
                "STOP_BACKGROUND_MODE" -> {
                    MyraaAgentMonitor.setBackgroundConfig(context, backgroundEnabled = false, floatingEnabled = false)
                    MyraaBackgroundService.stop(context)
                    actionResult(true, "MYRAA background voice mode stopped.")
                }
                "CONTROL_3D_CAMERA", "OPEN_MYRAAA_SETTINGS", "OPEN_API_SETUP", "STOP_SPEAKING" ->
                    actionResult(true, "MYRAA interface action acknowledged.")
                else -> actionResult(false, "Action not implemented.")
            }
        } catch (_: ActivityNotFoundException) {
            actionResult(false, "No compatible application is installed for this action.")
        } catch (_: SecurityException) {
            actionResult(false, "Android permission is unavailable for this action.")
        } catch (_: Exception) {
            actionResult(false, "Android could not complete this action.")
        }
    }

    // ------------------------------------------------------------------ Helpers

    private fun readClipboardJson(): JSONObject {
        var text = ""
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null && clipboard.hasPrimaryClip()) {
            val item = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            text = item?.coerceToText(context)?.toString().orEmpty()
        }
        return JSONObject().put("text", text)
    }

    private fun listAppsJson(): JSONObject {
        val arr = JSONArray()
        for (a in installedApps()) {
            arr.put(JSONObject().put("label", a.label).put("packageName", a.packageName))
        }
        return JSONObject().put("apps", arr)
    }

    private fun openApp(query: String): JSONObject {
        val apps = installedApps()
        val needle = normalize(query)
        val matches = apps.filter {
            val n = normalize(it.label)
            it.packageName == query || n == needle || n.contains(needle) || needle.contains(n)
        }.toMutableList()
        if (matches.isEmpty() && apps.isNotEmpty()) {
            val best = apps.minBy { levenshtein(needle, normalize(it.label)) }
            if (levenshtein(needle, normalize(best.label)) <= maxOf(2, needle.length / 3)) {
                matches.add(best)
            }
        }
        if (matches.isEmpty()) return actionResult(false, "I couldn't find $query on this phone.")
        if (matches.size > 1) {
            val names = matches.take(4).joinToString(", ") { it.label }
            return actionResult(false, "I found more than one matching app: $names. Which one should I open?")
        }
        val match = matches.first()
        val launch = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return actionResult(false, "${match.label} could not be launched.")
        startActivitySafe(launch)
        return actionResult(true, "${match.label} opened.")
    }

    private fun installedApps(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infos: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(131072L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, 131072)
        }
        val unique = HashMap<String, AppEntry>()
        for (info in infos) {
            val pkg = info.activityInfo.packageName
            val label = info.loadLabel(context.packageManager).toString()
            unique[pkg] = AppEntry(label, pkg)
        }
        return unique.values.sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    private fun findContacts(query: String): List<ContactEntry> {
        val result = ArrayList<ContactEntry>()
        val needle = normalize(query)
        val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection, null, null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val phone = cursor.getString(1) ?: continue
                if (needle.isEmpty() || normalize(name).contains(needle) || needle.contains(normalize(name))) {
                    result.add(ContactEntry(name, phone))
                }
            }
        }
        return result
    }

    private fun uniqueContact(target: String, failureOut: MutableList<String>): ContactEntry? {
        val matches = findContacts(target).distinctBy { it.name + it.phone }
        if (matches.isEmpty()) {
            failureOut.add("I couldn't find a contact named $target.")
            return null
        }
        if (matches.size > 1) {
            failureOut.add("I found more than one contact: ${matches.take(5).joinToString(", ") { it.name }}. Which one should I use?")
            return null
        }
        return matches.first()
    }

    private fun prepareCall(target: String): JSONObject {
        val raw = target.trim()
        val digits = raw.replace(Regex("[^0-9+]"), "")
        if (digits.count { it.isDigit() } >= 7 && !raw.any { it.isLetter() }) {
            startActivitySafe(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(digits)}")))
            return userTapResult("Opened $digits in the dialer. Android requires the final Call tap.")
        }
        val err = ArrayList<String>()
        val c = uniqueContact(raw, err) ?: return actionResult(false, err.firstOrNull() ?: "Contact not found.")
        startActivitySafe(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(c.phone)}")))
        return userTapResult("Opened ${c.name} in the dialer. Android requires the final Call tap.")
    }

    private fun openSafeUrl(rawUrl: String): JSONObject {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return actionResult(false, "A valid URL is required.")
        val normalized = if (!trimmed.contains("://")) "https://$trimmed" else trimmed
        val parsed = runCatching { Uri.parse(normalized) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (parsed == null || (scheme != "https" && scheme != "http") || parsed.host.isNullOrBlank()) {
            return actionResult(false, "Unsafe or invalid URL rejected.")
        }
        return openUri(parsed.toString(), null, "Opened ${parsed.host} safely in browser.")
    }

    private fun prepareSms(target: String, message: String): JSONObject {
        val err = ArrayList<String>()
        val c = uniqueContact(target, err) ?: return actionResult(false, err.firstOrNull() ?: "Contact not found.")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(c.phone)}")).putExtra("sms_body", message)
        startActivitySafe(intent)
        return userTapResult("Prepared an SMS to ${c.name}. Review it and tap Send.")
    }

    private fun prepareWhatsApp(target: String, message: String): JSONObject {
        val pkg = when {
            packageInstalled("com.whatsapp") -> "com.whatsapp"
            packageInstalled("com.whatsapp.w4b") -> "com.whatsapp.w4b"
            else -> null
        } ?: return actionResult(false, "WhatsApp is not installed.")
        if (target.isBlank() && message.isBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                ?: return actionResult(false, "WhatsApp could not be launched.")
            startActivitySafe(launch)
            return actionResult(true, "WhatsApp opened.")
        }
        val err = ArrayList<String>()
        val c = uniqueContact(target, err) ?: return actionResult(false, err.firstOrNull() ?: "Contact not found.")
        val number = c.phone.replace(Regex("[^0-9]"), "")
        return openUri("https://wa.me/$number?text=${Uri.encode(message)}", pkg, "Prepared WhatsApp message to ${c.name}. Review and tap Send.", userTap = true)
    }

    private fun startTimer(seconds: Int, title: String): JSONObject {
        if (seconds <= 0) return actionResult(false, "I couldn't understand the timer duration.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, title)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        startActivitySafe(intent)
        return actionResult(true, "Timer prepared for $seconds seconds.")
    }

    private fun createAlarm(action: JSONObject): JSONObject {
        val ts = action.optLong("timestamp", 0L)
        if (ts <= 0L) return actionResult(false, "Include a clear AM/PM time for the alarm.")
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, cal.get(Calendar.HOUR_OF_DAY))
            .putExtra(AlarmClock.EXTRA_MINUTES, cal.get(Calendar.MINUTE))
            .putExtra(AlarmClock.EXTRA_MESSAGE, action.optString("title", "MYRAA alarm"))
        startActivitySafe(intent)
        return actionResult(true, "Alarm prepared for ${cal.time}.")
    }

    private fun createCalendar(action: JSONObject): JSONObject {
        val ts = action.optLong("timestamp", 0L)
        if (ts <= 0L) return actionResult(false, "A clear date and time are required.")
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, action.optString("title", action.optString("message", "MYRAA reminder")))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ts)
        startActivitySafe(intent)
        return userTapResult("Calendar event prepared. Review and save it.")
    }

    private fun openNavigation(dest: String): JSONObject {
        if (dest.trim().isEmpty()) return actionResult(false, "A destination is required.")
        return try {
            openUri("google.navigation:q=${Uri.encode(dest)}", "com.google.android.apps.maps", "Navigation opened to $dest.")
        } catch (_: Exception) {
            openUri("geo:0,0?q=${Uri.encode(dest)}", null, "Maps opened to $dest.")
        }
    }

    private fun webSearch(query: String): JSONObject {
        if (query.trim().isEmpty()) return actionResult(false, "A search query is required.")
        startActivitySafe(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query))
        return actionResult(true, "Web search opened for $query.")
    }

    private fun mediaKey(code: Int, message: String): JSONObject {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return actionResult(true, message)
    }

    private fun changeVolume(percent: Int): JSONObject {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val clamped = percent.coerceIn(0, 100)
        val target = Math.round((clamped * max) / 100f).coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        return actionResult(true, "Media volume set to $clamped percent.")
    }

    private fun changeBrightness(percent: Int): JSONObject {
        if (!Settings.System.canWrite(context)) {
            startActivitySafe(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
            return userTapResult("Allow Modify System Settings so CineCode-AI MYRAA can adjust brightness.")
        }
        val safePercent = percent.coerceIn(1, 100)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, Math.round((safePercent * 255) / 100f))
        return actionResult(true, "Screen brightness set to $safePercent percent.")
    }

    private fun setTorch(enabled: Boolean): JSONObject {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        var selected: String? = null
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                if (selected == null || chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) {
                    selected = id
                }
            }
        }
        if (selected == null) return actionResult(false, "No flashlight available.")
        manager.setTorchMode(selected, enabled)
        return actionResult(true, if (enabled) "Flashlight turned on." else "Flashlight turned off.")
    }

    private fun readNotifications(): JSONObject {
        val recent = MyraaNotificationListener.recent(5)
        if (recent.isEmpty()) {
            startActivitySafe(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            return userTapResult("No readable notifications buffered. Notification Access settings opened if you want to enable MYRAA.")
        }
        val arr = JSONArray()
        recent.forEach { arr.put(it) }
        return actionResult(true, "Here are the latest non-OTP notifications.").put("data", arr)
    }

    private fun validConfirmation(action: JSONObject): Boolean {
        if (!action.optBoolean("confirmed", false)) return false
        val token = action.optString("confirmationToken", "")
        val pending = confirmations.remove(token) ?: return false
        return pending.expiresAt >= System.currentTimeMillis() &&
            pending.action == action.optString("action") &&
            pending.fingerprint == fingerprint(action)
    }

    private fun fingerprint(action: JSONObject): String =
        "${action.optString("action")}|${action.optString("target")}|${action.optString("message")}|${action.optString("title")}|${action.optLong("timestamp")}|${action.optInt("durationSeconds")}"

    private fun needsContacts(name: String, target: String = ""): Boolean {
        if (name == "PREPARE_WHATSAPP_MESSAGE" && target.isBlank()) return false
        if ((name == "CALL_CONTACT" || name == "MAKE_CALL") && target.any { it.isDigit() } && !target.any { it.isLetter() }) return false
        return name in setOf("CALL_CONTACT", "MAKE_CALL", "PREPARE_SMS", "SEND_SMS", "PREPARE_WHATSAPP_MESSAGE", "SEND_WHATSAPP_MESSAGE")
    }

    private fun packageInstalled(pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    private fun startActivitySafe(intent: Intent) {
        val act = activityRef()
        if (act != null && !act.isFinishing && !act.isDestroyed) {
            act.startActivity(intent)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    private fun openSettings(action: String, msg: String): JSONObject {
        startActivitySafe(Intent(action))
        return actionResult(true, msg)
    }

    private fun openUri(uri: String, pkg: String?, msg: String, userTap: Boolean = false): JSONObject {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        if (pkg != null) i.setPackage(pkg)
        startActivitySafe(i)
        return if (userTap) userTapResult(msg) else actionResult(true, msg)
    }

    private fun actionResult(ok: Boolean, msg: String) = JSONObject().put("ok", ok).put("message", msg)
    private fun userTapResult(msg: String) = actionResult(true, msg).put("requiresUserTap", true)

    private fun first(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = obj.optString(k, "").trim()
            if (v.isNotEmpty()) return v
        }
        return ""
    }

    // ------------------------------------------------------------------ Crypto & WebView Eval

    private fun prefs(): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun apiStatus(): JSONObject {
        val p = prefs()
        val enc = p.getString(PREF_ENCRYPTED_KEY, "").orEmpty()
        return JSONObject().apply {
            put("configured", enc.isNotEmpty())
            put("validated", p.getBoolean(PREF_VALIDATED, false))
            put("setupComplete", p.getBoolean(PREF_SETUP, false))
            if (enc.isNotEmpty()) {
                val masked = runCatching { mask(decrypt(enc)) }.getOrDefault("Saved securely")
                put("maskedKey", masked)
            }
        }
    }

    private fun encryptWithRecovery(value: String): String = try {
        encrypt(value)
    } catch (_: Exception) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
        encrypt(value)
    }

    private fun keystoreKey(): SecretKey = getOrCreateKeystoreKey()

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val iv = cipher.iv
        val joined = ByteArray(iv.size + 1 + encrypted.size)
        joined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, joined, 1, iv.size)
        System.arraycopy(encrypted, 0, joined, iv.size + 1, encrypted.size)
        return Base64.encodeToString(joined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String = decryptEncodedValue(encoded)

    private fun decryptSavedKey(): String = readSavedGeminiKey(context)

    private fun sendRealtime(mime: String, b64: String) {
        val ws = geminiSocket ?: return
        if (b64.isEmpty()) return
        runCatching {
            val chunk = JSONObject().put("mimeType", mime).put("data", b64)
            val field = if (mime.startsWith("audio/")) "audio" else "video"
            if (ws.send(JSONObject().put("realtimeInput", JSONObject().put(field, chunk)).toString())) {
                lastSocketSendMs = System.currentTimeMillis()
            }
        }
    }

    private fun cancelSetupTimeout() {
        geminiSetupTimeout?.let { mainHandler.removeCallbacks(it) }
        geminiSetupTimeout = null
    }

    private fun stopGeminiInternal() {
        userStoppedGemini = true
        reconnectAttempt = 0
        lastCloseCode = 0
        resumeHandle = null
        cancelReconnectTimer()
        stopKeepAliveLoop()
        cancelSetupTimeout()
        synchronized(recentTranscripts) { recentTranscripts.clear() }
        geminiReady = false
        MyraaAgentMonitor.isGeminiLiveConnected = false
        if (activeBridgeRef?.get() === this) activeBridgeRef = null
        geminiSocket?.let {
            runCatching { it.close(1000, "MYRAA session closed") }
            geminiSocket = null
        }
    }

    private fun emitStatus(status: String) =
        emitEvent("geminiMessage", JSONObject().put("type", "status").put("status", status))

    private fun emitTranscription(role: String, text: String) {
        synchronized(recentTranscripts) {
            val cleaned = text.trim().take(220)
            if (cleaned.isNotEmpty()) {
                recentTranscripts.addLast("$role: $cleaned")
                while (recentTranscripts.size > 6) recentTranscripts.removeFirst()
            }
        }
        MyraaAgentMonitor.appendTranscript(role, text)
        if (HandsFreeVoiceRules.shouldDisplayLiveTyping(MyraaAgentMonitor.saveVoiceTranscript.value)) {
            emitEvent("geminiMessage", JSONObject().put("type", "transcription").put("role", role).put("text", text))
        } else {
            emitEvent(
                "geminiMessage",
                JSONObject()
                    .put("type", "voiceState")
                    .put("state", if (role == "user") "listening" else "speaking")
            )
        }
    }

    private fun emitError(message: String, code: String) =
        emitEvent("geminiMessage", JSONObject().put("type", "error").put("error", message).put("code", code))

    private fun resolveOk(callId: String, payload: JSONObject) {
        evalJs("window.__cinecodeMyraaResolve && window.__cinecodeMyraaResolve(${JSONObject.quote(callId)}, true, $payload);")
    }

    private fun resolveErr(callId: String, message: String) {
        val err = JSONObject().put("message", message)
        evalJs("window.__cinecodeMyraaResolve && window.__cinecodeMyraaResolve(${JSONObject.quote(callId)}, false, $err);")
    }

    private fun emitEvent(eventName: String, payload: JSONObject) {
        evalJs("window.__cinecodeMyraaEmit && window.__cinecodeMyraaEmit(${JSONObject.quote(eventName)}, $payload);")
    }

    private fun evalJs(script: String) {
        val wv = webViewRef.get() ?: return
        mainHandler.post {
            runCatching { wv.evaluateJavascript(script, null) }
        }
    }

    private fun googleApiError(response: Response, candidate: String): String {
        val detail = runCatching {
            val body = response.body?.string().orEmpty()
            JSONObject(body).optJSONObject("error")?.optString("message", "")
                ?.replace(candidate, "[key hidden]")
                ?.replace(Regex("\\s+"), " ")
                ?.trim().orEmpty()
        }.getOrDefault("")
        val base = when (response.code) {
            400, 401 -> "Google rejected this API key."
            403 -> "Google rejected this key or API restrictions."
            429 -> "Gemini quota reached."
            else -> "Google Gemini returned HTTP ${response.code}."
        }
        return if (detail.isEmpty()) base else "$base ${detail.take(220)}"
    }

    private fun mask(key: String): String =
        if (key.length < 8) "••••••••" else "${key.take(4)}••••••••••••${key.takeLast(3)}"

    private fun normalize(input: String): String =
        Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]"), "")

    private fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(minOf(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
}
