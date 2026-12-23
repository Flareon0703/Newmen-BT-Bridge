package com.newmen.btbridge.core

/** Latency statistics in nanoseconds. Internal processing time only. */
data class LatencySnapshot(
    val samples: Int,
    val totalRecorded: Long,
    val avgNanos: Long,
    val p50Nanos: Long,
    val p95Nanos: Long,
    val p99Nanos: Long,
    val maxNanos: Long,
    val recentNanos: LongArray
) {
    companion object {
        val Empty = LatencySnapshot(0, 0, 0, 0, 0, 0, 0, LongArray(0))
    }
}

/**
 * Fixed-size rolling window of latency samples. Used to measure the time from
 * "input report received" to "Bluetooth sendReport() returned". This is NOT
 * end-to-end latency: radio transmission, Bluetooth scheduling, USB polling and
 * Windows processing are outside this measurement.
 */
class LatencyTracker(private val capacity: Int = 4096) {
    private val samples = LongArray(capacity)
    private var next = 0
    private var size = 0
    private var recorded = 0L

    @Synchronized
    fun record(nanos: Long) {
        if (nanos < 0) return
        samples[next] = nanos
        next = (next + 1) % capacity
        if (size < capacity) size++
        recorded++
    }

    @Synchronized
    fun reset() {
        next = 0
        size = 0
        recorded = 0L
    }

    @Synchronized
    fun snapshot(): LatencySnapshot {
        if (size == 0) return LatencySnapshot.Empty
        val chrono = LongArray(size)
        var sum = 0L
        for (i in 0 until size) {
            val pos = if (size < capacity) i else (next + i) % capacity
            val value = samples[pos]
            chrono[i] = value
            sum += value
        }
        val sorted = chrono.copyOf()
        sorted.sort()
        fun pct(p: Double): Long = sorted[((size - 1) * p).toLong().toInt().coerceIn(0, size - 1)]
        val recentCount = minOf(64, size)
        return LatencySnapshot(
            samples = size,
            totalRecorded = recorded,
            avgNanos = sum / size,
            p50Nanos = pct(0.50),
            p95Nanos = pct(0.95),
            p99Nanos = pct(0.99),
            maxNanos = sorted[size - 1],
            recentNanos = chrono.copyOfRange(size - recentCount, size)
        )
    }
}
