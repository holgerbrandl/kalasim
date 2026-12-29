package org.kalasim.explore

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

const val PROTOCOL_VERSION = 2

enum class InstructionKind { EVALUATE, RESUME }
enum class EventKind { EXPLORE, RESULT, COMPLETE }

// The supervisor never loads a model class or deserializes a model payload.
data class Instruction(
    val kind: InstructionKind,
    val explorationId: String,
    val eventFile: String,
    val alternativeIndex: Int? = null,
    val results: List<WireResult> = emptyList(),
    val version: Int = PROTOCOL_VERSION
)

data class WireResult(
    val index: Int,
    val value: JsonNode,
    val pid: Long,
    val startedMillis: Long,
    val finishedMillis: Long
)

data class WorkerEvent(
    val kind: EventKind,
    val explorationId: String? = null,
    val alternativeCount: Int? = null,
    val result: WireResult? = null,
    val summary: JsonNode? = null,
    val checkpointPid: Long? = null,
    val version: Int = PROTOCOL_VERSION,
    val simulationTime: String? = null
)

object Wire {
    // No default typing: message kinds are explicit enums, result types are
    // selected by the original, checkpointed call site, never by JSON input.
    val mapper = jacksonObjectMapper()

    fun write(path: Path, value: Any) {
        Files.createDirectories(path.parent)
        val tmp = Files.createTempFile(path.parent, ".wire-", ".tmp")
        try {
            mapper.writeValue(tmp.toFile(), value)
            try {
                Files.move(tmp, path, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, path, REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    inline fun <reified T> read(path: Path): T =
        mapper.readValue(path.toFile(), T::class.java)

    fun tree(value: Any): JsonNode = mapper.valueToTree(value)
}
