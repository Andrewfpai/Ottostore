package app.ottostore

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class Installed(val versionCode: Long, val versionName: String, val installer: String?)

sealed interface Remote {
    data object Checking : Remote
    data object NotPublished : Remote
    data class Failed(val message: String) : Remote
    data class Available(val release: Release) : Remote
}

/** What Ottostore is doing with an app right now. */
sealed interface Op {
    data object Idle : Op
    data object Queued : Op
    data class Downloading(val read: Long, val total: Long) : Op
    data object Installing : Op
    /** Android wants the user to confirm; [intent] opens its confirm screen. */
    data class NeedsConfirm(val intent: Intent, val sessionId: Int) : Op
    data class Failed(val message: String) : Op
}

data class AppRow(
    val app: CatalogApp,
    val installed: Installed?,
    val remote: Remote,
    val op: Op,
) {
    val release: Release? get() = (remote as? Remote.Available)?.release
    val isSelf: Boolean get() = app.packageName == BuildConfig.APPLICATION_ID
    val hasUpdate: Boolean
        get() {
            val r = release ?: return false
            val i = installed ?: return false
            return r.versionCode > i.versionCode && r.minSdk <= Build.VERSION.SDK_INT
        }
    val canInstall: Boolean
        get() = installed == null && release != null && release!!.minSdk <= Build.VERSION.SDK_INT
    val busy: Boolean get() = op is Op.Queued || op is Op.Downloading || op is Op.Installing || op is Op.NeedsConfirm
}

/** The result of one install attempt, for callers that wait (Update all, the background worker). */
enum class InstallOutcome { Installed, NeedsUser, Failed, NeedsPermission }

/** Everything Ottostore knows and does, shared by the screen and the background worker. */
@SuppressLint("StaticFieldLeak") // holds the application context only
object Store {
    private lateinit var ctx: Context
    lateinit var settings: Settings
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val installLock = Mutex()
    private val waiters = ConcurrentHashMap<String, CompletableDeferred<InstallOutcome>>()

    private val _rows = MutableStateFlow<List<AppRow>>(emptyList())
    val rows: StateFlow<List<AppRow>> = _rows.asStateFlow()

    /** Why the last check didn't fully work (the list then shows what Ottostore knew before), or null. */
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** A confirm screen waiting to be shown as soon as Ottostore is on screen. */
    private val _confirmRequest = MutableStateFlow<Intent?>(null)
    val confirmRequest: StateFlow<Intent?> = _confirmRequest.asStateFlow()

    /** Counts installs that finished, so the screen can react (e.g. ask for notifications once). */
    private val _successes = MutableStateFlow(0)
    val successes: StateFlow<Int> = _successes.asStateFlow()

    /** True while Ottostore's screen is visible (set by MainActivity). */
    @Volatile var foreground = false

    fun init(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext
        settings = Settings(ctx)
        _rows.value = CATALOG.map { AppRow(it, installedInfo(it.packageName), Remote.Checking, Op.Idle) }
    }

