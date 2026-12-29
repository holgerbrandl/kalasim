package org.kalasim.explore.examples.packing

import org.kalasim.*
import org.kalasim.explore.ExplorationRuntime
import org.kalasim.explore.crac.ExploreLauncher
import org.kalasim.explore.crac.WorkerRun
import org.kalasim.explore.enableExploration
import java.util.Locale
import java.util.Random
import java.util.SplittableRandom
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.DurationUnit

const val MEAN_PACKING_MINUTES = 6.0

/** The first samples of `Random` are almost identical for neighboring seeds, so seeds need to be mixed first. */
fun mixSeed(seed: Long) = SplittableRandom(seed).nextLong()

/** All assumptions of the model in one reviewable place. Money is in EUR. */
data class StationConfig(
    val corePackers: Int = 3,
    val maxFlexPackers: Int = 4,
    val shift: Duration = 600.minutes,
    /** Time between calling flex packers and their arrival at the station. */
    val callLeadTime: Duration = 15.minutes,
    val decisionInterval: Duration = 30.minutes,
    val flexCostPerMinute: Double = 0.5,
    val waitCostPerMinute: Double = 0.15,
    /** Charge for each order which is still waiting at the time of evaluation. */
    val openOrderCost: Double = 1.0,
    /** Forecast orders per minute, by hour of the shift. */
    val forecast: List<Double> = listOf(0.4, 0.4, 0.7, 0.7, 0.4, 0.4, 0.8, 0.8, 0.4, 0.3)
)

data class ShiftResult(
    val arrived: Int, val packed: Int, val waiting: Int,
    val flexHours: Double, val meanWaitMinutes: Double, val cost: Double
)

class PackingStation(val config: StationConfig, seed: Long) : SimulationEntity("station") {
    val packers = Resource("packers", capacity = config.corePackers)
    val waiting = mutableSetOf<Order>()

    /** Drives demand only, so that all policies face the same orders for the same seed. */
    val demand = Random(mixSeed(seed))

    /** How far today's demand deviates from the forecast. Not known to any policy. */
    var demandLevel = 0.8 + 0.5 * demand.nextDouble()

    var arrived = 0
    var packed = 0
    var finishedWaits = 0.0

    private val opened = now
    private var flexSince = now
    private var flexMinutes = 0.0

    var flexPackers = 0
        set(value) {
            require(value in 0..config.maxFlexPackers)
            flexMinutes += field * minutesSince(flexSince)
            flexSince = now
            field = value
            // Orders in progress are completed when the crew is reduced.
            packers.capacity = (config.corePackers + value).toDouble()
        }

    fun minutesSince(time: SimTime) = (now - time).toDouble(DurationUnit.MINUTES)

    fun ordersPerMinute(): Double {
        val hour = (minutesSince(opened) / 60).toInt()
        return demandLevel * config.forecast[hour.coerceAtMost(config.forecast.lastIndex)]
    }

    fun result(): ShiftResult {
        val flex = flexMinutes + flexPackers * minutesSince(flexSince)
        val waits = finishedWaits + waiting.sumOf { minutesSince(it.arrival) }
        val cost = flex * config.flexCostPerMinute + waits * config.waitCostPerMinute +
                waiting.size * config.openOrderCost
        return ShiftResult(arrived, packed, waiting.size, flex / 60, waits / maxOf(arrived, 1), cost)
    }
}

class Order(val station: PackingStation, val packingTime: Duration) : Component() {
    val arrival = now

    override fun process() = sequence {
        station.arrived++
        station.waiting += this@Order
        request(station.packers) {
            station.waiting -= this@Order
            station.finishedWaits += station.minutesSince(arrival)
            hold(packingTime)
        }
        station.packed++
    }
}

class OrderIntake(val station: PackingStation) : Component() {
    private fun exponential(mean: Double) = -mean * ln(1 - station.demand.nextDouble())

    override fun process() = sequence {
        while(true) {
            hold(exponential(1 / station.ordersPerMinute()).minutes)
            Order(station, packingTime = (2 + exponential(MEAN_PACKING_MINUTES - 2)).minutes)
        }
    }
}

/** Decides periodically how many flex packers to call. */
abstract class ShiftLead(val station: PackingStation) : Component() {

    abstract suspend fun SequenceScope<Component>.decide(): Int

    override fun process() = sequence {
        while(true) staff(decide())
    }

    /** Call a flex crew and wait until the next decision is due. */
    protected suspend fun SequenceScope<Component>.staff(flex: Int) {
        hold(station.config.callLeadTime)
        station.flexPackers = flex
        hold(station.config.decisionInterval - station.config.callLeadTime)
    }
}

class FixedCrew(station: PackingStation, val flex: Int) : ShiftLead(station) {
    override suspend fun SequenceScope<Component>.decide() = flex
}

/** Staffs by forecast alone, such that packers are busy for the share `targetLoad` of their time. */
class TimetableCrew(station: PackingStation, val targetLoad: Double) : ShiftLead(station) {
    private val opened = now

