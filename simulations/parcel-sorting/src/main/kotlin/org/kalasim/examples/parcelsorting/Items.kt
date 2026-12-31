package org.kalasim.examples.parcelsorting

import org.kalasim.*
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A component that is able to move itself and other equipment. */
abstract class Mover(name: String) : Component(name), Movable {

    /** Move [movables] to the same position on a straight line. Returns when they have arrived. */
    protected suspend fun SequenceScope<Component>.moveAll(to: Position, speed: Double, vararg movables: Movable) {
        val duration = (movables.maxOf { it.position.distanceTo(to) } / speed).seconds
        if(duration == Duration.ZERO) return

        movables.forEach { log(MoveEvent(now, it.name, it.position, to, now + duration)) }
        hold(duration, "moving")
        movables.forEach { it.position = to }
    }

    protected suspend fun SequenceScope<Component>.awaitRunning(machine: Machine) {
        // loop because the machine may have failed again before this component is resumed
        while(!machine.running.value) wait(machine.running, true)
    }
}

/** An item that travels through the plant by claiming the next zone before leaving the current one. */
abstract class Item(name: String, private val kind: String) : Mover(name) {

    final override var position = Position(0, 0)

    /** The conveyor zone occupied by this item. */
    var zone: Zone? = null
        private set

    protected fun appear(at: Position, group: Int? = null) {
        position = at
        log(SpawnEvent(now, name, kind, at, group))
    }

    fun disappear() = log(DespawnEvent(now, name))

    /** Replace the claim for the current zone with [next], which must have been claimed already. */
    protected fun occupy(next: Zone?) {
        zone?.let { release(it) }
        zone = next
    }

    /** Move to the [next] zone. The current zone remains claimed until the item has left it completely. */
    protected suspend fun SequenceScope<Component>.advance(next: Zone, priority: Priority = Priority.NORMAL) {
        request(next, priority = priority)
        zone?.let { awaitRunning(it.belt) }
        awaitRunning(next.belt)
        moveAll(next.position, next.belt.speed, this@Item)
        occupy(next)
    }

    protected suspend fun SequenceScope<Component>.follow(belt: Belt, from: Int = 0, to: Int = belt.zones.lastIndex) {
        for(index in from..to) advance(belt.zones[index])
    }

    protected suspend fun SequenceScope<Component>.processAt(station: Station) {
        check(zone == station.zone) { "$name is not located at ${station.name}" }

        awaitRunning(station)
        val duration = station.processingTime()
        log(ProcessEvent(now, station.name, this@Item.name, now + duration))
        hold(duration, "processing at ${station.name}")
    }

    /**
     * Use a [carrier] to get from the current zone to [target].
     *
     * The target zone is claimed before the carrier. As all items comply with this order, a loaded carrier can always
     * be unloaded, which rules out deadlocks between items competing for both.
     */
    protected suspend fun SequenceScope<Component>.ride(
        carrier: Carrier, pickup: Position, dropOff: Position, target: Zone
    ) {
        request(target)
        request(carrier)
        awaitRunning(carrier)

        moveAll(pickup, carrier.speed, carrier)
        moveAll(pickup, LOADING_SPEED, this@Item)
        occupy(null)
        moveAll(dropOff, carrier.speed, carrier, this@Item)
        moveAll(target.position, LOADING_SPEED, this@Item)

        release(carrier)
        occupy(target)
    }

    /** Pass over a [table], which is first aligned with the current zone, and then with the [target]. */
    protected suspend fun SequenceScope<Component>.turn(table: Turntable, target: Zone) {
        request(target)
        request(table)
        awaitRunning(table)

        align(table, position)
        moveAll(table.position, LOADING_SPEED, this@Item)
        occupy(null)
        align(table, target.position)
        moveAll(target.position, LOADING_SPEED, this@Item)

        release(table)
        occupy(target)
    }

    private suspend fun SequenceScope<Component>.align(table: Turntable, towards: Position) {
        val angle = if(towards.y == table.position.y) 0.0 else 90.0
        if(angle == table.angle) return

        val duration = (abs(angle - table.angle) / table.degreesPerSecond).seconds
        log(RotateEvent(now, table.name, table.angle, angle, now + duration))
        hold(duration, "turning")
        table.angle = angle
    }

    companion object {
        /** Speed in meters per second for loading and unloading. */
        const val LOADING_SPEED = 2.0
    }
}

