package org.kalasim.examples.parcelsorting

import org.kalasim.*
import kotlin.math.*

/** A location in meters. The y-axis points downwards, [z] is the height above the floor. */
data class Position(val x: Double, val y: Double, val z: Double = 0.0) {

    constructor(x: Int, y: Int, z: Int = 0) : this(x.toDouble(), y.toDouble(), z.toDouble())

    fun distanceTo(other: Position): Double =
        sqrt((x - other.x).pow(2) + (y - other.y).pow(2) + (z - other.z).pow(2))
}

/** Something that can be moved across the shop floor. */
interface Movable {
    val name: String
    var position: Position
}

/** Equipment that may break down. */
interface Machine {
    val name: String
    val running: State<Boolean>
}

/**
 * A conveyor with zero-pressure accumulation. It is divided into [zones] with a length of [pitch] meters along [path].
 * Each zone holds a single item only, so items queue up on the belt without touching each other.
 *
 * @param speed Belt speed in meters per second
 */
class Belt(name: String, vararg val path: Position, val speed: Double = 1.0, val pitch: Double = 1.0) :
    SimulationEntity(name), Machine {

    override val running = State(true, "$name running")

    val zones: List<Zone> = buildList {
        add(path.first())

        path.asList().zipWithNext { a, b ->
            val length = hypot(b.x - a.x, b.y - a.y)
            val steps = (length / pitch).roundToInt()
            require(abs(steps * pitch - length) < 1e-6) { "Segment length of $name must be a multiple of its pitch" }

            for(step in 1..steps) {
                val f = step.toDouble() / steps
                add(Position(a.x + f * (b.x - a.x), a.y + f * (b.y - a.y), a.z + f * (b.z - a.z)))
            }
        }
    }.mapIndexed { index, position -> Zone(this, index, position) }

    /** Index of the zone at the given location. */
    fun indexAt(x: Int, y: Int): Int =
        zones.single { hypot(it.position.x - x, it.position.y - y) < 1e-6 }.index
}

/** A conveyor zone, which is claimed by the item occupying it. */
class Zone(val belt: Belt, val index: Int, val position: Position) : Resource("${belt.name}[$index]") {

    val isFree: Boolean
        get() = claimed == 0.0 && requesters.isEmpty()
}

/** A single-load handling device such as a shuttle, a lift or a robot. It remains where it was used last. */
class Carrier(name: String, val kind: String, val speed: Double, val home: Position) :
    Resource(name), Movable, Machine {

    override var position = home
    override val running = State(true, "$name running")
}

/** A table that turns items towards one of several conveyors. */
class Turntable(name: String, val position: Position, val degreesPerSecond: Double) : Resource(name), Machine {

    override val running = State(true, "$name running")

    /** The current orientation in degrees, where 0 is aligned with the x-axis. */
    var angle = 0.0
}

/** A workplace that processes an item while it remains on its conveyor [zone]. */
class Station(name: String, val zone: Zone, val processingTime: DurationDistribution) :
    SimulationEntity(name), Machine {

    override val running = State(true, "$name running")
}
