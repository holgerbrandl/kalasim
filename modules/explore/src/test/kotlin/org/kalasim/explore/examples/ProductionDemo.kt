package org.kalasim.explore.examples

import org.kalasim.explore.*
import org.kalasim.explore.crac.*

import org.kalasim.Component
import org.kalasim.createSimulation
import java.nio.file.Files
import java.nio.file.Path
import java.util.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** A three-stage, non-preemptive production line with endogenous lookahead. */
enum class ProductionStage { MACHINING, ASSEMBLY, INSPECTION }
enum class DispatchPolicy { FIFO, EARLIEST_DUE_DATE, EXPEDITE_FIRST }

data class Staffing(val machining: Int, val assembly: Int, val inspection: Int) {
    fun at(stage: ProductionStage): Int = when (stage) {
        ProductionStage.MACHINING -> machining
        ProductionStage.ASSEMBLY -> assembly
        ProductionStage.INSPECTION -> inspection
    }
    val total: Int get() = machining + assembly + inspection
}

data class ProductionJobSpec(
    val expedited: Boolean, val dueMinute: Int,
    val machining: Int, val assembly: Int, val inspection: Int
) {
    fun service(stage: ProductionStage): Int = when (stage) {
        ProductionStage.MACHINING -> machining
        ProductionStage.ASSEMBLY -> assembly
        ProductionStage.INSPECTION -> inspection
    }
}

private data class ProductionJob(val id: Int, val spec: ProductionJobSpec)

/** Separate exogenous streams: dispatch decisions cannot change future job draws. */
private class ProductionDemand(seed: Long) {
    private val counts = Random(seed)
    private val attributes = Random(seed xor 0x5DEECE66DL)
    fun reseed(seed: Long) {
        counts.setSeed(seed)
        attributes.setSeed(seed xor 0x5DEECE66DL)
    }
    fun sample(scale: Int, minute: Int): List<ProductionJobSpec> {
        val n = (1..scale).sumOf {
            counts.nextInt(3) + if (counts.nextInt(100) < 20) 1 else 0
        }
        return List(n) {
            val urgent = attributes.nextInt(5) == 0
            ProductionJobSpec(urgent, minute + if (urgent) 12 else 30,
                1 + attributes.nextInt(3), 2 + attributes.nextInt(3),
                1 + attributes.nextInt(2))
        }
    }
}

private fun demandHash(previous: Long, job: ProductionJobSpec): Long {
    var h = previous
    for (v in listOf(if (job.expedited) 1 else 0, job.dueMinute,
        job.machining, job.assembly, job.inspection)) h = h * 31 + v
    return h
}

data class ProductionMetrics(
    val minute: Int, val arrived: Int, val completed: Int, val late: Int,
    val queued: List<Int>, val inFlight: Int, val wip: Int,
    val laborCost: Long, val holdingCost: Long, val tardinessCost: Long,
    val demandFingerprint: Long
) {
    fun totalCost(): Long = laborCost + holdingCost + tardinessCost
}

data class PolicyTrial(val policy: DispatchPolicy, val seed: Long)
data class TrialResult(val cost: Long, val completed: Int, val late: Int, val endingWip: Int)
data class PolicyScore(val policy: DispatchPolicy, val meanCost: Double, val trials: List<TrialResult>)
data class StaffingEvaluation(
    val selectedPolicy: DispatchPolicy,
    val meanCost: Double,
    val policies: List<PolicyScore>,
    val continuation: ProductionMetrics
)

data class ProductionDecision(val minute: Int, val staffing: Staffing,
    val policy: DispatchPolicy, val estimatedCost: Double)

private class ProductionState(val scale: Int) {
    val demand = ProductionDemand(42)
    var staffing = Staffing(2 * scale, 2 * scale, 2 * scale)
    var policy = DispatchPolicy.FIFO
    var minute = 0
        private set
    private var arrived = 0
    private var completed = 0
    private var late = 0
    private var laborCost = 0L
    private var holdingCost = 0L
    private var tardinessCost = 0L
    private var fingerprint = 0L
    private val queues = ProductionStage.entries.associateWith { mutableListOf<ProductionJob>() }
    private val inFlight = mutableMapOf<String, ProductionJob>()

    fun tick() {
        // Sample WIP and paid capacity for the preceding minute.
        laborCost += 2L * staffing.total
        holdingCost += (arrived - completed).toLong()
        minute++
        for (spec in demand.sample(scale, minute)) {
            fingerprint = demandHash(fingerprint, spec)
            queues.getValue(ProductionStage.MACHINING).add(ProductionJob(++arrived, spec))
        }
    }

