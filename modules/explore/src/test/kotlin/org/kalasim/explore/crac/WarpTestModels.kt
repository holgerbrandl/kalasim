package org.kalasim.explore.crac

import org.kalasim.*
import org.kalasim.explore.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

// Workers of WarpExplorationTest. Each simulate() accepts any backend; main() is the entry point of the worker JVMs.

internal data class ShopState(
    val minutes: Double,
    val arrived: Int,
    val completed: Int,
    val waiting: Int,
    val totalWaitMinutes: Double
)

internal data class ShopDecision(val clerks: Int, val alternatives: List<ShopState>)
internal data class ShopSummary(val decisions: List<ShopDecision>, val final: ShopState)

/** Queue with random arrivals and service times, observed while customers are waiting and in service. */
internal class Shop {
    private var arrived = 0
    private var completed = 0
    private var totalWait = Duration.ZERO
    private val clerks = Resource("clerks", capacity = 1)
    private val serviceTime = clerks.env.exponential(3.minutes)
    private val interArrivalTime = clerks.env.exponential(2.minutes)

    init {
        ComponentGenerator(interArrivalTime) { Customer() }
    }

    inner class Customer : Component() {
        override fun process() = sequence {
            arrived++
            val arrival = env.now
            request(clerks) {
                totalWait += env.now - arrival
                hold(serviceTime())
            }
            completed++
        }
    }

    fun staff(count: Int) {
        clerks.capacity = count.toDouble()
    }

    fun state() = ShopState(
        clerks.env.runtime.inWholeMilliseconds / 60000.0, arrived, completed,
        clerks.requesters.size, totalWait.inWholeMilliseconds / 60000.0
    )
}

/** Rolling-horizon staffing: look 30 minutes ahead, commit the best alternative for 10 minutes. */
internal object WarpShopModel : ExplorableModel {
    val staffing = listOf(1, 2, 3)
    val lookAhead = 30.minutes
    val commitment = 10.minutes

    @JvmStatic
    fun main(args: Array<String>) = simulate(WorkerRun.open(this, args))

    fun simulate(run: WorkerRun) {
        val cycles = run.setting("CYCLES").toInt()
        val decisions = mutableListOf<ShopDecision>()
        lateinit var final: ShopState
        lateinit var runtime: ExplorationRuntime

        createSimulation(randomSeed = run.setting("SEED").toInt()) {
            runtime = enableExploration(run.backend)
            val shop = Shop()

            object : Component("manager") {
                override fun process() = sequence<Component> {
                    hold(commitment)
                    repeat(cycles) {
                        val results = explore(staffing) { clerks ->
                            shop.staff(clerks)
                            hold(lookAhead)
                            shop.state()
                        }
                        // An additional clerk must save at least one waiting customer.
                        val best = results.minBy { it.result.waiting + it.alternative }.alternative
                        decisions += ShopDecision(best, results.map { it.result })
                        shop.staff(best)
                        hold(commitment)
                    }
                    final = shop.state()
                }
            }
        }

        // The root ends before the last look-ahead does. This must not truncate the branches.
        runtime.run(commitment * (cycles + 1)) { ShopSummary(decisions, final) }
    }

    /** The same shop as an ordinary simulation without exploration: apply a fixed staffing plan, then observe. */
    fun reference(seed: Int, plan: List<Pair<Int, Duration>>): ShopState {
        lateinit var observed: ShopState
        createSimulation(randomSeed = seed) {
            val shop = Shop()

            object : Component("manager") {
                override fun process() = sequence<Component> {
                    hold(commitment)
                    for ((clerks, duration) in plan) {
                        shop.staff(clerks)
                        hold(duration)
                    }
                    observed = shop.state()
                    env.stopSimulation()
                }
            }
        }.run()
        return observed
    }
}

internal data class Trail(val steps: List<String>, val minutes: Long)
internal data class OuterResult(val afterInner: Trail, val inner: List<Trail>)
internal data class NestedSummary(val afterOuter: Trail, val outer: List<OuterResult>)

/** Branches that explore themselves. All of them append to the same list, so any leaked state is visible. */
internal object WarpNestedModel : ExplorableModel {
    @JvmStatic
    fun main(args: Array<String>) = simulate(WorkerRun.open(this, args))

    fun simulate(run: WorkerRun) {
        val steps = mutableListOf<String>()
        lateinit var summary: NestedSummary
        lateinit var runtime: ExplorationRuntime

        createSimulation {
            runtime = enableExploration(run.backend)

            object : Component("controller") {
                fun trail() = Trail(steps.toList(), env.runtime.inWholeMinutes)

                override fun process() = sequence<Component> {
                    hold(5.minutes)
                    steps += "root"
                    val outer = explore(listOf("a", "b")) { first ->
                        hold(1.minutes)
                        steps += first
                        val inner = explore(listOf("x", "y")) { second ->
                            hold(2.minutes)
                            steps += second
                            trail()
                        }
                        OuterResult(trail(), inner.map { it.result })
                    }
                    summary = NestedSummary(trail(), outer.map { it.result })
                }
            }
        }

        runtime.run { summary }
    }
}

/** The second alternative fails. */
internal object WarpFailingModel : ExplorableModel {
    @JvmStatic
    fun main(args: Array<String>) = simulate(WorkerRun.open(this, args))

    fun simulate(run: WorkerRun) {
        lateinit var runtime: ExplorationRuntime

        createSimulation {
            runtime = enableExploration(run.backend)

            object : Component("controller") {
                override fun process() = sequence<Component> {
                    explore(listOf(1, 2)) { alternative ->
                        hold(1.minutes)
                        check(alternative == 1) { "Infeasible alternative" }
                        alternative
                    }
                }
            }
        }

        runtime.run { "unreachable" }
    }
}
