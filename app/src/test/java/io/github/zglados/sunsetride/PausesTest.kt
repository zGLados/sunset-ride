package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class PausesTest {
    private val now = Instant.parse("2025-12-25T12:00:00Z")
    private fun ago(hours: Long) = now.minus(Duration.ofHours(hours))
    private fun ride(hoursAgo: Long, minutes: Long = 60) = Ride(ago(hoursAgo), minutes, null, false, 20.0, null, null)
    private fun pause(from: Long, to: Long?) = Pause(ago(from), to?.let(::ago))

    @Test
    fun runningPauseStopsEverything() {
        val rides = listOf(ride(201, minutes = 600)) // ended 191 hours ago
        val paused = fitness(rides, now, pauses = listOf(pause(150, null)))
        assertEquals(Phase.PAUSED, paused.phase)
        assertEquals(ago(150), paused.pausedSince)
        assertEquals(24.0, paused.points, 0.01) // paused 41 hours after the end, nothing lost
        assertNull(paused.until)
        // Paused after a missed window: what was lost stays lost, but no more is lost
        val late = fitness(rides, now, pauses = listOf(pause(95, null))) // 96 active hours, 24 over
        assertEquals(20.0, late.points, 0.01)
        assertEquals(Phase.NONE, fitness(emptyList(), now, pauses = listOf(pause(5, null))).phase)
    }

    @Test
    fun timeGoesOnAfterThePause() {
        val rides = listOf(ride(101)) // ended 100 hours ago
        assertEquals(Phase.MISSED, fitness(rides, now).phase)
        val open = fitness(rides, now, pauses = listOf(pause(60, 10))) // 50 active hours
        assertEquals(Phase.OPEN, open.phase)
        assertEquals(22L, open.left.toHours())
        assertEquals(22 / 48f, open.windowLeft, 0.01f)
        val rest = fitness(rides, now, pauses = listOf(pause(95, 10))) // 15 active hours
        assertEquals(Phase.REST, rest.phase)
        assertEquals(9L, rest.left.toHours())
        // Several pauses, in any order
        val two = fitness(rides, now, pauses = listOf(pause(40, 20), pause(90, 60)))
        assertEquals(22L, two.left.toHours())
        // A pause before the ride has no effect
        assertEquals(fitness(rides, now), fitness(rides, now, pauses = listOf(pause(200, 150))))
    }

    @Test
    fun rideEndsThePause() {
        val pauses = listOf(pause(100, 90), pause(50, null))
        assertEquals(pauses, endPauses(pauses, listOf(ride(60), ride(20, minutes = 10))))
        assertEquals(listOf(pause(100, 90), pause(50, 30)), endPauses(pauses, listOf(ride(10), ride(30), ride(60))))
    }

    @Test
    fun earliestStart() {
        assertEquals(ago(168), earliestPause(emptyList(), emptyList(), now))
        assertEquals(ago(49), earliestPause(listOf(ride(50), ride(20, minutes = 5)), listOf(pause(100, 90)), now))
        assertEquals(ago(30), earliestPause(listOf(ride(50)), listOf(pause(40, 30)), now))
    }

    @Test
    fun weeksWithAPauseAreSkipped() {
        val day = 24L
        // Two rides this week and three weeks ago, nothing in between
        val rides = listOf(ride(day), ride(3 * day), ride(22 * day), ride(24 * day))
        assertEquals(1, weeksInARow(rides, now))
        assertEquals(2, weeksInARow(rides, now, pauses = listOf(pause(20 * day, 8 * day))))
        assertEquals(1, weeksInARow(rides, now, pauses = listOf(pause(13 * day, 8 * day))))
        assertEquals(0, weeksInARow(emptyList(), now, pauses = listOf(pause(20 * day, null))))
    }

    @Test
    fun suggestionIgnoresPausedTime() {
        val rides = (0 until 6L).flatMap { week -> listOf(1L, 5L).map { ride((week * 7 + it) * 24) } }
        assertEquals(72, suggestGoals(rides, now)!!.windowHours)
        val pauses = (0 until 6L).map { pause((it * 7 + 4) * 24, (it * 7 + 2) * 24) }
        assertEquals(48, suggestGoals(rides, now, pauses)!!.windowHours)
    }

    @Test
    fun text() {
        val pauses = listOf(pause(100, 90), pause(50, null))
        assertEquals(pauses, pausesFromText(pausesToText(pauses)))
        assertEquals(emptyList<Pause>(), pausesFromText(""))
    }
}
