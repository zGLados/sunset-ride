package io.github.zglados.sunsetride

import android.app.Application
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * What the app did, for finding errors in the test phase. It stays on the phone until the user shares it, and never
 * holds positions. Two files of limited size, so old lines go away by themselves.
 */
object AppLog {
    private const val MAX_BYTES = 512 * 1024L
    private var folder: File? = null

    /** Newest last. */
    val files: List<File> get() = folder?.let { listOf(File(it, "log-old.txt"), File(it, "log.txt")) }.orEmpty().filter { it.exists() }

    @Synchronized
    fun open(folder: File) {
        folder.mkdirs()
        this.folder = folder
    }

    @Synchronized
    fun add(text: String, error: Throwable? = null) {
        val file = File(folder ?: return, "log.txt")
        try {
            if (file.length() > MAX_BYTES) file.renameTo(File(folder, "log-old.txt"))
            val details = error?.let { "\n" + it.stackTraceToString().trimEnd() }.orEmpty()
            file.appendText("${Instant.now().truncatedTo(ChronoUnit.MILLIS)} $text$details\n")
        } catch (_: java.io.IOException) {
            // A full memory must not stop a recording
        }
    }
}

class SunsetRideApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.open(File(filesDir, "log"))
        // Step times that v0.0.10 to v0.0.12 could log
        for (name in listOf("steps.csv", "steps-old.csv")) File(filesDir, "log/$name").delete()
        AndroidGraphicFactory.createInstance(this) // before the first map view
        AppLog.add("Process started, version ${packageManager.getPackageInfo(packageName, 0).versionName}")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            AppLog.add("Crash in ${thread.name}", error)
            before?.uncaughtException(thread, error)
        }
    }
}
