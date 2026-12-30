package io.github.zglados.sunsetride

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(app: AppData, open: (Screen) -> Unit, onBack: () -> Unit) = Page("Settings", onBack) {
    item {
        Card("Reminder & widget", Ink, { open(Screen.REMINDER) }, { IconSpot(Icons.BELL, Ink) }) {
            Text("Notification before the window ends, home screen widget", color = Soft)
        }
    }
    item { LiveNotificationCard() }
    item { LockScreenCard() }
    item {
        Card("Map", Ink, { open(Screen.MAP) }, { IconSpot(Icons.MAP, Ink) }) {
            Text("Choose or download a map for your route", color = Soft)
        }
    }
    item {
        Card("Import & Health Connect", Ink, { open(Screen.DATA) }, { IconSpot(Icons.IMPORT, Ink) }) {
            Text("Add old rides from Strava, check what Health Connect delivers", color = Soft)
        }
    }
    item {
        Card("Backup", Ink, { open(Screen.BACKUP) }, { IconSpot(Icons.BACKUP, Ink) }) {
            Text("Take your rides and goals to a new phone", color = Soft)
        }
    }
    item { UpdateCard() }
    item { TestDataCard(app) }
}

@Composable
private fun LiveNotificationCard() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var on by remember { mutableStateOf(store.liveNotification) }
    Card("Ride data in the notification", Ink) {
        Text(
            "Speed, distance and ride time while you record, also on the lock screen without unlocking. " +
                "With Android 16 or newer some phones show them on the always-on display too.",
            color = Soft,
        )
        Choice(listOf(true to "On", false to "Off"), on) {
            store.liveNotification = it
            on = it
        }
        // Not remembered: the user may come back from Android's settings
        if (on && Build.VERSION.SDK_INT >= 36 && !context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()) {
            Text("Live updates are turned off for this app.", color = Warn)
            Action("Open Android's settings") {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
    }
}

@Composable
private fun LockScreenCard() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var on by remember { mutableStateOf(store.overLockScreen) }
    Card("Recording over the lock screen", Ink) {
        Text("Wake the phone and see speed and map at once. Leave the recording open when you turn the screen off.", color = Soft)
        Choice(listOf(true to "On", false to "Off"), on) {
            store.overLockScreen = it
            on = it
        }
        if (on) Text("Anyone holding your phone can see the map and pause or finish the ride. The rest of the app stays locked.", color = Warn)
    }
}

private const val RELEASES = "https://github.com/zGLados/sunset-ride/releases/latest"

/** The browser does the download. The app does not ask for new versions: it uses the internet for maps only. */
@Composable
private fun UpdateCard() {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    var failed by remember { mutableStateOf(false) }
    fun open(address: String) {
        failed = try {
            browser.openUri(address)
            false
        } catch (_: IllegalArgumentException) {
            true
        }
    }
    Card("App version", Ink) {
        Text("Installed: $version", color = Ink)
        Text("Your browser downloads the newest version. Open the file to install it over this one, your data stays.", color = Soft)
        Action("Download newest version") { open("$RELEASES/download/sunset-ride.apk") }
        Action("What is new?") { open(RELEASES) }
        if (failed) Text("No browser found.", color = Warn)
    }
}

@Composable
private fun TestDataCard(app: AppData) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val store = remember { Store(context) }
    var steps by remember { mutableStateOf(store.logSteps && Steps.allowed(context)) }
    var refused by remember { mutableStateOf(false) }

    fun logSteps(on: Boolean) {
        store.logSteps = on
        steps = on
        AppLog.add("Steps in the test data: ${if (on) "on" else "off"}, allowed: ${Steps.allowed(context)}")
    }
    val askSteps = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        logSteps(granted)
    }

    fun work(action: suspend () -> String?) {
        scope.launch {
            busy = true
            message = null
            message = try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.add("Test data failed", e)
                "${e.javaClass.simpleName}: ${e.message}"
            } finally {
                busy = false
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) work {
            writeTestData(context, app, tracks, checkNotNull(context.contentResolver.openOutputStream(uri)) { "The file cannot be written" })
            "Saved."
        }
    }
    Card("Test data", Ink) {
        Text(
            "A ZIP file that helps to find errors: rides, weight, goals, phone model and a log of what the app did. " +
                "Nothing is sent by itself, you choose who gets it.",
            color = Soft,
        )
        Choice(listOf(false to "No GPS tracks", true to "With GPS tracks"), tracks) { tracks = it }
        if (tracks) Text("The tracks show where you live. Only share them with people you trust.", color = Warn)
        if (remember { Steps.available(context) }) {
            Text(
                "Steps while you record help to tell riding from walking later. They do not change your rides yet. " +
                    "Android asks for access to your physical activity.",
                color = Soft,
            )
            Choice(listOf(false to "No steps", true to "With steps"), steps) { on ->
                refused = false
                if (on && !Steps.allowed(context)) askSteps.launch(Manifest.permission.ACTIVITY_RECOGNITION) else logSteps(on)
            }
            if (refused) Text("Not allowed. You can change that in Android's settings for this app.", color = Warn)
        }
        Action(if (busy) "Collecting…" else "Share test data", enabled = !busy) {
            work { context.startActivity(shareTestData(context, app, tracks)); null }
        }
        Action("Save on this phone", enabled = !busy) { save.launch(testDataName()) }
        message?.let { Text(it, color = Ink) }
    }
}
