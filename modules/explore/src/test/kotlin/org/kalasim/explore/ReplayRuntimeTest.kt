package org.kalasim.explore

import org.kalasim.Component

import org.kalasim.createSimulation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Real scheduler + Jackson integration test; no CRaC runtime or subprocess required. */
class ReplayRuntimeTest {
    @Test fun recordedResultsResumeComponentWithoutRunningAlternatives() {
        val root = JournalSegment(1, null, null, WorkerEvent(EventKind.EXPLORE, "explore-1", 2))
        val instruction = Instruction(InstructionKind.RESUME, "explore-1", "unused", results = listOf(
            WireResult(0, Wire.tree(19), 1, 0, 1), WireResult(1, Wire.tree(23), 1, 0, 1)))
        val target = JournalSegment(4, 1, instruction, WorkerEvent(EventKind.COMPLETE, summary = Wire.tree(42)))
        val backend = ReplayBackend(ReplayPlan(listOf(root, target)), strictResults = true)
        lateinit var runtime: ExplorationRuntime
        var observed = 0
        createSimulation {
            runtime = enableExploration(backend)
            class Controller : Component() {
                override fun process() = sequence {
                    hold(1.minutes)
                    val before = env.now
                    val results = explore<Int, Int>(listOf(10, 20)) { error("Replay must not evaluate skipped branches") }
                    assertEquals(before, env.now)
                    assertEquals(listOf(10, 20), results.map { it.alternative })
                    assertTrue(ReplayDebug.isTargetSegment)
                    observed = results.sumOf { it.result }
                    env.stopSimulation()
                }
            }
            Controller()
        }
        runtime.run { observed }
        assertEquals(42, observed)
    }
}
