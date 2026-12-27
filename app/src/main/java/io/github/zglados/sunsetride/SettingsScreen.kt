package io.github.zglados.sunsetride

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(app: AppData, open: (Screen) -> Unit, onBack: () -> Unit) = Page("Settings", onBack) {
    item {
        Card("Import & Health Connect", Ink, { open(Screen.DATA) }, { IconSpot(Icons.IMPORT, Ink) }) {
            Text("Add old rides from Strava, check what Health Connect delivers", color = Soft)
        }
    }
    item { TestDataCard(app) }
}

@Composable
private fun TestDataCard(app: AppData) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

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
    Card("Test data", Mint) {
        Text(
            "A ZIP file that helps to find errors: rides, weight, goals, phone model and a log of what the app did. " +
                "Nothing is sent by itself, you choose who gets it.",
            color = Soft,
        )
        Choice(listOf(false to "No GPS tracks", true to "With GPS tracks"), tracks) { tracks = it }
        if (tracks) Text("The tracks show where you live. Only share them with people you trust.", color = Warn)
        Action(if (busy) "Collecting…" else "Share test data", main = true, enabled = !busy) {
            work { context.startActivity(shareTestData(context, app, tracks)); null }
        }
        Action("Save on this phone", enabled = !busy) { save.launch(testDataName()) }
        message?.let { Text(it, color = Ink) }
    }
}
