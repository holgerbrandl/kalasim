//CraneProcess.kts
import org.kalasim.*

class Crane(
    process: GeneratorFunRef? = Crane::load
) : Component(process = process) {
    fun unload() = sequence<Component> {
        // hold, request, wait ...
    }

    fun load() = sequence<Component> {
        // hold, request, wait ...
    }
}

createSimulation {
    val crane1 = Crane() // load will be activated by default

    val crane2 = Crane(process = Crane::load) // explicitly start with loading

    val crane3 = Crane(process = Crane::unload) // start with unloading instead
    crane3.activate(process = Crane::load) // activate other process
}

