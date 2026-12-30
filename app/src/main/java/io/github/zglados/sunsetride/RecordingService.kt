package io.github.zglados.sunsetride

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class Gps { SEARCHING, GOOD, OFF }

/** What the recording screen shows while a recording runs. */
data class Live(val recording: Recording, val speed: Double = 0.0, val gps: Gps = Gps.SEARCHING)

/**
 * Records a ride with the phone's GPS, also with the screen off. The notification keeps Android from stopping it.
 * Positions are saved every few seconds, so an interrupted recording can go on.
 */
class RecordingService : Service(), LocationListener {
    private val dao by lazy { RideDatabase.get(this).recordings() }
    private val manager by lazy { getSystemService(LocationManager::class.java) }
    private var meter = RideMeter()
    private var recording: Recording? = null
    private val unsaved = mutableListOf<TrackPoint>()
    private var lastFix = 0L
    private var starting = false
    private var finishing = false
    private var ticker: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val store by lazy { Store(this) }
    private val steps by lazy { Steps(this) }
    private var shown: LiveText? = null
    private var lastShown = 0L

    // Only for the log
    private var lastLog = 0L
    private var logged: Pair<Gps, Boolean>? = null
    private var fixes = 0
    private var refused = 0
    private var longestGap = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PAUSE -> setPaused(true)
            RESUME -> setPaused(false)
            FINISH -> finish()
            START -> begin()
            GO_ON -> begin(onlyGoOn = true)
            // Restarted by Android after it stopped the app. Since Android 11 such a service runs, but gets no
            // positions until the user opens the app, so do not pretend to record.
            else -> if (Build.VERSION.SDK_INT >= 30) interrupted() else begin(onlyGoOn = true)
        }
        return if (recording == null && !starting) START_NOT_STICKY else START_STICKY
    }

    /** Goes on with the interrupted recording. Without one it starts a new one, or nothing with [onlyGoOn]. */
    private fun begin(onlyGoOn: Boolean = false) {
        if (recording != null || starting) return
        try {
            check(allowed(this)) { "No access to the location" }
            getSystemService(NotificationManager::class.java).deleteNotificationChannel(OLD_CHANNEL)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, notification(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(ID, notification(null))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot record", e)
            AppLog.add("Recording cannot start", e)
            interrupted()
            return
        }
        getSystemService(NotificationManager::class.java).cancel(INTERRUPTED_ID)
        starting = true
        work.launch {
            val open = lock.withLock {
                dao.unfinished()?.also {
                    val points = dao.points(it.id)
                    meter = replay(points)
                    track.value = routeOf(points)
                }
                    ?: if (onlyGoOn) null else Recording(startMillis = System.currentTimeMillis()).let { it.copy(id = dao.add(it)) }
            }
            if (open == null) {
                starting = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }
            // After an interruption nothing is missing if the ride just went on, see RideMeter.
            recording = open.with(meter)
            AppLog.add("Recording ${open.id} ${if (meter.meters > 0) "goes on" else "started"}, paused ${open.paused}")
            starting = false
            if (!open.paused) listen()
            ticker = work.launch {
                while (true) {
                    publish()
                    delay(1000)
                }
            }
        }
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        lastFix = 0
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this, Looper.getMainLooper())
        recording?.let { steps.start(it.id) }
        // Keeps the phone awake with the screen off; ends by itself if something goes wrong.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sunsetride:recording").also { it.acquire(12 * 60 * 60_000L) }
    }

    private fun stopListening() {
        manager.removeUpdates(this)
        steps.stop()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onLocationChanged(location: Location) {
        val current = recording ?: return
        if (current.paused || finishing) return
        val point = GpsPoint(
            location.time, location.latitude, location.longitude,
            if (location.hasAccuracy()) location.accuracy else 0f,
            if (location.hasAltitude()) location.altitude else null,
            if (location.hasSpeed()) location.speed else null,
            if (location.hasVerticalAccuracy()) location.verticalAccuracyMeters else null,
        )
        if (!meter.add(point)) {
            refused++
            return
        }
        val time = SystemClock.elapsedRealtime()
        if (lastFix > 0) longestGap = maxOf(longestGap, time - lastFix)
        lastFix = time
        fixes++
        unsaved += TrackPoint(current.id, meter.segment, point)
        track.value = track.value.with(RoutePoint(meter.segment, point.lat, point.lon))
        recording = current.with(meter)
        if (unsaved.size >= SAVE_EVERY) save()
    }

    // The defaults of these methods are missing before Android 11.
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun save() {
        val state = recording ?: return
        val points = unsaved.toList()
        unsaved.clear()
        work.launch { lock.withLock { dao.save(state, points) } }
    }

    private fun setPaused(paused: Boolean) {
        val current = recording ?: return
        if (current.paused == paused || finishing) return
        if (paused) stopListening()
        meter.newSegment()
        recording = current.copy(paused = paused)
        AppLog.add(if (paused) "Recording paused" else "Recording goes on after a pause")
        save()
        if (!paused) listen()
        publish()
    }

    private fun finish() {
        val current = recording ?: return
        if (finishing) return
        finishing = true
        stopListening()
        ticker?.cancel()
        save()
        work.launch {
            val kept = lock.withLock { dao.finish(current.finishedWith(meter), System.currentTimeMillis()) }
            AppLog.add("Recording ${current.id} finished, kept $kept, climb ${meter.climbWithoutEnd.toInt()} m without the end. ${status(current)}")
            recording = null
            state.value = null
            track.value = emptyList()
            val text = if (kept) "Ride saved: ${number(current.km, 1, "km")}" else "Not saved: less than 100 m"
            Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun publish() {
        val current = recording ?: return
        val fresh = lastFix > 0 && SystemClock.elapsedRealtime() - lastFix < 10_000
        if (!fresh) meter.signalLost()
        val gps = when {
            !manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> Gps.OFF
            fresh -> Gps.GOOD
            else -> Gps.SEARCHING
        }
        logStatus(current, gps)
        val live = Live(current, meter.speed, gps)
        val before = state.value
        state.value = live
        val text = liveText(live, store.liveNotification)
        val time = SystemClock.elapsedRealtime()
        // Not every second: each change also wakes the always-on display.
        val news = before == null || before.gps != gps || before.recording.paused != current.paused
        if (text != shown && (news || time - lastShown >= SHOW_EVERY)) {
            shown = text
            lastShown = time
            getSystemService(NotificationManager::class.java).notify(ID, notification(live))
        }
    }

    /** Every 5 minutes, and when the GPS signal or the screen changes. */
    private fun logStatus(current: Recording, gps: Gps) {
        val now = gps to getSystemService(PowerManager::class.java).isInteractive
        val time = SystemClock.elapsedRealtime()
        if (now == logged && time - lastLog < 5 * 60_000) return
        logged = now
        lastLog = time
        AppLog.add("GPS $gps, screen ${if (now.second) "on" else "off"}. ${status(current)}")
        fixes = 0
        refused = 0
        longestGap = 0
    }

    private fun status(current: Recording): String {
        val battery = getSystemService(BatteryManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        val temperature = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        // The charge is much finer than the percentage. Phones that do not know it say 0 or a huge negative number.
        return "Battery ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} %, " +
            "${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)} µAh, ${temperature / 10.0} °C, charging ${battery.isCharging}, " +
            "battery saver ${power.isPowerSaveMode}, live notification ${store.liveNotification}, over the lock screen ${store.overLockScreen}, display ${display()}, heat ${if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else "unknown"}, map ${Maps(this)}, " +
            "${current.meters.toInt()} m, ${current.movingMillis / 1000} s riding, climb ${current.climbMeters.toInt()} m. " +
            "Since the last line: $fixes positions, $refused refused, longest gap $longestGap ms, " +
            if (steps.listening) "${steps.takeCount()} steps" else "steps not logged"
    }

    /** The always-on display counts as screen off, but it needs power too. */
    private fun display() = when (val state = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.state) {
        Display.STATE_OFF -> "off"
        Display.STATE_ON -> "on"
        Display.STATE_DOZE, Display.STATE_DOZE_SUSPEND -> "always-on"
        else -> "$state"
    }

    private fun notification(live: Live?): Notification {
        channel()
        val values = store.liveNotification
        val text = liveText(live, values)
        val builder = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_record).setColor(getColor(R.color.mint))
            .setContentTitle(text.title).setContentText(text.text)
            .setContentIntent(openApp(this)).setOngoing(true).setOnlyAlertOnce(true)
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (values) {
            // Speed and distance, no positions: may be read without unlocking the phone
            builder.setVisibility(Notification.VISIBILITY_PUBLIC)
            // Android 16: a live update stays on top, and some phones show it on the always-on display
            builder.addExtras(Bundle().apply { putBoolean(EXTRA_PROMOTED, true) })
            if (Build.VERSION.SDK_INT >= 36) text.chip?.let(builder::setShortCriticalText)
        }
        if (live != null) {
            val action = if (live.recording.paused) RESUME else PAUSE
            val pending = PendingIntent.getService(
                this, 0, Intent(this, RecordingService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(Notification.Action.Builder(null, if (live.recording.paused) "Continue" else "Pause", pending).build())
        }
        return builder.build()
    }

    private fun interrupted() {
        work.launch {
            AppLog.add("Recording was interrupted by Android")
            if (dao.unfinished()?.paused == false) showInterrupted()
            stopSelf()
        }
    }

    /** With sound, unlike the running recording: every minute until the tap is missing in the ride. */
    private fun showInterrupted() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(ALARM_CHANNEL, getString(R.string.interrupted_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        manager.notify(
            INTERRUPTED_ID,
            Notification.Builder(this, ALARM_CHANNEL).setSmallIcon(R.drawable.ic_record).setColor(getColor(R.color.mint))
                .setContentTitle("Recording interrupted").setContentText("Android stopped it. Tap to go on.")
                .setContentIntent(openApp(this, GO_ON)).setAutoCancel(true).build(),
        )
    }

    /** Normal importance, because phones can hide silent notifications on the lock screen. It still makes no sound. */
    private fun channel() = getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            enableVibration(false)
        },
    )

    override fun onDestroy() {
        ticker?.cancel()
        stopListening()
        // Stopped without finish(): save what is there, the app offers to go on.
        if (recording != null && !finishing) {
            AppLog.add("Recording service stopped before the end")
            save()
            state.value = null
            track.value = emptyList()
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RecordingService"
        const val CHANNEL = "recording_values"
        /** Up to v0.0.9, with low importance. Android does not let an app raise that, so there is a new one. */
        private const val OLD_CHANNEL = "recording"
        private const val ALARM_CHANNEL = "interrupted"
        private const val ID = 2
        private const val INTERRUPTED_ID = 3
        private const val SAVE_EVERY = 5
        private const val SHOW_EVERY = 3000L
        /** Notification.EXTRA_REQUEST_PROMOTED_ONGOING, which is missing in the SDK of Android 16. */
        private const val EXTRA_PROMOTED = "android.requestPromotedOngoing"
        const val START = "io.github.zglados.sunsetride.RECORD"
        const val GO_ON = "io.github.zglados.sunsetride.GO_ON"
        const val PAUSE = "io.github.zglados.sunsetride.PAUSE"
        const val RESUME = "io.github.zglados.sunsetride.RESUME"
        const val FINISH = "io.github.zglados.sunsetride.FINISH"

        /** Outlives the service, so the last positions are written even if Android stops it. */
        private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        /** Keeps the writes in order. */
        private val lock = Mutex()
        private val state = MutableStateFlow<Live?>(null)

        private val track = MutableStateFlow<List<RoutePoint>>(emptyList())

        /** The way of the running recording, for the map. */
        val route: StateFlow<List<RoutePoint>> = track

        /** Null when nothing is being recorded. */
        val live: StateFlow<Live?> = state

        fun allowed(context: Context) =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Only from the open app: Android allows the location then. */
        fun start(context: Context, action: String = START) {
            context.startForegroundService(Intent(context, RecordingService::class.java).setAction(action))
        }

        /** For a recording that is already running. */
        fun send(context: Context, action: String) {
            context.startService(Intent(context, RecordingService::class.java).setAction(action))
        }

        private fun openApp(context: Context, action: String = START) = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
