package org.kalasim.explore.examples.parcels

import com.fasterxml.jackson.annotation.JsonIgnore
import org.kalasim.explore.*
import org.kalasim.explore.crac.WorkerRun
import org.kalasim.Component
import org.kalasim.createSimulation
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

enum class Destination { A, B, C }
enum class Strategy { CONTINUE, THROTTLE, DIVERT }

data class Parcel(val destination: Destination, val nextPass: Int)

data class Counters(
    val sorted: Int = 0,
    val sortedHealthy: Int = 0,
    val recirculations: Int = 0,
    val manual: Int = 0,
    val parcelMinutes: Int = 0,
    val blockedMinutes: Int = 0
)

/** Parcels in the upstream queue and on the conveyor at the end of a minute. */
data class SorterLoad(val minute: Int, val waiting: Int, val conveyor: Int)

data class Outcome(
    val strategy: Strategy,
    val repairMinutes: Int,
    val sorted: Int,
    val sortedHealthy: Int,
    val recirculations: Int,
    val manual: Int,
    val parcelMinutes: Int,
    val blockedMinutes: Int,
    val remaining: Int,
    val loads: List<SorterLoad>
) {
    @get:JsonIgnore
    val cost: Double
        get() = 0.2 * parcelMinutes + 0.5 * recirculations +
            2.0 * manual + 5.0 * remaining

    fun summary() = "$strategy, repair after $repairMinutes min: cost=$cost, sorted=$sorted, " +
        "recirculations=$recirculations, manual=$manual, remaining=$remaining"
}

data class Evaluation(val strategy: Strategy, val outcomes: List<Outcome>) {
    @get:JsonIgnore
    val expectedCost: Double get() = outcomes.map { it.cost }.average()
}

class LoopSorter {
    val waiting = mutableListOf<Destination>()
    val conveyor = mutableListOf<Parcel>()
    var failed = false
    var strategy = Strategy.CONTINUE
    var counters = Counters()
        private set
    private val loads = mutableListOf<SorterLoad>()

    fun arrive() {
        waiting.addAll(listOf(Destination.A, Destination.A, Destination.B, Destination.C))
    }

    fun sort(minute: Int) {
        val served = mutableMapOf<Destination, Int>()
        val next = mutableListOf<Parcel>()
        for (parcel in conveyor) {
            if (parcel.nextPass > minute) {
                next.add(parcel)
                continue
            }
            val d = parcel.destination
            if ((failed && d == Destination.A) || (served[d] ?: 0) >= 3) {
                next.add(parcel.copy(nextPass = minute + 3))
                counters = counters.copy(recirculations = counters.recirculations + 1)
            } else {
                served[d] = (served[d] ?: 0) + 1
                counters = counters.copy(
                    sorted = counters.sorted + 1,
                    sortedHealthy = counters.sortedHealthy + if (d != Destination.A) 1 else 0
                )
            }
        }
        conveyor.clear()
        conveyor.addAll(next)
    }

    fun manualSort() {
        if (failed && strategy == Strategy.DIVERT && waiting.remove(Destination.A)) {
            counters = counters.copy(sorted = counters.sorted + 1, manual = counters.manual + 1)
        }
    }

    fun induct(minute: Int) {
        val limit = if (failed && strategy == Strategy.THROTTLE) 1 else 5
        repeat(limit) {
            val index = waiting.indexOfFirst {
                !(failed && strategy == Strategy.DIVERT && it == Destination.A)
            }
            if (index < 0) return@repeat
            if (conveyor.size >= 16) {
                counters = counters.copy(blockedMinutes = counters.blockedMinutes + 1)
                return sampleWip(minute)
            }
            conveyor.add(Parcel(waiting.removeAt(index), minute + 2))
        }
        sampleWip(minute)
    }

    private fun sampleWip(minute: Int) {
        loads.add(SorterLoad(minute, waiting.size, conveyor.size))
        counters = counters.copy(parcelMinutes = counters.parcelMinutes + waiting.size + conveyor.size)
    }

    // Immutable snapshot of observable model state, including queue order.
    fun snapshot() = Triple(
        counters to loads.toList(), failed to strategy, waiting.toList() to conveyor.toList()
    )

    fun outcome(before: Counters, policy: Strategy, repair: Int) = Outcome(
        policy, repair,
        counters.sorted - before.sorted,
        counters.sortedHealthy - before.sortedHealthy,
        counters.recirculations - before.recirculations,
        counters.manual - before.manual,
        counters.parcelMinutes - before.parcelMinutes,
        counters.blockedMinutes - before.blockedMinutes,
        waiting.size + conveyor.size,
        loads.toList()
    )
}

// Four independently scheduled processes. Offsets make simultaneous-event
// ordering explicit in this deliberately minute-resolution model.
class Arrivals(val sorter: LoopSorter) : Component() {
    override fun process() = sequence<Component> {
        hold(5.seconds)
        while (true) {
            sorter.arrive()
            hold(1.minutes)
        }
    }
}

