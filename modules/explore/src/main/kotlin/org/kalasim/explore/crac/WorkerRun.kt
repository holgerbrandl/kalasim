package org.kalasim.explore.crac

import org.kalasim.explore.*
import java.nio.file.Path

/** Convenience for models supporting both Warp execution and replay debugging.
 * Replay-only models can instead use ReplayRun directly. */
data class WorkerRun(val backend: ExplorationBackend, val settings: Map<String, String>) {
    fun setting(name: String): String = settings.getValue(name)

    companion object {
        fun open(model: ExplorableModel, args: Array<String>): WorkerRun =
            open(model::class.java.name, args)

        fun open(workerMainClass: String, args: Array<String>): WorkerRun =
            when (val mode = System.getProperty("kalasim.exploration.backend", "crac")) {
                "crac" -> {
                    require(args.size == 1) { "Expected initial event JSON path from Launcher" }
                    val event = Path.of(args.single()).toAbsolutePath().normalize()
                    val journal = ReplayJournal(event.parent.parent.resolve("journal.json"))
                    require(journal.header.workerMainClass == workerMainClass)
                    WorkerRun(CracBackend(event), journal.header.settings)
                }
                "replay" -> {
                    require(args.isEmpty()) { "Replay uses JVM properties, not event-file arguments" }
                    val replay = ReplayRun.fromSystemProperties(workerMainClass)
                    WorkerRun(replay.backend, replay.settings)
                }
                else -> error("Unknown exploration backend: $mode")
            }
    }
}
