package io.github.zglados.sunsetride

import android.content.Context
import androidx.core.content.edit
import java.time.Instant

/** Goals, and the last known progress so the widget can show something without reading Health Connect. */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("goals", Context.MODE_PRIVATE)

    var goals: Goals
        get() {
            val standard = Goals()
            return Goals(
                prefs.getInt("km", standard.km).coerceIn(Goals.KM),
                prefs.getInt("windowHours", standard.windowHours).coerceIn(Goals.WINDOW),
                prefs.getInt("ridesPerWeek", standard.ridesPerWeek).coerceIn(Goals.RIDES),
            )
        }
        set(value) = prefs.edit {
            putInt("km", value.km)
            putInt("windowHours", value.windowHours)
            putInt("ridesPerWeek", value.ridesPerWeek)
        }

    var progress: Progress
        get() = Progress(
            prefs.getFloat("points", 0f).toDouble(),
            prefs.getLong("lastEnd", 0).takeIf { it > 0 }?.let(Instant::ofEpochSecond),
        )
        set(value) = prefs.edit {
            putFloat("points", value.points.toFloat())
            putLong("lastEnd", value.lastEnd?.epochSecond ?: 0)
        }
}
