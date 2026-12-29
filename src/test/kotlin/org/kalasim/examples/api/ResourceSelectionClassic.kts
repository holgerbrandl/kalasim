//ResourceSelectionClassic.kts
import org.kalasim.*
import org.kalasim.misc.repeat
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

createSimulation {
    enableComponentLogger()

    val doctors = List(3) { Resource("doctor ${it + 1}") }

    // mimic round-robin with an infinite iterator over all doctors
    val nextDoctor = doctors.repeat().iterator()

    class Patient : Component() {
        override fun process() = sequence {
            request(nextDoctor.next()) {
                hold(10.minutes, "treatment")
            }
        }
    }

    ComponentGenerator(exponential(5.minutes)) { Patient() }

    run(2.hours)
}
