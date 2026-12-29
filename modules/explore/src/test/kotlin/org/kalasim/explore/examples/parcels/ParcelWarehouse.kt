package org.kalasim.explore.examples.parcels

import org.kalasim.*
import org.kalasim.misc.ComponentTrackingConfig
import org.kalasim.misc.ResourceTrackingConfig
import java.nio.file.Path
import java.util.Random
import java.util.SplittableRandom
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.measureTimedValue

/**
 * All assumptions of the warehouse in one reviewable place. The warehouse grows by the number of sorter [lines].
 * Trucks, docks and staff are given per line, but shared by the entire warehouse.
 */
data class WarehouseConfig(
    val lines: Int = 1,
    val shift: Duration = 8.hours,

    // Inbound
    val trucksPerLine: Int = 60,
    val parcelsPerTruck: Int = 500,
    /** Trucks arrive at random times within this period. */
    val inboundWindow: Duration = 390.minutes,
    val docksPerLine: Int = 8,
    val dockingTime: Duration = 5.minutes,
    val unloadingTime: Duration = 2.5.seconds,

    // Sorting
    val inductionStations: Int = 3,
    val inductionTime: Duration = 2.seconds,
    val beltSlots: Int = 200,
    val loopTime: Duration = 2.minutes,
    val chutesPerLine: Int = 20,
    val slotsPerChute: Int = 40,
    /** Share of the belt that may be used while a chute of the line is down, see [Strategy.THROTTLE]. */
    val throttledBeltShare: Double = 0.6,

    // Failures of chutes
    val meanTimeBetweenFailures: Duration = 20.hours,
    val meanRepairTime: Duration = 25.minutes,
    val techniciansPerLine: Int = 1,

    // Manual sorting and outbound
    val manualSortersPerLine: Int = 4,
    val manualSortingTime: Duration = 25.seconds,
    val loadersPerLine: Int = 20,
    val loadingTime: Duration = 12.seconds,
    val departureInterval: Duration = 1.hours
)

/** Where a parcel currently is. */
enum class Stage { STAGED, ON_BELT, IN_CHUTE, MANUAL_SORTING, LOADED, SHIPPED }

/** State of the warehouse at the end of a minute. */
data class WarehouseLoad(val minute: Int, val staged: Int, val onBelt: Int, val manual: Int, val failedChutes: Int)

data class WarehouseResult(
    val strategy: Strategy, val seed: Int,
    val arrived: Int, val shipped: Int, val recirculations: Int, val manuallySorted: Int,
    val meanDwellMinutes: Double, val loads: List<WarehouseLoad>
) {
    /** Parcels that did not leave with the last departure of the shift. */
    val missed get() = arrived - shipped
}

class Warehouse(val config: WarehouseConfig, val strategy: Strategy, val seed: Int) : SimulationEntity("warehouse") {
    val docks = Resource("docks", capacity = config.docksPerLine * config.lines)
    val loaders = Resource("loaders", capacity = config.loadersPerLine * config.lines)
    val manualSorters = Resource("manual sorters", capacity = config.manualSortersPerLine * config.lines)
    val technicians = Resource("technicians", capacity = config.techniciansPerLine * config.lines)

    val sorters = List(config.lines) { SorterLine(this, it) }
    val chutes = sorters.flatMap { it.chutes }

    private val stages = IntArray(Stage.entries.size)
    val loads = mutableListOf<WarehouseLoad>()
    var recirculations = 0
    var manuallySorted = 0
    private var dwellMinutes = 0.0

    /** Independent random numbers per purpose, so that all strategies face the same trucks, parcels and failures. */
    fun random(streamId: Int) = Random(SplittableRandom(seed * 1_000_003L + streamId).nextLong())

    fun count(stage: Stage) = stages[stage.ordinal]

    fun move(from: Stage?, to: Stage) {
        from?.let { stages[it.ordinal]-- }
        stages[to.ordinal]++
    }

    fun ship(parcel: WarehouseParcel) {
        dwellMinutes += (now - parcel.arrival).toDouble(DurationUnit.MINUTES)
        parcel.stage = Stage.SHIPPED
    }

