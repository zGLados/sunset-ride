package io.github.zglados.sunsetride

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId

/** Plans and shows the reminder before the workout window ends, at most one for each window. */
object Reminders {
    internal const val REMIND = "io.github.zglados.sunsetride.REMIND"
    private const val RIDE = "ride"
    private const val CHANNEL = "reminder"
    private const val ID = 1

    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Call after every change of rides, goals, pauses or settings: replaces the planned reminder. */
    fun plan(context: Context) {
        val store = Store(context)
        val reminder = store.reminder
        val progress = store.progress
        val pauses = store.pauses
        val now = Instant.now()
        val window = progress.window(store.goals, pauses)
        val time = if (window == null || !reminder.on || !allowed(context) ||
            pauses.any { it.end == null } || store.remindedAfter == progress.lastEnd
        ) null else reminderTime(window.first, window.second, now, reminder, ZoneId.systemDefault())

        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java).setAction(REMIND)
            .putExtra(RIDE, progress.lastEnd?.epochSecond ?: 0)
        val pending = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        AppLog.add("Reminder planned: ${time ?: "none"}")
        // Not exact on purpose: needs no extra permission and saves battery.
        if (time == null) alarms.cancel(pending) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), pending)

        if (!reminder.on || progress.at(now, store.goals, pauses).phase != Phase.OPEN) {
            context.getSystemService(NotificationManager::class.java).cancel(ID)
        }
    }

    /** The planned time has come. Something may have changed since, so look again before showing it. */
    internal fun remind(context: Context, intent: Intent) {
        val store = Store(context)
        val lastEnd = store.progress.lastEnd ?: return
        val now = Instant.now()
        val fitness = store.progress.at(now, store.goals, store.pauses)
        if (!store.reminder.on || !allowed(context) || fitness.phase != Phase.OPEN) return
        if (intent.getLongExtra(RIDE, 0) != lastEnd.epochSecond || store.remindedAfter == lastEnd) return
        if (store.reminder.quiet(now, ZoneId.systemDefault()) != null) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            ID,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_reminder).setColor(context.getColor(R.color.mint))
                .setContentTitle("${timeLeft(fitness.left)} left for your next ride")
                .setContentText("Ride by ${date(fitness.until!!, "EEE HH:mm")} to keep your level.")
                .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(fitness.left.toMillis()).build(),
        )
        store.remindedAfter = lastEnd
        AppLog.add("Reminder shown")
    }
}

/** Runs at the planned time, and plans again after a restart, an update or a change of the clock. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action != Reminders.REMIND) return Reminders.plan(app)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                try {
                    if (withTimeoutOrNull(8_000) { readNewRides(app) } == true) RideWidget.show(app)
                } catch (e: Exception) {
                    Log.w("ReminderReceiver", "Could not read new rides", e)
                    AppLog.add("Reminder: cannot read new rides", e)
                }
                Reminders.remind(app, intent)
                Reminders.plan(app)
            } finally {
                pending.finish()
            }
        }
    }
}
