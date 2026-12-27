package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class FitnessTest {
    private val now = Instant.parse("2025-12-25T12:00:00Z") // a Thursday
    private fun ride(hoursAgo: Long, minutes: Long = 60, km: Double? = 20.0) =
        Ride(now.minus(Duration.ofHours(hoursAgo)), minutes, null, false, km, null, null)

    @Test
    fun phases() {
        assertEquals(Phase.NONE, fitness(emptyList(), now).phase)
        assertEquals(Phase.NONE, fitness(listOf(ride(5, minutes = 14)), now).phase)
        assertEquals(Phase.REST, fitness(listOf(ride(10)), now).phase)
        val open = fitness(listOf(ride(49)), now) // ended 48 hours ago
        assertEquals(Phase.OPEN, open.phase)
        assertEquals(24L, open.left.toHours())
        assertEquals(0.5f, open.windowLeft, 0.01f)
        assertEquals(Phase.MISSED, fitness(listOf(ride(80)), now).phase)
    }

    @Test
    fun pointsAndLevels() {
        assertEquals(2.4, fitness(listOf(ride(10)), now).points, 0.01)
        // 72 hours after its end a ride starts to lose 4 points a day
        assertEquals(5.6, fitness(listOf(ride(100, minutes = 240, km = null)), now).points, 0.01)
        assertEquals(0.0, fitness(listOf(ride(2000)), now).points, 0.0)
        val many = List(60) { ride(it * 48L + 2) }
        val best = fitness(many, now)
        assertEquals(100.0, best.points, 0.01)
        assertEquals(4, best.level)
        assertEquals(1f, best.levelProgress, 0f)
        assertEquals(1, fitness(emptyList(), now).level)
    }

    @Test
    fun goalsChangeTheRules() {
        val rides = listOf(ride(80))
        assertEquals(Phase.MISSED, fitness(rides, now).phase)
        val relaxed = fitness(rides, now, Goals(windowHours = 96))
        assertEquals(Phase.OPEN, relaxed.phase)
        assertEquals(41L, relaxed.left.toHours()) // ended 79 hours ago, 24 + 96 hours in total
        assertEquals(now.plus(Duration.ofHours(41)), relaxed.until)
        assertEquals(1, weeksInARow(rides, now, Goals(ridesPerWeek = 1)))
        assertEquals(0, weeksInARow(rides, now))
    }

    @Test
    fun suggestedGoals() {
        // 3 rides of 20 km in each of 6 weeks, 2 or 3 days apart; none in the 2 weeks before
        val rides = (0 until 6L).flatMap { week -> listOf(1L, 3L, 5L).map { ride((week * 7 + it) * 24) } }
        val goals = suggestGoals(rides, now)!!
        assertEquals(70, goals.km) // 60 km plus 10 percent, rounded
        assertEquals(3, goals.ridesPerWeek)
        assertEquals(48, goals.windowHours) // 3 days minus the ride and 24 hours of rest
        assertEquals(Phase.OPEN, fitness(rides, rides[0].start.plus(Duration.ofHours(72)), goals).phase)
        // A holiday week does not lower the distance
        assertEquals(70, suggestGoals(rides.filter { it !in rides.subList(3, 6) }, now)!!.km)
        assertNull(suggestGoals(rides.take(6), now)) // only 2 weeks
        assertNull(suggestGoals(emptyList(), now))
        // Without distances the goal stays inside its limits
        assertEquals(Goals.KM.first, suggestGoals(rides.map { it.copy(km = null) }, now)!!.km)
    }

    @Test
    fun automaticGoalsNeedRidesAndChangeOnMondays() {
        assertEquals("standard goals without rides", Goals(), automaticGoals(emptyList(), now, zone = ZoneOffset.UTC))
        val rides = (0 until 6L).flatMap { week -> listOf(5L, 7L, 9L).map { ride((week * 7 + it) * 24, km = 30.0) } }
        val goals = automaticGoals(rides, now, zone = ZoneOffset.UTC)
        assertEquals(Goals(100, 48, 3), goals)
        // Rides of this week, or another day of it, change nothing until Monday
        assertEquals(goals, automaticGoals(rides + ride(20, km = 300.0) + ride(40, km = 300.0), now, zone = ZoneOffset.UTC))
        assertEquals(goals, automaticGoals(rides, now.plus(Duration.ofDays(3)), zone = ZoneOffset.UTC))
    }

    @Test
    fun suggestedWindowForCommuters() {
        // Monday to Friday at 8:00 and 17:00, for 6 weeks
        val days = (0 until 6L).flatMap { week -> listOf(1L, 2L, 3L, 6L, 7L).map { week * 7 + it } }
        val commute = days.flatMap { listOf(ride(it * 24 + 4), ride(it * 24 - 5)) }
        val goals = automaticGoals(commute, now, zone = ZoneOffset.UTC)
        assertEquals("long enough for the weekend", 48, goals.windowHours)
        assertEquals("there and back is one day", 5, goals.ridesPerWeek)
        // Every day: no break is longer than the rest, so the shortest window is enough
        val daily = (1..42L).map { ride(it * 24) }
        assertEquals(Goals.WINDOW.first, suggestGoals(daily, now)!!.windowHours)
        // One holiday of 2 weeks is no usual break
        assertEquals(Goals.WINDOW.first, suggestGoals(daily.filterIndexed { i, _ -> i !in 14..27 }, now)!!.windowHours)
        // Only very long breaks: the longest window
        assertEquals(Goals.WINDOW.last, suggestGoals((0..5L).map { ride(it * 240 + 2) }, now)!!.windowHours)
    }

    @Test
    fun savedProgressGivesTheSameResultLater() {
        val rides = List(10) { ride(it * 50L + 2) }
        val saved = progress(rides, now)
        for (hours in listOf(0L, 30L, 71L, 200L)) {
            val later = now.plus(Duration.ofHours(hours))
            assertEquals(fitness(rides, later), saved.at(later, Goals()))
        }
        assertEquals("1d 3h", timeLeft(Duration.ofHours(27)))
        assertEquals("5h 20m", timeLeft(Duration.ofMinutes(320)))
    }

    @Test
    fun consistency() {
        val rides = listOf(ride(10), ride(100), ride(200), ride(250), ride(400))
        assertEquals(2, weeksInARow(rides, now))
        assertEquals(0, weeksInARow(rides.drop(1), now))
    }

    @Test
    fun barsPerWeekAndMonth() {
        val rides = listOf(ride(10), ride(24 * 4), ride(24 * 30)) // Thu, Sun of last week, November
        val weeks = bars(rides, now, false, Metric.DISTANCE, ZoneOffset.UTC)
        assertEquals(8, weeks.size)
        assertEquals("22 Dec", weeks.last().label)
        assertEquals(20.0, weeks[7].value, 0.01)
        assertEquals(20.0, weeks[6].value, 0.01)
        val months = bars(rides, now, true, Metric.TIME, ZoneOffset.UTC)
        assertEquals(listOf(1, 2), months.takeLast(2).map { it.rides })
        assertEquals(120.0, months.last().value, 0.01)
    }

    @Test
    fun weight() {
        fun at(day: Long, kg: Double) = WeighIn(now.minus(Duration.ofDays(day)), kg, "scale")
        val trend = weightTrend(listOf(at(0, 80.0), at(1, 82.0), at(31, 83.0)))
        assertEquals(81.0, trend.last().average, 0.01)
        assertEquals(-2.0, weightChange(trend)!!, 0.01)
        assertNull(weightChange(trend.drop(1)))
    }
}