    fun result(): WarehouseResult {
        val shipped = count(Stage.SHIPPED)
        return WarehouseResult(
            strategy, seed, stages.sum(), shipped, recirculations, manuallySorted, dwellMinutes / maxOf(shipped, 1), loads
        )
    }
}

/** A circular sorter with its own induction. The belt is shared by all chutes of the line. */
class SorterLine(val warehouse: Warehouse, index: Int) : SimulationEntity("line-$index") {
    private val config = warehouse.config
    val induction = Resource("induction-$index", capacity = config.inductionStations)
    val belt = Resource("belt-$index", capacity = config.beltSlots)
    val chutes = List(config.chutesPerLine) { Chute(this, it) }

    /** Limit the work in progress on the belt while a chute is down. */
    fun adjustBelt() {
        if (warehouse.strategy != Strategy.THROTTLE) return
        val share = if (chutes.any { it.failed }) config.throttledBeltShare else 1.0
        belt.capacity = (config.beltSlots * share).roundToInt().toDouble()
    }
}

/** Each chute serves one destination. */
class Chute(val line: SorterLine, val position: Int) : SimulationEntity("${line.name}-chute-$position") {
    private val config = line.warehouse.config
    val slots = Resource("$name-slots", capacity = config.slotsPerChute)
    val travelTime = config.loopTime * ((position + 1.0) / (config.chutesPerLine + 1))
    val loaded = mutableListOf<WarehouseParcel>()

    var failed = false
        set(value) {
            field = value
            line.adjustBelt()
        }

    val accepts get() = !failed && slots.available >= 1
}

class WarehouseParcel(val warehouse: Warehouse, val chute: Chute) : Component(trackingConfig = ComponentTrackingConfig.NONE) {
    val arrival = now
    var stage = Stage.STAGED
        set(value) {
            warehouse.move(field, value)
            field = value
        }

    init {
        warehouse.move(null, Stage.STAGED)
    }

    private val divert get() = warehouse.strategy == Strategy.DIVERT && chute.failed

    override fun process() = sequence {
        val line = chute.line
        val config = warehouse.config

        request(line.induction)
        var sorted = false

        if (!divert) {
            // A full belt blocks the induction station
            request(line.belt)
            stage = Stage.ON_BELT
            hold(config.inductionTime)
            release(line.induction)
            hold(chute.travelTime)

            while (!chute.accepts && !divert) {
                warehouse.recirculations++
                hold(config.loopTime)
            }

            if (chute.accepts) {
                request(chute.slots)
                stage = Stage.IN_CHUTE
                sorted = true
            }
            release(line.belt)
        } else {
            hold(config.inductionTime)
            release(line.induction)
        }

        if (!sorted) {
            stage = Stage.MANUAL_SORTING
            request(warehouse.manualSorters) { hold(config.manualSortingTime) }
            warehouse.manuallySorted++
        }

        request(warehouse.loaders) { hold(config.loadingTime) }
        if (sorted) release(chute.slots)
        stage = Stage.LOADED
        chute.loaded += this@WarehouseParcel
    }
}

/** Assigns inbound trucks to arrival times, and parcels to destinations. */
class Inbound(val warehouse: Warehouse) : Component() {
    private val stream = warehouse.random(streamId = 0)

    // Some destinations are much more popular than others
    private val cumulativeShare = warehouse.chutes.map { (it.position + 1.0).pow(-0.5) }.runningReduce(Double::plus)

    private fun nextDestination(): Chute {
        val target = stream.nextDouble() * cumulativeShare.last()
        val index = cumulativeShare.binarySearch(target).let { if (it < 0) -it - 1 else it }
        return warehouse.chutes[index]
    }

    override fun process() = sequence {
        val config = warehouse.config
        val opened = now
        val arrivals = List(config.trucksPerLine * config.lines) { config.inboundWindow * stream.nextDouble() }.sorted()

        for (arrival in arrivals) {
            hold(until = opened + arrival)
            Truck(warehouse, List(config.parcelsPerTruck) { nextDestination() })
        }
    }
}

class Truck(val warehouse: Warehouse, val destinations: List<Chute>) : Component() {
    override fun process() = sequence {
        request(warehouse.docks) {
            hold(warehouse.config.dockingTime)
            for (destination in destinations) {
                hold(warehouse.config.unloadingTime)
                WarehouseParcel(warehouse, destination)
            }
        }
    }
}

