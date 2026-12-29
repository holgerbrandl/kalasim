package org.kalasim.explore.crac

import org.kalasim.explore.*
import java.nio.file.Path

/**
 * CRaC's documented restore-with-new-main-arguments hook. It executes on the
 * checkpointing thread before checkpointRestore() returns. Do not start a
 * simulation here: only deliver the unique continuation file path.
 */
object RestoreEntry {
    private var instructionFile: String? = null

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 1) { "Expected one continuation JSON path" }
        check(instructionFile == null) { "Restore instruction already installed" }
        instructionFile = args.single()
    }

    internal fun clear() { instructionFile = null }

    internal fun take(): Instruction {
        val path = Path.of(checkNotNull(instructionFile) {
            "No restore instruction: invoke restore with org.kalasim.explore.crac.RestoreEntry <instruction.json>"
        })
        instructionFile = null
        return Wire.read<Instruction>(path).also {
            check(it.version == PROTOCOL_VERSION) { "Unsupported protocol version" }
        }
    }
}
