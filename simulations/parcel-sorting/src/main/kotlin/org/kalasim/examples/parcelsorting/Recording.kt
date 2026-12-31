package org.kalasim.examples.parcelsorting

import org.json.JSONArray
import org.json.JSONObject
import org.kalasim.Event
import org.kalasim.EventListener
import org.kalasim.SimTime
import java.io.File
import kotlin.math.abs
import kotlin.math.round
import kotlin.time.DurationUnit

/**
 * Collects all [PlantEvent]s and writes them as JSON lines, see README.md for the format.
 *
 * Successive movements in the same direction are combined, because items move from zone to zone. This does not change
 * the animation, but reduces the size of the recording considerably.
 */
class Recorder : EventListener {

    private val records = mutableListOf<JSONObject>()
    private val pendingMoves = mutableMapOf<String, Movement>()

    override fun consume(event: Event) {
        when(event) {
            is MoveEvent -> {
                val move = Movement(event.id, event.time.inSeconds, event.arrival.inSeconds, event.from, event.to)
                val previous = pendingMoves[event.id]

                if(previous != null && previous.isContinuedBy(move)) {
                    pendingMoves[event.id] = previous.copy(end = move.end, to = move.to)
                } else {
                    pendingMoves.put(event.id, move)?.let { records += it.toJson() }
                }
            }

            is SpawnEvent -> record("spawn", event) {
                put("id", event.id).put("kind", event.kind).put("at", event.position.toJson())
                putOpt("group", event.group)
            }

            is DespawnEvent -> record("despawn", event) { put("id", event.id) }

            is RotateEvent -> record("rotate", event) {
                put("id", event.id).put("t1", event.end.inSeconds.rounded())
                put("from", event.from).put("to", event.to)
            }

            is ProcessEvent -> record("process", event) {
                put("id", event.station).put("t1", event.end.inSeconds.rounded()).put("item", event.item)
            }

            is StatusEvent -> record("status", event) { put("id", event.id).put("status", event.status) }

            is KpiEvent -> record("kpi", event) {
                with(event.kpis) {
                    put("backlog", backlog).put("onConveyor", onConveyor).put("onSorter", onSorter)
                    put("inducted", inducted).put("palletized", palletized).put("shipped", shipped)
                    put("noReads", noReads).put("recirculations", recirculations)
                }
            }
        }
    }

    private fun record(type: String, event: Event, builder: JSONObject.() -> Unit) {
        records += JSONObject().put("type", type).put("t", event.time.inSeconds.rounded()).apply(builder)
    }

    /** Write the recording of [plant] up to its current simulation time. */
    fun write(file: File, plant: SortingPlant) {
        pendingMoves.values.forEach { records += it.toJson() }
        pendingMoves.clear()

        file.absoluteFile.parentFile.mkdirs()
        file.bufferedWriter().use { writer ->
            writer.appendLine(plant.layoutJson().toString())
            records.forEach { writer.appendLine(it.toString()) }
        }
    }
}

private data class Movement(val id: String, val start: Double, val end: Double, val from: Position, val to: Position) {

    private fun velocity() = (end - start).let {
        listOf((to.x - from.x) / it, (to.y - from.y) / it, (to.z - from.z) / it)
    }

    fun isContinuedBy(other: Movement) = abs(end - other.start) < 1e-6 && to == other.from &&
            velocity().zip(other.velocity()).all { (a, b) -> abs(a - b) < 1e-3 }

    fun toJson(): JSONObject = JSONObject().put("type", "move").put("id", id)
        .put("t", start.rounded()).put("t1", end.rounded()).put("from", from.toJson()).put("to", to.toJson())
}

private val areas = listOf(
    "1. Merge" to Position(0, 2),
    "2. Scan" to Position(17, 7),
    "3. Pack" to Position(33, 2),
    "4. Lift" to Position(44, 2),
    "5. Sort" to Position(52, 2),
    "6. Palletize" to Position(44, 26),
    "7. Wrap and ship" to Position(4, 20)
)

private fun SortingPlant.layoutJson() = JSONObject()
    .put("type", "layout")
    .put("version", 1)
    .put("duration", env.now.inSeconds.rounded())
    .put("belts", belts.toJson {
        put("id", it.name).put("path", it.path.asList().toJson()).put("pitch", it.pitch).put("speed", it.speed)
        // The loop is closed between its last and first zone
        put("closed", it === sorter)
    })
    .put("stations", stations.toJson { put("id", it.name).put("at", it.zone.position.toJson()) })
    .put("turntables", listOf(turntable).toJson { put("id", it.name).put("at", it.position.toJson()) })
    .put("carriers", carriers.toJson { put("id", it.name).put("kind", it.kind).put("home", it.home.toJson()) })
    .put("lanes", lanes.toJson {
        put("id", it.belt.name).put("group", it.destination).put("pallet", it.palletPosition.toJson())
    })
    .put("docks", docks.toJson { put("id", it.name).put("at", it.truckPosition.toJson()) })
    .put("areas", areas.toJson { (label, position) -> put("label", label).put("at", position.toJson()) })
    .put("aisleY", Agv.AISLE_Y)
    .put("sorterCapacity", config.sorterCapacity)
    .put("parcelsPerPallet", config.parcelsPerPallet)

private fun <T> List<T>.toJson(builder: JSONObject.(T) -> Unit) = JSONArray(map { JSONObject().apply { builder(it) } })

private fun List<Position>.toJson() = JSONArray(map { it.toJson() })

private fun Position.toJson() = JSONArray(listOf(x, y, z).map { it.rounded() })

private val SimTime.inSeconds: Double
    get() = (this - SimTime.fromEpochMilliseconds(0)).toDouble(DurationUnit.SECONDS)

private fun Double.rounded() = round(this * 1000) / 1000
