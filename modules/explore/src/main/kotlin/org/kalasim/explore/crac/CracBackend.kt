package org.kalasim.explore.crac

import com.fasterxml.jackson.databind.JsonNode
import org.crac.Core
import org.kalasim.explore.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

internal const val CHECKPOINT_EXIT = 42
internal fun linuxPid(): Long = Files.readSymbolicLink(Path.of("/proc/self")).toString().toLong()

class CracBackend(private var eventFile: Path) : ExplorationBackend {
    override fun fork(id: String, count: Int, time: String): Instruction {
        RestoreEntry.clear()
        Wire.write(eventFile, WorkerEvent(EventKind.EXPLORE, id, count,
            checkpointPid = linuxPid(), simulationTime = time))
        println("CHECKPOINT $id at $time ($count alternatives)")
        Core.checkpointRestore()
        return RestoreEntry.take().also { eventFile = Path.of(it.eventFile) }
    }

    override fun finish(id: String, index: Int, value: JsonNode, startedMillis: Long): Nothing {
        val result = WireResult(index, value, linuxPid(), startedMillis, System.currentTimeMillis())
        Wire.write(eventFile, WorkerEvent(EventKind.RESULT, id, result = result))
        exitProcess(0)
    }

    override fun complete(summary: JsonNode) {
        Wire.write(eventFile, WorkerEvent(EventKind.COMPLETE, summary = summary))
    }
}
