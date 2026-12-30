package io.github.zglados.sunsetride

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One line of a CSV file. */
fun csvLine(vararg values: Any?): String = values.joinToString(",", postfix = "\n") { value ->
    val text = value?.toString().orEmpty()
    if (text.any { it in ",\"\n\r" }) "\"" + text.replace("\"", "\"\"") + "\"" else text
}

/** The rides as each source delivered them and as the app shows them, and the weigh-ins. No positions. */
fun rideTables(app: AppData): Map<String, String> = mapOf(
    "rides.csv" to csvLine(
        "start", "minutes", "counted_minutes", "moving_minutes", "elapsed_minutes", "name", "indoor", "km", "climb_m", "kcal", "kcal_estimated", "recording",
    ) + app.rides.joinToString("") {
        csvLine(
            it.start, it.minutes, it.countedMinutes, it.movingMinutes, it.elapsedMinutes, it.name, it.indoor, it.km, it.climbMeters, it.kcal,
            it.kcalEstimated, it.recordingId,
        )
    },
    "source-health-connect.csv" to csvLine("start", "minutes", "title", "indoor", "km", "climb_m", "kcal") +
        app.healthRides.joinToString("") { csvLine(it.start, it.minutes, it.title, it.indoor, it.km, it.climbMeters, it.kcal) },
    "source-strava-import.csv" to csvLine("start", "name", "type", "elapsed_s", "moving_s", "m", "climb_m", "kcal") +
        app.imported.joinToString("") { csvLine(it.start, it.name, it.type, it.elapsedSeconds, it.movingSeconds, it.meters, it.climbMeters, it.kcal) },
    "source-recordings.csv" to csvLine("id", "start", "end", "moving_ms", "m", "climb_m", "paused") +
        (app.recordings + listOfNotNull(app.interrupted)).joinToString("") {
            csvLine(it.id, it.start, it.endMillis?.let(Instant::ofEpochMilli), it.movingMillis, it.meters, it.climbMeters, it.paused)
        },
    "weight.csv" to csvLine("time", "kg", "source") + app.weighIns.joinToString("") { csvLine(it.time, it.kg, it.source) },
)

/** Writes the ZIP for finding errors. Positions only with [tracks]: they show where the user lives. */
suspend fun writeTestData(context: Context, app: AppData, tracks: Boolean, out: OutputStream) = withContext(Dispatchers.IO) {
    // Which app delivered which values; the rest of the file is still useful without it
    val raw = try {
        HealthData(context).load().workouts.orEmpty().joinToString("") {
            csvLine(it.start, it.minutes, it.type, it.source, it.km, it.climbMeters, it.totalKcal, it.activeKcal, it.speedSamples, it.heartRateSamples, it.hasRoute)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.add("Test data: cannot read Health Connect", e)
        ""
    }
    ZipOutputStream(out).use { zip ->
        fun file(name: String, write: (OutputStream) -> Unit) {
            zip.putNextEntry(ZipEntry(name))
            write(zip)
            zip.closeEntry()
        }
        file("info.txt") { it.write(info(context, app, tracks).toByteArray()) }
        for ((name, text) in rideTables(app)) file(name) { it.write(text.toByteArray()) }
        file("health-connect-raw.csv") {
            it.write((csvLine("start", "minutes", "type", "source", "km", "climb_m", "total_kcal", "active_kcal", "speed_samples", "heart_rate_samples", "route") + raw).toByteArray())
        }
        for (log in AppLog.files + Steps.logOf(context).files) file(log.name) { target -> log.inputStream().use { it.copyTo(target) } }
        if (tracks) {
            val dao = RideDatabase.get(context).recordings()
            zip.putNextEntry(ZipEntry("tracks.csv"))
            zip.write(csvLine("recording", "segment", "time_ms", "lat", "lon", "accuracy_m", "altitude_m", "speed_ms", "altitude_accuracy_m").toByteArray())
            for (recording in app.recordings + listOfNotNull(app.interrupted)) {
                val lines = StringBuilder()
                for (p in dao.points(recording.id)) lines.append(csvLine(p.recordingId, p.segment, p.time, p.lat, p.lon, p.accuracy, p.altitude, p.speed, p.altitudeAccuracy))
                zip.write(lines.toString().toByteArray())
            }
            zip.closeEntry()
        }
    }
}

private fun info(context: Context, app: AppData, tracks: Boolean): String = buildString {
    val store = Store(context)
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val power = context.getSystemService(PowerManager::class.java)
    appendLine("Created: ${Instant.now()}, time zone ${java.time.ZoneId.systemDefault()}")
    appendLine("App: ${packageInfo.versionName}, updated ${Instant.ofEpochMilli(packageInfo.lastUpdateTime)}")
    appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.DISPLAY}")
    appendLine("GPS tracks included: $tracks")
    appendLine("Battery saver: ${power.isPowerSaveMode}, app excluded from battery optimization: ${power.isIgnoringBatteryOptimizations(context.packageName)}")
    appendLine("Location allowed: ${RecordingService.allowed(context)}, reminder notifications allowed: ${Reminders.allowed(context)}")
    val notifications = context.getSystemService(NotificationManager::class.java)
    appendLine(
        "Over the lock screen: ${store.overLockScreen}, live notification: ${store.liveNotification}, live updates allowed: " +
            if (Build.VERSION.SDK_INT >= 36) notifications.canPostPromotedNotifications() else "unknown",
    )
    val maps = Maps(context)
    appendLine("Map: $maps, downloaded: ${maps.files().map { "${it.name} ${it.length()} bytes, data of ${Maps.dateOf(it)}" }}")
    val sensors = context.getSystemService(SensorManager::class.java)
    appendLine("Barometer: ${sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)?.name ?: "none"}")
    appendLine("Sensors: ${sensors.getSensorList(Sensor.TYPE_ALL).map { it.stringType }.distinct().sorted()}")
    appendLine("Steps in the test data: ${store.logSteps}, allowed: ${Steps.allowed(context)}, sensor: ${Steps.available(context)}")
    appendLine("Health Connect available: ${app.available}, last error: ${app.error}")
    appendLine("Health Connect access: ${app.granted.map { it.substringAfterLast('.') }.sorted()}")
    appendLine("Goals: ${store.goals}, automatic: ${store.autoGoals}")
    appendLine("Pauses: ${store.pauses}")
    appendLine("Reminder: ${store.reminder}, reminded after: ${store.remindedAfter}")
    appendLine("Saved progress: ${store.progress}")
    if (Build.VERSION.SDK_INT >= 30) {
        appendLine().appendLine("Why Android ended the app, newest first:")
        val ends = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 30)
        // The numbers are the REASON_ constants of ApplicationExitInfo
        for (end in ends) {
            appendLine("${Instant.ofEpochMilli(end.timestamp)} reason ${end.reason}, status ${end.status}, importance ${end.importance}: ${end.description}")
        }
    }
}

/** Puts the ZIP into the cache, where only the app chosen in Android's share menu may read it. */
suspend fun shareTestData(context: Context, app: AppData, tracks: Boolean): Intent {
    val file = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "share")
        folder.deleteRecursively()
        folder.mkdirs()
        File(folder, testDataName())
    }
    writeTestData(context, app, tracks, file.outputStream())
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(null, uri)
    return Intent.createChooser(send, null)
}

fun testDataName() = "sunset-ride-test-data-${date(Instant.now(), "yyyy-MM-dd-HHmm")}.zip"