    override suspend fun SequenceScope<Component>.decide(): Int = with(station.config) {
        val hour = (station.minutesSince(opened) + callLeadTime.toDouble(DurationUnit.MINUTES)) / 60
        val workload = forecast[hour.toInt().coerceAtMost(forecast.lastIndex)] * MEAN_PACKING_MINUTES
        (ceil(workload / targetLoad).toInt() - corePackers).coerceIn(0, maxFlexPackers)
    }
}

/** One flex packer for each `ordersPerPacker` waiting orders. */
fun PackingStation.reactiveCrew(ordersPerPacker: Int) =
    ceil(waiting.size.toDouble() / ordersPerPacker).toInt().coerceAtMost(config.maxFlexPackers)

class ReactiveCrew(station: PackingStation, val ordersPerPacker: Int) : ShiftLead(station) {
    override suspend fun SequenceScope<Component>.decide() = station.reactiveCrew(ordersPerPacker)
}

data class Candidate(val flex: Int, val future: Long)

/** Tries each crew size in several possible futures, and calls the one with the lowest mean cost. */
class PredictiveCrew(station: PackingStation, val ordersPerPacker: Int, val futures: Int) : ShiftLead(station) {
    val calls = mutableListOf<Int>()

    override suspend fun SequenceScope<Component>.decide(): Int {
        val candidates = (0..station.config.maxFlexPackers).flatMap { flex ->
            (1L..futures).map { Candidate(flex, it) }
        }

        val outcomes = explore(candidates) { (flex, future) ->
            // Do not peek: replace the actual demand by a sample from the forecast.
            station.demand.setSeed(mixSeed(-future))
            station.demandLevel = 1.0

            staff(flex)
            repeat(2) { staff(station.reactiveCrew(ordersPerPacker)) }
            station.result().cost
        }

        return outcomes.groupBy { it.alternative.flex }
            .minBy { (_, results) -> results.map { it.result }.average() }.key
            .also { calls += it }
    }
}

/** Runs one shift without exploration on any JVM. */
fun simulateShift(
    seed: Long, config: StationConfig = StationConfig(), shiftLead: (PackingStation) -> ShiftLead
): ShiftResult {
    lateinit var station: PackingStation
    createSimulation {
        station = PackingStation(config, seed)
        OrderIntake(station)
        shiftLead(station)
    }.run(config.shift)
    return station.result()
}

/** Compares simple policies. They are tuned on one set of shifts, and assessed on another one. */
object PackingExperiment {
    val tuningSeeds = 1L..200L
    val testSeeds = 1001L..1020L

    private fun report(name: String, seeds: LongRange, lead: (PackingStation) -> ShiftLead) {
        val shifts = seeds.map { simulateShift(it, shiftLead = lead) }
        println(
            "%-14s cost=%7.2f wait=%6.2f flexHours=%5.2f".format(
                Locale.US, name, shifts.map { it.cost }.average(),
                shifts.map { it.meanWaitMinutes }.average(), shifts.map { it.flexHours }.average()
            )
        )
        if(seeds == testSeeds) println("   " + shifts.map { "%.1f".format(Locale.US, it.cost) })
    }

    @JvmStatic
    fun main(args: Array<String>) {
        for(seeds in listOf(tuningSeeds, testSeeds)) {
            println("Shifts $seeds")
            (0..4).forEach { flex -> report("fixed $flex", seeds) { FixedCrew(it, flex) } }
            listOf(0.6, 0.7, 0.8, 0.9).forEach { load ->
                report("timetable $load", seeds) { TimetableCrew(it, load) }
            }
            (1..8).forEach { k -> report("reactive $k", seeds) { ReactiveCrew(it, k) } }
        }
    }
}

/** Worker entry point for the predictive policy. */
object PackingModel {
    @JvmStatic
    fun main(args: Array<String>) {
        val launch = WorkerRun.open(PackingModel::class.java.name, args)
        val config = StationConfig()
        lateinit var runtime: ExplorationRuntime
        lateinit var station: PackingStation
        lateinit var lead: PredictiveCrew

        createSimulation {
            runtime = enableExploration(launch.backend)
            station = PackingStation(config, launch.setting("SEED").toLong())
            OrderIntake(station)
            lead = PredictiveCrew(
                station, launch.setting("ORDERS_PER_PACKER").toInt(), launch.setting("FUTURES").toInt()
            )
        }

        runtime.run(config.shift) { mapOf("result" to station.result(), "calls" to lead.calls) }
    }
}

/** Runs the predictive policy for the given seeds. Requires Linux or WSL and a Warp-capable JDK. */
object PackingLauncher {
    @JvmStatic
    fun main(args: Array<String>) {
        val seeds = if(args.isEmpty()) PackingExperiment.testSeeds.toList() else args.map { it.toLong() }
        for(seed in seeds) ExploreLauncher.launch(
            workerMainClass = PackingModel::class,
            parallelism = 8,
            modelSettings = mapOf("SEED" to "$seed", "ORDERS_PER_PACKER" to "3", "FUTURES" to "6"),
            prefix = "packing-$seed-"
        )
    }
}
