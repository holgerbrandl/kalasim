package org.kalasim.explore.examples

import org.kalasim.explore.*
import org.kalasim.explore.crac.*

import org.kalasim.Component
import org.kalasim.createSimulation
import java.nio.file.Path
import java.util.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

data class Scenario(val capacity: Int, val seed: Long)
data class Metrics(val arrived: Int, val completed: Int, val backlog: Int, val capacity: Int)
data class Evaluation(val metrics: Metrics, val cost: Int)

class WorkloadState {
    var capacity = 2
    var arrived = 0
    var completed = 0
    val random = Random(42)
    val backlog get() = arrived - completed
    fun metrics() = Metrics(arrived, completed, backlog, capacity)
    fun evaluation() = Evaluation(metrics(), backlog * 10 + capacity * 2)
}

class Workload(private val state: WorkloadState) : Component() {
    override fun process() = sequence {
        while (true) {
            val incoming = 1 + state.random.nextInt(5)
            // Live local variable across hold(): the image must preserve it.
            hold(1.minutes)
            state.arrived += incoming
            state.completed += minOf(state.capacity, state.backlog)
        }
    }
}

class DecisionMaker(
    private val state: WorkloadState,
    private val overlapProbeMillis: Long,
    private val cycles: Int
) : Component() {
    var decisions = 0
        private set

    override fun process() = sequence {
        hold(10.minutes + 30.seconds)
        repeat(cycles) {
            val before = state.metrics()
            val beforeTime = env.now
            val candidates = listOf(Scenario(2, 101), Scenario(4, 101), Scenario(6, 102), Scenario(2, 101))
            val evaluations = explore(this@DecisionMaker, candidates) { scenario ->
                state.capacity = scenario.capacity
                state.random.setSeed(scenario.seed)
                if (overlapProbeMillis > 0) Thread.sleep(overlapProbeMillis)
                hold(5.minutes)

                val nestedBefore = state.metrics()
                val nestedTime = env.now
                val policies = explore(this@DecisionMaker, 0, 2) { extraCapacity ->
                    state.capacity += extraCapacity
                    if (overlapProbeMillis > 0) Thread.sleep(overlapProbeMillis)
                    // Deliberately crosses the logical main deadline, testing
                    // that speculative branches are not truncated by it.
                    hold(30.minutes)
                    state.evaluation()
                }
                check(env.now == nestedTime && state.metrics() == nestedBefore) {
                    "Nested speculative state leaked into its parent"
                }
                check(policies.map { it.alternative } == listOf(0, 2))
                state.capacity += policies.minBy { it.result.cost }.alternative
                hold(5.minutes)
                state.evaluation()
            }
            check(env.now == beforeTime) { "Main simulation time changed during exploration" }
            check(state.metrics() == before) { "Speculative mutations leaked into main" }
            check(evaluations.map { it.alternative } == candidates)
            check(evaluations[0].result == evaluations[3].result) { "Repeated seed diverged" }
            val best = evaluations.minBy { it.result.cost }
            println("DECISION at $beforeTime: ${evaluations.map { it.alternative to it.result }}")
            state.capacity = best.alternative.capacity // Only the root decision is committed.
            decisions++
            hold(10.minutes)
        }
    }
}

fun main(args: Array<String>) {
    val launch = WorkerRun.open("org.kalasim.explore.examples.MainKt", args)
    val state = WorkloadState()
    val probe = launch.setting("EXPLORATION_PROBE_MS").toLong()
    require(probe in 0..60_000)
    val cycles = launch.setting("EXPLORATION_CYCLES").toInt()
    require(cycles in 1..2)
    lateinit var runtime: ExplorationRuntime
    lateinit var controller: DecisionMaker
    val simulation = createSimulation {
        runtime = enableExploration(launch.backend)
        Workload(state)
        controller = DecisionMaker(state, probe, cycles)
    }
    val expectedEnd = simulation.now + 40.minutes + 30.seconds
    runtime.run(40.minutes + 30.seconds) {
        check(simulation.now == expectedEnd) { "Main simulation stopped at the wrong time" }
        check(controller.decisions == cycles) { "Expected $cycles successful exploration cycles" }
        val referenceRng = Random(42)
        val expectedArrivals = (1..40).sumOf { 1 + referenceRng.nextInt(5) }
        check(state.arrived == expectedArrivals) { "Main RNG trajectory diverged from uninterrupted reference" }
        mapOf("decisions" to controller.decisions, "metrics" to state.metrics())
    }
}

object QueueDemoLauncher {
    @JvmStatic fun main(args: Array<String>) {
        val home = args.getOrNull(0) ?: System.getenv("CRAC_JAVA_HOME") ?: error("Set CRAC_JAVA_HOME")
        val base = Path.of(args.getOrNull(2) ?: "${System.getProperty("user.home")}/kalasim-explore-runs").toAbsolutePath()
        java.nio.file.Files.createDirectories(base)
        val run = java.nio.file.Files.createTempDirectory(base, "queue-")
        Launcher(Path.of(home).toAbsolutePath().resolve("bin/java"), System.getProperty("java.class.path"),
            run, args.getOrNull(1)?.toInt() ?: 4,
            workerMainClass = "org.kalasim.explore.examples.MainKt",
            modelSettings = mapOf("EXPLORATION_PROBE_MS" to "0", "EXPLORATION_CYCLES" to "1")
                .mapValues { (key, default) -> System.getenv(key) ?: default }).run()
    }
}
