package io.github.zglados.sunsetride

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant

/** Which map is below the route, and the downloads. */
@Composable
fun MapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val maps = remember { Maps(context) }
    var mode by remember { mutableStateOf(maps.mode) }
    var chosen by remember { mutableStateOf(maps.mode) }
    var wifiOnly by remember { mutableStateOf(true) }
    var changes by remember { mutableIntStateOf(0) }
    var download by remember { mutableStateOf<MapDownload?>(null) }
    var here by remember { mutableStateOf<Map<Region, Instant?>>(emptyMap()) }
    var tooBig by remember { mutableStateOf<Region?>(null) }

    fun use(new: MapMode) {
        maps.mode = new
        mode = new
        chosen = new
    }
    LaunchedEffect(changes) {
        while (true) {
            val before = download
            download = withContext(Dispatchers.IO) { maps.update() }
            if (before != null && download == null || here.isEmpty()) {
                here = withContext(Dispatchers.IO) {
                    Maps.REGIONS.mapNotNull { region -> maps.file(region)?.let { region to Maps.dateOf(it) } }.toMap()
                }
            }
            if (download == null || download?.failed == true) break
            delay(1000)
        }
    }
    fun changed() {
        here = emptyMap()
        changes++
    }

    Page("Map", onBack, "Settings") {
        item {
            Card("Below your route", Mint) {
                Choice(listOf(MapMode.OFF to "No map", MapMode.LIVE to "Live", MapMode.FILE to "Download"), chosen) {
                    if (it == MapMode.LIVE) chosen = it else use(it)
                }
                when (chosen) {
                    MapMode.OFF -> Text("Only the line of your route. The app does not use the internet.", color = Soft)
                    MapMode.LIVE -> {
                        Text("Loads the parts you look at from openstreetmap.org and keeps them for a while. Uses mobile data on the way.", color = Soft)
                        Text("The server sees your internet address and which parts of the map you load, so roughly where you ride.", color = Warn)
                        if (mode == MapMode.LIVE) Text("Live map is on.", color = Ink) else Action("Turn on", main = true) { use(MapMode.LIVE) }
                    }
                    MapMode.FILE -> Text(
                        if (here.isEmpty()) "Choose a region below. Until then you see only the line." else "Works without a connection. Nobody sees where you ride.",
                        color = Soft,
                    )
                }
            }
        }
        if (chosen == MapMode.FILE) {
            download?.let { d ->
                item {
                    Card(d.region.name, if (d.failed) Warn else Mint) {
                        val done = "${d.bytes / 1_000_000} of ${if (d.total > 0) d.total / 1_000_000 else d.region.megabytes} MB"
                        Text(if (d.failed) "The download has failed." else if (d.waiting) "Waiting for a connection. $done" else "Downloading, $done", color = Ink)
                        if (d.failed) {
                            Action("Try again", main = true) { maps.download(d.region, wifiOnly); changed() }
                        } else {
                            Text("It goes on when you close the app.", color = Soft)
                        }
                        Action("Cancel") { maps.cancel(); download = null; changed() }
                    }
                }
            }
            if (here.isNotEmpty()) {
                item { Heading("On this phone") }
                for ((region, day) in here) item(region.id) {
                    var sure by remember { mutableStateOf(false) }
                    Card(region.name, Ink) {
                        val size = (maps.file(region)?.length() ?: 0) / 1_000_000
                        Text("$size MB" + (day?.let { ", map of ${date(it, "d MMM yyyy")}" } ?: ", cannot be read"), color = Soft)
                        if (download == null) Action("Download again") { maps.download(region, wifiOnly); changed() }
                        Action(if (sure) "Tap again to delete" else "Delete") {
                            if (sure) {
                                maps.delete(region)
                                changed()
                            } else {
                                sure = true
                            }
                        }
                    }
                }
            }
            item { Heading("Download a region") }
            item { Choice(listOf(true to "Wi-Fi only", false to "Also mobile data"), wifiOnly) { wifiOnly = it } }
            tooBig?.let { item { Note("Not enough free memory for ${it.name}.") } }
            for (region in Maps.REGIONS) if (region !in here && region != download?.region) item("new-${region.id}") {
                Card(region.name, Ink, if (download != null) null else ({
                    tooBig = region.takeIf { !maps.hasSpaceFor(it) }
                    if (tooBig == null) {
                        maps.download(region, wifiOnly)
                        changed()
                    }
                })) { Text("About ${region.megabytes} MB", color = Soft) }
            }
        }
        item {
            Card("Where the maps come from", Ink) {
                Text(
                    "Map data © OpenStreetMap contributors, Open Database License. The regions are made by the mapsforge project and come from a " +
                        "server of the Esslingen University of Applied Sciences. Your rides and your weight are never uploaded.",
                    color = Soft,
                )
                Action("openstreetmap.org/copyright") {
                    try {
                        browser.openUri("https://www.openstreetmap.org/copyright")
                    } catch (_: IllegalArgumentException) {
                        // no browser
                    }
                }
            }
        }
    }
}
