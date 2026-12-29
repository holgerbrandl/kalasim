package org.kalasim.explore.crac

import org.kalasim.explore.*

import com.fasterxml.jackson.databind.JsonNode
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import java.util.concurrent.atomic.AtomicInteger

/** A target is the logical continuation that must eventually produce a result. */
internal sealed interface Target {
    data object Root : Target
    data class Child(val frame: Frame, val index: Int) : Target
}

internal class Frame(
    val id: String,
    val image: Path,
    val directory: Path,
    val parent: Target,
    val depth: Int,
    val count: Int
) {
    val results = mutableMapOf<Int, WireResult>()
}

internal data class Segment(
    val directory: Path,
    val target: Target,
    val depth: Int,
    val image: Path? = null,
    val instruction: Instruction? = null,
    val sourceSegment: Int? = null
) {
    val id: Int get() = directory.fileName.toString().removePrefix("segment-").toInt()
    val eventFile: Path get() = directory.resolve("event.json")
}

internal data class SegmentOutcome(val event: WorkerEvent, val image: Path? = null)

/**
 * Event-driven tree supervisor. Pool threads run one process segment only.
 * A checkpoint releases its slot before any children are scheduled. No pool
 * thread waits for children, so even parallelism=1 supports arbitrary nesting.
 */
internal class TreeSupervisor(
    private val runDir: Path,
    private val parallelism: Int,
    private val maxDepth: Int = 8,
    private val maxSegments: Int = 1000,
    private val journal: JournalWriter? = null,
    private val execute: (Segment) -> SegmentOutcome
) {
    init { require(parallelism > 0 && maxDepth > 0 && maxSegments > 0) }

    fun run(): JsonNode {
        val pool = Executors.newFixedThreadPool(parallelism)
        val completions = ExecutorCompletionService<Pair<Segment, SegmentOutcome>>(pool)
        var submitted = 0
        var outstanding = 0

        fun schedule(target: Target, depth: Int, image: Path? = null,
                     sourceSegment: Int? = null, instruction: ((Path) -> Instruction)? = null) {
            check(submitted < maxSegments) { "Exceeded $maxSegments process segments" }
            val dir = Files.createDirectory(runDir.resolve("segment-${++submitted}"))
            val segment = Segment(dir, target, depth, image, instruction?.invoke(dir.resolve("event.json")), sourceSegment)
            journal?.record(JournalSegment(segment.id, segment.sourceSegment, segment.instruction))
            completions.submit { segment to execute(segment) }
            outstanding++
        }

        try {
            schedule(Target.Root, 0)
            while (outstanding > 0) {
                val (segment, outcome) = completions.take().get()
                outstanding--
                val event = outcome.event
                check(event.version == PROTOCOL_VERSION)
                journal?.record(JournalSegment(segment.id, segment.sourceSegment, segment.instruction, outcome.event))
                when (event.kind) {
                    EventKind.EXPLORE -> {
                        check(segment.depth < maxDepth) { "Exploration nesting exceeds $maxDepth" }
                        val id = requireNotNull(event.explorationId)
                        require(id.matches(Regex("explore-[0-9]+")))
                        val count = requireNotNull(event.alternativeCount)
                        require(count > 0)
                        // Each frame is scoped to a unique segment directory. Local
                        // exploration IDs may repeat in sibling restored JVMs.
                        val frame = Frame(id, requireNotNull(outcome.image), segment.directory,
                            segment.target, segment.depth, count)
                        println("EXPLORE ${frame.directory.fileName}/$id depth=${frame.depth} alternatives=$count")
                        repeat(count) { index ->
                            schedule(Target.Child(frame, index), segment.depth + 1, frame.image, segment.id) { path ->
                                Instruction(InstructionKind.EVALUATE, id, path.toString(), index)
                            }
                        }
                    }
                    EventKind.RESULT -> {
                        val child = segment.target as? Target.Child ?: error("Root returned branch result")
                        val frame = child.frame
                        val result = requireNotNull(event.result)
                        check(event.explorationId == frame.id && result.index == child.index)
                        check(frame.results.put(child.index, result) == null) { "Duplicate branch result" }
                        if (frame.results.size == frame.count) {
                            val ordered = (0 until frame.count).map { frame.results.getValue(it) }
                            Wire.write(frame.directory.resolve("results.json"), ordered)
                            // Resume the suspended logical parent, which may itself
                            // be a speculative branch with an outer result target.
                            schedule(frame.parent, frame.depth, frame.image, frame.directory.fileName.toString().removePrefix("segment-").toInt()) { path ->
                                Instruction(InstructionKind.RESUME, frame.id, path.toString(), results = ordered)
                            }
                        }
                    }
                    EventKind.COMPLETE -> {
                        check(segment.target == Target.Root && outstanding == 0) { "Unexpected root completion" }
                        return requireNotNull(event.summary)
                    }
                }
            }
            error("Supervisor exhausted work without root completion")
        } finally {
            pool.shutdownNow()
            pool.awaitTermination(10, TimeUnit.SECONDS)
        }
    }
}

