package io.github.zglados.sunsetride

import android.content.Context
import android.os.SystemClock
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.Record
import kotlinx.coroutines.delay

/**
 * Writes test data to Health Connect. Right after the start of a test it may not know the new permissions yet,
 * so try again for a while. A permission that is really missing still fails with the original error.
 */
suspend fun writeToHealthConnect(context: Context, records: List<Record>, waitMillis: Long = 30_000) {
    val end = SystemClock.elapsedRealtime() + waitMillis
    while (true) {
        try {
            HealthConnectClient.getOrCreate(context).insertRecords(records)
            return
        } catch (e: SecurityException) {
            if (SystemClock.elapsedRealtime() >= end) throw e
            delay(500)
        }
    }
}
