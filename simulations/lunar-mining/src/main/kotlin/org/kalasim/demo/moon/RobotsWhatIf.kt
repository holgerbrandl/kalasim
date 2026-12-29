package org.kalasim.demo.moon

import kotlin.time.Duration.Companion.hours

/** Assess how many harvesters are needed to ensure the water supply of the base. */
fun main() {
    val sims = (1..9).flatMap { numHarvesters ->
        List(100) { seed ->
            LunarMining(numHarvesters, logEvents = false, seed = seed).apply {
                run(40.hours)
            }
        }
    }

    // for each fleet size, count the simulation runs in which the base ran out of water
    sims.groupBy { it.harvesters.size }.forEach { (numHarvesters, runs) ->
        val numDepleted = runs.count { it.base.refinery.levelTimeline.statistics().min == 0.0 }
        val meanLevel = runs.map { it.base.refinery.level }.average()

        println("$numHarvesters harvesters: base depleted in $numDepleted of ${runs.size} runs, " +
                "mean final water level %.1f".format(meanLevel))
    }
}
