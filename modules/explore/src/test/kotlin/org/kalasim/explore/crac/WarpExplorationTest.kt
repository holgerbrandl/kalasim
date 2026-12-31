package org.kalasim.explore.crac

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.CleanupMode
import org.junit.jupiter.api.io.TempDir
import org.kalasim.explore.*
import org.kalasim.explore.examples.HelloExploreModel
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.*

/**
 * Explores with actual checkpoints and restored worker JVMs. Requires Linux and a Warp-capable JDK, see
 * [WarpJdk.discover]. Excluded from `test`; run it with `./gradlew :modules:explore:warpTest`.
 *
 * A missing JDK is a failure and not a skipped test, because these tests only run on request.
 */
@Tag("warp")
@EnabledOnOs(OS.LINUX)
class WarpExplorationTest {

    companion object {
        private const val ROOT_PROPERTY = "kalasim.explore.root"
        private lateinit var jdk: Path

        @JvmStatic
        @BeforeAll
        fun findWarpJdk() {
            jdk = WarpJdk.discover(null)
        }
    }

    // Images are large, so keep them only if they are needed to investigate a failure.
    @TempDir(cleanup = CleanupMode.ON_SUCCESS)
    lateinit var root: Path

    private var previousRoot: String? = null

    @BeforeTest
    fun redirectRecordings() {
        previousRoot = System.setProperty(ROOT_PROPERTY, root.toString())
    }

    @AfterTest
    fun restoreRecordings() {
        previousRoot?.let { System.setProperty(ROOT_PROPERTY, it) } ?: System.clearProperty(ROOT_PROPERTY)
    }

    private inline fun <reified T> ExplorationRun.summary(): T = Wire.read(directory.resolve("summary.json"))

    @Test
    fun `hello explore selects the fastest trip within the fuel budget`() {
        val run = HelloExploreModel.launch(jdk = jdk)

        assertEquals(ExplorationRunStatus.COMPLETE, run.status)
        val summary = Wire.mapper.readTree(run.directory.resolve("summary.json").toFile())
        assertEquals(70, summary["selected"]["speed"].asInt())
    }

    @Test
    fun `branches of repeated decisions match ordinary simulations`() {
        val seed = 7
        val cycles = 3
        val run = WarpShopModel.launch(
            modelSettings = mapOf("SEED" to "$seed", "CYCLES" to "$cycles"), jdk = jdk
        )

        assertShopMatchesReference(run.summary(), seed, cycles)
        // Per cycle: one segment up to the decision, and one per alternative. Finally, the committed end.
        assertEquals(cycles * (1 + WarpShopModel.staffing.size) + 1, run.segments.size)
        // Same recording on a standard JVM, with strict comparison of the summary.
        WarpShopModel.latestRun().replay()
    }

    @Test
    fun `nested branches are isolated independent of parallelism`() {
        for (parallelism in listOf(1, 4)) {
            val run = WarpNestedModel.launch(parallelism = parallelism, jdk = jdk)

            assertEquals(ExplorationRunStatus.COMPLETE, run.status)
            assertEquals(expectedNestedSummary, run.summary<NestedSummary>())
            assertEquals(10, run.segments.size)
        }
    }

    @Test
    fun `every recorded segment replays on a standard JVM`() {
        val run = WarpNestedModel.launch(jdk = jdk)

        for (segment in run.segments) {
            val output = replayInChildJvm(run, segment.id)
            val expected = when (assertNotNull(segment.event).kind) {
                EventKind.EXPLORE -> "REPLAY segment-${segment.id} ends at checkpoint"
                else -> "REPLAY result matches recorded segment-${segment.id}"
            }
            assertContains(output, expected)
        }
    }

    @Test
    fun `failing branch fails the run and can be replayed`() {
        val failure = assertFails { WarpFailingModel.launch(jdk = jdk) }
        assertContains(failure.message.orEmpty(), "without event")

        val run = WarpFailingModel.latestRun()
        assertEquals(ExplorationRunStatus.FAILED, run.status)
        assertFalse(Files.exists(run.directory.resolve("summary.json")))

        val failed = run.segments.single { it.instruction?.alternativeIndex == 1 }
        assertNull(failed.event)
        assertContains(replayInChildJvm(run, failed.id, expectedExit = 1), "Infeasible alternative")
    }

    /** Replay of a branch exits its JVM, and must therefore not run in the test JVM. */
    private fun replayInChildJvm(run: ExplorationRun, segment: Int, expectedExit: Int = 0): String {
        val log = root.resolve("replay-$segment.log")
        val process = ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Dkalasim.exploration.backend=replay",
            "-Dkalasim.replay.journal=${run.directory.resolve("journal.json")}",
            "-Dkalasim.replay.segment=$segment",
            "-cp", System.getProperty("java.class.path"),
            run.journal.header.workerMainClass
        ).redirectErrorStream(true).redirectOutput(log.toFile()).start()
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "Replay of segment-$segment timed out")
        } finally {
            process.destroyForcibly()
        }
        val output = Files.readString(log)
        assertEquals(expectedExit, process.exitValue(), "Replay of segment-$segment:\n$output")
        return output
    }
}

internal val expectedNestedSummary = NestedSummary(
    afterOuter = Trail(listOf("root"), 5),
    outer = listOf("a", "b").map { first ->
        OuterResult(
            afterInner = Trail(listOf("root", first), 6),
            inner = listOf("x", "y").map { second -> Trail(listOf("root", first, second), 8) }
        )
    }
)

/**
 * A branch continues the committed past with one alternative. An ordinary simulation of this plan from the start must
 * reach the identical state, including queues, services in progress and random numbers.
 */
internal fun assertShopMatchesReference(summary: ShopSummary, seed: Int, cycles: Int) = with(WarpShopModel) {
    assertEquals(cycles, summary.decisions.size)
    val committed = summary.decisions.map { it.clerks to commitment }

    summary.decisions.forEachIndexed { cycle, decision ->
        val expected = staffing.map { reference(seed, committed.take(cycle) + (it to lookAhead)) }
        assertEquals(expected, decision.alternatives, "Alternatives of decision ${cycle + 1}")
        // Otherwise the comparison could not detect mixed-up branches.
        assertEquals(staffing.size, expected.distinct().size, "Alternatives must differ")
    }
    assertEquals(reference(seed, committed), summary.final)
}