    fun canInstallPackages(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    // ---------- state ----------

    private fun updateRow(pkg: String, f: (AppRow) -> AppRow) {
        _rows.update { list -> list.map { if (it.app.packageName == pkg) f(it) else it } }
    }

    private fun setOp(pkg: String, op: Op) = updateRow(pkg) { it.copy(op = op) }

    fun clearFailure(pkg: String) = updateRow(pkg) { if (it.op is Op.Failed) it.copy(op = Op.Idle) else it }

    fun refreshInstalled() {
        _rows.update { list ->
            list.map { row ->
                val now = installedInfo(row.app.packageName)
                // A confirm whose session has ended (the user backed out) shouldn't linger.
                val op = row.op
                val stale = op is Op.NeedsConfirm &&
                    ctx.packageManager.packageInstaller.getSessionInfo(op.sessionId) == null
                if (stale) waiters[row.app.packageName]?.complete(InstallOutcome.Failed)
                row.copy(installed = now, op = if (stale) Op.Idle else op)
            }
        }
    }

    /** The user chose not to finish an install that was waiting for their confirmation. */
    fun cancelConfirm(pkg: String) {
        val op = _rows.value.firstOrNull { it.app.packageName == pkg }?.op as? Op.NeedsConfirm ?: return
        runCatching { ctx.packageManager.packageInstaller.abandonSession(op.sessionId) }
        Notifications.cancelConfirm(ctx)
        finish(pkg, Op.Idle, InstallOutcome.Failed)
    }

    @Suppress("DEPRECATION")
    private fun installedInfo(pkg: String): Installed? = try {
        val pm = ctx.packageManager
        val info: PackageInfo = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            pm.getPackageInfo(pkg, 0)
        }
        val installer = try {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
            else pm.getInstallerPackageName(pkg)
        } catch (e: Exception) {
            null
        }
        Installed(info.longVersionCode, info.versionName ?: "", installer)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /** Checks every app's newest release. Safe to call often: unchanged answers are free 304s. */
    suspend fun refresh() {
        if (!_refreshing.compareAndSet(false, true)) return
        try {
            refreshInstalled()
            val problems = java.util.concurrent.ConcurrentLinkedQueue<String>()
            CATALOG.map { app ->
                scope.async {
                    val remote = try {
                        when (val l = GitHub.latest(ctx, app.repo)) {
                            is Latest.Found -> {
                                l.stale?.let { problems += it }
                                Remote.Available(l.release)
                            }
                            Latest.NotPublished -> Remote.NotPublished
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FriendlyException) {
                        Remote.Failed(e.message ?: "Couldn't check.").also { problems += it.message }
                    } catch (e: Exception) {
                        Remote.Failed("The release information couldn't be read.").also { problems += it.message }
                    }
                    updateRow(app.packageName) { row ->
                        // Keep showing the last good answer if only this check failed.
                        if (remote is Remote.Failed && row.remote is Remote.Available) row else row.copy(remote = remote)
                    }
                }
            }.awaitAll()
            _problem.value = problems.firstOrNull()
            // "Checked just now" only when the check really worked.
            if (problems.isEmpty()) settings.lastChecked = System.currentTimeMillis()
        } finally {
            _refreshing.value = false
        }
    }

    fun refreshInBackground() {
        scope.launch { refresh() }
    }

    // ---------- installing ----------

    /** Starts installing or updating [pkg] without waiting. */
    fun startInstall(pkg: String) {
        val row = _rows.value.firstOrNull { it.app.packageName == pkg } ?: return
        if (row.busy) return
        setOp(pkg, Op.Queued)
        scope.launch { install(pkg) }
    }

    fun updateAll() {
        _rows.value.filter { it.hasUpdate && !it.busy }
            // Ottostore last: updating itself restarts it.
            .sortedBy { it.isSelf }
            .forEach { startInstall(it.app.packageName) }
    }

    /** Downloads, checks and installs [pkg]. One install runs at a time; others wait their turn. */
    suspend fun install(pkg: String): InstallOutcome {
        if (!canInstallPackages()) {
            setOp(pkg, Op.Idle)
            return InstallOutcome.NeedsPermission
        }
        setOp(pkg, Op.Queued)
        return installLock.withLock {
            val row = _rows.value.firstOrNull { it.app.packageName == pkg }
            val release = row?.release
            if (row == null || release == null) {
                setOp(pkg, Op.Idle)
                return@withLock InstallOutcome.Failed
            }
            val file = File(ctx.cacheDir, "downloads/${pkg}-${release.versionCode}.apk")
            try {
                setOp(pkg, Op.Downloading(0, release.apkSize))
                val sha = GitHub.download(release.apkUrl, file) { read, total ->
                    setOp(pkg, Op.Downloading(read, if (total > 0) total else release.apkSize))
                }
                if (!sha.equals(release.sha256, ignoreCase = true)) {
                    throw FriendlyException("The download was damaged on the way (its checksum didn't match). Try again.")
                }
                checkArchive(file, row.app, release)
                setOp(pkg, Op.Installing)
                val waiter = CompletableDeferred<InstallOutcome>()
                waiters[pkg] = waiter
                commitSession(file, pkg)
                file.delete()
                waiter.await()
            } catch (e: CancellationException) {
                setOp(pkg, Op.Idle)
                throw e
            } catch (e: FriendlyException) {
                setOp(pkg, Op.Failed(e.message ?: "Something went wrong."))
                InstallOutcome.Failed
            } catch (e: Exception) {
                setOp(pkg, Op.Failed("Something went wrong while installing. Try again."))
                InstallOutcome.Failed
            } finally {
                waiters.remove(pkg)
                file.delete()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun checkArchive(file: File, app: CatalogApp, release: Release) {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(file.path, flags)
        } ?: throw FriendlyException("The downloaded file isn't a working app.")
        if (info.packageName != app.packageName || info.packageName != release.packageName) {
            throw FriendlyException("The download is a different app (${info.packageName}), so Ottostore won't install it.")
        }
        // If the signer differs from the installed app, say so now instead of after Android refuses.
        if (Build.VERSION.SDK_INT >= 28) {
            val newSigners = info.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
            val installedSigners = try {
                val i = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                i.signingInfo?.let { s ->
                    (if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory)
                        ?.map { it.toCharsString() }?.toSet()
                }
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
            if (!newSigners.isNullOrEmpty() && !installedSigners.isNullOrEmpty() &&
                newSigners.none { it in installedSigners }
            ) {
                throw FriendlyException(SIGNATURE_MESSAGE)
            }
        }
    }

    private fun commitSession(file: File, pkg: String) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(pkg)
            setSize(file.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            // Updates of apps Ottostore installed itself go through without a prompt (Android 12+).
            if (Build.VERSION.SDK_INT >= 31) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            // setRequestUpdateOwnership(true) (Android 14+) is left off on purpose: it would make
            // Android ask before anything else (adb, a file manager) installs over these apps.
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                val intent = Intent(ctx, InstallReceiver::class.java)
                    .setAction(InstallReceiver.ACTION)
                    .putExtra(InstallReceiver.EXTRA_PKG, pkg)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
                session.commit(pi.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }

    /** Called by [InstallReceiver] with each status Android reports for a session. */
    fun onInstallStatus(pkg: String, status: Int, sessionId: Int, message: String?, confirm: Intent?) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirm == null) {
                    finish(pkg, Op.Failed("Android didn't let the install continue."), InstallOutcome.Failed)
                    return
                }
                setOp(pkg, Op.NeedsConfirm(confirm, sessionId))
                if (foreground) {
                    _confirmRequest.value = confirm
                } else {
                    Notifications.confirmNeeded(ctx, nameOf(pkg))
                    // Don't hold up other installs for a prompt nobody is looking at.
                    waiters[pkg]?.complete(InstallOutcome.NeedsUser)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Notifications.cancelConfirm(ctx)
                finish(pkg, Op.Idle, InstallOutcome.Installed)
                refreshInstalled()
                _successes.update { it + 1 }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> finish(pkg, Op.Idle, InstallOutcome.Failed)
            else -> finish(pkg, Op.Failed(failureMessage(status, message)), InstallOutcome.Failed)
        }
    }

    private fun finish(pkg: String, op: Op, outcome: InstallOutcome) {
        setOp(pkg, op)
        waiters[pkg]?.complete(outcome)
    }

    fun confirmShown() {
        _confirmRequest.value = null
    }

    /** Puts a waiting confirm screen back in front, e.g. after the user dismissed it. */
    fun showConfirm(pkg: String) {
        val op = _rows.value.firstOrNull { it.app.packageName == pkg }?.op as? Op.NeedsConfirm ?: return
        _confirmRequest.value = op.intent
    }

    /** Confirm screens left waiting (e.g. the notification brought Ottostore back). */
    fun pendingConfirm(): Intent? = _rows.value.firstNotNullOfOrNull { (it.op as? Op.NeedsConfirm)?.intent }

    fun nameOf(pkg: String) = CATALOG.firstOrNull { it.packageName == pkg }?.name ?: pkg

    /** True if Android will most likely let Ottostore update this app with no prompt. */
    fun canUpdateSilently(row: AppRow): Boolean =
        Build.VERSION.SDK_INT >= 31 && row.installed?.installer == BuildConfig.APPLICATION_ID

    const val SIGNATURE_MESSAGE =
        "This version was signed with a different key, so Android won't install it over the one you have. " +
            "Back up the app's data, uninstall it, then install again."

    private fun failureMessage(status: Int, message: String?): String = when (status) {
        PackageInstaller.STATUS_FAILURE_CONFLICT,
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
            if (message?.contains("downgrade", ignoreCase = true) == true) {
                "The version you have is newer than this one, so Android won't replace it."
            } else if (message?.contains("sdk", ignoreCase = true) == true && status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
                "This version doesn't work on your version of Android."
            } else {
                SIGNATURE_MESSAGE
            }
        PackageInstaller.STATUS_FAILURE_STORAGE -> "There isn't enough free space on the phone. Free some up and try again."
        PackageInstaller.STATUS_FAILURE_INVALID -> "The downloaded file isn't a working app. Try again later."
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the install. Check that Ottostore may install apps."
        else -> "Android couldn't install it." + (message?.let { " ($it)" } ?: "")
    }

    /** Called by the background worker: works out what to update and what to tell the user. */
    suspend fun backgroundCheck(unmetered: Boolean) = withContext(Dispatchers.Default) {
        refresh()
        val updates = _rows.value.filter { it.hasUpdate }
        if (updates.isEmpty()) return@withContext
        val auto = settings.autoUpdate && (!settings.wifiOnly || unmetered) && canInstallPackages()
        val waiting = mutableListOf<String>()
        val done = mutableListOf<String>()
        // Ottostore updates itself last: installing it ends this process.
        for (row in updates.sortedBy { it.isSelf }) {
            val label = "${row.app.name} ${row.release?.versionName.orEmpty()}".trim()
            if (auto && canUpdateSilently(row)) {
                // Say what was already updated before this process is replaced.
                if (row.isSelf) { Notifications.updated(ctx, done.toList()); done.clear() }
                if (install(row.app.packageName) == InstallOutcome.Installed) done += label else waiting += label
            } else {
                waiting += label
            }
        }
        Notifications.updated(ctx, done)
        Notifications.updatesReady(ctx, waiting)
    }
}
