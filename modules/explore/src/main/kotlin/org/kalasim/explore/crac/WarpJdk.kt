package org.kalasim.explore.crac

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Discovery checks actual engine capabilities, not vendor names or directory naming conventions. */
internal object WarpJdk {
    fun discover(explicit: String?): Path {
        require(System.getProperty("os.name").contains("Linux", ignoreCase = true)) { "Warp requires Linux" }
        val environment = System.getenv()
        val home = Path.of(System.getProperty("user.home"))
        val configured = explicit ?: environment["CRAC_JAVA_HOME"]?.takeIf { it.isNotBlank() }
        val candidates = if (configured != null) emptyList() else buildList {
            add(Path.of(System.getProperty("java.home")))
            environment["JAVA_HOME"]?.takeIf { it.isNotBlank() }?.let { add(Path.of(it)) }
            environment["PATH"].orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
                .forEach { add(Path.of(it).resolve("java")) }
            val roots = listOf(Path.of("/opt/jdks"), Path.of("/usr/lib/jvm"), home.resolve(".jdks"), home.resolve("jdks"),
                home.resolve(".sdkman/candidates/java"), home.resolve(".gradle/jdks"), Path.of("/opt/azul"),
                Path.of("/opt/java"), Path.of("/opt"))
            for (root in roots) {
                add(root)
                for (child in children(root)) {
                    add(child)
                    // Gradle and vendor installations sometimes have an extra directory level.
                    if (root != Path.of("/opt") && !Files.isRegularFile(child.resolve("bin/java"))) addAll(children(child))
                }
            }
        }
        return select(configured, candidates, ::probe)
    }

    private fun children(root: Path): List<Path> = if (!Files.isDirectory(root)) emptyList() else
        runCatching { Files.list(root).use { it.filter { path -> Files.isDirectory(path) }.sorted().toList() } }
            .getOrDefault(emptyList())

    private fun executable(path: Path): Path {
        val normalized = path.toAbsolutePath().normalize()
        val java = if (normalized.fileName?.toString() == "java") normalized else normalized.resolve("bin/java")
        return runCatching { java.toRealPath() }.getOrDefault(java)
    }

    /** A probe returns null for a suitable JDK, or a diagnostic explaining why not. */
    internal fun select(configured: String?, candidates: List<Path>, probe: (Path) -> String?): Path {
        if (configured != null) {
            val java = executable(Path.of(configured))
            val problem = probe(java)
            require(problem == null) { "Configured Warp JDK $java is unusable: $problem. Check --jdk / CRAC_JAVA_HOME." }
            return java
        }
        val rejected = mutableListOf<String>()
        for (java in candidates.map(::executable).distinct()) {
            if (!Files.isExecutable(java) || !Files.isRegularFile(java)) continue
            val problem = probe(java)
            if (problem == null) return java
            rejected += "$java: $problem"
        }
        error("No Warp-capable Java 25+ JDK found. Install an Azul Linux CRaC JDK, then set --jdk or CRAC_JAVA_HOME." +
            if (rejected.isEmpty()) "" else "\nRejected candidates:\n${rejected.joinToString("\n")}")
    }

    private data class ProbeResult(val exit: Int, val text: String)

    private fun command(java: Path, vararg args: String): ProbeResult {
        val output = Files.createTempFile("kalasim-warp-probe-", ".log")
        try {
            val builder = ProcessBuilder(listOf(java.toString()) + args).redirectErrorStream(true)
                .redirectOutput(output.toFile())
            // Inspect the selected JVM itself, without unrelated IDE or environment-injected agents.
            listOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS").forEach { builder.environment().remove(it) }
            val process = builder.start()
            try {
                check(process.waitFor(10, TimeUnit.SECONDS)) { "JDK probe timed out" }
                return ProbeResult(process.exitValue(), Files.readString(output))
            } finally {
                if (process.isAlive) {
                    process.descendants().use { descendants -> descendants.forEach { it.destroyForcibly() } }
                    process.destroyForcibly()
                    process.waitFor(5, TimeUnit.SECONDS)
                }
            }
        } finally {
            Files.deleteIfExists(output)
        }
    }

    internal fun probe(java: Path): String? {
        if (!Files.isExecutable(java) || !Files.isRegularFile(java)) return "not an executable java binary"
        return try {
            val version = command(java, "-version")
            val major = Regex("(?:openjdk|java) version \\\"(\\d+)").find(version.text)?.groupValues?.get(1)?.toIntOrNull()
            if (version.exit != 0 || major == null || major < 25) return "requires Java 25 or newer"
            val help = command(java, "-XX:CRaCEngine=warp", "-XX:CRaCEngineOptions=help")
            // Some engine help commands exit with a nonzero status; require the full relevant option list.
            if (!help.text.contains("Warp", ignoreCase = true) ||
                listOf("keep_running", "checkpoint_exit_code", "direct_map").any { !help.text.contains(it) }) {
                "Warp engine or required engine options unavailable"
            } else null
        } catch (e: Exception) {
            if (e is InterruptedException) {
                Thread.currentThread().interrupt()
                throw e
            }
            e.message ?: e.javaClass.simpleName
        }
    }
}
