package io.github.zglados.sunsetride

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.Instant

/**
 * Two files on purpose: Android may back up the goals to the user's Google account (see backup_rules.xml),
 * but never the widget file: it holds the last ride, and pauses can tell when the user was ill.
 */
class Store(context: Context) {
    private val saved = context.applicationContext.getSharedPreferences("goals", Context.MODE_PRIVATE)
    private val widget = context.applicationContext.getSharedPreferences("widget", Context.MODE_PRIVATE)

    var goals: Goals
        get() {
            val standard = Goals()
            return Goals(
                saved.getInt("km", standard.km).coerceIn(Goals.KM),
                saved.getInt("windowHours", standard.windowHours).coerceIn(Goals.WINDOW),
                saved.getInt("ridesPerWeek", standard.ridesPerWeek).coerceIn(Goals.RIDES),
            )
        }
        set(value) = saved.edit {
            putInt("km", value.km)
            putInt("windowHours", value.windowHours)
            putInt("ridesPerWeek", value.ridesPerWeek)
        }

    /** Goals follow the rides until the user sets own ones. Before v0.0.1 changed goals were always own ones. */
    var autoGoals: Boolean
        get() = saved.getBoolean("auto", goals == Goals())
        set(value) = saved.edit { putBoolean("auto", value) }

    /** The last known progress, so the widget can show something without reading Health Connect. */
    var progress: Progress
        get() = readProgress(widget)
        set(value) = widget.edit {
            putFloat("points", value.points.toFloat())
            putLong("lastEnd", value.lastEnd?.epochSecond ?: 0)
        }

    /** For the larger sizes of the widget. */
    var widgetRides: WidgetRides
        get() = WidgetRides.fromText(widget.getString("rides", "")!!)
        set(value) = widget.edit { putString("rides", value.toText()) }

    var pauses: List<Pause>
        get() = pausesFromText(widget.getString("pauses", "")!!)
        set(value) = widget.edit { putString("pauses", pausesToText(value)) }

    var reminder: Reminder
        get() {
            val standard = Reminder()
            return Reminder(
                widget.getBoolean("reminder", standard.on),
                widget.getInt("leadHours", standard.leadHours),
                widget.getInt("quietFrom", standard.quietFrom).coerceIn(0, 23),
                widget.getInt("quietTo", standard.quietTo).coerceIn(0, 23),
            )
        }
        set(value) = widget.edit {
            putBoolean("reminder", value.on)
            putInt("leadHours", value.leadHours)
            putInt("quietFrom", value.quietFrom)
            putInt("quietTo", value.quietTo)
        }

    /** Speed and distance in the notification of a running recording. */
    var liveNotification: Boolean
        get() = widget.getBoolean("liveNotification", true)
        set(value) = widget.edit { putBoolean("liveNotification", value) }

    /** The running recording without unlocking the phone. Off by default: the map shows where the user is. */
    var overLockScreen: Boolean
        get() = widget.getBoolean("overLockScreen", false)
        set(value) = widget.edit { putBoolean("overLockScreen", value) }

    /** Own recordings count from this speed on, so walking does not. */
    var minRideKmh: Int
        get() = widget.getInt("minRideKmh", RideMeter.MIN_KMH).coerceIn(RideMeter.MIN_KMH_RANGE)
        set(value) = widget.edit { putInt("minRideKmh", value) }

    /** End of the ride whose window already got its reminder. */
    var remindedAfter: Instant?
        get() = widget.getLong("remindedAfter", 0).takeIf { it > 0 }?.let(Instant::ofEpochSecond)
        set(value) = widget.edit { putLong("remindedAfter", value?.epochSecond ?: 0) }

    /** Badges the user has already seen on the records screen. */
    var seenBadges: Set<String>
        get() = widget.getStringSet("seenBadges", emptySet())!!.toSet()
        set(value) = widget.edit { putStringSet("seenBadges", value) }

    var backup: BackupSettings
        get() = BackupSettings(goals, autoGoals, pauses, reminder, seenBadges, minRideKmh)
        set(value) {
            goals = value.goals
            autoGoals = value.autoGoals
            pauses = value.pauses
            reminder = value.reminder
            seenBadges = value.seenBadges
            minRideKmh = value.minRideKmh
        }

    init {
        // Up to v0.0.1-test.4 the progress was in the goals file.
        if (saved.contains("lastEnd")) {
            progress = readProgress(saved)
            saved.edit {
                remove("points")
                remove("lastEnd")
            }
        }
    }

    private fun readProgress(prefs: SharedPreferences) = Progress(
        prefs.getFloat("points", 0f).toDouble(),
        prefs.getLong("lastEnd", 0).takeIf { it > 0 }?.let(Instant::ofEpochSecond),
    )
}
