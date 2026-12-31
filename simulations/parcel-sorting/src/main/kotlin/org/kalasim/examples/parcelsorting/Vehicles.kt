package org.kalasim.examples.parcelsorting

import org.kalasim.*
import kotlin.time.Duration.Companion.seconds

/** Dispatches pallets to the closest idle vehicle. */
class Fleet(private val plant: SortingPlant) {

    private val orders = ArrayDeque<Pallet>()
    val vehicles = listOf(Position(54.0, 32.5), Position(58.0, 32.5)).map { Agv(plant, this, it) }

    fun order(pallet: Pallet) {
        orders += pallet
        vehicles.filter { it.isIdle }.minByOrNull { it.position.distanceTo(pallet.position) }?.dispatch()
    }

    fun nextOrder(): Pallet? = orders.removeFirstOrNull()
}

/** An automated guided vehicle, which transports pallets from the sorting lanes to the pallet line. */
class Agv(private val plant: SortingPlant, private val fleet: Fleet, private val home: Position) : Mover("AGV.") {

    override var position = home

    var isIdle = false
        private set

    fun dispatch() {
        isIdle = false
        activate()
    }

    override fun process() = sequence {
        log(SpawnEvent(now, name, "agv", home))

        while(true) {
            val pallet = fleet.nextOrder()

            if(pallet != null) {
                transport(pallet)
            } else if(position != home) {
                driveTo(home)
            } else {
                isIdle = true
                passivate()
            }
        }
    }

    private suspend fun SequenceScope<Component>.transport(pallet: Pallet) {
        driveTo(pallet.position)
        hold(4.seconds, "lifting pallet")

        // The empty pallet arrives after the vehicle has left the lane
        Pallet(plant, pallet.lane, supplyTime = 12.seconds)

        // Await the free transfer station in the aisle
        val transfer = plant.palletTransfer
        driveTo(transfer.position.copy(y = AISLE_Y), pallet)
        request(transfer)
        driveTo(transfer.position, pallet)

        // The pallet leaves the vehicle on its own, and resumes this vehicle when done
        pallet.agv = this@Agv
        pallet.activate()
        passivate()

        driveTo(position.copy(y = AISLE_Y))
        release(transfer)
    }

    /** Vehicles use the aisle unless their target is straight ahead. */
    private suspend fun SequenceScope<Component>.driveTo(target: Position, vararg load: Movable) {
        val route = if(target.x == position.x) listOf(target) else {
            listOf(position.copy(y = AISLE_Y), target.copy(y = AISLE_Y), target)
        }

        route.forEach { moveAll(it, SPEED, this@Agv, *load) }
    }

    companion object {
        const val AISLE_Y = 30.0
        const val SPEED = 1.5
    }
}

/** An outbound dock, which is served by one truck at a time. */
class Dock(private val plant: SortingPlant, x: Int) : SimulationEntity("Dock-$x") {

    val palletLineIndex = plant.palletLine.indexAt(x, 23)
    val belt = Belt("DOCK-$x", Position(x, 26), Position(x, 29), speed = 0.5, pitch = 3.0)
    val truckPosition = Position(x, 34)

    val isTruckReady = State(false, "$name truck ready")
    var truck: Truck? = null
    private var numLoaded = 0

    /** Register another pallet. The truck departs once it is full. */
    fun load() {
        numLoaded++
        log(StatusEvent(now, truck!!.name, "$numLoaded pallets"))

        if(numLoaded == plant.config.palletsPerTruck) {
            numLoaded = 0
            isTruckReady.value = false
            truck!!.activate()
        }
    }
}

class Truck(private val dock: Dock) : Mover("Truck.") {

    private val gate = dock.truckPosition.copy(y = 48.0)
    override var position = gate

    override fun process() = sequence {
        log(SpawnEvent(now, name, "truck", gate))
        moveAll(dock.truckPosition, 1.5, this@Truck)
        dock.truck = this@Truck
        dock.isTruckReady.value = true
        passivate() // until being fully loaded

        hold(10.seconds, "closing doors")
        moveAll(gate, 1.5, this@Truck)
        log(DespawnEvent(now, name))

        hold(30.seconds, "clearing dock")
        Truck(dock)
    }
}
