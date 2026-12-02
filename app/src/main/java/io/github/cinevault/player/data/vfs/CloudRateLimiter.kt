package io.github.cinevault.player.data.vfs

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coroutine-safe per-provider/host request pacer to prevent HTTP 429 and commercial cloud
 * risk-control bans during recursive directory scans and rapid playback resolution.
 */
object CloudRateLimiter {
    const val QUARK_INTERVAL_MS = 380L
    const val PAN115_INTERVAL_MS = 520L
    const val ALIYUN_INTERVAL_MS = 320L

    private class PacerBucket {
        val mutex = Mutex()
        var initialized = false
        var lastTimestampMs = 0L
    }

    private val buckets = ConcurrentHashMap<String, PacerBucket>()

    suspend fun acquire(key: String, minIntervalMs: Long) {
        if (minIntervalMs <= 0L) return
        val bucket = buckets.computeIfAbsent(key) { PacerBucket() }
        bucket.mutex.withLock {
            val now = monotonicMs()
            if (bucket.initialized) {
                val elapsed = now - bucket.lastTimestampMs
                val waitMs = minIntervalMs - elapsed
                if (waitMs > 0L) {
                    delay(waitMs)
                }
            } else {
                bucket.initialized = true
            }
            bucket.lastTimestampMs = monotonicMs()
        }
    }

    internal fun resetForTests() {
        buckets.clear()
    }

    private fun monotonicMs(): Long = System.nanoTime() / 1_000_000L
}
