package io.github.zglados.sunsetride

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

private data class Preview(val export: StravaExport, val known: Int, val inHealthConnect: Int)

private val zipTypes = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

/** Import of the Strava export with a preview, and the totals of all rides per year. */
@Composable
fun ImportSection(health: HealthData, healthReload: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { RideDatabase.get(context).strava() }
    var reload by remember { mutableIntStateOf(0) }
    var imported by remember { mutableStateOf<List<StravaRide>>(emptyList()) }
    var healthRides by remember { mutableStateOf<List<HealthRide>>(emptyList()) }
    var preview by remember { mutableStateOf<Preview?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun work(action: suspend () -> Unit) {
        scope.launch {
            busy = true
            message = null
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = if (e is ImportException) e.message else "${e.javaClass.simpleName}: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(reload, healthReload) {
        imported = dao.all()
        try {
            healthRides = health.bikeRides()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = "Health Connect: ${e.message}"
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work {
            val export = read(context, uri)
            val ids = dao.all().map { it.id }.toSet()
            preview = Preview(
                export,
                known = export.rides.count { it.id in ids },
                inHealthConnect = export.rides.count { s -> healthRides.any { isSameRide(s, it) } },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card("Strava import", Rose) {
            Line("Imported rides", if (imported.isEmpty()) "none yet" else imported.size.toString())
            if (imported.isNotEmpty()) {
                Line("Distance", number(imported.sumOf { it.meters } / 1000, 0, "km"))
                Line("From", date(imported.last().start))
                Line("To", date(imported.first().start))
            }
            val p = preview
            if (p == null) {
                Text("Choose the ZIP file from Strava's account export. It is read on this phone only.", color = Soft)
                Action(if (busy) "Reading…" else "Import Strava export", main = true, enabled = !busy) { pick.launch(zipTypes) }
                if (imported.isNotEmpty()) {
                    Action(if (confirmDelete) "Tap again to delete" else "Delete imported rides", enabled = !busy) {
                        if (confirmDelete) work { dao.deleteAll(); reload++ }
                        confirmDelete = !confirmDelete
                    }
                }
            }
        }
        preview?.let { p ->
            Card("Check before saving", Rose) {
                Line("New rides", (p.export.rides.size - p.known).toString())
                Line("Already imported", p.known.toString())
                Line("Also in Health Connect, counted once", p.inHealthConnect.toString())
                val other = p.export.otherTypes
                Line("Other activities, skipped", other.values.sum().toString())
                if (other.isNotEmpty()) Text(other.entries.joinToString { "${it.key} ${it.value}" }, color = Soft)
                if (p.export.unreadable > 0) Line("Not readable, skipped", p.export.unreadable.toString())
                p.export.rides.maxByOrNull { it.startEpochSecond }?.let {
                    Line("Latest ride", "${it.name}, ${date(it.start)}, ${number(it.meters / 1000, 1, "km")}")
                    Text("Does this match Strava, including the time?", color = Soft)
                }
                Action("Save ${p.export.rides.size} rides", main = true, enabled = !busy && p.export.rides.isNotEmpty()) {
                    work {
                        dao.save(p.export.rides)
                        preview = null
                        reload++
                    }
                }
                Action("Cancel", enabled = !busy) { preview = null }
            }
        }
        message?.let { Note(it) }
        val years = mergeRides(healthRides, imported).groupBy { it.start.atZone(ZoneId.systemDefault()).year }
        if (years.isNotEmpty()) {
            Card("All rides", Mint) {
                for ((year, rides) in years) {
                    Line("$year", "${rides.size} rides, ${number(rides.sumOf { it.km ?: 0.0 }, 0, "km")}")
                }
            }
        }
    }
}

private suspend fun read(context: Context, uri: Uri): StravaExport = withContext(Dispatchers.IO) {
    val stream = context.contentResolver.openInputStream(uri) ?: throw ImportException("The file cannot be opened.")
    stream.use(::readStravaExport)
}
