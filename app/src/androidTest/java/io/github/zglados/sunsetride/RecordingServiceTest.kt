package io.github.zglados.sunsetride

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Records a made-up ride through the real service, with positions from a test provider. */
@RunWith(AndroidJUnit4::class)
class RecordingServiceTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS,
        Manifest.permission.ACTIVITY_RECOGNITION,
    )
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val manager = context.getSystemService(LocationManager::class.java)
    private val dao = RideDatabase.get(context).recordings()

    // The ride happened in the last hour with a position every 8 seconds, but it is sent in seconds. Android wants at
    // least one second of its own clock between two positions, and no time before the emulator's start.
    private var millisAgo = 3_600_000L
    private var positionsLeft = 110
    private var north = 0.0

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    @Before
    fun clean(): Unit = runBlocking {
        shell("appops set ${context.packageName} android:mock_location allow")
        @Suppress("DEPRECATION")
        manager.addTestProvider(
            LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true, Criteria.POWER_HIGH, Criteria.ACCURACY_FINE,
        )
        manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Store(context).logSteps = false
        delete()
        while (SystemClock.elapsedRealtime() < 115_000) Thread.sleep(1000)
    }

    @After
    fun remove(): Unit = runBlocking {
        manager.removeTestProvider(LocationManager.GPS_PROVIDER)
        Store(context).logSteps = false
        delete()
    }

    private suspend fun delete() {
        dao.finished().forEach { dao.delete(it.id) }
        dao.unfinished()?.let { dao.delete(it.id) }
    }

    private fun ride(seconds: Int, speed: Float) = repeat(seconds / 8) {
        millisAgo -= 8000
        positionsLeft--
        north += speed * 8
        manager.setTestProviderLocation(
            LocationManager.GPS_PROVIDER,
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = 25.77 + north / 111_194.9
                longitude = -80.19
                accuracy = 5f
                altitude = 10.0
                this.speed = speed
                time = System.currentTimeMillis() - millisAgo
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - positionsLeft * 1_000_000_000L
            },
        )
        Thread.sleep(20)
    }

    private fun waitFor(what: String, check: () -> Boolean) {
        repeat(100) {
            if (check()) return
            Thread.sleep(100)
        }
        throw AssertionError("$what. Now: ${RecordingService.live.value}")
    }

    private fun stepLines() = AppLog.files.flatMap { it.readLines() }.filter { "Steps are" in it }

    private val meters get() = RecordingService.live.value?.recording?.meters ?: -1.0

    @Test
    fun recordsPausesAndGoesOn(): Unit = runBlocking {
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java).setAction(RecordingService.START)).use { app ->
            app.onActivity { assertEquals(Screen.RECORD, it.screen); RecordingService.start(it) }
            waitFor("Did not start") { RecordingService.live.value != null }
            val notifications = context.getSystemService(NotificationManager::class.java)
            val channel = notifications.getNotificationChannel(RecordingService.CHANNEL)
            assertEquals("Not among the silent ones", NotificationManager.IMPORTANCE_DEFAULT, channel.importance)
            assertNull("No sound", channel.sound)
            assertNull("The silent channel is gone", notifications.getNotificationChannel("recording"))
            // Steps can be turned on during the ride. Emulators may have no step sensor, then the log has to say so.
            waitFor("Steps are off") { stepLines().lastOrNull()?.endsWith("turned off") == true }
            Store(context).logSteps = true
            waitFor("Steps are on") { stepLines().last().let { it.endsWith("Steps are logged") || it.endsWith("no sensor") } }
            Thread.sleep(1000)
            ride(308, 5f) // the first position only marks the start
            waitFor("300 seconds of riding") { meters in 1480.0..1520.0 }
            ride(120, 0f) // a red light
            ride(104, 5f)
            waitFor("Stop and 100 seconds more") { meters in 2000.0..2040.0 }
            waitFor("The route is drawn") { RecordingService.route.value.size > 40 }
            Thread.sleep(1500)
            shell("screencap -p /sdcard/Download/app-recording.png")
            val before = RecordingService.live.value!!.recording
            assertEquals(404.0, before.movingMillis / 1000.0, 5.0)

            RecordingService.send(context, RecordingService.PAUSE)
            waitFor("Pause") { RecordingService.live.value!!.recording.paused }
            ride(64, 5f)
            Thread.sleep(500)
            assertEquals("Nothing counts during a pause", before.meters, meters, 0.0)
            RecordingService.send(context, RecordingService.RESUME)
            waitFor("End of the pause") { !RecordingService.live.value!!.recording.paused }
            Thread.sleep(500)
            ride(112, 5f)
            waitFor("After the pause") { meters in 2520.0..2560.0 }

            // Android stops the service: everything is saved and the ride can go on
            context.stopService(Intent(context, RecordingService::class.java))
            waitFor("Stop") { RecordingService.live.value == null }
            waitFor("Saved state") { runBlocking { (dao.unfinished()?.meters ?: 0.0) > 2520 } }
            app.onActivity { RecordingService.start(it) }
            waitFor("Goes on") { meters in 2520.0..2560.0 }
            Thread.sleep(1000)
            ride(96, 5f)
            waitFor("After the interruption") { meters in 3000.0..3040.0 }

            RecordingService.send(context, RecordingService.FINISH)
            waitFor("End") { RecordingService.live.value == null }
            assertNull(dao.unfinished())
            val saved = dao.finished().single()
            assertEquals(3020.0, saved.meters, 20.0)
            assertEquals(604.0, saved.movingMillis / 1000.0, 8.0)
            assertNotNull(saved.endMillis)
            val again = replay(dao.points(saved.id))
            assertEquals(saved.meters, again.meters, 0.1)

            // A start by mistake leaves nothing behind
            app.onActivity { RecordingService.start(it) }
            waitFor("Second start") { RecordingService.live.value != null }
            RecordingService.send(context, RecordingService.FINISH)
            waitFor("Second end") { RecordingService.live.value == null }
            assertNull(dao.unfinished())
            assertEquals(1, dao.finished().size)
            assertTrue(dao.points(saved.id + 1).isEmpty())
        }
    }
}
