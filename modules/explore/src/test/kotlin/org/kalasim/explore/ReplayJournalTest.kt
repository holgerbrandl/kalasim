package org.kalasim.explore

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplayJournalTest {
    private fun fork(id: String, count: Int, time: String) =
        WorkerEvent(EventKind.EXPLORE, id, count, simulationTime = time)
    private fun result(index: Int, value: Int) = WireResult(index, Wire.tree(value), 1, 0, 1)
    private fun evaluate(id: String, index: Int) = Instruction(InstructionKind.EVALUATE, id, "unused", index)
    private fun resume(id: String, vararg values: Int) = Instruction(InstructionKind.RESUME, id, "unused",
        results = values.mapIndexed(::result))

    @Test fun leafAndParentPaths() {
        val root = JournalSegment(1, null, null, fork("explore-1", 2, "t1"))
        val outer = JournalSegment(2, 1, evaluate("explore-1", 0), fork("explore-2", 2, "t2"))
        val leaf = JournalSegment(7, 2, evaluate("explore-2", 1),
            WorkerEvent(EventKind.RESULT, "explore-2", result = result(1, 21)))
        val plan = ReplayPlan(listOf(root, outer, leaf))
        assertEquals(0, plan.fork("explore-1", 2, "t1")!!.alternativeIndex)
        assertEquals(1, plan.fork("explore-2", 2, "t2")!!.alternativeIndex)
        assertTrue(plan.atTarget)
        plan.terminal(EventKind.RESULT, "explore-2", 1, Wire.tree(21))
        assertFails { plan.terminal(EventKind.RESULT, "explore-2", 1, Wire.tree(22)) }
        val parent = JournalSegment(9, 2, resume("explore-2", 20, 21),
            WorkerEvent(EventKind.RESULT, "explore-1", result = result(0, 41)))
        val continuation = ReplayPlan(listOf(root, outer, parent))
        continuation.fork("explore-1", 2, "t1")
        val substituted = continuation.fork("explore-2", 2, "t2")!!
        assertEquals(InstructionKind.RESUME, substituted.kind)
        assertEquals(listOf(20, 21), substituted.results.map { it.value.asInt() })
        continuation.terminal(EventKind.RESULT, "explore-1", 0, Wire.tree(41))
    }

    @Test fun rootAndLaterCycle() {
        val root = JournalSegment(1, null, null, fork("explore-1", 2, "t1"))
        assertNull(ReplayPlan(listOf(root)).fork("explore-1", 2, "t1"))
        val resumed = JournalSegment(10, 1, resume("explore-1", 41, 42), fork("explore-2", 2, "t3"))
        val target = JournalSegment(12, 10, evaluate("explore-2", 1)) // failed/incomplete segment
        val plan = ReplayPlan(listOf(root, resumed, target))
        assertEquals(InstructionKind.RESUME, plan.fork("explore-1", 2, "t1")!!.kind)
        assertEquals(1, plan.fork("explore-2", 2, "t3")!!.alternativeIndex)
        assertTrue(plan.atTarget)
        plan.terminal(EventKind.RESULT, "explore-2", 1, Wire.tree(99))
        assertFails { ReplayPlan(listOf(root, resumed)).fork("explore-1", 2, "wrong-time") }
        assertFails { ReplayPlan(listOf(root, resumed)).fork("explore-1", 3, "t1") }
        assertFails { ReplayPlan(listOf(root, resumed)).terminal(EventKind.COMPLETE, value = Wire.tree(0)) }
        assertFails { ReplayPlan(listOf(root, resumed.copy(sourceSegment = 2))) }
    }

}
