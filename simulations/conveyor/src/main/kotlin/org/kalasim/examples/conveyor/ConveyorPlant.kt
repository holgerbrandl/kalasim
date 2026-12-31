package org.kalasim.examples.conveyor

import org.kalasim.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

const val LANES_PER_DOCK = 2

data class PlantConfig(
    /** Mean time between parcel arrivals at each of the 3 infeeds. */
    val meanInterArrival: Duration = 17.seconds,
    /** Parcels stop arriving after this time. By default, they arrive throughout the simulation. */
    val arrivalsUntil: Duration? = null,
    val noReadProbability: Double = 0.05,
    val parcelsPerPallet: Int = 12,
    val palletsPerTruck: Int = 3,
    /** Maximum number of parcels on the sorter loop. It must be less than its number of zones to avoid a gridlock. */
    val sorterCapacity: Int = 32,
    val breakdowns: Boolean = true,
    val randomSeed: Int = 42
)

/** A conveyor with a packing robot. */
class PackingCell(val belt: Belt, val station: Station) {
    /** Parcels which are heading for this cell, or still on its conveyor. */
    var assigned = 0
}

/** Connects the shuttle on the ground floor with the sorter on the mezzanine. */
class Induction(val ground: Belt, val lift: Carrier, val mezzanine: Belt, val loopIndex: Int) {
    var assigned = 0
}

/** A chute for a single [destination], with a pallet at its end. */
class SortingLane(val destination: Int, val belt: Belt, val robot: Carrier, val loopIndex: Int) {
    val palletPosition = belt.path.last().let { Position(it.x, it.y + 4, 0.0) }

    val isPalletReady = State(false, "${belt.name} pallet ready")
    var pallet: Pallet? = null
}

/** Breaks down a [machine] repeatedly. Its repair requires one of the [technicians], who are shared by all machines. */
class Breakdown(
    private val machine: Machine,
    private val technicians: Resource,
    meanTimeBetweenFailures: Duration,
    private val repairTime: DurationDistribution
) : Component("Breakdown ${machine.name}") {

    private val timeToFailure = exponential(meanTimeBetweenFailures)

    override fun process() = sequence {
        while(true) {
            hold(timeToFailure(), "operating")
            machine.running.value = false
            log(StatusEvent(now, machine.name, "down"))

            request(technicians) {
                log(StatusEvent(now, machine.name, "repair"))
                hold(repairTime(), "repairing")
            }

            log(StatusEvent(now, machine.name, "up"))
            machine.running.value = true
        }
    }
}

/**
 * A distribution center, in which parcels are identified, packed, sorted by destination, palletized and shipped.
 *
 * All conveyors consist of zones, which are modelled as resources with a capacity of 1. Items claim the next zone (or
 * handling device) before they leave the current one. Accumulation, blocking and starvation are thus not modelled
 * explicitly, but emerge from the competition for zones.
 */
class ConveyorPlant(val config: PlantConfig) : SimulationEntity("Plant") {

    // 1. Inbound: 3 infeeds merge into the main line, which leads to the scanner
    val infeeds = listOf(
        Belt("INFEED-1", Position(0, 4), Position(10, 4), Position(10, 9)),
        Belt("INFEED-2", Position(0, 10), Position(9, 10)),
        Belt("INFEED-3", Position(0, 16), Position(14, 16), Position(14, 11))
    )
    val mainLine = Belt("MAIN", Position(10, 10), Position(19, 10))
    val mergeIndex = infeeds.zip(listOf(0, 0, mainLine.indexAt(14, 10))).toMap()
    val scanner = Station("SCANNER", mainLine.zones.last(), constant(1.seconds))

    // 2. Parcels without a readable label are diverted to a manual recoding desk
    val identifiedLine = Belt("IDENTIFIED", Position(20, 10), Position(29, 10))
    val recodeExit = identifiedLine.indexAt(21, 10)
    val recodeReturn = identifiedLine.indexAt(26, 10)
    val recodeLine = Belt("RECODE", Position(21, 11), Position(21, 16), Position(26, 16), Position(26, 11))
    val recodeDesk = Station(
        "RECODING", recodeLine.zones[recodeLine.indexAt(23, 16)], triangular(10.seconds, 15.seconds, 30.seconds)
    )

    // 3. A turntable feeds 3 parallel packing cells
    val turntable = Turntable("TURNTABLE", Position(31, 10), degreesPerSecond = 90.0)
    val packingCells = listOf(
        Belt("PACK-A", Position(31, 8), Position(31, 4), Position(41, 4)),
        Belt("PACK-B", Position(33, 10), Position(41, 10)),
        Belt("PACK-C", Position(31, 12), Position(31, 16), Position(41, 16))
    ).map {
        val zone = it.zones[it.indexAt(37, it.path.last().y.toInt())]
        PackingCell(it, Station("PACKER-${it.name.last()}", zone, triangular(7.seconds, 9.seconds, 13.seconds)))
    }

