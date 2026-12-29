package org.kalasim.explore

import com.fasterxml.jackson.databind.JsonNode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

const val JOURNAL_VERSION = 1

data class JournalHeader(
    val workerMainClass: String,
    val settings: Map<String, String>,
    val version: Int = JOURNAL_VERSION,
    val protocolVersion: Int = PROTOCOL_VERSION
)

/** sourceSegment is the checkpoint producer, including for RESUME instructions. */
data class JournalSegment(
    val id: Int,
    val sourceSegment: Int?,
    val instruction: Instruction?,
    val event: WorkerEvent? = null
)

/** Single writer (supervisor thread); independent atomic records avoid rewriting a growing tree. */
class JournalWriter(private val directory: Path, header: JournalHeader) {
    init { Wire.write(directory.resolve("journal.json"), header) }

    fun record(segment: JournalSegment) {
        Wire.write(recordPath(segment.id), segment)
    }

    private fun recordPath(id: Int) = directory.resolve("segment-$id/replay.json")
}

/** Read recorded ancestry without images or executing siblings. The root alias scans segment records. */
class ReplayJournal(path: Path) {
    private val file = path.toAbsolutePath().normalize()
    private val directory = file.parent

    /** Recorded physical segments in ID order, including scheduled segments without an event. */
    fun segments(): List<JournalSegment> = Files.list(directory).use { paths ->
        paths.filter { Files.isDirectory(it) && it.fileName.toString().matches(Regex("segment-[1-9][0-9]*")) }
            .filter { Files.isRegularFile(it.resolve("replay.json")) }
            .map { readSegment(it.fileName.toString().removePrefix("segment-").toInt()) }
            .toList().sortedBy { it.id }
    }

    val header = Wire.read<JournalHeader>(file).also {
        require(it.version == JOURNAL_VERSION && it.protocolVersion == PROTOCOL_VERSION) {
            "Unsupported replay journal/protocol version"
        }
    }

    fun plan(target: ReplayTarget): ReplayPlan = plan(target.value)

    /** first = initial segment; root = entire completed committed trajectory; number = exact segment. */
    fun plan(target: String): ReplayPlan = when (target) {
        "first" -> plan(1)
        "root" -> rootPlan()
        else -> plan(target.toIntOrNull()
            ?: error("Invalid replay target '$target': use first, root or a positive segment number"))
    }

    private fun rootPlan(): ReplayPlan {
        // COMPLETE is written only by the logical root. Do not infer this from the highest ID:
        // IDs reflect scheduling order, and a partially recorded run may end in a speculative branch.
        val completed = Files.list(directory).use { paths ->
            paths.filter { Files.isDirectory(it) && it.fileName.toString().matches(Regex("segment-[1-9][0-9]*")) }
                .map { it.resolve("replay.json") }
                .filter { Files.isRegularFile(it) }
                .map { readSegment(it.parent.fileName.toString().removePrefix("segment-").toInt()) }
                .filter { it.event?.kind == EventKind.COMPLETE }
                .toList()
        }
        require(completed.size == 1) {
            "Replay target 'root' requires one recorded COMPLETE segment (found ${completed.size}); " +
                "use 'first' or a numeric segment for an incomplete run"
        }
        val plan = plan(completed.single().id)
        check(plan.segments.drop(1).all { it.instruction?.kind == InstructionKind.RESUME }) {
            "Invalid root ancestry: a committed trajectory must not enter an EVALUATE branch"
        }
        return plan
    }

    private fun readSegment(id: Int): JournalSegment {
        val record = directory.resolve("segment-$id/replay.json")
        require(Files.isRegularFile(record)) { "Missing replay record: $record; generate a new journaled run" }
        return Wire.read<JournalSegment>(record).also {
            check(it.id == id) { "Wrong segment in $record" }
        }
    }

    fun plan(target: Int): ReplayPlan {
        require(target > 0) { "Segment number must be positive" }
        val reverse = mutableListOf<JournalSegment>()
        var id = target
        while (true) {
            val segment = readSegment(id)
            reverse += segment
            val source = segment.sourceSegment ?: break
            check(source in 1 until id) { "Invalid checkpoint ancestry: $source -> $id" }
            id = source
        }
        return ReplayPlan(reverse.asReversed())
    }
}

/** Pure path cursor; deliberately independent of CRaC, the scheduler and process termination. */
class ReplayPlan(val segments: List<JournalSegment>) {
    private var cursor = 0
    val current get() = segments[cursor]
    val target get() = segments.last().id
    val atTarget get() = cursor == segments.lastIndex

    init {
        require(segments.isNotEmpty())
        check(segments.first().let { it.id == 1 && it.sourceSegment == null && it.instruction == null }) {
            "Replay must start at the initial simulation"
        }
        segments.forEach { segment ->
            check(segment.event == null || segment.event.version == PROTOCOL_VERSION)
        }
        segments.zipWithNext().forEach { (parent, child) ->
            check(child.sourceSegment == parent.id && child.id > parent.id)
            val event = checkNotNull(parent.event) { "Unvalidated checkpoint segment ${parent.id}" }
            val instruction = checkNotNull(child.instruction) { "Missing continuation for ${child.id}" }
            check(event.kind == EventKind.EXPLORE && instruction.version == PROTOCOL_VERSION &&
                event.explorationId == instruction.explorationId) { "Invalid continuation ${parent.id} -> ${child.id}" }
            val count = requireNotNull(event.alternativeCount)
            check(count > 0)
            when (instruction.kind) {
                InstructionKind.EVALUATE -> check(requireNotNull(instruction.alternativeIndex) in 0 until count && instruction.results.isEmpty())
                InstructionKind.RESUME -> check(instruction.alternativeIndex == null &&
                    instruction.results.map { it.index }.sorted() == (0 until count).toList())
            }
        }
    }

