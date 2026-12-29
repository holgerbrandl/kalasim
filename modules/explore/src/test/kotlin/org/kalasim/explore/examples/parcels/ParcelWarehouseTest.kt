package org.kalasim.explore.examples.parcels

import kotlin.math.abs
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.DurationUnit

class ParcelWarehouseTest {
    private val config = WarehouseConfig(trucksPerLine = 40)
    private val withoutFailures = config.copy(meanTimeBetweenFailures = 1_000_000.hours)

    @Test
    fun `all parcels are shipped if no chute fails`() {
        val result = simulateWarehouse(withoutFailures, Strategy.CONTINUE, seed = 1)
        assertEquals(config.trucksPerLine * config.parcelsPerTruck, result.arrived)
        assertEquals(0, result.missed)
        assertEquals(0, result.manuallySorted)
    }

    @Test
    fun `strategies do not matter if no chute fails`() {
        val results = Strategy.entries.map { simulateWarehouse(withoutFailures, it, seed = 2) }
        assertEquals(1, results.map { it.loads }.distinct().size)
    }

    @Test
    fun `the same seed gives the same shift, and other seeds do not`() {
        val first = simulateWarehouse(config, Strategy.DIVERT, seed = 3)
        assertEquals(first, simulateWarehouse(config, Strategy.DIVERT, seed = 3))
        assertNotEquals(first.loads, simulateWarehouse(config, Strategy.DIVERT, seed = 4).loads)
    }

    @Test
    fun `strategies face the same parcels, and only divert sorts manually`() {
        val (proceed, throttle, divert) = Strategy.entries.map { simulateWarehouse(config, it, seed = 1) }
        assertEquals(proceed.arrived, throttle.arrived)
        assertEquals(proceed.arrived, divert.arrived)
        assertEquals(0, proceed.manuallySorted + throttle.manuallySorted)
        assertTrue(divert.manuallySorted > 0)
        assertTrue(divert.recirculations < proceed.recirculations)
    }

    @Test
    fun `the load of the belt matches Little's law`() {
        val result = simulateWarehouse(withoutFailures.copy(chutesPerLine = 1), Strategy.CONTINUE, seed = 1)

        // With a single chute, each parcel needs the induction time and half a loop, unless the chute is full
        val minutesOnBelt = (config.inductionTime + config.loopTime / 2).toDouble(DurationUnit.MINUTES) +
            config.loopTime.toDouble(DurationUnit.MINUTES) * result.recirculations / result.arrived
        val expected = result.arrived * minutesOnBelt / config.shift.toDouble(DurationUnit.MINUTES)
        val actual = result.loads.map { it.onBelt }.average()
        assertTrue(abs(actual - expected) < 0.03 * expected, "expected $expected, but was $actual")
    }

    @Test
    fun `a warehouse with more lines handles proportionally more parcels`() {
        val result = simulateWarehouse(withoutFailures.copy(lines = 3), Strategy.CONTINUE, seed = 1)
        assertEquals(3 * config.trucksPerLine * config.parcelsPerTruck, result.shipped)
    }
}
