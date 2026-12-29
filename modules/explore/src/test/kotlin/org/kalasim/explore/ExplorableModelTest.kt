package org.kalasim.explore

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

object ReplayLauncherProbe : ExplorableModel {
    var observed: Map<String, String?> = emptyMap()
    var fail = false

    @JvmStatic
    fun main(args: Array<String>) {
        check(args.isEmpty())
        observed = listOf("kalasim.exploration.backend", "kalasim.replay.journal",
            "kalasim.replay.segment", "kalasim.replay.strictResults")
            .associateWith { System.getProperty(it) }
        if (fail) error("probe failure")
    }
}

class ExplorableModelTest {
    private object AGVSimulation : ExplorableModel

    @Test
    fun `default identity uses kebab case and storage root has explicit precedence`() {
        assertEquals("agv-simulation", AGVSimulation.modelId)
        val home = Path.of("home")
        assertEquals(home.resolve("kalasim-explore-runs"), resolveExplorationRoot(home, emptyMap(), null))
        assertEquals(Path.of("env"), resolveExplorationRoot(home, mapOf("KALASIM_EXPLORE_ROOT" to "env"), null))
        assertEquals(Path.of("property"), resolveExplorationRoot(home, mapOf("KALASIM_EXPLORE_ROOT" to "env"), "property"))
        assertEquals(Path.of("env"), resolveExplorationRoot(home, mapOf("KALASIM_EXPLORE_ROOT" to "env"), " "))
        assertEquals(explorationRoot().resolve("agv-simulation"), AGVSimulation.runsDirectory)
    }

    @Test
    fun `history orders matching runs and includes unsuccessful recordings`() = withDirectory { base ->
        val model = object : ExplorableModel {
            override val runsDirectory = base
        }
        val worker = model::class.java.name
        assertTrue(model.explorationRuns().isEmpty())
        val old = recording(base, "run-old", worker, 1000, complete = true)
        val latest = recording(base, "run-latest", worker, 3000, complete = false)
        val pending = recording(base, "run-pending", worker, 2000, complete = false)
        Wire.write(latest.resolve("failure.json"), mapOf("message" to "worker failed"))
        recording(base, "run-other-model", "other.Worker", 4000, complete = true)
        Files.createDirectory(base.resolve("unrecorded"))

        val runs = model.explorationRuns()
        assertEquals(listOf("run-latest", "run-pending", "run-old"), runs.map { it.id })
        assertEquals(listOf(ExplorationRunStatus.FAILED, ExplorationRunStatus.INCOMPLETE,
            ExplorationRunStatus.COMPLETE), runs.map { it.status })
        assertEquals(latest, model.latestRun().directory)
        assertEquals(old, model.openRun(old).directory)
        assertEquals(pending, runs[1].directory)
        assertEquals(mapOf("seed" to "42"), runs.last().modelSettings)
        assertEquals(listOf(1), runs.last().segments.map { it.id })
        assertFailsWith<IllegalArgumentException> { model.openRun(base.resolve("run-other-model")) }
        assertFailsWith<IllegalArgumentException> { model.latestRun().journal.plan(ReplayTarget.ROOT) }
        assertEquals(1, model.latestRun().journal.plan(ReplayTarget.FIRST).target)
        assertFailsWith<IllegalArgumentException> { ReplayTarget.segment(0) }
        assertFailsWith<IllegalArgumentException> { ReplayTarget.segment(-1) }
        assertEquals(1, runs.last().journal.plan(ReplayTarget.segment(1)).target)
    }

    @Test
    fun `replay launcher invokes the worker in process and restores properties even on failure`() = withDirectory { base ->
        val run = ExplorationRun(recording(base, "probe", ReplayLauncherProbe::class.java.name,
            1000, complete = true))
        val keys = listOf("kalasim.exploration.backend", "kalasim.replay.journal",
            "kalasim.replay.segment", "kalasim.replay.strictResults")
        val before = keys.associateWith { System.getProperty(it) }
        try {
            run.replay(ReplayTarget.FIRST, strictResults = false)
            assertEquals(mapOf(
                "kalasim.exploration.backend" to "replay",
                "kalasim.replay.journal" to run.directory.resolve("journal.json").toString(),
                "kalasim.replay.segment" to "first",
                "kalasim.replay.strictResults" to "false"
            ), ReplayLauncherProbe.observed)
            assertEquals(before, keys.associateWith { System.getProperty(it) })
            ReplayLauncherProbe.fail = true
            assertEquals("probe failure", assertFailsWith<IllegalStateException> {
                run.replay()
            }.message)
            assertEquals(before, keys.associateWith { System.getProperty(it) })
            assertFalse(ReplayDebug.isTargetSegment)
        } finally {
            ReplayLauncherProbe.fail = false
        }
    }

    private fun recording(base: Path, name: String, worker: String, millis: Long, complete: Boolean): Path {
        val dir = Files.createDirectory(base.resolve(name))
        val writer = JournalWriter(dir, JournalHeader(worker, mapOf("seed" to "42")))
        writer.record(JournalSegment(1, null, null,
            if (complete) WorkerEvent(EventKind.COMPLETE, summary = Wire.tree(mapOf("ok" to true))) else null))
        Files.setLastModifiedTime(dir.resolve("journal.json"), FileTime.fromMillis(millis))
        return dir
    }

    private fun withDirectory(block: (Path) -> Unit) {
        val base = Files.createTempDirectory("explorable-model-test-")
        try { block(base) } finally { base.toFile().deleteRecursively() }
    }
}
