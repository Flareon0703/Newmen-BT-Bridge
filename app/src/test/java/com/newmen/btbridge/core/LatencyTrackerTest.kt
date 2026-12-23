package com.newmen.btbridge.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LatencyTrackerTest {

    private val ms = 1_000_000L

    @Test
    fun emptyTrackerHasEmptySnapshot() {
        val snapshot = LatencyTracker().snapshot()
        assertEquals(0, snapshot.samples)
        assertEquals(0L, snapshot.totalRecorded)
        assertEquals(0L, snapshot.avgNanos)
        assertEquals(0L, snapshot.p99Nanos)
        assertEquals(0, snapshot.recentNanos.size)
    }

    @Test
    fun percentilesMatchSortedDistribution() {
        val tracker = LatencyTracker()
        for (i in 1..100) tracker.record(i * ms)
        val s = tracker.snapshot()
        assertEquals(100, s.samples)
        assertEquals(100L, s.totalRecorded)
        assertEquals(50_500_000L, s.avgNanos)
        assertEquals(50 * ms, s.p50Nanos)
        assertEquals(95 * ms, s.p95Nanos)
        assertEquals(99 * ms, s.p99Nanos)
        assertEquals(100 * ms, s.maxNanos)
        assertEquals(64, s.recentNanos.size)
        assertEquals(37 * ms, s.recentNanos.first())
        assertEquals(100 * ms, s.recentNanos.last())
    }

    @Test
    fun ringBufferKeepsMostRecentSamples() {
        val tracker = LatencyTracker(capacity = 4)
        for (i in 1..6) tracker.record(i * ms)
        val s = tracker.snapshot()
        assertEquals(4, s.samples)
        assertEquals(6L, s.totalRecorded)
        assertEquals(4_500_000L, s.avgNanos)
        assertEquals(4 * ms, s.p50Nanos)
        assertEquals(6 * ms, s.maxNanos)
        assertArrayEquals(longArrayOf(3 * ms, 4 * ms, 5 * ms, 6 * ms), s.recentNanos)
        assertEquals(6L, tracker.snapshot().totalRecorded)
    }

    @Test
    fun singleSampleIsAvgMedianAndMax() {
        val tracker = LatencyTracker()
        tracker.record(123_456L)
        val s = tracker.snapshot()
        assertEquals(1, s.samples)
        assertEquals(123_456L, s.avgNanos)
        assertEquals(123_456L, s.p50Nanos)
        assertEquals(123_456L, s.p95Nanos)
        assertEquals(123_456L, s.p99Nanos)
        assertEquals(123_456L, s.maxNanos)
        assertEquals(1, s.recentNanos.size)
    }

    @Test
    fun negativeSamplesAreIgnored() {
        val tracker = LatencyTracker()
        tracker.record(-1L)
        assertEquals(0, tracker.snapshot().samples)
    }

    @Test
    fun resetClearsWindowAndTotals() {
        val tracker = LatencyTracker(capacity = 8)
        tracker.record(5 * ms)
        tracker.record(7 * ms)
        tracker.reset()
        val s = tracker.snapshot()
        assertEquals(0, s.samples)
        assertEquals(0L, s.totalRecorded)
        assertEquals(0, s.recentNanos.size)
        tracker.record(2 * ms)
        assertEquals(1, tracker.snapshot().samples)
        assertEquals(2 * ms, tracker.snapshot().maxNanos)
    }

    @Test
    fun capacityIsBoundedAtDefaultWindow() {
        val tracker = LatencyTracker()
        for (i in 1..5000) tracker.record(i.toLong())
        val s = tracker.snapshot()
        assertEquals(4096, s.samples)
        assertEquals(5000L, s.totalRecorded)
        assertEquals(5000L, s.maxNanos)
        assertEquals(4937L, s.recentNanos.first()) // last 64 of the 4096-sample window
        assertEquals(5000L, s.recentNanos.last())
    }
}
