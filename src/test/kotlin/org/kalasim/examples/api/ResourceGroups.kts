//ResourceGroups.kts
import org.kalasim.*
import kotlin.time.Duration.Companion.minutes

createSimulation {
    enableComponentLogger()

    val drMeier = Resource("Dr Meier")
    val drSchreier = Resource("Dr Schreier")

    val doctors: List<Resource> = listOf(drMeier, drSchreier)

    object : Component("patient") {
        override fun process() = sequence {
            // any of the doctors can provide first aid
            request(doctors, oneOf = true) {
                hold(5.minutes, "first aid")
            }

            // the patient needs brain surgery, only Dr Meier can do that
            request(drMeier) {
                hold(10.minutes, "brain surgery")
            }
        }
    }

    run(1.hour)
}