    fun take(stage: ProductionStage, machine: String): ProductionJob? {
        val queue = queues.getValue(stage)
        if (queue.isEmpty()) return null
        val index = when (policy) {
            DispatchPolicy.FIFO -> 0
            DispatchPolicy.EARLIEST_DUE_DATE -> queue.indices.minWithOrNull(
                compareBy<Int> { queue[it].spec.dueMinute }.thenBy { queue[it].id })!!
            DispatchPolicy.EXPEDITE_FIRST -> queue.indices.minWithOrNull(
                compareBy<Int> { !queue[it].spec.expedited }
                    .thenBy { queue[it].spec.dueMinute }.thenBy { queue[it].id })!!
        }
        return queue.removeAt(index).also { check(inFlight.put(machine, it) == null) }
    }

    fun finish(stage: ProductionStage, machine: String, job: ProductionJob) {
        check(inFlight.remove(machine) == job)
        when (stage) {
            ProductionStage.MACHINING -> queues.getValue(ProductionStage.ASSEMBLY).add(job)
            ProductionStage.ASSEMBLY -> queues.getValue(ProductionStage.INSPECTION).add(job)
            ProductionStage.INSPECTION -> {
                completed++
                val overdue = (minute - job.spec.dueMinute).coerceAtLeast(0)
                if (overdue > 0) late++
                tardinessCost += overdue.toLong() * if (job.spec.expedited) 12 else 4
            }
        }
    }

    fun metrics(): ProductionMetrics {
        val queued = ProductionStage.entries.map { queues.getValue(it).size }
        check(arrived == completed + queued.sum() + inFlight.size) { "Job conservation failed" }
        return ProductionMetrics(minute, arrived, completed, late, queued, inFlight.size,
            arrived - completed, laborCost, holdingCost, tardinessCost, fingerprint)
    }

    // Includes queue order and in-flight job identities, not just aggregate counters.
    fun snapshot() = Triple(metrics(), staffing to policy,
        ProductionStage.entries.map { queues.getValue(it).toList() } to inFlight.toMap())

    fun trialSince(before: ProductionMetrics): TrialResult {
        val after = metrics()
        return TrialResult(after.totalCost() - before.totalCost(),
            after.completed - before.completed, after.late - before.late, after.wip)
    }
}

private class ProductionArrivals(private val state: ProductionState) : Component() {
    override fun process() = sequence {
        while (true) {
            hold(1.minutes)
            state.tick()
        }
    }
}

/** Staffing changes gate new jobs; already running jobs finish non-preemptively. */
private class ProductionMachine(private val state: ProductionState,
    private val stage: ProductionStage, private val slot: Int) : Component() {
    private val machine = "${stage.name}-$slot"
    override fun process() = sequence {
        // Avoid ties with the minute-boundary demand/metrics sampling event.
        hold(15.seconds)
        while (true) {
            val job = if (slot < state.staffing.at(stage)) state.take(stage, machine) else null
            if (job == null) {
                hold(1.minutes)
            } else {
                // A live job reference and service continuation cross checkpoints.
                hold(job.spec.service(stage).minutes)
                state.finish(stage, machine, job)
            }
        }
    }
}

private class ProductionController(
    private val state: ProductionState, private val cycles: Int,
    private val horizon: Duration, private val seeds: List<Long>) : Component() {
    val decisions = mutableListOf<ProductionDecision>()

    override fun process() = sequence {
        hold(30.minutes + 30.seconds)
        repeat(cycles) { cycle ->
            val scale = state.scale
            val lean = Staffing(2 * scale, 2 * scale, 2 * scale)
            val candidates = listOf(lean, Staffing(3 * scale, 3 * scale, 2 * scale),
                Staffing(2 * scale, 4 * scale, 2 * scale),
                Staffing(4 * scale, 4 * scale, 3 * scale), lean) // reproducibility probe
            val rootState = state.snapshot()
            val rootTime = env.now
            val baseline = state.metrics()
            val trials = DispatchPolicy.entries.flatMap { p -> seeds.map { PolicyTrial(p, it) } }

            val staffingResults = explore(this@ProductionController, candidates) { plan ->
                state.staffing = plan
                hold(15.minutes) // common warm-up with existing dispatch policy
                val nestedState = state.snapshot()
                val nestedTime = env.now

                val outcomes = explore(this@ProductionController, trials) { trial ->
                    state.policy = trial.policy
                    // Only future arrivals are reseeded; queued/in-flight jobs remain intact.
                    state.demand.reseed(trial.seed)
                    hold(horizon)
                    state.trialSince(baseline) // includes outer warm-up cost
                }
                check(env.now == nestedTime && state.snapshot() == nestedState) {
                    "Nested speculation changed parent state or clock"
                }
                check(outcomes.map { it.alternative } == trials)
                val scores = DispatchPolicy.entries.map { policy ->
                    val values = outcomes.filter { it.alternative.policy == policy }.map { it.result }
                    PolicyScore(policy, values.map { it.cost }.average(), values)
                }
                val best = scores.minBy { it.meanCost }
                state.policy = best.policy
                // Continue the outer branch normally, proving nested explore returned.
                // This diagnostic continuation is not included in the ranking score.
                hold(15.minutes)
                StaffingEvaluation(best.policy, best.meanCost, scores, state.metrics())
            }

            check(env.now == rootTime && state.snapshot() == rootState) {
                "Outer speculation changed root state or clock"
            }
            check(staffingResults.map { it.alternative } == candidates)
            check(staffingResults.first().result == staffingResults.last().result) {
                "Duplicate staffing alternative diverged"
            }
            val best = staffingResults.minBy { it.result.meanCost }
            println("PRODUCTION DECISION ${cycle + 1} at $rootTime")
            staffingResults.forEach { (plan, evaluation) ->
                println("  $plan -> ${evaluation.selectedPolicy}, mean cost=${evaluation.meanCost}")
            }
            state.staffing = best.alternative
            state.policy = best.result.selectedPolicy
            decisions += ProductionDecision(state.minute, state.staffing, state.policy, best.result.meanCost)
            println("  COMMIT ${decisions.last()}")
            if (cycle + 1 < cycles) hold(60.minutes)
        }
    }
}

