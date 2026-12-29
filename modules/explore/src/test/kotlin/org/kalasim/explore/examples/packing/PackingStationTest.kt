package org.kalasim.explore.examples.packing

import org.kalasim.createSimulation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Behavioral checks, which would be run for each proposed change of the model. */
class PackingStationTest {

    @Test
    fun `all orders should be accounted for`() {
        lateinit var station: PackingStation
        createSimulation {
            station = PackingStation(StationConfig(), seed = 42)
            OrderIntake(station)
            ReactiveCrew(station, ordersPerPacker = 3)
        }.run(600.minutes)

        val inProgress = station.packers.claimed.toInt()
        assertTrue(station.arrived > 0)
        assertEquals(station.arrived, station.packed + inProgress + station.waiting.size)
    }

    @Test
    fun `the same seed should result in the same shift`() {
        val shifts = List(2) { simulateShift(seed = 42) { ReactiveCrew(it, 3) } }
        assertEquals(shifts[0], shifts[1])
    }

    @Test
    fun `demand level should differ between shifts`() {
        lateinit var levels: List<Double>
        createSimulation { levels = (1L..200L).map { PackingStation(StationConfig(), it).demandLevel } }

        // uniform between 0.8 and 1.3
        assertTrue(levels.min() < 0.85 && levels.max() > 1.25)
        assertEquals(1.05, levels.average(), absoluteTolerance = 0.05)
    }

    @Test
    fun `mean wait should match queueing theory for a single packer`() {
        // M/G/1 queue: Wq = lambda * E[S^2] / (2 * (1 - rho)) with S = 2 + Exp(mean 4)
        val lambda = 0.1
        val expectedWait = lambda * (36 + 16) / (2 * (1 - lambda * MEAN_PACKING_MINUTES))

        val config = StationConfig(corePackers = 1, forecast = listOf(lambda))
        lateinit var station: PackingStation
        createSimulation {
            station = PackingStation(config, seed = 42).apply { demandLevel = 1.0 }
            OrderIntake(station)
        }.run(500_000.minutes)

        assertEquals(expectedWait, station.result().meanWaitMinutes, absoluteTolerance = 0.05 * expectedWait)
    }

    @Test
    fun `reactive staffing should be cheaper than the best fixed crew`() {
        val seeds = 1L..50L
        fun meanCost(lead: (PackingStation) -> ShiftLead) = seeds.map { simulateShift(it, shiftLead = lead).cost }.average()

        val bestFixed = (0..4).minOf { flex -> meanCost { FixedCrew(it, flex) } }
        assertTrue(meanCost { ReactiveCrew(it, 3) } < bestFixed)
    }
}
