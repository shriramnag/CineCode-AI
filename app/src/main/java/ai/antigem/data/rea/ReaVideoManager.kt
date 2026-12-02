package ai.antigem.data.rea

import android.content.Context
import android.os.PowerManager
import android.system.Os
import android.system.OsConstants
import android.util.Log
import ai.antigem.BuildConfig
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.StorageSpace
import ai.antigem.data.local.TermuxRelocation
import ai.antigem.data.local.chroot.ChrootInstall
import ai.antigem.data.local.chroot.ChrootSetup
import ai.antigem.ui.browser.BrowserExtensionManager
import ai.antigem.ui.browser.PluginRepositories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Manages `rea-video` (Reverse-Engineer Any Video, from JuneYaooo/rea-video) inside CineCode-AI.
 *
 * Installs the lean agent skill + Python CLI package inside the Ubuntu proot-distro container
 * (or the Ubuntu chroot on rooted devices) from `shriramnag/cinecode_plugins` without bloating the APK.
 */
object ReaVideoManager {

    private const val TAG = "ReaVideoManager"
    const val PLUGIN_ID = "rea-video"
    private const val SCRIPTS_PATH = "rea-video/scripts"
    private const val CONTAINER = ReaManager.CONTAINER
    private val CHROOT_SHARE = ChrootSetup.shareDir("cinecode-rea-video")

    data class State(
        val ready: Boolean = false,
        val chroot: Boolean = false,
        val ubuntuReady: Boolean = false,
        val ffmpegReady: Boolean = false,
        val cliReady: Boolean = false,
        val skillInstalled: Boolean = false,
        val skillVersion: String? = null,
        val busy: Boolean = false,
        val task: String? = null,
        val progress: String? = null,
        val log: List<String> = emptyList(),
        val message: String? = null,
        val isError: Boolean = false
    ) {
        val usable: Boolean get() = cliReady && ffmpegReady
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var appContext: Context
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    private val prefix get() = LocalEnvironmentManager.getPrefixDir(appContext)
    private val shareDir get() = File(prefix, "share/cinecode-rea-video")
    private val pidFile get() = File(shareDir, ".task.pid")
    private fun rootfs() = File(prefix, "var/lib/proot-distro/containers/$CONTAINER/rootfs")

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
    }

    fun clearMessage() = _state.update { it.copy(message = null, isError = false) }

    fun refresh() {
        if (!::appContext.isInitialized) return
        scope.launch { refreshNow() }
    }

    private suspend fun refreshNow() {
        val plugin = BrowserExtensionManager.instance.extensions.firstOrNull {
            it.id == PLUGIN_ID || it.folderName == PLUGIN_ID
        }
        val chroot = ChrootSetup.install()
        if (chroot != null) {
            val st = if (File(shareDir, "rea-video-setup.sh").exists()) {
                ChrootSetup.status(appContext, chroot, CHROOT_SHARE, "rea-video-setup.sh").orEmpty()
            } else {
                emptyMap()
            }
            _state.update {
                it.copy(
                    ready = true,
                    chroot = true,
                    ubuntuReady = true,
                    ffmpegReady = st["ffmpeg"] == "yes",
                    cliReady = st["cli"] == "yes",
                    skillInstalled = plugin != null,
                    skillVersion = plugin?.version
                )
            }
            return
        }

        val root = rootfs()
        val bin = File(prefix, "bin")
        val ubuntuOk = File(root, "usr/bin/apt-get").exists()
        val ffmpegOk = File(root, "usr/bin/ffmpeg").exists()
        val cliOk = File(root, "root/tools/rea-video-venv/bin/rea-video").exists() &&
            File(bin, "rea-video").exists()

        _state.update {
            it.copy(
                ready = true,
                chroot = false,
                ubuntuReady = ubuntuOk,
                ffmpegReady = ffmpegOk,
                cliReady = cliOk,
                skillInstalled = plugin != null,
                skillVersion = plugin?.version
            )
        }
    }

