package org.kalasim.explore.examples

import org.kalasim.Component
import org.kalasim.createSimulation
import org.kalasim.explore.ExplorationRuntime
import org.kalasim.explore.enableExploration
import org.kalasim.explore.crac.ExploreLauncher
import org.kalasim.explore.crac.WorkerRun
import java.nio.file.Path
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

data class TripEvaluation(
    val speed: Int,
    val travelMinutes: Double,
    val fuelLitres: Double
)

object HelloExploreModel {

    @JvmStatic
    fun main(args: Array<String>) {
        val launch = WorkerRun.open(
            HelloExploreModel::class.java.name,
            args
        )

        lateinit var runtime: ExplorationRuntime
        lateinit var selected: TripEvaluation

        val simulation = createSimulation {
            runtime = enableExploration(launch.backend)

            val distance = 30.0 // km

            object : Component("car") {
                override fun process() = sequence<Component> {
                    hold(10.minutes)

                    val results = explore(10..100 step 10) { speed ->
                        val travelTime = distance / speed * 60
                        val fuelRate = 4.0 + 0.0005 * speed * speed
                        val fuel = distance / 100 * fuelRate

                        hold(travelTime.minutes)

                        println("Speed: $speed km/h")
                        println("Fuel consumed: $fuel litres")

                        TripEvaluation(speed, travelTime, fuel)
                    }

                    // Select the fastest alternative within the fuel budget.
                    selected = results
                        .map { it.result }
                        .filter { it.fuelLitres <= 2.0 }
                        .minBy { it.travelMinutes }

                    println("Selected: $selected")

                    // Execute the selected trajectory in the root simulation.
                    hold(selected.travelMinutes.minutes)

                    println("Reached destination at ${env.now}")
                }
            }
        }

        runtime.run(1.days) {
            mapOf(
                "selected" to selected,
                "simulationTime" to simulation.now.toString()
            )
        }
    }
}

object HelloExploreLauncher {

    @JvmStatic
    fun main(args: Array<String>) {
        ExploreLauncher.launch(
            workerMainClass = HelloExploreModel::class,
            parallelism = 4,
            runsDirectory = Path.of(
//                System.getProperty("user.home"),
                "/mnt/c/Users/holger.brandl/",
                "kalasim-hello-runs"
            ),
            prefix = "hello-explore-"
        )
    }
}