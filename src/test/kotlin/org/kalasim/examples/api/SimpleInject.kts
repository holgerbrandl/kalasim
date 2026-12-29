//SimpleInject.kts
import org.kalasim.*
import kotlin.time.Duration.Companion.minutes

data class Counter(var value: Int)

class Something(val counter: Counter) : Component() {

    override fun process() = sequence<Component> {
        counter.value++
    }
}
createSimulation {
    dependency { Counter(0) }
    dependency { Something(get()) }

    run(10.minutes)
}