    fun installSkillPlugin() = runTask("video-plugin") {
        PluginRepositories.init(appContext)
        val wanted = PluginRepositories.parse(ReaManager.state.value.source)
        _state.update { it.copy(progress = "Connecting to ${wanted.label}…") }
        val repo = PluginRepositories.repos.firstOrNull { it.slug.equals(wanted.slug, ignoreCase = true) }
            ?: withContext(Dispatchers.Main) {
                val plain = if (wanted.ref == "main") wanted.copy(ref = "") else wanted
                PluginRepositories.add(plain)
                plain
            }
        PluginRepositories.refresh(repo)
        val listing = PluginRepositories.listings[repo.label]
            ?: throw IllegalStateException(PluginRepositories.errors[repo.label] ?: "Could not read ${repo.label}")
        val plugin = listing.plugins.firstOrNull { it.id == PLUGIN_ID || it.path.substringAfterLast('/') == PLUGIN_ID }
            ?: throw IllegalStateException("Repository ${repo.label} does not list '$PLUGIN_ID'. Update source or sync cinecode_plugins.")
        val existing = PluginRepositories.installedFor(repo, plugin)
        _state.update { it.copy(progress = "Installing REA Video skill v${plugin.version}…") }
        val installed = PluginRepositories.install(repo, plugin, existing?.folderName ?: PLUGIN_ID, existing?.id)
        appendLog("✓ Skill installed: ${installed.name} (${installed.version})")
        report("REA Video skill installed! Use /plu:rea-video in any chat.")
    }

    fun installTools() = runTask("video-cli") {
        val chroot = ChrootSetup.install()
        StorageSpace.shortage(
            chroot?.let { File(it.path) } ?: appContext.filesDir,
            450L * 1024L * 1024L,
            "REA Video + ffmpeg + Python tools"
        )?.let { err ->
            report(err, isError = true)
            return@runTask
        }

        _state.update { it.copy(progress = "Downloading rea-video setup scripts…") }
        downloadScripts()

        if (chroot != null) {
            val copyRes = copyFilesToChroot(chroot)
            if (!copyRes) {
                report("Failed copying setup files to Ubuntu chroot.", isError = true)
                return@runTask
            }
            _state.update { it.copy(progress = "Installing ffmpeg & rea-video inside Ubuntu chroot…") }
            val r = ChrootSetup.runScript(
                appContext, chroot, CHROOT_SHARE, "rea-video-setup.sh", listOf("install"), 3600_000L
            ) { line -> if (line.isNotBlank()) appendLog(line.trimEnd()) }
            if (!r.ok) {
                val err = _state.value.log.lastOrNull { it.startsWith("✗") }?.removePrefix("✗ ")
                    ?: "rea-video setup failed (exit ${r.exitCode})"
                report(err, isError = true)
                return@runTask
            }
        } else {
            val script = File(shareDir, "rea-video-setup.sh")
            TermuxRelocation.relocateIfNeeded(appContext, shareDir)
            _state.update { it.copy(progress = "Installing ffmpeg & rea-video inside Ubuntu container…") }
            val command = "echo \$\$ > '${pidFile.absolutePath}'; exec bash '${script.absolutePath}' install < /dev/null"
            val res = LocalEnvironmentManager.executeCommand(
                command, appContext, timeoutSeconds = 3600L,
                customEnv = mapOf("DEBIAN_FRONTEND" to "noninteractive"),
                onOutputLine = { line -> if (line.isNotBlank()) appendLog(line.trimEnd()) }
            )
            if (res.exitCode != 0) {
                val err = _state.value.log.lastOrNull { it.startsWith("✗") }?.removePrefix("✗ ")
                    ?: "rea-video setup failed (exit ${res.exitCode})"
                report(err, isError = true)
                return@runTask
            }
        }

        if (!_state.value.skillInstalled) {
            runCatching {
                PluginRepositories.init(appContext)
                val wanted = PluginRepositories.parse(ReaManager.state.value.source)
                val repo = PluginRepositories.repos.firstOrNull { it.slug.equals(wanted.slug, ignoreCase = true) }
                if (repo != null) {
                    PluginRepositories.refresh(repo)
                    val plugin = PluginRepositories.listings[repo.label]?.plugins?.firstOrNull { it.id == PLUGIN_ID }
                    if (plugin != null) {
                        PluginRepositories.install(repo, plugin, PLUGIN_ID, null)
                        appendLog("✓ Also linked /plu:rea-video skill plugin")
                    }
                }
            }
        }

        refreshNow()
        report("REA Video (ffmpeg + rea-video CLI + skill) is ready!")
    }

