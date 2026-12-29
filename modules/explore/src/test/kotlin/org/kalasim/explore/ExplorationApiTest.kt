package org.kalasim.explore

import com.fasterxml.jackson.databind.JsonNode
import org.kalasim.Component
import org.kalasim.ExplorationNotEnabledException
import org.kalasim.ExplorationProvider
import org.kalasim.createSimulation
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

class ExplorationApiTest {
    private class BranchFinished : RuntimeException()

    /** Test backend deliberately terminates a branch by throwing a test sentinel,
     * rather than exiting the test runner. No checkpoint engine is required. */
    private class EvaluatingBackend : ExplorationBackend {
        var result: JsonNode? = null
        override fun fork(id: String, count: Int, time: String): Instruction =
            Instruction(InstructionKind.EVALUATE, id, "unused", alternativeIndex = 0)
        override fun finish(id: String, index: Int, value: JsonNode, startedMillis: Long): Nothing {
            result = value
            throw BranchFinished()
        }
        override fun complete(summary: JsonNode) = error("Speculative branch must not complete as root")
    }

    @Test fun explicitVarargSuspendsAndIgnoresRootDeadline() {
        val backend = EvaluatingBackend()
        lateinit var runtime: ExplorationRuntime
        var otherEvents = 0
        createSimulation {
            runtime = enableExploration(backend)
            assertSame(backend, getOrNull<ExplorationBackend>())
            assertSame(runtime, getOrNull<ExplorationProvider>())
            object : Component() {
                override fun process() = sequence {
                    hold(2.minutes)
                    otherEvents++
                }
            }
            class Controller : Component() {
                override fun process() = sequence {
                    hold(1.minutes)
                    val start = env.now
                    explore(this@Controller, 7, 8) { alternative ->
                        hold(3.minutes)
                        assertEquals(start + 3.minutes, env.now)
                        assertEquals(1, otherEvents)
                        alternative + otherEvents
                    }
                    error("Speculative lambda must not fall through to parent")
                }
            }
            Controller()
        }
        assertFailsWith<BranchFinished> { runtime.run(2.minutes) { 0 } }
        assertEquals(8, backend.result?.asInt())
    }

    @Test fun nativeApiFailsBeforeIteratingAlternativesWithoutBackend() {
        var iterated = false
        val simulation = createSimulation {
            class Controller : Component() {
                override fun process() = sequence {
                    val candidates = Iterable { iterated = true; listOf(1).iterator() }
                    explore(candidates) { it }
                }
            }
            Controller()
        }
        assertFailsWith<ExplorationNotEnabledException> { simulation.run() }
        assertFalse(iterated)
    }

    @Test fun explicitApiFailsWithoutBackend() {
        val simulation = createSimulation {
            class Controller : Component() {
                override fun process() = sequence {
                    explore(this@Controller, 1, 2) { it }
                }
            }
            Controller()
        }
        assertFailsWith<ExplorationNotEnabledException> { simulation.run() }
    }

    @Test fun ordinarySimulationNeedsNoProvider() {
        var executed = false
        val simulation = createSimulation {
            object : Component() {
                override fun process() = sequence {
                    hold(1.minutes)
                    executed = true
                }
            }
        }
        simulation.run()
        assertTrue(executed)
    }

    @Test fun duplicateRegistrationFails() {
        createSimulation {
            enableExploration(EvaluatingBackend())
            assertFailsWith<IllegalStateException> { enableExploration(EvaluatingBackend()) }
        }
    }
}
