package kfsmsim

import io.jumpco.open.kfsm.stateMachine
import kfsmsim.CrossingEvent.PedRequest
import kfsmsim.CrossingEvent.PhaseCompleted
import kfsmsim.CrossingPhase.*
import org.kalasim.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

enum class PedTrafficLight { Red, Green }
enum class TrafficLight { Red, Yellow, Green }

enum class CrossingEvent { PedRequest, PhaseCompleted }

/** The phases of the crossing. Phases without a duration last until a pedestrian requests to cross the street. */
enum class CrossingPhase(val duration: Duration? = null) {
    StreetGreen,
    StreetAttention(5.seconds),
    StreetRed(2.seconds),
    PedGreen(15.seconds),
    PedRed(3.seconds),
    StreetPrepare(3.seconds)
}

/**
 * A pedestrian crossing. The state-machine defines the order of the phases and controls the traffic lights.
 *
 * Actions of a state-machine must not use suspending interactions such as `hold()`. Instead, the process of the
 * component keeps track of the time, and informs the state-machine once a phase has been completed.
 *
 * Adopted from https://www.hackster.io/robin-herrmann/traffic-lights-using-finite-state-machine-in-c-for-arduino-26169c
 */
class PedCrossing : Component() {

    val pedRequest = State(false)
    val ped = State(PedTrafficLight.Red)
    val street = State(TrafficLight.Green)

    private val fsm = definition.create(this)

    override fun process() = sequence {
        while(true) {
            val phase = fsm.currentState

            if(phase.duration == null) {
                wait(pedRequest, true)
                fsm.sendEvent(PedRequest)
            } else {
                hold(phase.duration, phase.name)
                fsm.sendEvent(PhaseCompleted)
            }
        }
    }

    companion object {
        private val definition =
            stateMachine(CrossingPhase.entries.toSet(), CrossingEvent.entries.toSet(), PedCrossing::class) {
                initialState { StreetGreen }

                whenState(StreetGreen) {
                    onEvent(PedRequest to StreetAttention) { street.value = TrafficLight.Yellow }
                }

                whenState(StreetAttention) {
                    onEvent(PhaseCompleted to StreetRed) { street.value = TrafficLight.Red }
                }

                whenState(StreetRed) {
                    onEvent(PhaseCompleted to PedGreen) {
                        ped.value = PedTrafficLight.Green
                        pedRequest.value = false
                    }
                }

                whenState(PedGreen) {
                    onEvent(PhaseCompleted to PedRed) { ped.value = PedTrafficLight.Red }
                }

                whenState(PedRed) {
                    onEvent(PhaseCompleted to StreetPrepare) { street.value = TrafficLight.Yellow }
                }

                whenState(StreetPrepare) {
                    onEvent(PhaseCompleted to StreetGreen) { street.value = TrafficLight.Green }
                }
            }.build()
    }
}

class Pedestrian(private val crossing: PedCrossing) : Component() {
    override fun process() = sequence {
        if(crossing.ped.value != PedTrafficLight.Green) crossing.pedRequest.value = true

        wait(crossing.ped, PedTrafficLight.Green)

        hold(10.seconds, "passing")
    }
}

fun main() {
    createSimulation(enableComponentLogger = true, tickDurationUnit = DurationUnit.SECONDS) {
        val crossing = PedCrossing()

        ComponentGenerator(exponential(30.seconds)) { Pedestrian(crossing) }

        run(5.minutes)
    }
}
