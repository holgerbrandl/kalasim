package org.kalasim.explore.crac

import org.kalasim.explore.*

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TreeSupervisorTest {
    private fun fork(id: String, count: Int, time: String) =
        WorkerEvent(EventKind.EXPLORE, id, count, simulationTime = time)
    private fun result(index: Int, value: Int) = WireResult(index, Wire.tree(value), 1, 0, 1)
    private fun evaluate(id: String, index: Int) = Instruction(InstructionKind.EVALUATE, id, "unused", index)
    private fun resume(id: String, vararg values: Int) = Instruction(InstructionKind.RESUME, id, "unused",
        results = values.mapIndexed(::result))

    @Test fun journalFromParallelSupervisor() {
        val dir = Files.createTempDirectory("replay-journal-test-")
        try {
            val header = JournalHeader("demo.ProductionDemoKt", mapOf("PRODUCTION_SCALE" to "3"))
            val writer = JournalWriter(dir, header)
            val summary = TreeSupervisor(dir, 2, journal = writer) { segment ->
                val i = segment.instruction
                when {
                    i == null -> SegmentOutcome(fork("explore-1", 2, "t1"), segment.directory)
                    i.kind == InstructionKind.EVALUATE && i.explorationId == "explore-1" ->
                        SegmentOutcome(fork("explore-2", 2, "t2"), segment.directory)
                    i.kind == InstructionKind.EVALUATE -> {
                        val outer = (segment.target as Target.Child).frame.parent as Target.Child
                        val index = requireNotNull(i.alternativeIndex)
                        SegmentOutcome(WorkerEvent(EventKind.RESULT, "explore-2", result = result(index, outer.index * 10 + index)))
                    }
                    i.explorationId == "explore-2" -> {
                        val outer = segment.target as Target.Child
                        SegmentOutcome(WorkerEvent(EventKind.RESULT, "explore-1",
                            result = result(outer.index, i.results.sumOf { it.value.asInt() })))
                    }
                    else -> SegmentOutcome(WorkerEvent(EventKind.COMPLETE, summary = Wire.tree(i.results.sumOf { it.value.asInt() })))
                }
            }.run()
            assertEquals(22, summary.asInt())
            val journal = ReplayJournal(dir.resolve("journal.json"))
            assertEquals(header, journal.header)
            for (id in 1..10) {
                val plan = journal.plan(id)
                while (!plan.atTarget) {
                    val e = plan.current.event!!
                    plan.fork(e.explorationId!!, e.alternativeCount!!, e.simulationTime!!)
                }
                val e = plan.current.event!!
                when (e.kind) {
                    EventKind.EXPLORE -> assertNull(plan.fork(e.explorationId!!, e.alternativeCount!!, e.simulationTime!!))
                    EventKind.RESULT -> requireNotNull(e.result).let { plan.terminal(e.kind, e.explorationId, it.index, it.value) }
                    EventKind.COMPLETE -> {
                        assertEquals(listOf(1, id), plan.segments.map { it.id })
                        assertEquals(listOf(1, 21), plan.current.instruction!!.results.map { it.value.asInt() })
                        plan.terminal(e.kind, value = e.summary!!)
                    }
                }
            }
        } finally { dir.toFile().deleteRecursively() }
    }
}
