package io.github.zglados.sunsetride

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import org.mapsforge.map.reader.MapFile
import java.io.File
import java.time.Instant

/** What is drawn below the route. Only [LIVE] and a download use the internet. */
enum class MapMode { OFF, LIVE, FILE }

/** A ready map of the mapsforge project, made from OpenStreetMap data. */
data class Region(val id: String, val name: String, val megabytes: Int)

data class MapDownload(val region: Region, val bytes: Long, val total: Long, val waiting: Boolean, val failed: Boolean)

/** Downloaded maps and the choice of the user. They are not part of any backup. */
class Maps(private val context: Context) {
    private val saved = context.getSharedPreferences("map", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val folder get() = context.getExternalFilesDir(FOLDER)

    var mode: MapMode
        get() = MapMode.entries.firstOrNull { it.name == saved.getString("mode", null) } ?: MapMode.OFF
        set(value) {
            saved.edit { putString("mode", value.name) }
            AppLog.add("Map chosen: $this")
        }

    /** For the log. */
    override fun toString() = if (mode == MapMode.FILE) "FILE ${files().map { it.nameWithoutExtension }}" else mode.name

    fun files(): List<File> = REGIONS.map { File(folder, "${it.id}.map") }.filter { it.exists() }

    fun file(region: Region): File? = File(folder, "${region.id}.map").takeIf { it.exists() }

    fun delete(region: Region) {
        file(region)?.delete()
        AppLog.add("Map deleted: ${region.id}")
    }

    fun hasSpaceFor(region: Region) = (folder?.usableSpace ?: 0) > region.megabytes * 1_100_000L

    /** Android's own download service does the work: it goes on after a lost connection and when the app is closed. */
    fun download(region: Region, wifiOnly: Boolean) {
        cancel()
        val request = DownloadManager.Request(Uri.parse("$SERVER${region.id}.map"))
            .setTitle("Map: ${region.name}")
            .setAllowedOverMetered(!wifiOnly)
            .setAllowedOverRoaming(false)
            .addRequestHeader("User-Agent", userAgent(context))
            .setDestinationInExternalFilesDir(context, FOLDER, part(region).name)
        val id = manager.enqueue(request)
        saved.edit { putLong("download", id).putString("region", region.id) }
        AppLog.add("Map download started: ${region.id}")
    }

    fun cancel() {
        val id = saved.getLong("download", -1)
        if (id >= 0) manager.remove(id) // also deletes the unfinished file
        REGIONS.forEach { part(it).delete() }
        saved.edit { remove("download").remove("region") }
    }

    /** The running or failed download. A finished one is checked and replaces the old map. Not on the main thread. */
    @Synchronized
    fun update(): MapDownload? {
        val id = saved.getLong("download", -1)
        val region = REGIONS.firstOrNull { it.id == saved.getString("region", null) }
        if (id < 0 || region == null) return null
        manager.query(DownloadManager.Query().setFilterById(id)).use { row ->
            if (!row.moveToFirst()) {
                // Cancelled in Android's own list
                cancel()
                return null
            }
            fun long(name: String) = row.getLong(row.getColumnIndexOrThrow(name))
            val status = long(DownloadManager.COLUMN_STATUS).toInt()
            var failed = status == DownloadManager.STATUS_FAILED
            if (failed) AppLog.add("Map download failed: ${region.id}, reason ${long(DownloadManager.COLUMN_REASON)}")
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                if (isMap(part(region)) && part(region).renameTo(File(folder, "${region.id}.map"))) {
                    AppLog.add("Map downloaded: ${region.id}")
                    cancel()
                    return null
                }
                AppLog.add("Map file is damaged: ${region.id}")
                failed = true
            }
            return MapDownload(
                region, long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR), long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
                waiting = status == DownloadManager.STATUS_PAUSED || status == DownloadManager.STATUS_PENDING, failed = failed,
            )
        }
    }

    private fun part(region: Region) = File(folder, "${region.id}.part")

    companion object {
        private const val FOLDER = "maps"

        /** The mirror that mapsforge recommends for downloads, at the university of applied sciences in Esslingen. */
        private const val SERVER = "https://ftp-stud.hs-esslingen.de/pub/Mirrors/download.mapsforge.org/maps/v5/europe/germany/"

        /** Sizes of October 2026, only to choose; the exact one comes with the download. */
        val REGIONS = listOf(
            Region("baden-wuerttemberg", "Baden-Württemberg", 426),
            Region("bayern", "Bayern", 578),
            Region("berlin", "Berlin", 53),
            Region("brandenburg", "Brandenburg", 197),
            Region("bremen", "Bremen", 14),
            Region("hamburg", "Hamburg", 29),
            Region("hessen", "Hessen", 230),
            Region("mecklenburg-vorpommern", "Mecklenburg-Vorpommern", 101),
            Region("niedersachsen", "Niedersachsen", 366),
            Region("nordrhein-westfalen", "Nordrhein-Westfalen", 614),
            Region("rheinland-pfalz", "Rheinland-Pfalz", 192),
            Region("saarland", "Saarland", 37),
            Region("sachsen", "Sachsen", 174),
            Region("sachsen-anhalt", "Sachsen-Anhalt", 130),
            Region("schleswig-holstein", "Schleswig-Holstein", 115),
            Region("thueringen", "Thüringen", 117),
        )

        /** The map servers want to know which app is asking. Nothing about the user. */
        fun userAgent(context: Context): String {
            val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
            return "SunsetRide/$version (+https://github.com/zGLados/sunset-ride)"
        }

        /** The date of the map data, or null if the file cannot be read as a map. */
        fun dateOf(file: File): Instant? = try {
            val map = MapFile(file)
            try {
                Instant.ofEpochMilli(map.mapFileInfo.mapDate)
            } finally {
                map.close()
            }
        } catch (_: RuntimeException) {
            null
        }

        private fun isMap(file: File) = dateOf(file) != null
    }
}
