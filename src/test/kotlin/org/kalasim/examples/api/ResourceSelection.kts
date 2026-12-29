//ResourceSelection.kts
import org.kalasim.*
import org.kalasim.ResourceSelectionPolicy.ShortestQueue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

createSimulation {
    enableComponentLogger()

    val doctors = List(3) { Resource("doctor ${it + 1}") }

    class Patient : Component() {
        override fun process() = sequence {
            val doctor = selectResource(doctors, policy = ShortestQueue)

            request(doctor) {
                hold(10.minutes, "treatment")
            }
        }
    }

    ComponentGenerator(exponential(5.minutes)) { Patient() }

    run(2.hours)
}
