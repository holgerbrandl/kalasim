package org.kalasim.explore

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplayTargetTest {
    private fun fork(id: String) = WorkerEvent(EventKind.EXPLORE, id, 1, simulationTime = id)
    private fun resume(id: String, value: Int) = Instruction(InstructionKind.RESUME, id, "unused",
        results = listOf(WireResult(0, Wire.tree(value), 1, 0, 1)))
    private fun evaluate(id: String) = Instruction(InstructionKind.EVALUATE, id, "unused", 0)
    private fun complete() = WorkerEvent(EventKind.COMPLETE, summary = Wire.tree(42))

    private fun withJournal(vararg records: JournalSegment, test: (ReplayJournal) -> Unit) {
        val directory = Files.createTempDirectory("kalasim-replay-target-")
        try {
            val writer = JournalWriter(directory, JournalHeader("example.ModelKt", emptyMap()))
            records.forEach(writer::record)
            test(ReplayJournal(directory.resolve("journal.json")))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test fun firstAndRootWithTwoSequentialExplorations() {
        withJournal(
            JournalSegment(1, null, null, fork("explore-1")),
            JournalSegment(2, 1, evaluate("explore-1")),
            JournalSegment(3, 1, resume("explore-1", 10), fork("explore-2")),
            JournalSegment(4, 3, evaluate("explore-2")),
            JournalSegment(5, 3, resume("explore-2", 20), complete()),
            JournalSegment(99, 3, evaluate("explore-2")) // A larger ID must not determine root.
        ) { journal ->
            val first = journal.plan("first")
            assertEquals(1, first.target)
            assertNull(first.fork("explore-1", 1, "explore-1"))
            val root = journal.plan("root")
            assertEquals(listOf(1, 3, 5), root.segments.map { it.id })
            assertEquals(10, root.fork("explore-1", 1, "explore-1")!!.results.single().value.asInt())
            assertEquals(20, root.fork("explore-2", 1, "explore-2")!!.results.single().value.asInt())
            assertTrue(root.atTarget)
            root.terminal(EventKind.COMPLETE, value = Wire.tree(42))
            assertEquals(listOf(1, 3, 4), journal.plan("4").segments.map { it.id })
            assertEquals(4, journal.plan(4).target)
            assertFails { journal.plan("bad") }
            assertFails { journal.plan("0") }
        }
    }

    @Test fun rootWithoutExploration() {
        withJournal(JournalSegment(1, null, null, complete())) { journal ->
            assertEquals(1, journal.plan("root").target)
            assertEquals(1, journal.plan("first").target)
        }
    }

    @Test fun incompleteAndInvalidRootFailRatherThanGuess() {
        val first = JournalSegment(1, null, null, fork("explore-1"))
        withJournal(first, JournalSegment(2, 1, evaluate("explore-1"))) { journal ->
            assertFails { journal.plan("root") }
            assertEquals(2, journal.plan("2").target)
        }
        withJournal(first, JournalSegment(2, 1, evaluate("explore-1"), complete())) { journal ->
            assertFails { journal.plan("root") }
        }
        withJournal(first, JournalSegment(2, 1, resume("explore-1", 10), complete()),
            JournalSegment(3, 1, resume("explore-1", 10), complete())) { journal ->
            assertFails { journal.plan("root") }
        }
    }
}