    fun stop() {
        val chroot = ChrootSetup.install()
        if (chroot != null) {
            scope.launch { ChrootSetup.stopScript(appContext, chroot, CHROOT_SHARE) }
        } else {
            val pid = runCatching { pidFile.readText().trim().toInt() }.getOrNull()
            if (pid != null) scope.launch { killTree(pid) }
        }
        job?.cancel()
        report("Stopped REA Video setup.", isError = true)
    }

    private suspend fun downloadScripts() {
        val parsed = PluginRepositories.parse(ReaManager.state.value.source)
        val ref = parsed.ref.ifBlank { "main" }
        val baseUrl = "https://raw.githubusercontent.com/${parsed.slug}/$ref/$SCRIPTS_PATH"
        val index = JSONObject(httpGet("$baseUrl/files.json"))
        val files = index.getJSONArray("files")
        shareDir.mkdirs()
        for (i in 0 until files.length()) {
            val name = files.getString(i)
            require(Regex("[A-Za-z0-9._-]+").matches(name)) { "Invalid file: $name" }
            val content = httpGet("$baseUrl/$name")
            val dest = File(shareDir, name)
            dest.writeText(content)
            if (!name.endsWith(".json")) runCatching { Os.chmod(dest.absolutePath, 493) }
            appendLog("✓ $name")
        }
        TermuxRelocation.relocateIfNeeded(appContext, shareDir)
    }

    private suspend fun copyFilesToChroot(install: ChrootInstall): Boolean {
        val files = listOf("files.json", "rea-video-setup.sh", "rea-video", "rea-video-chroot")
        val res = ChrootSetup.copyIn(appContext, install, shareDir, files, CHROOT_SHARE) { !it.endsWith(".json") }
        return res.ok
    }

    private fun runTask(task: String, block: suspend () -> Unit) {
        if (job?.isActive == true) {
            report("Another REA Video setup task is already running.", isError = true)
            return
        }
        job = scope.launch {
            _state.update { it.copy(busy = true, task = task, log = emptyList(), progress = null, message = null, isError = false) }
            acquireWakeLock()
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$task failed", e)
                appendLog("✗ ${e.message ?: e.javaClass.simpleName}")
                report(e.message ?: "Failed", isError = true)
            } finally {
                releaseWakeLock()
                pidFile.delete()
                withContext(NonCancellable) { runCatching { refreshNow() } }
                _state.update { it.copy(busy = false, task = null, progress = null) }
            }
        }
    }

    private fun appendLog(line: String) = _state.update { it.copy(log = (it.log + line).takeLast(400)) }

    private fun report(msg: String, isError: Boolean = false) = _state.update { it.copy(message = msg, isError = isError) }

    private fun acquireWakeLock() {
        runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CineCode:rea-video-setup").apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private suspend fun killTree(root: Int) {
        fun children(): Map<Int, List<Int>> = File("/proc").listFiles().orEmpty().mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            val stat = runCatching { File(dir, "stat").readText() }.getOrNull() ?: return@mapNotNull null
            val ppid = stat.substringAfterLast(')').trim().split(' ').getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            ppid to pid
        }.groupBy({ it.first }, { it.second })

        val out = mutableListOf(root)
        val map = children()
        var i = 0
        while (i < out.size) { out.addAll(map[out[i]].orEmpty()); i++ }
        out.forEach { runCatching { Os.kill(it, OsConstants.SIGTERM) } }
        kotlinx.coroutines.delay(1500)
        out.forEach { pid -> if (File("/proc/$pid").exists()) runCatching { Os.kill(pid, OsConstants.SIGKILL) } }
    }

    private suspend fun httpGet(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "CineCode-AI/${BuildConfig.VERSION_NAME}").build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download failed HTTP ${resp.code}: $url")
            resp.body?.string() ?: throw IllegalStateException("Empty response: $url")
        }
    }
}
