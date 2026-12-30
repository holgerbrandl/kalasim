package org.kalasim.demo.smt

import org.kalasim.*
import org.kalasim.animation.*
import org.kalasim.demo.smt.EquipmentState.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** A magazine with boards, or a box with component reels. Its [position] is not updated while it is being carried. */
class Load(val id: String, val type: String, val product: ProductData?, val quantity: Int, var position: Position)

/** An order to bring a load from one place to another. */
class TransportTask(
    val load: Load,
    val from: LoadPlace,
    val to: LoadPlace,
    val onPicked: () -> Unit = {},
    val onDelivered: () -> Unit = {}
)

/** Hands out transport tasks in the order of their arrival. If AGVs are idle, the closest one is woken up. */
class Dispatcher {
    private val pending = ArrayDeque<TransportTask>()
    private val idle = mutableListOf<Agv>()

    val hasPending get() = pending.isNotEmpty()

    fun submit(task: TransportTask) {
        pending += task

        idle.minByOrNull { it.currentPosition.distance(task.from.position.ground) }?.let {
            idle -= it
            it.activate()
        }
    }

    fun nextTask() = pending.removeFirstOrNull()

    fun reportIdle(agv: Agv) {
        idle += agv
    }
}

/**
 * An automated guided vehicle, which supplies lines with material and collects finished magazines.
 *
 * The lane network is subject to zone control: An AGV claims the next node before it starts to move, and releases the
 * previous one after arrival.
 */
class Agv(name: String, private val hall: Hall, private val parking: LaneNode) :
    AnimationComponent(parking.position.ground, name) {

    val state = State(Idle, name)

    private var node = parking

    override fun process() = sequence {
        request(hall.zone(parking))

        while(true) {
            val task = hall.dispatcher.nextTask()

            if(task != null) {
                execute(task)
            } else if(node != parking) {
                travelTo(parking) { hall.dispatcher.hasPending }
            } else {
                state.value = Idle
                hall.dispatcher.reportIdle(this@Agv)
                passivate()
            }
        }
    }

    private suspend fun SequenceScope<Component>.execute(task: TransportTask) {
        val load = task.load

        travelTo(task.from.node)
        state.value = Handling
        hold(startMovingLoad(load, deckPosition), "loading")
        log(AttachEvent(now, load.id, name, DECK_HEIGHT))
        task.onPicked()

        travelTo(task.to.node)
        state.value = Handling
        load.position = deckPosition
        log(DetachEvent(now, load.id))
        hold(startMovingLoad(load, task.to.position), "unloading")
        task.onDelivered()
    }

    private val deckPosition get() = node.position.copy(z = DECK_HEIGHT)

    private suspend fun SequenceScope<Component>.travelTo(target: LaneNode, stopIf: () -> Boolean = { false }) {
        for(next in FactoryLayout.findRoute(node, target)) {
            if(stopIf()) return

            val nextZone = hall.zone(next)
            if(nextZone.claimed > 0) state.value = Waiting
            request(nextZone)

            state.value = Driving
            val duration = node.position.distanceTo(next.position).meters / SPEED
            // AGVs drive forward into their parking position, and back out of it
            log(MovementEvent(now, name, node.position, next.position, duration, reverse = node == parking))
            move(next.position.ground, SPEED)

            release(hall.zone(node))
            node = next
        }
    }

    companion object {
        val SPEED = 1.metersPerSecond
        const val DECK_HEIGHT = 0.5
    }
}

/**
 * Starts to move a load with the handling device of an AGV or a machine.
 *
 * @return The duration of the movement. The caller needs to hold until it is completed.
 */
fun Component.startMovingLoad(load: Load, target: Position): Duration {
    val duration = load.position.distanceTo(target).meters / 0.3.metersPerSecond
    log(MovementEvent(now, load.id, load.position, target, duration))
    load.position = target
    return duration
}

/** Provides new material in the store, and requests its delivery to a [port]. */
class SupplyOrder(
    private val hall: Hall, private val port: LoadPlace, private val type: String, private val product: ProductData?,
    private val quantity: Int, private val onDelivered: (Load) -> Unit
) : Component() {

    override fun process() = sequence {
        val places = hall.supplyPlaces
        request(places.values, oneOf = true)
        val place = places.keys.first { isClaiming(places.getValue(it)) }

        val load = hall.factory.createLoad(this@SupplyOrder, type, product, quantity, place.position)

        val task = TransportTask(load, place, port, onPicked = { this@SupplyOrder.activate() }) { onDelivered(load) }
        hall.dispatcher.submit(task)
        passivate()
        release(places.getValue(place))
    }
}

/** Requests the transport of a finished magazine from a [port] to the store, where it is picked up for shipping. */
class CollectionOrder(
    private val hall: Hall, private val port: LoadPlace, private val load: Load, private val onPicked: () -> Unit
) : Component() {

    override fun process() = sequence {
        val places = hall.finishedPlaces
        request(places.values, oneOf = true)
        val place = places.keys.first { isClaiming(places.getValue(it)) }

        hall.dispatcher.submit(TransportTask(load, port, place, onPicked) { this@CollectionOrder.activate() })
        passivate()

        hold(2.minutes, "waiting for shipping")
        log(DisappearEvent(now, load.id))
        release(places.getValue(place))
    }
}