/** Controller runs on an ordinary JDK; workers run on the CRaC JDK. */
class Launcher(
    private val java: Path = WarpJdk.discover(null),
    private val classpath: String,
    private val runDir: Path,
    private val parallelism: Int,
    private val timeoutSeconds: Long = 300,
    private val workerMainClass: String,
    private val workerJvmArgs: List<String> = listOf("-Xmx512m", "-XX:ActiveProcessorCount=2"),
    private val modelSettings: Map<String, String> = emptyMap(),
    private val maxDepth: Int = 8,
    private val maxSegments: Int = 1000
) {
    private val images = runDir.resolve("images")
    // PID identifies the checkpointing worker; UUID prevents image overwrite.
    private val checkpointTemplate = images.resolve("image_%p_%u")
    private val engine = "-XX:CRaCEngine=warp"
    private val checkpointOptions = "-XX:CRaCEngineOptions=keep_running=false,checkpoint_exit_code=$CHECKPOINT_EXIT"
    private val restoreOptions = "-XX:CRaCEngineOptions=direct_map=false"
    private val active = AtomicInteger()
    private val peak = AtomicInteger()

    init {
        require(parallelism > 0 && timeoutSeconds > 0)
        require(Files.isExecutable(java)) { "Invalid worker JDK: $java" }
        require(runDir.isAbsolute)
        require(System.getProperty("os.name").contains("Linux", ignoreCase = true)) { "Warp workers require Linux" }
        require(workerMainClass.isNotBlank())
        require(!Files.exists(runDir.resolve("journal.json"))) { "Use a fresh run directory: $runDir" }
        Files.createDirectories(images)
    }

    fun run(): JsonNode {
        val journal = JournalWriter(runDir, JournalHeader(workerMainClass, modelSettings))
        try {
            val summary = TreeSupervisor(runDir, parallelism, maxDepth, maxSegments, journal = journal, execute = ::executeSegment).run()
            Wire.write(runDir.resolve("summary.json"), summary)
            println("COMPLETE: $summary")
            println("Peak concurrent process segments: ${peak.get()}")
            println("Artifacts: $runDir")
            println("Replay journal: ${runDir.resolve("journal.json")}")
            return summary
        } catch (e: Exception) {
            // The journal remains replayable even if a worker never emitted an event.
            try {
                Wire.write(runDir.resolve("failure.json"), mapOf(
                    "type" to e.javaClass.name, "message" to e.message,
                    "recordedAt" to Clock.System.now().toString()
                ))
            } catch (recordingFailure: Exception) {
                e.addSuppressed(recordingFailure)
            }
            throw e
        }
    }

    private fun executeSegment(segment: Segment): SegmentOutcome {
        val before = imageDirectories()
        val instruction = segment.instruction
        val command = if (instruction == null) {
            listOf(java.toString(), engine, checkpointOptions) + workerJvmArgs + listOf(
                "-XX:CRaCCheckpointTo=$checkpointTemplate", "-cp", classpath,
                workerMainClass, segment.eventFile.toString()
            )
        } else {
            val file = segment.directory.resolve("instruction.json")
            Wire.write(file, instruction)
            listOf(java.toString(), engine, restoreOptions,
                "-XX:CRaCRestoreFrom=${requireNotNull(segment.image)}", RestoreEntry::class.java.name, file.toString())
        }
        println("Executing ${segment.directory.fileName}: ${command.joinToString(" ")}")
        val exit = execute(command)
        check(Files.isRegularFile(segment.eventFile)) { "Worker exit $exit without event: ${segment.eventFile}" }
        val event = Wire.read<WorkerEvent>(segment.eventFile)
        check(event.version == PROTOCOL_VERSION)
        if (event.kind != EventKind.EXPLORE) {
            check(exit == 0) { "Worker failed: exit $exit (${segment.directory})" }
            return SegmentOutcome(event)
        }
        check(exit == CHECKPOINT_EXIT || exit == 137) { "Checkpoint failed: exit $exit" }
        val image = selectImage(before, imageDirectories(), requireNotNull(event.checkpointPid))
        check(Files.walk(image).use { it.anyMatch { p -> Files.isRegularFile(p) } }) { "Empty image: $image" }
        return SegmentOutcome(event, image)
    }

    private fun execute(command: List<String>): Int {
        val process = ProcessBuilder(command).directory(runDir.toFile()).inheritIO().start()
        val count = active.incrementAndGet()
        peak.accumulateAndGet(count, ::maxOf)
        try {
            check(process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) { "Worker timed out after ${timeoutSeconds}s" }
            return process.exitValue()
        } finally {
            if (process.isAlive) {
                process.descendants().use { descendants -> descendants.forEach { it.destroyForcibly() } }
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
            }
            active.decrementAndGet()
        }
    }

    private fun imageDirectories(): Set<Path> = Files.list(images).use { stream ->
        stream.filter { Files.isDirectory(it) && it.fileName.toString().startsWith("image_") }.toList().toSet()
    }
}

/** Ignore concurrent checkpoints by other workers; reject ambiguous matches. */
internal fun selectImage(before: Set<Path>, after: Set<Path>, pid: Long): Path =
    (after - before).filter { it.fileName.toString().startsWith("image_${pid}_") }.singleOrNull()
        ?: error("Expected one new image for checkpoint PID $pid; verify Warp %p/%u support")
