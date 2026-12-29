package org.kalasim.explore

import org.kalasim.explore.crac.ExploreLauncher
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/** Shared storage root; the JVM property takes precedence over the environment variable. */
fun explorationRoot(): Path = resolveExplorationRoot(
    Path.of(System.getProperty("user.home")),
    System.getenv(),
    System.getProperty("kalasim.explore.root")
).toAbsolutePath().normalize()

internal fun resolveExplorationRoot(
    userHome: Path,
    environment: Map<String, String>,
    property: String?
): Path = (property?.takeIf { it.isNotBlank() }
    ?: environment["KALASIM_EXPLORE_ROOT"]?.takeIf { it.isNotBlank() })
    ?.let { Path.of(it) } ?: userHome.resolve("kalasim-explore-runs")

private fun String.toKebabCase(): String =
    replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1-$2")
        .replace(Regex("([a-z0-9])([A-Z])"), "$1-$2")
        .replace(Regex("[^A-Za-z0-9]+"), "-")
        .trim('-')
        .lowercase(Locale.ROOT)

/** A worker object with a public static main(Array<String>) and model-scoped recordings. */
interface ExplorableModel {
    val modelId: String get() = this::class.java.simpleName.toKebabCase()

    val runsDirectory: Path
        get() {
            require(modelId.matches(Regex("[a-z0-9]+(-[a-z0-9]+)*"))) {
                "Invalid exploration model ID: $modelId (use kebab-case)"
            }
            return explorationRoot().resolve(modelId)
        }
}

/** Launch an experiment. Settings are optional and belong to this run, not the model. */
fun ExplorableModel.launch(
    parallelism: Int = 4,
    modelSettings: Map<String, String> = emptyMap(),
    jdk: Path? = null,
    classpath: String = System.getProperty("java.class.path")
): ExplorationRun = ExplorationRun(ExploreLauncher.launch(
    workerMainClass = this::class,
    parallelism = parallelism,
    modelSettings = modelSettings,
    runsDirectory = runsDirectory,
    jdk = jdk,
    classpath = classpath
))

/** Open an explicit recording and validate that it belongs to this worker. */
fun ExplorableModel.openRun(directory: Path): ExplorationRun = ExplorationRun(directory).also {
    require(it.journal.header.workerMainClass == this::class.java.name) {
        "Run ${it.directory} belongs to ${it.journal.header.workerMainClass}, not ${this::class.java.name}"
    }
}

/** Recorded runs, newest first. Incomplete and failed runs are not excluded. */
fun ExplorableModel.explorationRuns(): List<ExplorationRun> {
    val base = runsDirectory.toAbsolutePath().normalize()
    if (!Files.exists(base)) return emptyList()
    require(Files.isDirectory(base)) { "Not an exploration runs directory: $base" }
    val worker = this::class.java.name
    return Files.list(base).use { paths ->
        paths.iterator().asSequence()
            .filter { Files.isDirectory(it) && Files.isRegularFile(it.resolve("journal.json")) }
            .map { directory ->
                // Do not silently hide unreadable or incompatible recordings.
                try {
                    ExplorationRun(directory)
                } catch (e: Exception) {
                    throw IllegalStateException("Cannot read exploration journal in $directory", e)
                }
            }
            .filter { it.journal.header.workerMainClass == worker }
            .sortedWith(compareByDescending<ExplorationRun> { it.recordedAt }.thenByDescending { it.id })
            .toList()
    }
}

/** Most recent matching journal, even when it did not complete successfully. */
fun ExplorableModel.latestRun(): ExplorationRun = explorationRuns().firstOrNull()
    ?: error("No recorded exploration for ${this::class.java.name} in $runsDirectory")

/** INCOMPLETE also covers active runs and runs interrupted before a failure could be recorded. */
enum class ExplorationRunStatus { COMPLETE, FAILED, INCOMPLETE }

/** A persisted experiment. Replay requires trusted recordings and compatible model code. */
class ExplorationRun(directory: Path) {
    val directory: Path = directory.toAbsolutePath().normalize()
    val journal = ReplayJournal(this.directory.resolve("journal.json"))
    val id: String get() = directory.fileName.toString()
    // The header is written once at the start; its mtime also works for older journals.
    val recordedAt: Instant = Files.getLastModifiedTime(this.directory.resolve("journal.json"))
        .toInstant().toKotlinInstant()
    val modelSettings: Map<String, String> get() = journal.header.settings
    val segments: List<JournalSegment> get() = journal.segments()
    val status: ExplorationRunStatus
        get() = when {
            Files.isRegularFile(directory.resolve("failure.json")) -> ExplorationRunStatus.FAILED
            segments.any { it.event?.kind == EventKind.COMPLETE } -> ExplorationRunStatus.COMPLETE
            else -> ExplorationRunStatus.INCOMPLETE
        }

    /** Debug in the current JVM; branch replay may terminate this JVM. */
    fun replay(target: ReplayTarget = ReplayTarget.ROOT, strictResults: Boolean = true) =
        ReplayLauncher.launch(this, target, strictResults)
}
