package org.kalasim.demo.smt

import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.time.Duration

/**
 * Simulates an SMT factory, and exports the run for the Omniverse connector.
 *
 * All arguments are optional, e.g. `lines=3 duration=2h masterdata=masterdata out=out/trace`
 */
fun main(args: Array<String>) {
    val defaults = mapOf("lines" to "1", "duration" to "1h", "masterdata" to "masterdata", "out" to "out/trace")
    val options = defaults + args.associate { it.substringBefore("=") to it.substringAfter("=") }
    require(options.keys == defaults.keys) { "unknown arguments: ${options.keys - defaults.keys}" }

    val directory = Path(options.getValue("out"))
    val duration = Duration.parse(options.getValue("duration"))

    val factory = SmtFactory(MasterData.load(Path(options.getValue("masterdata"))), options.getValue("lines").toInt())
    val trace = CsvTrace(factory)

    factory.run(duration)
    trace.export(directory)

    println("Simulated ${factory.lines.size} line(s) for $duration")
    println("Completed boards: ${factory.completedBoards.values.sum()}")
    println("Exported trace to ${directory.absolute().normalize()}")
}