    // 4. A shuttle collects the packed parcels, which are then lifted to the mezzanine
    val shuttle = Carrier("SHUTTLE", "shuttle", speed = 3.0, home = Position(43, 10))
    val sorter = Belt(
        "SORTER",
        Position(52, 15, 3), Position(52, 5, 3), Position(78, 5, 3), Position(78, 15, 3), Position(53, 15, 3),
        speed = 1.5
    )
    val sorterSlots = Resource("sorter slots", capacity = config.sorterCapacity)
    val inductions = listOf(7, 13).map { y ->
        Induction(
            Belt("INDUCT-$y", Position(45, y), Position(46, y)),
            Carrier("LIFT-$y", "lift", speed = 1.5, home = Position(48, y)),
            Belt("MEZZANINE-$y", Position(50, y, 3), Position(51, y, 3)),
            loopIndex = sorter.indexAt(52, y)
        )
    }

    // 5. Chutes lead back to the ground floor. Each pair of lanes shares a palletizing robot
    val robots = listOf(57, 65, 73).map { x ->
        Carrier("PALLETIZER-$x", "robot", speed = 2.0, home = Position(x, 24, 1))
    }
    val lanes = robots.flatMap { listOf(it.home.x - 2 to it, it.home.x + 2 to it) }.mapIndexed { index, (x, robot) ->
        val chute = Belt("LANE-${'A' + index}", Position(x, 16.0, 3.0), Position(x, 22.0, 0.0))
        SortingLane(index, chute, robot, loopIndex = sorter.indexAt(x.toInt(), 15))
    }

    // 6. Outbound: AGVs bring full pallets to the pallet line, where they are wrapped, labeled and loaded on trucks
    val palletLine = Belt("PALLETS", Position(46, 23), Position(4, 23), speed = 0.5, pitch = 3.0)
    val palletTransfer = Zone(palletLine, -1, Position(49, 23))
    val wrapper = Station("WRAPPER", palletLine.zones[palletLine.indexAt(34, 23)], constant(25.seconds))
    val labeler = Station("LABELER", palletLine.zones[palletLine.indexAt(25, 23)], constant(6.seconds))
    val docks = listOf(16, 10, 4).map { Dock(this, it) }
    val fleet = Fleet(this)

    val belts = infeeds + mainLine + identifiedLine + recodeLine + packingCells.map { it.belt } +
            inductions.flatMap { listOf(it.ground, it.mezzanine) } + sorter + lanes.map { it.belt } +
            palletLine + docks.map { it.belt }
    val stations = listOf(scanner, recodeDesk) + packingCells.map { it.station } + wrapper + labeler
    val carriers = listOf(shuttle) + inductions.map { it.lift } + robots

    // Indicators
    var backlog = 0
    var inducted = 0
    var noReads = 0
    var recirculations = 0
    var palletized = 0
    var shipped = 0

    val kpis: PlantKpis
        get() = PlantKpis(
            backlog = backlog,
            onConveyor = inducted - palletized,
            onSorter = sorterSlots.claimed.toInt(),
            inducted = inducted,
            palletized = palletized,
            shipped = shipped,
            noReads = noReads,
            recirculations = recirculations
        )

    init {
        require(config.sorterCapacity < sorter.zones.size) { "The sorter needs at least one free zone to keep moving" }

        carriers.forEach { log(SpawnEvent(now, it.name, it.kind, it.position)) }
        lanes.forEach { Pallet(this, it, supplyTime = Duration.ZERO) }
        docks.forEach { Truck(it) }

        // Demand differs between destinations
        val destinations = enumerated(mapOf(0 to 0.22, 1 to 0.20, 2 to 0.18, 3 to 0.16, 4 to 0.14, 5 to 0.10))
        infeeds.forEach { infeed ->
            ComponentGenerator(
                iat = exponential(config.meanInterArrival),
                until = config.arrivalsUntil?.let { env.now + it },
                name = "Arrivals ${infeed.name}"
            ) {
                Parcel(this@ConveyorPlant, infeed, destinations())
            }
        }

        if(config.breakdowns) {
            val technicians = Resource("technicians", capacity = 1)
            val repairTime = triangular(30.seconds, 60.seconds, 120.seconds)

            listOf(mainLine, packingCells[1].station, sorter, inductions[1].lift, robots[0], wrapper).forEach {
                Breakdown(it, technicians, meanTimeBetweenFailures = 25.minutes, repairTime)
            }
        }
    }
}

/** Publishes the plant indicators periodically. */
class KpiSampler(private val plant: ConveyorPlant, private val interval: Duration = 5.seconds) : Component() {
    override fun process() = sequence {
        while(true) {
            log(KpiEvent(now, plant.kpis))
            hold(interval)
        }
    }
}

/** Create a simulation of a [ConveyorPlant]. The [observer] is registered before any item is created. */
fun createPlant(config: PlantConfig = PlantConfig(), observer: EventListener = EventListener { }): ConveyorPlant {
    lateinit var plant: ConveyorPlant

    createSimulation(tickDurationUnit = DurationUnit.SECONDS, randomSeed = config.randomSeed) {
        // The plant has several hundred conveyor zones, and just its own events are relevant here
        entityTrackingDefaults.disableAll()
        addEventListener(observer)

        plant = ConveyorPlant(config)
        KpiSampler(plant)
    }

    return plant
}
