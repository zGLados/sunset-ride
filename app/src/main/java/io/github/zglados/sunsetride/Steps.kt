package io.github.zglados.sunsetride

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.io.IOException

/**
 * When the phone noticed a step during a recording, to find out how walking differs from riding. Only for the test
 * data and only if the user turned it on: no ride counts differently because of it. Limited in size like [AppLog].
 */
class StepLog(private val folder: File, private val maxBytes: Long = 512 * 1024L) {
    /** Newest last. */
    val files: List<File> get() = listOf(File(folder, "steps-old.csv"), File(folder, "steps.csv")).filter { it.exists() }

    fun add(recording: Long, times: List<Long>) {
        if (times.isEmpty()) return
        val file = File(folder, "steps.csv")
        try {
            folder.mkdirs()
            if (file.length() > maxBytes) file.renameTo(File(folder, "steps-old.csv"))
            if (!file.exists()) file.writeText(csvLine("recording", "time_ms"))
            file.appendText(times.joinToString("") { csvLine(recording, it) })
        } catch (_: IOException) {
            // A full memory must not stop a recording
        }
    }
}

/** Listens to the phone's step sensor while a recording runs. */
class Steps(private val context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val log = logOf(context)
    private val waiting = mutableListOf<Long>()
    private var recording = 0L

    var listening = false
        private set

    /** Since the last call, for the log. */
    private var count = 0

    fun takeCount() = count.also { count = 0 }

    fun start(recording: Long) {
        if (listening || !Store(context).logSteps || !allowed(context)) return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) ?: return
        this.recording = recording
        listening = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        if (!listening) return
        manager.unregisterListener(this)
        listening = false
        save()
    }

    override fun onSensorChanged(event: SensorEvent) {
        // The sensor counts from the start of the phone, the positions have the time of day.
        waiting += System.currentTimeMillis() - SystemClock.elapsedRealtime() + event.timestamp / 1_000_000
        count++
        if (waiting.size >= SAVE_EVERY) save()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun save() {
        log.add(recording, waiting.toList())
        waiting.clear()
    }

    companion object {
        private const val SAVE_EVERY = 20

        fun logOf(context: Context) = StepLog(File(context.filesDir, "log"))

        fun available(context: Context) =
            context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null

        /** Before Android 10 the sensor needs no permission. */
        fun allowed(context: Context) = Build.VERSION.SDK_INT < 29 ||
            context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    }
}
