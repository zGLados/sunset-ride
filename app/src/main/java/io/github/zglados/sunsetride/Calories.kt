package io.github.zglados.sunsetride

/**
 * Speed in km/h and energy use in MET (kcal per kg and hour): the middle of each speed range for outdoor cycling in the
 * 2024 Compendium of Physical Activities, https://pacompendium.com/bicycling/
 */
private val MET = listOf(8.9 to 3.5, 15.1 to 5.8, 17.6 to 6.8, 20.8 to 8.0, 24.1 to 10.0, 28.2 to 12.0, 32.2 to 16.8)

/** Rides with delivered calories needed to adjust the estimate to the rider. */
private const val MIN_KNOWN = 3

/**
 * Fills in calories for outdoor rides that came without, if a weight is known. Delivered values stay as they are.
 * The plain MET formula grows with the weight, but on flat roads most of the work is against the wind. So the rides with
 * delivered calories show how far it is off for this rider.
 */
fun withEstimatedCalories(rides: List<Ride>, weighIns: List<WeighIn>): List<Ride> {
    val trend = weightTrend(weighIns)
    if (trend.isEmpty()) return rides
    val known = rides.mapNotNull { ride -> ride.kcal?.takeIf { it > 0 }?.let { kcal -> metCalories(ride, trend)?.let { kcal / it } } }
    val factor = if (known.size >= MIN_KNOWN) median(known) else 1.0
    return rides.map { ride ->
        val kcal = if (ride.kcal == null) metCalories(ride, trend) else null
        if (kcal == null) ride else ride.copy(kcal = kcal * factor, kcalEstimated = true)
    }
}

private fun metCalories(ride: Ride, trend: List<WeightPoint>): Double? {
    val km = ride.km?.takeIf { it > 0 && !ride.indoor } ?: return null
    val hours = (ride.countedMinutes / 60).takeIf { it > 0 } ?: return null
    // The weight at that time, or the first known one for older rides
    val kg = (trend.lastOrNull { it.time <= ride.end } ?: trend.first()).average
    return met(km / hours) * kg * hours
}

private fun met(kmh: Double): Double {
    if (kmh <= MET.first().first) return MET.first().second
    val (from, to) = MET.zipWithNext().firstOrNull { (_, to) -> kmh <= to.first } ?: return MET.last().second
    return from.second + (to.second - from.second) * (kmh - from.first) / (to.first - from.first)
}

/** For example "512 kcal", or "ca. 512 kcal" if at least a part is estimated. */
fun calories(kcal: Double, estimated: Boolean, unit: String = "kcal"): String =
    (if (estimated) "ca. " else "") + number(kcal, 0, unit)
