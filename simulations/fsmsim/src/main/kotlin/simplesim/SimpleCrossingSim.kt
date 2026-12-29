package simplesim

import kfsmsim.PedTrafficLight
import kfsmsim.TrafficLight
import kravis.SessionPrefs
import kravis.device.SwingPlottingDevice
import org.kalasim.*
import org.kalasim.plot.kravis.displayTimelines
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

fun main() {
    createSimulation(tickDurationUnit = DurationUnit.SECONDS) {
        val pedRequest = State(false)
        val ped = State(PedTrafficLight.Red)
        val street = State(TrafficLight.Red)

        object : Component("Crossing") {
            override fun process() = sequence {
                while(true) {
                    wait(pedRequest, true)

                    street.value = TrafficLight.Yellow
                    hold(5.seconds)
                    street.value = TrafficLight.Red
                    hold(2.seconds)
                    ped.value = PedTrafficLight.Green
                    pedRequest.value = false
                    hold(15.seconds)
                    ped.value = PedTrafficLight.Red
                    hold(3.seconds)
                    street.value = TrafficLight.Yellow
                    hold(3.seconds)
                    street.value = TrafficLight.Green
                }
            }
        }

        class Pedestrian : Component() {
            override fun process() = sequence {
                if(ped.value != PedTrafficLight.Green && !pedRequest.value) pedRequest.value = true

                wait(ped, PedTrafficLight.Green)

                hold(10.seconds, "passing")
            }
        }

        ComponentGenerator(exponential(1.seconds)) { Pedestrian() }

        // run sim
        run(10.minutes)

        // do some basic analysis
        SessionPrefs.OUTPUT_DEVICE = SwingPlottingDevice() // kravis may wrongly detect a jupyter kernel
        pedRequest.timeline.displayTimelines().show()
        ped.timeline.displayTimelines().show()
        street.timeline.displayTimelines().show()
    }
}