/** Worker entry point: use org.kalasim.explore.examples.ProductionDemoKt in Launcher.workerMainClass. */
fun main(args: Array<String>) {
    val launch = WorkerRun.open("org.kalasim.explore.examples.ProductionDemoKt", args)
    val scale = launch.setting("PRODUCTION_SCALE").toInt()
    val cycles = launch.setting("PRODUCTION_CYCLES").toInt()
    val horizonMinutes = launch.setting("PRODUCTION_HORIZON_MINUTES").toInt()
    val replications = launch.setting("PRODUCTION_REPLICATIONS").toInt()
    require(scale in 1..32 && cycles in 1..5 && horizonMinutes in 15..1440 && replications in 1..4)
    val seeds = List(replications) { 101L + it }
    val endMinutes = 30 + cycles * 60
    val duration = endMinutes.minutes + 45.seconds
    val state = ProductionState(scale)
    lateinit var runtime: ExplorationRuntime
    lateinit var controller: ProductionController
    val simulation = createSimulation {
        runtime = enableExploration(launch.backend)
        ProductionArrivals(state)
        for (stage in ProductionStage.entries) {
            val maxSlots = Staffing(4 * scale, 4 * scale, 3 * scale).at(stage)
            repeat(maxSlots) { ProductionMachine(state, stage, it) }
        }
        controller = ProductionController(state, cycles, horizonMinutes.minutes, seeds)
    }
    val expectedEnd = simulation.now + duration
    runtime.run(duration) {
        check(simulation.now == expectedEnd)
        check(controller.decisions.size == cycles)
        val actual = state.metrics()
        check(actual.minute == endMinutes)
        // Replay only the exogenous input stream, not the simulation. The root must
        // see exactly the original job sequence despite all speculative reseeding.
        val reference = ProductionDemand(42)
        var expectedArrivals = 0
        var expectedHash = 0L
        for (minute in 1..endMinutes) for (job in reference.sample(scale, minute)) {
            expectedArrivals++
            expectedHash = demandHash(expectedHash, job)
        }
        check(actual.arrived == expectedArrivals && actual.demandFingerprint == expectedHash) {
            "Root demand stream changed during speculation"
        }
        mapOf("model" to "adaptive-production", "scale" to scale, "cycles" to cycles,
            "horizonMinutes" to horizonMinutes, "replications" to replications,
            "decisions" to controller.decisions, "metrics" to actual)
    }
}

/** Separate IDE/CLI entry point; reuses the existing parallel tree supervisor. */
object ProductionDemoLauncher {
    @JvmStatic fun main(args: Array<String>) {
        require(System.getProperty("os.name").contains("Linux", ignoreCase = true))
        val home = args.getOrNull(0) ?: System.getenv("CRAC_JAVA_HOME")
            ?: error("Usage: ProductionDemoLauncher <Azul CRaC JDK home> [parallelism] [runs directory]")

        val java = Path.of(home).toAbsolutePath().normalize().resolve("bin/java")
        val parallelism = args.getOrNull(1)?.toInt() ?: 4
        val base = Path.of(args.getOrNull(2) ?: "${System.getProperty("user.home")}/kalasim-production-runs")
            .toAbsolutePath().normalize()
        Files.createDirectories(base)

        val runDir = Files.createTempDirectory(base, "production-")
        // Preserve the working controller's classpath (including IDE target mapping).
        // For reliable checkpoint reuse, prefer the installed Linux distribution.
        Launcher(java, System.getProperty("java.class.path"), runDir, parallelism,
            workerMainClass = "org.kalasim.explore.examples.ProductionDemoKt",
            modelSettings = productionSettings()).run()
    }
}

private fun productionSettings(): Map<String, String> = mapOf(
    "PRODUCTION_SCALE" to "2", "PRODUCTION_CYCLES" to "2",
    "PRODUCTION_HORIZON_MINUTES" to "60", "PRODUCTION_REPLICATIONS" to "2"
).mapValues { (key, default) -> System.getenv(key) ?: default }
