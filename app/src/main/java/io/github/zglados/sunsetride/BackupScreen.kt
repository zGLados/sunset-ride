package io.github.zglados.sunsetride

import android.content.Context
import android.net.Uri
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
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.Instant

fun backupName() = "sunset-ride-backup-${date(Instant.now(), "yyyy-MM-dd-HHmm")}.zip"

suspend fun saveBackup(context: Context, settings: BackupSettings, out: OutputStream) = withContext(Dispatchers.IO) {
    val database = RideDatabase.get(context)
    val backup = Backup(Instant.now(), settings, database.strava().all(), database.recordings().finished(), ProfilePicture.bytes(context))
    writeBackup(backup, out) { database.recordings().points(it.id) }
}

/** Adds the rides of a backup that are not on this phone yet: all of them or, after an error, none. */
suspend fun loadBackup(context: Context, file: File): Backup = withContext(Dispatchers.IO) {
    val database = RideDatabase.get(context)
    val dao = database.recordings()
    val backup = database.withTransaction {
        val here = (dao.finished() + listOfNotNull(dao.unfinished())).map { it.startMillis }.toSet()
        val newIds = mutableMapOf<Long, Long>()
        val backup = file.inputStream().use { input ->
            readBackup(
                input,
                { all -> for (r in all) if (r.startMillis !in here) newIds[r.id] = dao.add(r.copy(id = 0)) },
                { points -> newIds[points.first().recordingId]?.let { id -> dao.addPoints(points.map { it.copy(recordingId = id) }) } },
            )
        }
        val known = database.strava().all().map { it.id }.toSet()
        database.strava().save(backup.imported.filter { it.id !in known })
        backup
    }
    backup.picture?.let { ProfilePicture.restore(context, it) }
    AppLog.add("Backup of ${backup.created} loaded: ${backup.recordings.size} recordings, ${backup.imported.size} imported rides")
    backup
}

/** A copy inside the app: the file may be in a cloud, and it is read twice. */
private fun copyOf(context: Context) = File(context.cacheDir, "backup.zip")

@Composable
fun BackupScreen(app: AppData, recording: Boolean, settings: () -> BackupSettings, onLoaded: (BackupSettings) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<Backup?>(null) }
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
            } catch (e: ImportException) {
                e.message
            } catch (e: Exception) {
                AppLog.add("Backup failed", e)
                "${e.javaClass.simpleName}: ${e.message}"
            } finally {
                busy = false
            }
        }
    }
    fun forget() {
        preview = null
        copyOf(context).delete()
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) work {
            saveBackup(context, settings(), checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "The file cannot be written" })
            "Backup saved."
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) work {
            try {
                preview = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw ImportException("The file cannot be opened.")
                    input.use { from -> copyOf(context).outputStream().use { from.copyTo(it) } }
                    copyOf(context).inputStream().use { readBackup(it) }
                }
            } catch (e: Exception) {
                copyOf(context).delete()
                throw e
            }
            null
        }
    }
    Page("Backup", onBack, "Settings") {
        val p = preview
        if (p == null) {
            item {
                Card("Save", Mint) {
                    Text("One file for a new phone: rides recorded here, imported Strava rides, goals, pauses, reminder, badges and profile picture.", color = Soft)
                    Text("It contains your GPS tracks and shows where you live. Keep it private.", color = Warn)
                    Action(if (busy) "Please wait…" else "Save backup", main = true, enabled = !busy) { save.launch(backupName()) }
                }
            }
            item {
                Card("Load", Ink) {
                    Text("Adds the rides that are missing on this phone. You see what is in the file first.", color = Soft)
                    if (recording) Text("Finish your recording first.", color = Warn)
                    Action("Choose backup file", enabled = !busy && !recording) {
                        pick.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    }
                }
            }
        } else {
            item {
                Card("Check before loading", Mint) {
                    val recorded = app.recordings.map { it.startMillis }.toSet()
                    val imported = app.imported.map { it.id }.toSet()
                    fun count(all: Int, new: Int) = if (new == all) "$new" else "$new, ${all - new} already here"
                    Line("Saved on", date(p.created))
                    Line("New recorded rides", count(p.recordings.size, p.recordings.count { it.startMillis !in recorded }))
                    Line("New imported rides", count(p.imported.size, p.imported.count { it.id !in imported }))
                    Text("Goals and reminder of this phone are replaced.", color = Soft)
                    Action(if (busy) "Loading…" else "Load backup", main = true, enabled = !busy && !recording) {
                        work {
                            val loaded = loadBackup(context, copyOf(context))
                            onLoaded(loaded.settings)
                            forget()
                            "Backup loaded."
                        }
                    }
                    Action("Cancel", enabled = !busy) { forget() }
                }
            }
        }
        message?.let { item { Note(it) } }
        item {
            Card("Health Connect", Ink) {
                Text(
                    "Rides from other apps and your weight are not in this file. Move them in Health Connect itself: " +
                        "Manage data, Backup and restore (Android 14 or newer).",
                    color = Soft,
                )
            }
        }
    }
}
