package io.github.zglados.sunsetride

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.Instant

/**
 * Two files on purpose: Android may back up the goals to the user's Google account (see backup_rules.xml),
 * but never the progress, because it holds the time of the last ride.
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

    /** The last known progress, so the widget can show something without reading Health Connect. */
    var progress: Progress
        get() = readProgress(widget)
        set(value) = widget.edit {
            putFloat("points", value.points.toFloat())
            putLong("lastEnd", value.lastEnd?.epochSecond ?: 0)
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
