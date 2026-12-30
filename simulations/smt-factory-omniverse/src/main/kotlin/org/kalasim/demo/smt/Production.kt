package org.kalasim.demo.smt

import org.kalasim.*
import org.kalasim.demo.smt.EquipmentState.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A machine of a line. */
class Station(val layout: StationLayout) {
    val data = layout.data
    val state = State(Idle, layout.id)

    var product: ProductData? = null
    var boardsInside = 0

    /** Remaining processing time until the next failure. */
    var timeToFailure: Duration? = null
}

/**
 * Material of a station according to the two-bin principle: One load is in use, and the next one is waiting at the port.
 * As soon as the latter is taken, a replacement is ordered.
 */
class MaterialSupply(private val order: (deliver: (Load) -> Unit) -> Unit) {
    private var remaining = 0

    val nextLoad = State<Load?>(null)

    var current: Load? = null
        private set

    val isEmpty get() = remaining == 0

    fun requestDelivery() = order { nextLoad.value = it }

    /** Starts to use the load from the port. */
    fun replace() {
        current = nextLoad.value!!
        remaining = current!!.quantity
        nextLoad.value = null
        requestDelivery()
    }

    fun takeUnit() {
        check(!isEmpty)
        remaining--
    }
}

/** A production line. Boards are transported from zone to zone, each of which has room for a single board. */
class Line(val layout: LineLayout, private val hall: Hall) {
    val factory = hall.factory

    val stations = layout.stations.map { Station(it) }
    val zones = layout.zones.map { Resource(it.id) }

    private val stationById = stations.associateBy { it.layout.id }
    fun stationAt(zone: Int) = layout.zones[zone].station?.let { stationById.getValue(it.id) }

    private val lots = generateSequence { factory.masterData.products.random(factory.random) }
        .flatMap { product -> List(product.magazinesPerLot) { product } }
        .iterator()

    /** Bare boards for the first station, and components for others. The last station has an output instead. */
    val supplies: Map<Station, MaterialSupply> = stations.dropLast(1)
        .filter { it.data.boardsPerLoad != null }
        .associateWith { station ->
            val isFirst = station == stations.first()

            MaterialSupply { deliver ->
                val type = if(isFirst) "magazine" else "reel_box"
                val product = if(isFirst) lots.next() else null
                SupplyOrder(hall, station.layout.port!!, type, product, station.data.boardsPerLoad!!, deliver)
            }
        }

    /** Output port of the last station. It is claimed by finished magazines until an AGV has picked them. */
    val outputOccupied = State(false, "${layout.id} output occupied")
    private var finishedBoards = 0

    init {
        supplies.values.forEach { it.requestDelivery() }
        launchBoard()
    }

    fun launchBoard() {
        Board(factory.nextId("Board"), this)
    }

    /** Puts a board into the magazine of the last station, and returns `true` if it is full. */
    fun addFinishedBoard(): Boolean {
        factory.reportCompleted(this)
        finishedBoards = (finishedBoards + 1) % stations.last().data.boardsPerLoad!!
        return finishedBoards == 0
    }

    fun collect(magazine: Load) {
        CollectionOrder(hall, stations.last().layout.port!!, magazine) { outputOccupied.value = false }
    }
}

/** A printed circuit board, which passes all stations of a [line]. */
class Board(name: String, private val line: Line) : Component(name) {

    private lateinit var product: ProductData

    override fun process() = sequence {
        val zones = line.layout.zones

        request(line.zones.first())
        takeBoardFromMagazine()

        for(index in zones.indices) {
            val station = line.stationAt(index)

            if(station != null && !station.data.isOven) {
                station.state.value = Processing
                if(station == line.stations.last()) unload(station) else process(station)
            }

            if(index == zones.lastIndex) break

            if(station != null && !station.data.isOven && line.zones[index + 1].claimed > 0) {
                station.state.value = Blocked
            }

            request(line.zones[index + 1])

            // Boards in an oven move at the same speed, so the next one can follow immediately. Everywhere else, a zone
            // is occupied until the board has reached the next one.
            val insideOven = station != null && station.data.isOven && station == line.stationAt(index + 1)
            if(insideOven) release(line.zones[index])
            advance(index)
            if(!insideOven) release(line.zones[index])

            if(index == 0) line.launchBoard()
        }

        line.stations.last().state.value = Idle
        release(line.zones.last())
    }

    private suspend fun SequenceScope<Component>.takeBoardFromMagazine() {
        val loader = line.stations.first()
        val supply = line.supplies.getValue(loader)
        takeMaterial(loader, supply)

        product = supply.current!!.product!!
        log(AppearEvent(now, name, "board", product.name, line.layout.zones.first().position))
    }

