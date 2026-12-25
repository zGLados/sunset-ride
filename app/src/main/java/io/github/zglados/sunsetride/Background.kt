package io.github.zglados.sunsetride

import android.content.Context
import androidx.health.connect.client.permission.HealthPermission
import java.time.Instant

/** Updates the saved progress without the app being open. False if background access is not allowed. */
internal suspend fun readNewRides(context: Context): Boolean {
    val health = HealthData(context)
    if (!health.canReadInBackground()) return false
    if (HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND !in health.granted()) return false
    val rides = mergeRides(health.bikeRides(details = false), RideDatabase.get(context).strava().all())
    val store = Store(context)
    val pauses = endPauses(store.pauses, rides)
    store.pauses = pauses
    store.progress = progress(rides, Instant.now(), store.goals, pauses)
    return true
}
