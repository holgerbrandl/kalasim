package org.kalasim.demo.smt

import org.kalasim.Event
import org.kalasim.SimTime
import kotlin.time.Duration

// The model reports what is visible on the shop floor with these events, and with the state changes of its equipment. It
// does not know who consumes them.

/** An object starts to move at constant speed along a straight line. */
class MovementEvent(
    time: SimTime,
    val objectId: String,
    val from: Position,
    val to: Position,
    val duration: Duration,
    val reverse: Boolean = false
) : Event(time)

/** An object follows a carrier with an offset in meters until it is detached. */
class AttachEvent(time: SimTime, val objectId: String, val carrierId: String, val height: Double) : Event(time)

class DetachEvent(time: SimTime, val objectId: String) : Event(time)

/** An object enters the scene at the given position. */
class AppearEvent(time: SimTime, val objectId: String, val type: String, val style: String, val position: Position) :
    Event(time)

class DisappearEvent(time: SimTime, val objectId: String) : Event(time)

/** The state of a station or an AGV. */
enum class EquipmentState { Idle, Processing, Setup, Down, Starved, Blocked, Driving, Waiting, Handling }
