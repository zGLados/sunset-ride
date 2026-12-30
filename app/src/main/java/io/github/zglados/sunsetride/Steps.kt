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

    private var listening = false
    private val store = Store(context)

    /** Why no steps are logged, null while they are. */
    private var missing: String? = NO_RECORDING

    /** Since the last call, for the log. */
    private var count = 0

    fun status(): String {
        val steps = "$count steps"
        count = 0
        return missing?.let { "$steps, not logged now: $it" } ?: steps
    }

    /** Call it again and again while recording: the setting may change during a ride. */
    fun follow(recording: Long) {
        val reason = when {
            !store.logSteps -> "turned off"
            !allowed(context) -> "not allowed"
            listening -> null
            // Not every second again, only after a pause or when it is turned on again
            missing == FAILED -> FAILED
            else -> register(recording)
        }
        if (reason != null) unregister()
        if (reason != missing) AppLog.add(if (reason == null) "Steps are logged" else "Steps are not logged: $reason")
        missing = reason
    }

    fun stop() {
        unregister()
        missing = NO_RECORDING
    }

    /** Null if it worked. */
    private fun register(recording: Long): String? {
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) ?: return "no sensor"
        this.recording = recording
        listening = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        return if (listening) null else FAILED
    }

    private fun unregister() {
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
        private const val NO_RECORDING = "paused or finished"
        private const val FAILED = "the sensor did not start"

        fun logOf(context: Context) = StepLog(File(context.filesDir, "log"))

        fun available(context: Context) =
            context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null

        /** Before Android 10 the sensor needs no permission. */
        fun allowed(context: Context) = Build.VERSION.SDK_INT < 29 ||
            context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    }
}
