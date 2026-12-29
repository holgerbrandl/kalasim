package org.kalasim.explore

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier

/** Typed selector; strings remain only at the CLI/system-property boundary. */
@JvmInline
value class ReplayTarget private constructor(internal val value: String) {
    companion object {
        val ROOT = ReplayTarget("root")
        val FIRST = ReplayTarget("first")

        fun segment(id: Int): ReplayTarget {
            require(id > 0) { "Segment number must be positive" }
            return ReplayTarget(id.toString())
        }
    }

    override fun toString(): String = value
}

/** Convenience entry point for replay from a normal IDE Application configuration. */
object ReplayLauncher {
    /**
     * Invoke the recorded worker's static main in this JVM, not a child process.
     * Only use trusted journals. Replay may call exitProcess at a segment boundary;
     * use a dedicated JVM, not an application server or a test runner.
     */
    @Synchronized
    fun launch(run: ExplorationRun, target: ReplayTarget = ReplayTarget.ROOT, strictResults: Boolean = true) {
        // Fail before invoking user code if the target or its ancestry is invalid.
        run.journal.plan(target)
        val worker = Class.forName(run.journal.header.workerMainClass, false,
            Thread.currentThread().contextClassLoader ?: ReplayLauncher::class.java.classLoader)
        val main = worker.getMethod("main", Array<String>::class.java)
        require(Modifier.isStatic(main.modifiers) && main.returnType == Void.TYPE) {
            "Worker ${worker.name} must declare a public static void main(String[])"
        }

        val properties = mapOf(
            "kalasim.exploration.backend" to "replay",
            "kalasim.replay.journal" to run.directory.resolve("journal.json").toString(),
            "kalasim.replay.segment" to target.value,
            "kalasim.replay.strictResults" to strictResults.toString()
        )
        val previous = properties.keys.associateWith { System.getProperty(it) }
        println("Replaying ${run.directory} (target $target)")
        try {
            properties.forEach { (key, value) -> System.setProperty(key, value) }
            try {
                main.invoke(null, emptyArray<String>() as Any)
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        } finally {
            // Runs that exit the process never return here. Root replay normally does.
            previous.forEach { (key, value) ->
                if (value == null) System.clearProperty(key) else System.setProperty(key, value)
            }
            ReplayDebug.reset()
        }
    }
}