    /** Moves the board from the zone with the given [index] to the next one. */
    private suspend fun SequenceScope<Component>.advance(index: Int) {
        val (from, to) = line.layout.zones[index] to line.layout.zones[index + 1]
        val (station, nextStation) = line.stationAt(index) to line.stationAt(index + 1)

        if(station != nextStation) {
            nextStation?.takeIf { it.data.isOven }?.run {
                boardsInside++
                state.value = Processing
            }
        }

        // ovens process boards during transport
        val oven = nextStation?.takeIf { it.data.isOven }
        val duration = oven?.run { data.process / line.layout.zones.count { it.station?.id == layout.id } }
            ?: (from.position.distanceTo(to.position) / BOARD_SPEED).seconds

        log(MovementEvent(now, name, from.position, to.position, duration))
        hold(duration, "moving to ${to.id}")

        if(station != null && station != nextStation) {
            if(station.data.isOven) station.boardsInside--
            if(station.boardsInside == 0) station.state.value = Idle
        }
    }

    private suspend fun SequenceScope<Component>.process(station: Station) {
        val data = station.data

        if(station.product != product) {
            if(station.product != null && data.setup > Duration.ZERO) {
                station.state.value = Setup
                hold(data.setup, "changeover to ${product.name}")
            }
            station.product = product
        }

        // the first station got its material already when the board was taken from the magazine
        if(station != line.stations.first()) {
            line.supplies[station]?.let { takeMaterial(station, it) }
        }

        station.state.value = Processing
        val factor = if(data.type == "placer") product.processFactor else 1.0
        var remaining = data.process * factor * uniform(0.95, 1.05).sample()

        if(data.mtbf != null) {
            var timeToFailure = station.timeToFailure ?: exponential(data.mtbf).sample()

            while(timeToFailure < remaining) {
                hold(timeToFailure, "processing at ${station.layout.id}")
                remaining -= timeToFailure

                station.state.value = Down
                hold(exponential(data.mttr!!).sample(), "repair of ${station.layout.id}")
                station.state.value = Processing
                timeToFailure = exponential(data.mtbf).sample()
            }

            station.timeToFailure = timeToFailure - remaining
        }

        hold(remaining, "processing at ${station.layout.id}")
    }

    private suspend fun SequenceScope<Component>.takeMaterial(station: Station, supply: MaterialSupply) {
        if(supply.isEmpty) {
            supply.current?.let { log(DisappearEvent(now, it.id)) }

            if(supply.nextLoad.value == null) {
                station.state.value = Starved
                wait(supply.nextLoad) { it != null }
            }

            // the new load is pulled into the machine
            val load = supply.nextLoad.value!!
            station.state.value = Handling
            hold(startMovingLoad(load, load.position.copy(y = load.position.y + 0.55)), "handling")
            supply.replace()
        }

        supply.takeUnit()
    }

    private suspend fun SequenceScope<Component>.unload(station: Station) {
        hold(station.data.process, "unloading")
        log(DisappearEvent(now, name))

        if(line.addFinishedBoard()) {
            val port = station.layout.port!!

            if(line.outputOccupied.value) {
                station.state.value = Blocked
                wait(line.outputOccupied, false)
            }

            line.outputOccupied.value = true
            station.state.value = Handling
            val inside = port.position.copy(y = port.position.y + 0.55)
            val magazine = line.factory.createLoad(this@Board, "magazine", product, station.data.boardsPerLoad!!, inside)
            hold(startMovingLoad(magazine, port.position), "handling")
            line.collect(magazine)
        }
    }

    companion object {
        /** Conveyor speed in meters per second */
        const val BOARD_SPEED = 0.5
    }
}

/** A hall with its lines, and the logistics to supply them. */
class Hall(val layout: HallLayout, val factory: SmtFactory) {
    val dispatcher = Dispatcher()

    private val zones = layout.nodes.associateWith { Resource(it.id) }
    fun zone(node: LaneNode) = zones.getValue(node)

    val supplyPlaces = layout.supplyPlaces.associateWith { Resource(it.id) }
    val finishedPlaces = layout.finishedPlaces.associateWith { Resource(it.id) }

    val agvs = layout.parking.mapIndexed { index, node -> Agv("${layout.id}_AGV_${index + 1}", this, node) }
    val lines = layout.lines.map { Line(it, this) }
}

/** An electronics factory with surface-mount technology (SMT) lines. */
class SmtFactory(
    val masterData: MasterData, numLines: Int = 1, randomSeed: Int = 42
) : Environment(randomSeed = randomSeed) {

    private val counters = mutableMapOf<String, Int>()

    val completedBoards = mutableMapOf<String, Int>()

    val layout = FactoryLayout(masterData, numLines)
    val halls = layout.halls.map { Hall(it, this) }

    val lines get() = halls.flatMap { it.lines }
    val agvs get() = halls.flatMap { it.agvs }

    fun nextId(prefix: String) = "${prefix}_${counters.merge(prefix, 1, Int::plus)}"

    /** Creates a load on behalf of a [creator]. */
    fun createLoad(
        creator: Component, type: String, product: ProductData?, quantity: Int, position: Position
    ): Load {
        val load = Load(nextId(type.replaceFirstChar { it.uppercase() }), type, product, quantity, position)
        creator.log(AppearEvent(now, load.id, type, product?.name ?: "default", position))
        return load
    }

    fun reportCompleted(line: Line) {
        completedBoards.merge(line.layout.id, 1, Int::plus)
    }
}
