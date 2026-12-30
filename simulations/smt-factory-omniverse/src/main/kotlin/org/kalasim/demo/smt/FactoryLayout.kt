package org.kalasim.demo.smt

import org.kalasim.animation.Point
import kotlin.math.ceil
import kotlin.math.sqrt

/** A position in meters. Lines run along `x`, they are served from the side with the lower `y`, and `z` points up. */
data class Position(val x: Double, val y: Double, val z: Double = 0.0) {
    val ground get() = Point(x, y)

    fun distanceTo(other: Position): Double {
        val (dx, dy, dz) = Triple(x - other.x, y - other.y, z - other.z)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

/** A point of the lane network. It can be occupied by a single AGV only. */
class LaneNode(val id: String, val position: Position) {
    val successors = mutableListOf<LaneNode>()

    override fun toString() = id
}

/** A place where AGVs pick up or deliver a load while standing at [node]. */
data class LoadPlace(val id: String, val position: Position, val node: LaneNode)

data class StationLayout(val id: String, val data: StationData, val center: Position, val port: LoadPlace?)

data class ConveyorLayout(val id: String, val xStart: Double, val xEnd: Double, val y: Double)

/**
 * A place for a single board. The zones of a line form a sequence.
 *
 * @property station The station the zone belongs to, or `null` for conveyors
 */
data class ZoneLayout(val id: String, val position: Position, val station: StationLayout?)

class LineLayout(
    val id: String, val stations: List<StationLayout>, val conveyors: List<ConveyorLayout>, val zones: List<ZoneLayout>
)

/**
 * A hall with up to [FactoryLayout.LINES_PER_HALL] lines, a material store, and its own fleet of AGVs.
 *
 * There is a one-way lane in front of each line. Directions alternate, starting with eastbound. The lanes are connected
 * by a northbound lane in the east, and by a southbound lane in the west.
 */
class HallLayout(val id: String, masterData: MasterData, numLines: Int, private val origin: Position) {

    private val lineLength = masterData.stations.sumOf { it.length } + (masterData.stations.size - 1) * CONVEYOR_LENGTH

    private val nodesPerLane = ceil((LINE_START_X + lineLength + 1 - WEST_LANE_X) / NODE_PITCH).toInt() + 1

    // The northernmost lane needs to be westbound. If necessary, a bypass is added.
    private val numLanes = numLines + numLines % 2

    val width = WEST_LANE_X + (nodesPerLane - 1) * NODE_PITCH + 1.5

    /** The northern end is either defined by the bypass or by the last line. */
    val depth = FIRST_LANE_Y + 1.5 + maxOf((numLanes - 1) * LINE_PITCH, (numLines - 1) * LINE_PITCH + LINE_OFFSET)

    /** Lower left corner of the hall, including the parking positions to the left of the lanes. */
    val corner = Position(origin.x - 1.5, origin.y)

    private val _nodes = mutableListOf<LaneNode>()
    val nodes: List<LaneNode> = _nodes

    private val lanes = List(numLanes) { lane ->
        List(nodesPerLane) { node("${id}_N${lane + 1}_${it + 1}", WEST_LANE_X + it * NODE_PITCH, laneY(lane)) }
    }

    private val westLane = crossLane("W") { it.first() }
    private val eastLane = crossLane("E") { it.last() }

    val parking = westLane.take(numLines + 1).mapIndexed { index, access ->
        node("${id}_P${index + 1}", 0.0, access.position.y - origin.y).also {
            listOf(access, it, access).connect()
        }
    }

    init {
        lanes.forEachIndexed { index, lane -> (if(index % 2 == 0) lane else lane.reversed()).connect() }
        eastLane.connect()
        westLane.reversed().connect()

        // A gridlock requires a loop in which every node is occupied. This can't happen if the fleet is smaller than
        // the shortest loop, which leads through two adjacent lanes. Parking positions can't block either, because each
        // of them is used by one AGV only.
        val shortestLoop = 2 * nodesPerLane + 2
        check(parking.size < shortestLoop) { "${parking.size} AGVs could block a loop of $shortestLoop nodes" }
    }

    // The store is located south of the first lane. New material is provided in its western part.
    private val storePlaces = lanes.first().drop(1).dropLast(1).mapIndexed { index, node ->
        LoadPlace("${id}_Store_${index + 1}", node.position.copy(y = node.position.y - 1.3, z = PORT_HEIGHT), node)
    }

    val supplyPlaces = storePlaces.take(storePlaces.size * 2 / 3)
    val finishedPlaces = storePlaces.drop(supplyPlaces.size)

    val lines = List(numLines) { createLine("${id}_L${it + 1}", masterData, lanes[it]) }

    private fun createLine(lineId: String, masterData: MasterData, lane: List<LaneNode>): LineLayout {
        val y = lane.first().position.y + LINE_OFFSET
        val stations = mutableListOf<StationLayout>()
        val conveyors = mutableListOf<ConveyorLayout>()
        val zones = mutableListOf<ZoneLayout>()

        fun addZones(id: String, start: Double, length: Double, count: Int, station: StationLayout?) {
            val pitch = length / count
            repeat(count) {
                val zoneId = if(count == 1) id else "${id}_${it + 1}"
                zones += ZoneLayout("${zoneId}_Zone", Position(start + (it + 0.5) * pitch, y, BOARD_HEIGHT), station)
            }
        }

        var x = origin.x + LINE_START_X

        masterData.stations.forEachIndexed { index, data ->
            if(index > 0) {
                val conveyorId = "${lineId}_Conveyor_$index"
                conveyors += ConveyorLayout(conveyorId, x, x + CONVEYOR_LENGTH, y)
                addZones(conveyorId, x, CONVEYOR_LENGTH, 2, null)
                x += CONVEYOR_LENGTH
            }

            val stationId = "${lineId}_${data.name}"
            val center = Position(x + data.length / 2, y)

            val port = data.boardsPerLoad?.let {
                val node = lane.minBy { node -> node.position.distanceTo(center) }
                LoadPlace("${stationId}_Port", Position(center.x, y - data.width / 2 - 0.3, PORT_HEIGHT), node)
            }

            val station = StationLayout(stationId, data, center, port).also { stations += it }

            // boards are transported through ovens one after the other, whereas other stations process just one
            val numZones = if(data.isOven) maxOf(1, (data.length / OVEN_ZONE_LENGTH).toInt()) else 1
            addZones(stationId, x, data.length, numZones, station)
            x += data.length
        }

        return LineLayout(lineId, stations, conveyors, zones)
    }

    private fun crossLane(name: String, end: (List<LaneNode>) -> LaneNode): List<LaneNode> =
        lanes.map(end).zipWithNext { south, north ->
            val (x, y) = south.position.x - origin.x to south.position.y - origin.y
            listOf(south, node("${north.id}_$name", x, y + LINE_PITCH / 2), north)
        }.flatten().distinct()

    private fun laneY(lane: Int) = FIRST_LANE_Y + lane * LINE_PITCH

    private fun node(id: String, x: Double, y: Double) =
        LaneNode(id, Position(origin.x + x, origin.y + y)).also { _nodes += it }

    private fun List<LaneNode>.connect() = zipWithNext { from, to -> from.successors += to }

    companion object {
        const val NODE_PITCH = 2.0
        const val LINE_PITCH = 5.0
        const val WEST_LANE_X = 2.0
        const val FIRST_LANE_Y = 3.0
        const val LINE_START_X = 4.0

        /** Distance between a line and the lane in front of it */
        const val LINE_OFFSET = 2.25
        const val CONVEYOR_LENGTH = 1.2
        const val OVEN_ZONE_LENGTH = 0.5
        const val BOARD_HEIGHT = 0.95
        const val PORT_HEIGHT = 0.5
    }
}

/** Layout of the entire factory, which is generated from [masterData]. */
class FactoryLayout(val masterData: MasterData, val numLines: Int) {

    init {
        require(numLines >= 1) { "at least one line is required" }
    }

    val halls: List<HallLayout> = run {
        val numHalls = ceil(numLines / LINES_PER_HALL.toDouble()).toInt()
        val columns = ceil(sqrt(numHalls.toDouble())).toInt()
        val halls = mutableListOf<HallLayout>()

        repeat(numHalls) { index ->
            // all halls but the last one have the same size
            val pitch = halls.firstOrNull()?.let { Position(it.width + HALL_DISTANCE, it.depth + HALL_DISTANCE) }
            val origin = Position((index % columns) * (pitch?.x ?: 0.0), (index / columns) * (pitch?.y ?: 0.0))
            val lines = minOf(LINES_PER_HALL, numLines - index * LINES_PER_HALL)
            halls += HallLayout("H${index + 1}", masterData, lines, origin)
        }

        halls
    }

    companion object {
        const val LINES_PER_HALL = 10
        private const val HALL_DISTANCE = 6.0

        /** Computes the path with the fewest nodes. The result excludes [from] and includes [to]. */
        fun findRoute(from: LaneNode, to: LaneNode): List<LaneNode> {
            val predecessors = mutableMapOf<LaneNode, LaneNode?>(from to null)
            val queue = ArrayDeque(listOf(from))

            while(queue.isNotEmpty() && to !in predecessors) {
                val node = queue.removeFirst()
                node.successors.filter { it !in predecessors }.forEach {
                    predecessors[it] = node
                    queue += it
                }
            }

            require(to in predecessors) { "there is no route from $from to $to" }

            return generateSequence(to) { predecessors[it] }.toList().reversed().drop(1)
        }
    }
}