/** Lets a chute fail from time to time, and repairs it as soon as a technician is available. */
class ChuteFailures(val chute: Chute, streamId: Int) : Component() {
    private val warehouse = chute.line.warehouse
    private val stream = warehouse.random(streamId)

    private fun exponential(mean: Duration) = mean * -ln(1 - stream.nextDouble())

    override fun process() = sequence {
        while (true) {
            hold(exponential(warehouse.config.meanTimeBetweenFailures))
            chute.failed = true
            request(warehouse.technicians) { hold(exponential(warehouse.config.meanRepairTime)) }
            chute.failed = false
        }
    }
}

/** Ships all loaded parcels at each departure. The last one is at the end of the shift. */
class Departures(val warehouse: Warehouse) : Component() {
    override fun process() = sequence {
        while (true) {
            hold(warehouse.config.departureInterval, priority = Priority.LOWEST)
            for (chute in warehouse.chutes) {
                chute.loaded.forEach { warehouse.ship(it) }
                chute.loaded.clear()
            }
        }
    }
}

class LoadRecorder(val warehouse: Warehouse) : Component() {
    override fun process() = sequence {
        for (minute in generateSequence(0) { it + 1 }) {
            warehouse.loads += WarehouseLoad(
                minute, warehouse.count(Stage.STAGED), warehouse.count(Stage.ON_BELT),
                warehouse.count(Stage.MANUAL_SORTING), warehouse.chutes.count { it.failed }
            )
            hold(1.minutes)
        }
    }
}

/** Simulates one shift. The same seed gives the same trucks, parcels and failures for each strategy. */
fun simulateWarehouse(config: WarehouseConfig, strategy: Strategy, seed: Int): WarehouseResult {
    lateinit var warehouse: Warehouse

    createSimulation {
        // Large models record what they need, instead of a timeline and events for each entity
        entityTrackingDefaults.disableAll()
        entityTrackingDefaults.DefaultResourceConfig = ResourceTrackingConfig.NONE.copy(trackActivities = false)

        warehouse = Warehouse(config, strategy, seed)
        Inbound(warehouse)
        warehouse.chutes.forEachIndexed { index, chute -> ChuteFailures(chute, streamId = index + 1) }
        Departures(warehouse)
        LoadRecorder(warehouse)
    }.run(config.shift + 1.seconds)

    return warehouse.result()
}

/** Compares all strategies for the same shifts, and measures how the model scales. Runs on any JVM. */
object ParcelWarehouseLauncher {

    private fun Iterable<Number>.mean() = map { it.toDouble() }.average()

    /** @param args Optional directory to save the figures of the case study, which requires R with ggplot2. */
    @JvmStatic
    fun main(args: Array<String>) {
        val results = (1..20).flatMap { seed -> Strategy.entries.map { simulateWarehouse(WarehouseConfig(), it, seed) } }

        println("strategy   arrived  shipped  missed  recirculations  manual  dwell [min]")
        for ((strategy, shifts) in results.groupBy { it.strategy }) println(
            "%-9s %8.0f %8.0f %7.0f %15.0f %7.0f %12.1f".format(
                strategy, shifts.map { it.arrived }.mean(), shifts.map { it.shipped }.mean(), shifts.map { it.missed }.mean(),
                shifts.map { it.recirculations }.mean(), shifts.map { it.manuallySorted }.mean(),
                shifts.map { it.meanDwellMinutes }.mean()
            )
        )

        println("\nlines  chutes  parcels  runtime [s]")
        for (lines in listOf(1, 2, 4, 8, 16)) {
            val config = WarehouseConfig(lines = lines)
            val (result, runtime) = measureTimedValue { simulateWarehouse(config, Strategy.DIVERT, seed = 1) }
            println("%5d %7d %8d %12.1f".format(lines, lines * config.chutesPerLine, result.arrived, runtime.toDouble(DurationUnit.SECONDS)))
        }

        args.firstOrNull()?.let { ParcelWarehousePlots.save(results, Path.of(it)) }
    }
}
