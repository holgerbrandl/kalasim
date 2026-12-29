package org.kalasim.explore

import org.kalasim.Component
import org.kalasim.Environment
import org.kalasim.ExplorationProvider
import org.kalasim.ExplorationStep
import org.kalasim.Priority
import org.kalasim.WrappedProvider
import kotlin.reflect.KType
import kotlin.reflect.jvm.javaType
import kotlin.time.Duration

/** Execution bookkeeping, not a simulated entity. It is captured with the scheduler stack. */
private class BranchState {
    data class Frame(val id: String, val index: Int, val startedMillis: Long)
    var sequence = 0
    private val frames = mutableListOf<Frame>()
    val isSpeculative: Boolean get() = frames.isNotEmpty()
    fun enter(id: String, index: Int): Frame = Frame(id, index, System.currentTimeMillis()).also { frames += it }
    fun requireActive(frame: Frame) = check(frames.lastOrNull() === frame) { "Wrong branch completion" }
}

/** One per environment; owns the execution state, not the simulation's semantic state. */
class ExplorationRuntime internal constructor(
    private val environment: Environment,
    private val backend: ExplorationBackend
) : ExplorationProvider {
    private val branches = BranchState()
    private var started = false

    @OptIn(ExperimentalStdlibApi::class)
    override fun <R : Any> fork(component: Component, count: Int, resultType: KType): ExplorationStep<R> {
        check(started) { "Use ExplorationRuntime.run() to start a journaled simulation" }
        check(component.isCurrent && component.env === environment)
        require(count > 0) { "At least one alternative is required" }
        val id = "explore-${++branches.sequence}"
        val instruction = backend.fork(id, count, environment.now.toString())
        check(instruction.version == PROTOCOL_VERSION && instruction.explorationId == id) { "Wrong exploration instruction" }
        return when (instruction.kind) {
            InstructionKind.EVALUATE -> {
                val index = requireNotNull(instruction.alternativeIndex)
                require(index in 0 until count && instruction.results.isEmpty())
                val frame = branches.enter(id, index)
                ExplorationStep.Evaluate(index) { value: R ->
                    branches.requireActive(frame)
                    backend.finish(frame.id, frame.index, Wire.tree(value), frame.startedMillis)
                }
            }
            InstructionKind.RESUME -> {
                check(instruction.alternativeIndex == null)
                // A resumed parent retains its captured branch stack. Replay reconstructs the same stack.
                val outcomes = instruction.results.sortedBy { it.index }
                check(outcomes.map { it.index } == (0 until count).toList()) { "Missing, duplicate or invalid branch results" }
                val javaType = Wire.mapper.typeFactory.constructType(resultType.javaType)
                ExplorationStep.Resume(outcomes.map { requireNotNull(Wire.mapper.convertValue<R>(it.value, javaType)) })
            }
        }
    }

    /** Run exactly once. A logical root horizon is optional; it never truncates a branch. */
    fun run(mainDuration: Duration? = null, summary: () -> Any) {
        check(!started) { "Exploration runtime already started" }
        if (mainDuration != null) {
            require(mainDuration.isFinite() && mainDuration >= Duration.ZERO) { "Main duration must be finite and nonnegative" }
            // An optional technical scheduling adapter, not a model-owned component.
            RootDeadline(environment, mainDuration)
        }
        started = true
        backend.start()
        environment.run()
        check(!branches.isSpeculative) { "Speculative scheduler ended before its branch returned" }
        backend.complete(Wire.tree(summary()))
    }

    private inner class RootDeadline(environment: Environment, private val duration: Duration) :
        Component(name = "exploration-deadline.", envProvider = WrappedProvider(environment)) {
        override fun process() = sequence {
            hold(duration, priority = Priority.LOWEST)
            if (!branches.isSpeculative) env.stopSimulation()
        }
    }
}
