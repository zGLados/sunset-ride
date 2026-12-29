package io.github.zglados.sunsetride

import android.content.Context
import androidx.health.connect.client.permission.HealthPermission
import java.time.Instant

/** Updates the saved progress without the app being open. False if background access is not allowed. */
internal suspend fun readNewRides(context: Context): Boolean {
    val health = HealthData(context)
    if (!health.canReadInBackground()) return false
    if (HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND !in health.granted()) return false
    val database = RideDatabase.get(context)
    val rides = mergeRides(health.bikeRides(details = false), database.strava().all(), database.recordings().finished())
    val store = Store(context)
    val pauses = endPauses(store.pauses, rides)
    store.pauses = pauses
    if (store.autoGoals) store.goals = automaticGoals(rides, Instant.now(), pauses)
    store.progress = progress(rides, Instant.now(), store.goals, pauses)
    store.widgetRides = WidgetRides.of(rides, Instant.now())
    AppLog.add("Background: ${rides.size} rides, last end ${store.progress.lastEnd}")
    return true
}
