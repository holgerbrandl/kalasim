package org.kalasim.demo.smt

import org.kalasim.*
import org.kalasim.analysis.StateChangedEvent
import java.nio.file.Path
import java.util.*
import kotlin.io.path.*
import kotlin.math.abs
import kotlin.time.DurationUnit

/**
 * Records a simulation run, and exports it as a set of csv files. Together they form the contract with the Omniverse
 * connector, see `docs/connector.md`.
 *
 * It must be created before the simulation is started.
 */
class CsvTrace(private val factory: SmtFactory) {

    private class SceneObject(
        val id: String,
        val type: String,
        val style: String,
        val position: Position,
        val size: Position? = null,
        val yaw: Double = 0.0,
        val appears: SimTime? = null
    )

    private val start = factory.now

    private val movements = factory.collect<MovementEvent>()
    private val stateChanges = factory.collect<StateChangedEvent<*>> { it.newValue is EquipmentState }
    private val arrivals = factory.collect<AppearEvent>()
    private val departures = factory.collect<DisappearEvent>()
    private val attachments = factory.collect<AttachEvent>()
    private val detachments = factory.collect<DetachEvent>()

    fun export(directory: Path) {
        directory.createDirectories()

        with(directory) {
            writeMeta()
            writeObjects()
            writeMovements()
            writeAttachments()
            writeStates()
        }
    }

    private fun Path.writeMeta() {
        val halls = factory.layout.halls

        writeCsv(
            "meta.csv", "key,value", listOf(
                listOf("schema_version", 1),
                listOf("name", "smt_factory"),
                listOf("duration_s", factory.now.seconds),
                listOf("size_x", halls.maxOf { it.corner.x + it.width }),
                listOf("size_y", halls.maxOf { it.corner.y + it.depth }),
            )
        )
    }

    private fun Path.writeObjects() {
        val disappears = departures.associate { it.objectId to it.time.seconds }
        val objects = factory.layout.halls.flatMap { staticObjects(it) } + agvs() +
                arrivals.map { SceneObject(it.objectId, it.type, it.style, it.position, appears = it.time) }

        writeCsv(
            "objects.csv", "id,type,style,x,y,z,yaw,size_x,size_y,size_z,params,appears_s,disappears_s", objects.map {
                listOf(
                    it.id, it.type, it.style,
                    it.position.x, it.position.y, it.position.z, it.yaw,
                    it.size?.x, it.size?.y, it.size?.z,
                    null, it.appears?.seconds, disappears[it.id]
                )
            }
        )
    }

    private fun staticObjects(hall: HallLayout): List<SceneObject> {
        val center = Position(hall.corner.x + hall.width / 2, hall.corner.y + hall.depth / 2, -0.1)
        val floor = SceneObject("${hall.id}_Floor", "area", "floor", center, Position(hall.width, hall.depth, 0.1))

        val lanes = hall.nodes.flatMap { from -> from.successors.map { from to it } }
            .distinctBy { (from, to) -> setOf(from, to) }
            .map { (from, to) ->
                val (dx, dy) = to.position.x - from.position.x to to.position.y - from.position.y
                val middle = Position(from.position.x + dx / 2, from.position.y + dy / 2)
                val size = Position(maxOf(abs(dx), 0.08), maxOf(abs(dy), 0.08), 0.005)
                SceneObject("${from}_to_$to", "area", "lane", middle, size)
            }

        val lineStations = hall.lines.flatMap { it.stations }

        val stations = lineStations.map {
            // the name is used as style to allow for a dedicated 3D model for each station
            val size = Position(it.data.length, it.data.width, it.data.height)
            SceneObject(it.id, it.data.type, it.data.name, it.center, size)
        }

        val conveyors = hall.lines.flatMap { it.conveyors }.map {
            val size = Position(it.xEnd - it.xStart, 0.5, HallLayout.BOARD_HEIGHT)
            SceneObject(it.id, "conveyor", "default", Position((it.xStart + it.xEnd) / 2, it.y), size)
        }

        val tables = (lineStations.mapNotNull { it.port } + hall.supplyPlaces + hall.finishedPlaces).map {
            SceneObject(it.id, "table", "default", it.position.copy(z = 0.0), Position(0.6, 0.5, it.position.z))
        }

        val chargers = hall.parking.map {
            SceneObject("${it}_Charger", "charger", "default", it.position.copy(x = it.position.x - 0.9))
        }

        return listOf(floor) + lanes + stations + conveyors + tables + chargers
    }

    // AGVs are facing west when they are parked
    private fun agvs() = factory.halls.flatMap { hall ->
        hall.agvs.zip(hall.layout.parking) { agv, node ->
            SceneObject(agv.name, "agv", "default", node.position, yaw = 180.0)
        }
    }

    private fun Path.writeMovements() = writeCsv(
        "movements.csv", "id,start_s,end_s,x0,y0,z0,x1,y1,z1,reverse",
        movements.map {
            listOf(
                it.objectId, it.time.seconds, (it.time + it.duration).seconds,
                it.from.x, it.from.y, it.from.z, it.to.x, it.to.y, it.to.z, if(it.reverse) 1 else 0
            )
        }
    )

    private fun Path.writeAttachments() {
        val detachTimes = detachments.groupBy({ it.objectId }, { it.time })

        writeCsv(
            "attachments.csv", "id,carrier_id,start_s,end_s,forward,left,up",
            attachments.map { event ->
                val end = detachTimes[event.objectId]?.firstOrNull { it >= event.time }
                listOf(event.objectId, event.carrierId, event.time.seconds, end?.seconds, 0.0, 0.0, event.height)
            }
        )
    }

    private fun Path.writeStates() = writeCsv(
        "states.csv", "id,time_s,state",
        stateChanges.map { listOf(it.state.name, it.time.seconds, it.newValue.toString().lowercase()) }
    )

    /** Seconds since the start of the simulation. */
    private val SimTime.seconds get() = (this - start).toDouble(DurationUnit.SECONDS)

    private fun Path.writeCsv(name: String, header: String, rows: List<List<Any?>>) {
        // ids, types and styles are identifiers without separators, so there is no need for quoting
        resolve(name).writeLines(listOf(header) + rows.map { row -> row.joinToString(",") { it.format() } })
    }

    private fun Any?.format() = when(this) {
        null -> ""
        is Double -> "%.3f".format(Locale.ROOT, this)
        else -> toString()
    }
}
