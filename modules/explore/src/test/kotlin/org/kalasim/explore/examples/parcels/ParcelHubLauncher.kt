package org.kalasim.explore.examples.parcels

import org.kalasim.explore.crac.*
import java.nio.file.Files
import java.nio.file.Path

/** Separate IDE/CLI entry point; reuses the parallel tree supervisor. */
object ParcelHubLauncher {
    @JvmStatic fun main(args: Array<String>) {
        require(System.getProperty("os.name").contains("Linux", ignoreCase = true))
        val home = args.getOrNull(0) ?: System.getenv("CRAC_JAVA_HOME")
            ?: error("Usage: ParcelHubLauncher <Azul CRaC JDK home> [parallelism] [runs directory]")
        val java = Path.of(home).toAbsolutePath().normalize().resolve("bin/java")
        val parallelism = args.getOrNull(1)?.toInt() ?: 4
        val base = Path.of(args.getOrNull(2)
            ?: "${System.getProperty("user.home")}/kalasim-parcel-hub-runs")
            .toAbsolutePath().normalize()
        Files.createDirectories(base)
        val runDir = Files.createTempDirectory(base, "parcel-hub-")
        println("Exploration run directory: $runDir")
        Launcher(java, System.getProperty("java.class.path"), runDir, parallelism,
            workerMainClass = "org.kalasim.explore.examples.parcels.CounterfactualParcelHubKt",
            modelSettings = mapOf("PARCEL_HUB_REPAIR_MINUTES" to
                (System.getenv("PARCEL_HUB_REPAIR_MINUTES") ?: "10"))).run()
    }
}
