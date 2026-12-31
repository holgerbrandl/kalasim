package org.kalasim.examples.parcelsorting

import org.kalasim.Event
import org.kalasim.SimTime

/**
 * Events describing what is visible on the shop floor. They are published on the regular kalasim event bus, so the
 * model does not know whether (or by whom) it is being visualized.
 */
sealed class PlantEvent(time: SimTime) : Event(time)

/** An entity became visible. [group] is the destination of a parcel, and `null` for all other kinds. */
class SpawnEvent(time: SimTime, val id: String, val kind: String, val position: Position, val group: Int? = null) :
    PlantEvent(time)

class DespawnEvent(time: SimTime, val id: String) : PlantEvent(time)

/** A straight movement with constant speed. It is published at departure, because its [arrival] is already known. */
class MoveEvent(time: SimTime, val id: String, val from: Position, val to: Position, val arrival: SimTime) :
    PlantEvent(time)

/** A rotation between two angles in degrees. */
class RotateEvent(time: SimTime, val id: String, val from: Double, val to: Double, val end: SimTime) : PlantEvent(time)

/** A station started to process an item. */
class ProcessEvent(time: SimTime, val station: String, val item: String, val end: SimTime) : PlantEvent(time)

/** The condition of an entity or a machine has changed. */
class StatusEvent(time: SimTime, val id: String, val status: String) : PlantEvent(time)

/** Periodic sample of the plant indicators. */
class KpiEvent(time: SimTime, val kpis: PlantKpis) : PlantEvent(time)

data class PlantKpis(
    /** Parcels that could not enter their infeed yet. */
    val backlog: Int,
    /** Parcels between infeed and palletizer. */
    val onConveyor: Int,
    /** Parcels admitted to the sorter loop, including those about to enter it. */
    val onSorter: Int,
    val inducted: Int,
    val palletized: Int,
    val shipped: Int,
    val noReads: Int,
    val recirculations: Int
)