class Chutes(val sorter: LoopSorter) : Component() {
    override fun process() = sequence<Component> {
        hold(15.seconds)
        var minute = 0
        while (true) {
            sorter.sort(minute++)
            hold(1.minutes)
        }
    }
}

class ManualSorter(val sorter: LoopSorter) : Component() {
    override fun process() = sequence<Component> {
        hold(25.seconds)
        while (true) {
            sorter.manualSort()
            hold(1.minutes)
        }
    }
}

class Induction(val sorter: LoopSorter) : Component() {
    override fun process() = sequence<Component> {
        hold(35.seconds)
        var minute = 0
        while (true) {
            sorter.induct(minute++)
            hold(1.minutes)
        }
    }
}

class Repair(val sorter: LoopSorter, val repairMinutes: Int) : Component() {
    override fun process() = sequence<Component> {
        hold(repairMinutes.minutes)
        sorter.failed = false
    }
}

// The controller consumes counterfactual outcomes; no replay-specific logic.
class Controller(
    val sorter: LoopSorter,
    private val actualRepairMinutes: Int
) : Component() {
    var selected: Evaluation? = null
        private set
    var realized: Outcome? = null
        private set

    override fun process() = sequence<Component> {
        hold(10.minutes)
        sorter.failed = true
        val before = sorter.counters
        val initialWip = sorter.waiting.size + sorter.conveyor.size
        val horizon = 30.minutes
        val strategies = Strategy.entries.toList()
        val repairScenarios = listOf(2, 10, 20)
        val rootState = sorter.snapshot()
        val rootTime = env.now

        val evaluations = explore(this@Controller, strategies) { strategy ->
            sorter.strategy = strategy
            val nestedState = sorter.snapshot()
            val nestedTime = env.now

            val outcomes = explore(this@Controller, repairScenarios) { repairMinutes ->
                Repair(sorter, repairMinutes)
                hold(horizon)
                sorter.outcome(before, strategy, repairMinutes).also {
                    check(it.sorted + it.remaining == initialWip + 120)
                }
            }

            check(env.now == nestedTime && sorter.snapshot() == nestedState) {
                "Nested speculation changed parent state or clock"
            }
            check(outcomes.map { it.alternative } == repairScenarios)
            Evaluation(strategy, outcomes.map { it.result })
        }

        check(env.now == rootTime && sorter.snapshot() == rootState) {
            "Outer speculation changed root state or clock"
        }
        check(evaluations.map { it.alternative } == strategies)

        evaluations.forEach { (strategy, evaluation) ->
            println("$strategy: expected cost=${evaluation.expectedCost}")
            evaluation.outcomes.forEach { println("  ${it.summary()}") }
        }

        val best = evaluations.minBy { it.result.expectedCost }
        selected = best.result
        // Commit only the controllable alternative, not the repair scenario.
        sorter.strategy = best.alternative
        Repair(sorter, actualRepairMinutes)
        hold(horizon)
        realized = sorter.outcome(before, best.alternative, actualRepairMinutes)
        println("Realized: ${realized?.summary()}")
    }
}

object LoopSorterModel : ExplorableModel {

    @JvmStatic
    fun main(args: Array<String>) {
        val launch = WorkerRun.open(this, args)
        val actualRepairMinutes = launch.setting("LOOP_SORTER_REPAIR_MINUTES").toInt()
        require(actualRepairMinutes > 0)

        val sorter = LoopSorter()
        val duration = 40.minutes + 1.seconds

        lateinit var runtime: ExplorationRuntime
        lateinit var controller: Controller

        val simulation = createSimulation {
            runtime = enableExploration(launch.backend)
            Arrivals(sorter)
            Chutes(sorter)
            ManualSorter(sorter)
            Induction(sorter)
            controller = Controller(sorter, actualRepairMinutes)
        }

        val expectedEnd = simulation.now + duration

        runtime.run(duration) {
            check(simulation.now == expectedEnd)

            val selected = checkNotNull(controller.selected)
            val actual = checkNotNull(controller.realized)

            check(actual.strategy == selected.strategy)
            check(actual.sorted + actual.remaining == 128)

            // If the realized repair matches a trial, its deterministic outcome must match.
            selected.outcomes.find {
                it.repairMinutes == actualRepairMinutes
            }?.let {
                check(it == actual) {
                    "Committed trajectory differs from its trial"
                }
            }

            mapOf(
                "model" to "loop-sorter",
                "actualRepairMinutes" to actualRepairMinutes,
                "selected" to selected,
                "realized" to actual
            )
        }
    }
}

object LoopSorterLauncher {

    @JvmStatic
    fun main(args: Array<String>) {
        LoopSorterModel.launch(modelSettings = mapOf("LOOP_SORTER_REPAIR_MINUTES" to "10"))
    }
}

object LoopSorterReplay {
    @JvmStatic
    fun main(args: Array<String>) = LoopSorterModel.latestRun().replay()
}
