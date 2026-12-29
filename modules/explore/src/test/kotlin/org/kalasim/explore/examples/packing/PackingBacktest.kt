package org.kalasim.explore.examples.packing

import org.kalasim.Component
import org.kalasim.createSimulation
import java.util.Locale
import java.util.Random
import kotlin.math.ln
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** What operations would provide for each past shift. */
data class RecordedShift(val arrivals: List<Duration>, val meanWaitMinutes: Double)

/** Replays recorded arrivals instead of sampling them from the forecast. */
class RecordedIntake(
    val station: PackingStation, val arrivals: List<Duration>, val meanPackingMinutes: Double, seed: Long
) : Component() {
    private val packing = Random(mixSeed(seed))

    override fun process() = sequence {
        var last = Duration.ZERO
        for(arrival in arrivals) {
            hold(arrival - last)
            last = arrival
            Order(station, (2 - (meanPackingMinutes - 2) * ln(1 - packing.nextDouble())).minutes)
        }
    }
}

/** Compares recorded waits with the predictions of the model for the same arrivals and the same crew. */
object PackingBacktest {
    private const val FLEX_CREW = 2
    private val config = StationConfig()

    private fun meanWait(arrivals: List<Duration>, meanPackingMinutes: Double, seed: Long): Double {
        lateinit var station: PackingStation
        createSimulation {
            station = PackingStation(config, seed)
            RecordedIntake(station, arrivals, meanPackingMinutes, seed)
            FixedCrew(station, FLEX_CREW)
        }.run(config.shift)
        return station.result().meanWaitMinutes
    }

    /** Synthetic stand-in for an export from operations. */
    fun syntheticHistory(shifts: Int, meanPackingMinutes: Double): List<RecordedShift> = List(shifts) { shift ->
        val demand = Random(mixSeed(5000L + shift))
        val level = 0.8 + 0.5 * demand.nextDouble()
        val arrivals = generateSequence(0.0) { minute ->
            val rate = level * config.forecast[(minute / 60).toInt().coerceAtMost(config.forecast.lastIndex)]
            minute - ln(1 - demand.nextDouble()) / rate
        }.drop(1).map { it.minutes }.takeWhile { it < config.shift }.toList()

        RecordedShift(arrivals, meanWait(arrivals, meanPackingMinutes, seed = 9000L + shift))
    }

    data class Assessment(val recorded: Double, val predicted: Double, val covered: Int, val shifts: Int)

    /** Sorted mean waits, one for each replication. */
    private fun predictWaits(shift: RecordedShift, replications: Int) =
        (1L..replications).map { meanWait(shift.arrivals, MEAN_PACKING_MINUTES, it) }.sorted()

    private fun List<Double>.interval() = this[size / 10]..this[size * 9 / 10 - 1]

    /** 80% prediction interval for the mean wait. */
    fun predictionInterval(shift: RecordedShift, replications: Int = 100) =
        predictWaits(shift, replications).interval()

    /** Counts how often the recorded wait is within the 80% prediction interval. */
    fun assess(history: List<RecordedShift>, replications: Int = 100): Assessment {
        val predictions = history.map { predictWaits(it, replications) }
        val covered = history.zip(predictions).count { (shift, waits) -> shift.meanWaitMinutes in waits.interval() }
        return Assessment(
            history.map { it.meanWaitMinutes }.average(), predictions.map { it.average() }.average(),
            covered, history.size
        )
    }

    @JvmStatic
    fun main(args: Array<String>) {
        for(actualPackingMinutes in listOf(6.0, 6.6)) {
            val result = assess(syntheticHistory(shifts = 60, actualPackingMinutes))
            println(
                "actual packing %.1f min: recorded wait=%.2f predicted=%.2f, within interval: %d of %d".format(
                    Locale.US, actualPackingMinutes, result.recorded, result.predicted, result.covered, result.shifts
                )
            )
        }
    }
}