    /** null means the selected segment ends at this checkpoint boundary. */
    fun fork(id: String, count: Int, time: String): Instruction? {
        val event = current.event
        if (event != null) {
            check(event.kind == EventKind.EXPLORE && event.explorationId == id && event.alternativeCount == count &&
                (event.simulationTime == null || event.simulationTime == time)) {
                "Replay diverged in segment-${current.id}: expected $event, reached $id ($count alternatives) at $time"
            }
        } else check(atTarget) { "Missing checkpoint event in ancestor ${current.id}" }
        if (atTarget) return null
        return checkNotNull(segments[++cursor].instruction)
    }

    fun terminal(kind: EventKind, id: String? = null, index: Int? = null, value: JsonNode,
                 strictResults: Boolean = true) {
        check(atTarget) { "Replay ended in segment-${current.id} before target segment-$target" }
        val expected = current.event ?: return // a failed/incomplete target can still be investigated
        check(expected.kind == kind && expected.explorationId == id && expected.result?.index == index) {
            "Replay terminal event differs from recorded segment-$target: expected ${expected.kind}, got $kind"
        }
        val original = if (kind == EventKind.RESULT) expected.result?.value else expected.summary
        checkNotNull(original) { "Recorded terminal event has no payload" }
        // Normalize numeric node widths: an in-memory LongNode may read back as IntNode from JSON.
        val normalized = Wire.mapper.readTree(Wire.mapper.writeValueAsBytes(value))
        val expectedNormalized = Wire.mapper.readTree(Wire.mapper.writeValueAsBytes(original))
        if (normalized != expectedNormalized) {
            val message = "Replay result differs in segment-$target: expected $original, got $normalized"
            if (strictResults) error(message) else System.err.println(message)
        } else println("REPLAY result matches recorded segment-$target")
    }
}

/** Stable breakpoint location and condition for IntelliJ; replay only, never checkpointed. */
object ReplayDebug {
    @JvmStatic var isTargetSegment: Boolean = false
        private set
    @JvmStatic var currentSegment: Int = 0
        private set

    internal fun enter(segment: Int, target: Int) {
        currentSegment = segment
        isTargetSegment = segment == target
        if (isTargetSegment) onTargetReached(segment)
    }

    internal fun reset() { currentSegment = 0; isTargetSegment = false }

    @JvmStatic fun onTargetReached(segment: Int) {
        println("REPLAY TARGET segment-$segment reached") // Set an IntelliJ breakpoint here.
    }
}

class ReplayBackend(private val plan: ReplayPlan, private val strictResults: Boolean = true) : ExplorationBackend {
    override fun start() {
        println("REPLAY path: ${plan.segments.joinToString(" -> ") { "segment-${it.id}" }}")
        ReplayDebug.enter(plan.current.id, plan.target)
    }

    override fun fork(id: String, count: Int, time: String): Instruction {
        val instruction = plan.fork(id, count, time)
        if (instruction == null) {
            println("REPLAY segment-${plan.target} ends at checkpoint $id ($time); no checkpoint created")
            exitProcess(0)
        }
        ReplayDebug.enter(plan.current.id, plan.target)
        println("REPLAY ${instruction.kind} $id in segment-${plan.current.id}")
        return instruction
    }

    override fun finish(id: String, index: Int, value: JsonNode, startedMillis: Long): Nothing {
        plan.terminal(EventKind.RESULT, id, index, value, strictResults)
        println("REPLAY segment-${plan.target} RESULT: $value")
        exitProcess(0)
    }

    override fun complete(summary: JsonNode) {
        plan.terminal(EventKind.COMPLETE, value = summary, strictResults = strictResults)
        println("REPLAY segment-${plan.target} COMPLETE: $summary")
        ReplayDebug.reset()
    }
}


/** Backend and explicit model inputs for a normal, debugger-controlled JVM. */
data class ReplayRun(val backend: ReplayBackend, val settings: Map<String, String>) {
    companion object {
        fun open(workerMainClass: String, journalPath: Path, segment: Int, strictResults: Boolean = true): ReplayRun =
            open(workerMainClass, journalPath, segment.toString(), strictResults)

        fun open(workerMainClass: String, journalPath: Path, segment: String, strictResults: Boolean = true): ReplayRun {
            val journal = ReplayJournal(journalPath)
            require(journal.header.workerMainClass == workerMainClass) {
                "Journal requires ${journal.header.workerMainClass}, not $workerMainClass"
            }
            return ReplayRun(ReplayBackend(journal.plan(segment), strictResults), journal.header.settings)
        }

        fun fromSystemProperties(workerMainClass: String): ReplayRun = open(
            workerMainClass,
            Path.of(System.getProperty("kalasim.replay.journal") ?: error("Missing -Dkalasim.replay.journal")),
            System.getProperty("kalasim.replay.segment")
                ?: error("Missing -Dkalasim.replay.segment (first, root or a positive segment number)"),
            System.getProperty("kalasim.replay.strictResults", "true").toBooleanStrict()
        )
    }
}
