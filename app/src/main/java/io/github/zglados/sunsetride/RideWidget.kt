package io.github.zglados.sunsetride

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

/** Home screen widget: level, and the time left for the next ride. Android refreshes it about every 30 minutes. */
class RideWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext
        show(app) // last known state at once, then look for new rides
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (withTimeoutOrNull(8_000) { readNewRides(app) } == true) {
                    show(app)
                    Reminders.plan(app)
                }
            } catch (e: Exception) {
                Log.w("RideWidget", "Could not read new rides", e)
                AppLog.add("Widget: cannot read new rides", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Draws the last known progress on all placed widgets. */
        fun show(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RideWidget::class.java))
            if (ids.isEmpty()) return
            val store = Store(context)
            manager.updateAppWidget(ids, views(context, store.progress.at(Instant.now(), store.goals, store.pauses)))
        }

        internal fun views(context: Context, fitness: Fitness): RemoteViews {
            val until = fitness.until?.let { date(it, "EEE HH:mm") }
            // The exact time stays right even when Android delays the next refresh.
            val (title, detail) = when (fitness.phase) {
                Phase.NONE -> "Go for a ride" to "At least ${Rules.MIN_MINUTES} minutes in a day"
                Phase.REST -> "Rest and recover" to "Window opens $until"
                Phase.OPEN -> "${timeLeft(fitness.left)} left" to "Ride by $until"
                Phase.MISSED -> "Window missed" to "Losing ${Rules.LOSS_PER_DAY.toInt()} points a day"
                Phase.PAUSED -> "Paused" to "Since ${date(fitness.pausedSince!!, "EEE d MMM")}"
            }
            return RemoteViews(context.packageName, R.layout.ride_widget).apply {
                setTextViewText(R.id.level, "Level ${fitness.level}/4")
                setTextViewText(R.id.title, title)
                setTextViewText(R.id.detail, detail)
                setImageViewBitmap(R.id.ring, ring(fitness))
                setContentDescription(R.id.ring, "Level ${fitness.level} of 4")
                setViewVisibility(R.id.bar, if (fitness.phase == Phase.OPEN) View.VISIBLE else View.GONE)
                setProgressBar(R.id.bar, 100, (fitness.windowLeft * 100).toInt(), false)
                val open = Intent(context, MainActivity::class.java)
                setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            }
        }

        private fun ring(fitness: Fitness): Bitmap {
            val size = 168f
            val line = 16f
            val bitmap = createBitmap(size.toInt(), size.toInt())
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = line
                color = Panel.toArgb()
            }
            val edge = line / 2
            canvas.drawArc(edge, edge, size - edge, size - edge, 0f, 360f, false, paint)
            paint.color = if (fitness.phase == Phase.REST || fitness.phase == Phase.PAUSED) android.graphics.Color.WHITE else Mint.toArgb()
            canvas.drawArc(edge, edge, size - edge, size - edge, -90f, fitness.levelProgress * 360, false, paint)
            paint.color = Mint.toArgb()
            paint.strokeWidth = 2f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            canvas.withTranslation(48f, 48f) {
                withScale(3f, 3f) { drawPath(PathParser().parsePathString(Icons.BIKE).toPath().asAndroidPath(), paint) }
            }
            return bitmap
        }
    }
}