/** A parcel, which is sorted by [destination] and stacked on a pallet. */
class Parcel(private val plant: SortingPlant, private val infeed: Belt, val destination: Int) :
    Item("Parcel.", "parcel") {

    override fun process() = sequence {
        with(plant) {
            backlog++
            request(infeed.zones.first())
            backlog--
            inducted++

            occupy(infeed.zones.first())
            appear(infeed.zones.first().position, destination)
            follow(infeed, from = 1)

            // The infeeds merge at different positions of the main line
            follow(mainLine, from = mergeIndex.getValue(infeed))
            processAt(scanner)

            val isReadable = env.random.nextDouble() >= config.noReadProbability
            if(isReadable) {
                follow(identifiedLine)
            } else {
                noReads++
                follow(identifiedLine, to = recodeExit)
                follow(recodeLine, to = recodeDesk.zone.index)
                processAt(recodeDesk)
                follow(recodeLine, from = recodeDesk.zone.index + 1)
                // Return downstream of the scanner to avoid a closed loop, which could lock up when it is fully occupied
                follow(identifiedLine, from = recodeReturn)
            }

            val cell = packingCells.minBy { it.assigned }
            cell.assigned++
            turn(turntable, cell.belt.zones.first())
            follow(cell.belt, from = 1, to = cell.station.zone.index)
            processAt(cell.station)
            log(StatusEvent(now, this@Parcel.name, "packed"))
            follow(cell.belt, from = cell.station.zone.index + 1)

            val induction = inductions.minBy { it.assigned }
            induction.assigned++
            ride(
                shuttle,
                pickup = shuttle.home.copy(y = position.y),
                dropOff = shuttle.home.copy(y = induction.ground.path.first().y),
                target = induction.ground.zones.first()
            )
            cell.assigned--

            follow(induction.ground, from = 1)
            ride(
                induction.lift,
                pickup = induction.lift.home,
                dropOff = induction.lift.home.copy(z = induction.mezzanine.path.first().z),
                target = induction.mezzanine.zones.first()
            )
            follow(induction.mezzanine, from = 1)

            sort(induction)
            palletize(lanes[destination])
        }
    }

    private suspend fun SequenceScope<Component>.sort(induction: Induction) = with(plant) {
        // Limiting the number of parcels ensures that there is always a free zone to keep the loop moving
        request(sorterSlots)
        var index = induction.loopIndex
        advance(sorter.zones[index])
        induction.assigned--

        val lane = lanes[destination]
        while(index != lane.loopIndex || !lane.belt.zones.first().isFree) {
            // The lane is congested, so another round is needed
            if(index == lane.loopIndex) recirculations++

            index = (index + 1) % sorter.zones.size
            // Parcels on the loop have right of way over those waiting for induction
            advance(sorter.zones[index], priority = Priority.IMPORTANT)
        }

        advance(lane.belt.zones.first())
        release(sorterSlots)
        follow(lane.belt, from = 1)
    }

    private suspend fun SequenceScope<Component>.palletize(lane: SortingLane) {
        wait(lane.isPalletReady, true)
        val pallet = lane.pallet!!

        val robot = lane.robot
        request(robot)
        awaitRunning(robot)
        moveAll(position, robot.speed, robot)
        moveAll(pallet.nextSlot(), robot.speed, robot, this@Parcel)
        release(robot)

        pallet.parcels += this@Parcel
        plant.palletized++
        if(pallet.isFull) {
            lane.isPalletReady.value = false
            pallet.parcels.forEach { it.disappear() }
            log(StatusEvent(now, pallet.name, "loaded"))
            pallet.activate()
        }

        // The zone is released last, to ensure that the next parcel does not consider a full pallet
        occupy(null)
    }
}

/** A pallet, which is loaded at the end of a sorting [lane], and shipped by truck. */
class Pallet(private val plant: SortingPlant, val lane: SortingLane, private val supplyTime: Duration) :
    Item("Pallet.", "pallet") {

    val parcels = mutableListOf<Parcel>()

    val isFull: Boolean
        get() = parcels.size == plant.config.parcelsPerPallet

    /** The AGV carrying this pallet, which awaits its handover to the pallet line. */
    var agv: Agv? = null

    /** The next free position in a pattern of 3 x 2 parcels per layer. */
    fun nextSlot(): Position {
        val slot = parcels.size
        return position.copy(
            x = position.x + (slot % 3 - 1) * 0.62,
            y = position.y + (slot / 3 % 2 - 0.5) * 0.7,
            z = slot / 6 * 0.5
        )
    }

    override fun process() = sequence {
        hold(supplyTime, "supplying empty pallet")
        appear(lane.palletPosition)
        lane.pallet = this@Pallet
        lane.isPalletReady.value = true
        passivate() // until being fully loaded

        plant.fleet.order(this@Pallet)
        passivate() // until being delivered to the pallet line

        with(plant) {
            val start = palletLine.zones.first()
            request(start)
            awaitRunning(palletLine)
            moveAll(start.position, palletLine.speed, this@Pallet)
            occupy(start)
            agv!!.activate()

            follow(palletLine, from = 1, to = wrapper.zone.index)
            processAt(wrapper)
            log(StatusEvent(now, this@Pallet.name, "wrapped"))
            follow(palletLine, from = wrapper.zone.index + 1, to = labeler.zone.index)
            processAt(labeler)

            val dock = docks[lane.destination / LANES_PER_DOCK]
            follow(palletLine, from = labeler.zone.index + 1, to = dock.palletLineIndex)
            follow(dock.belt)

            wait(dock.isTruckReady, true)
            moveAll(dock.truckPosition, dock.belt.speed, this@Pallet)
            disappear()
            shipped += parcels.size
            dock.load()
            occupy(null)
        }
    }
}
