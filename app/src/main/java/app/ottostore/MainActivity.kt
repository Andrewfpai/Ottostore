package app.ottostore

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import app.ottostore.ui.Action
import app.ottostore.ui.DetailScreen
import app.ottostore.ui.HomeScreen
import app.ottostore.ui.PermissionScreen
import app.ottostore.ui.SettingsScreen
import app.ottostore.ui.theme.LocalColors
import app.ottostore.ui.theme.OttostoreTheme
import kotlinx.coroutines.launch

private sealed interface Screen {
    data object Home : Screen
    data class Detail(val pkg: String) : Screen
    data object Settings : Screen
    data object Permission : Screen
}

class MainActivity : ComponentActivity() {
    /** Bumped on every resume, so the screen re-reads permissions and installed apps. */
    private val resumeTick = mutableIntStateOf(0)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = Store.refreshInstalled()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Store.init(this)
        setContent {
            OttostoreTheme(dark = isSystemInDarkTheme()) {
                Box(Modifier.fillMaxSize().background(LocalColors.current.bg)) {
                    App()
                }
            }
        }
        if (savedInstanceState == null) Store.refreshInBackground()
    }

    override fun onStart() {
        super.onStart()
        Store.foreground = true
        // Coming back to Ottostore from the recent apps: check again unless it just did.
        if (System.currentTimeMillis() - Store.settings.lastChecked > 60_000) Store.refreshInBackground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Brought back by a "tap to finish installing" notification: show the waiting prompt.
        Store.pendingConfirm()?.let { pending ->
            if (Store.confirmRequest.value == null) {
                Store.rows.value.firstOrNull { it.op is Op.NeedsConfirm }?.let { Store.showConfirm(it.app.packageName) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Store.refreshInstalled()
        Notifications.cancelAll(this)
        resumeTick.intValue++
    }

    override fun onStop() {
        super.onStop()
        Store.foreground = false
        unregisterReceiver(packageReceiver)
    }

    @Composable
    private fun App() {
        val rows by Store.rows.collectAsState()
        val refreshing by Store.refreshing.collectAsState()
        val problem by Store.problem.collectAsState()
        val confirm by Store.confirmRequest.collectAsState()
        val tick = resumeTick.intValue
        val scope = rememberCoroutineScope()
        val settings = Store.settings

        val stack = remember {
            mutableStateListOf<Screen>(Screen.Home).apply {
                if (!Store.canInstallPackages() && !settings.seenInstallIntro) add(Screen.Permission)
            }
        }
        var pendingInstall by remember { mutableStateOf<String?>(null) }
        var autoUpdate by remember { mutableStateOf(settings.autoUpdate) }
        var wifiOnly by remember { mutableStateOf(settings.wifiOnly) }
        var notificationsGranted by remember { mutableStateOf(notificationsAllowed()) }
        val canInstall = remember(tick) { Store.canInstallPackages() }

        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            notificationsGranted = it
        }
        fun askNotificationsOnce() {
            if (Build.VERSION.SDK_INT >= 33 && !settings.askedNotifications && !notificationsAllowed()) {
                settings.askedNotifications = true
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // After the first install finishes, ask once whether Ottostore may post update notices.
        val successes by Store.successes.collectAsState()
        LaunchedEffect(successes) { if (successes > 0) askNotificationsOnce() }

        // Show Android's confirm screen as soon as one is waiting.
        LaunchedEffect(confirm) {
            val intent = confirm ?: return@LaunchedEffect
            Store.confirmShown()
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                // Nothing to show; the session will time out on its own.
            }
        }

        // Back from Android's "install unknown apps" screen with permission: carry on.
        LaunchedEffect(tick) {
            notificationsGranted = notificationsAllowed()
            if (Store.canInstallPackages()) {
                if (stack.lastOrNull() == Screen.Permission) {
                    settings.seenInstallIntro = true
                    stack.removeAt(stack.lastIndex)
                }
                pendingInstall?.let { pendingInstall = null; Store.startInstall(it) }
            }
        }

        fun openUnknownSources() {
            try {
                startActivity(
                    Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                )
            } catch (e: ActivityNotFoundException) {
                startActivity(Intent(AndroidSettings.ACTION_SECURITY_SETTINGS))
            }
        }

        fun act(row: AppRow, action: Action) {
            val pkg = row.app.packageName
            when (action) {
                Action.Install, Action.Update -> {
                    Store.clearFailure(pkg)
                    if (!Store.canInstallPackages()) {
                        pendingInstall = pkg
                        if (stack.lastOrNull() != Screen.Permission) stack.add(Screen.Permission)
                    } else {
                        Store.startInstall(pkg)
                    }
                }
                Action.Open -> packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
                Action.Continue -> Store.showConfirm(pkg)
                Action.Retry -> Store.startInstall(pkg)
                Action.None -> {}
            }
        }

        val canOpen: (String) -> Boolean = { pkg -> packageManager.getLaunchIntentForPackage(pkg) != null }

        BackHandler(enabled = stack.size > 1) {
            if (stack.last() == Screen.Permission) settings.seenInstallIntro = true
            stack.removeAt(stack.lastIndex)
        }

        when (val screen = stack.last()) {
            Screen.Home -> HomeScreen(
                rows = rows,
                refreshing = refreshing,
                lastChecked = remember(refreshing, tick) { settings.lastChecked },
                problem = problem,
                canOpen = canOpen,
                onRefresh = { scope.launch { Store.refresh() } },
                onOpenDetail = { stack.add(Screen.Detail(it)) },
                onAction = ::act,
                onUpdateAll = {
                    if (!Store.canInstallPackages()) {
                        stack.add(Screen.Permission)
                    } else {
                        Store.updateAll()
                    }
                },
                onSettings = { stack.add(Screen.Settings) },
            )
            is Screen.Detail -> {
                val row = rows.firstOrNull { it.app.packageName == screen.pkg }
                if (row == null) {
                    stack.removeAt(stack.lastIndex)
                } else {
                    DetailScreen(
                        row = row,
                        canOpen = remember(row.installed) { canOpen(row.app.packageName) },
                        onBack = { stack.removeAt(stack.lastIndex) },
                        onAction = { act(row, it) },
                        onCancelConfirm = { Store.cancelConfirm(row.app.packageName) },
                        onUninstall = {
                            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${row.app.packageName}")))
                        },
                    )
                }
            }
            Screen.Settings -> SettingsScreen(
                autoUpdate = autoUpdate,
                wifiOnly = wifiOnly,
                canInstall = canInstall,
                notificationsOff = Build.VERSION.SDK_INT >= 33 && !notificationsGranted,
                version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                onBack = { stack.removeAt(stack.lastIndex) },
                onAutoUpdate = {
                    autoUpdate = it; settings.autoUpdate = it
                    if (it) askNotificationsOnce()
                },
                onWifiOnly = { wifiOnly = it; settings.wifiOnly = it },
                onAllowInstall = { openUnknownSources() },
                onAllowNotifications = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        if (!settings.askedNotifications) {
                            settings.askedNotifications = true
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            startActivity(
                                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName)
                            )
                        }
                    }
                },
                onCheckNow = { scope.launch { Store.refresh() } },
            )
            Screen.Permission -> PermissionScreen(
                onAllow = { openUnknownSources() },
                onLater = {
                    settings.seenInstallIntro = true
                    pendingInstall = null
                    stack.removeAt(stack.lastIndex)
                },
            )
        }
    }

    private fun notificationsAllowed(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}
