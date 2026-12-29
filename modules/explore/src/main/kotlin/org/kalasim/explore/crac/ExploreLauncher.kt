package org.kalasim.explore.crac

import org.kalasim.explore.explorationRoot
import org.kalasim.explore.resolveExplorationRoot
import java.nio.file.Files
import java.nio.file.Path
import kotlin.reflect.KClass

object ExploreLauncher {

    /** Command-line entry point. */
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.any { it == "--help" || it == "-h" }) {
            println(LaunchOptions.USAGE)
            return
        }

        val options = LaunchOptions.parse(args)

        launch(
            workerMainClass = options.worker,
            parallelism = options.parallelism,
            modelSettings = options.settings,
            runsDirectory = options.runsDirectory,
            prefix = options.prefix,
            jdk = options.jdk
        )
    }

    /** Typed API accepting a worker class reference. */
    fun launch(
        workerMainClass: KClass<*>,
        parallelism: Int = 4,
        modelSettings: Map<String, String> = emptyMap(),
        runsDirectory: Path = explorationRoot(),
        prefix: String = "run-",
        jdk: Path? = null,
        classpath: String = System.getProperty("java.class.path")
    ): Path = launch(
        workerMainClass = workerMainClass.java.name,
        parallelism = parallelism,
        modelSettings = modelSettings,
        runsDirectory = runsDirectory,
        prefix = prefix,
        jdk = jdk,
        classpath = classpath
    )

    /**
     * Typed API accepting a JVM main class name.
     *
     * Automatically discovers a compatible Warp JDK if none is specified.
     * Returns the completed experiment's run directory.
     */
    fun launch(
        workerMainClass: String,
        parallelism: Int = 4,
        modelSettings: Map<String, String> = emptyMap(),
        runsDirectory: Path = explorationRoot(),
        prefix: String = "run-",
        jdk: Path? = null,
        classpath: String = System.getProperty("java.class.path")
    ): Path {
        require(workerMainClass.isNotBlank()) {
            "Worker main class must not be blank"
        }

        require(parallelism > 0) {
            "Parallelism must be positive"
        }

        require(classpath.isNotBlank()) {
            "Classpath must not be blank"
        }

        require(prefix.matches(Regex("[A-Za-z0-9._-]{3,}"))) {
            "Invalid run directory prefix: $prefix"
        }

        require(
            System.getProperty("os.name")
                .contains("Linux", ignoreCase = true)
        ) {
            "Warp exploration requires Linux or WSL2"
        }

        val java = WarpJdk.discover(jdk?.toString())

        val base = runsDirectory.toAbsolutePath().normalize()
        Files.createDirectories(base)

        val runDir = Files.createTempDirectory(base, prefix)

        println("Warp worker JDK: $java")
        println("Exploration run directory: $runDir")

        Launcher(
            java,
            classpath,
            runDir,
            parallelism,
            workerMainClass = workerMainClass,
            modelSettings = modelSettings.toMap()
        ).run()

        return runDir
    }

    private fun defaultRunsDirectory(
        userHome: Path = Path.of(System.getProperty("user.home"))
    ): Path = userHome.resolve("kalasim-explore-runs")

    /** CLI-specific configuration and parsing. */
    internal data class LaunchOptions(
        val worker: String,
        val jdk: Path?,
        val parallelism: Int,
        val runsDirectory: Path,
        val prefix: String,
        val settings: Map<String, String>
    ) {
        companion object {

            val USAGE = """
                Usage: ExploreLauncher --worker <WorkerKt> [options]

                  --jdk <JDK home or bin/java>
                  --parallelism <n>
                  --runs-dir <directory>
                  --prefix <name>
                  --setting NAME=VALUE
                  --env-setting NAME=DEFAULT
                  --help
            """.trimIndent()

            fun parse(
                args: Array<String>,
                environment: Map<String, String> = System.getenv(),
                userHome: Path = Path.of(System.getProperty("user.home")),
                rootOverride: String? = System.getProperty("kalasim.explore.root")
            ): LaunchOptions {
                var worker: String? = null
                var jdk: Path? = null
                var parallelism = 4
                var runsDirectory = resolveExplorationRoot(userHome, environment, rootOverride)
                var prefix = "run-"

                val explicitSettings = mutableMapOf<String, String>()
                val environmentSettings = mutableMapOf<String, String>()

                require(args.size % 2 == 0) {
                    "Every option requires a value.\n$USAGE"
                }

                for ((option, value) in args.toList().chunked(2)) {
                    when (option) {
                        "--worker" -> worker = value

                        "--jdk" -> jdk = Path.of(value)

                        "--parallelism" -> {
                            parallelism = value.toInt()
                            require(parallelism > 0) {
                                "Parallelism must be positive"
                            }
                        }

                        "--runs-dir" -> runsDirectory = Path.of(value)

                        "--prefix" -> prefix = value

                        "--setting", "--env-setting" -> {
                            val separator = value.indexOf('=')

                            require(separator > 0) {
                                "$option requires NAME=VALUE"
                            }

                            val key = value.substring(0, separator)
                            val setting = value.substring(separator + 1)

                            require(key.none { it.isWhitespace() }) {
                                "Invalid setting name: $key"
                            }

                            if (option == "--setting") {
                                explicitSettings[key] = setting
                            } else {
                                environmentSettings[key] =
                                    environment[key] ?: setting
                            }
                        }

                        else -> error(
                            "Unknown option '$option'.\n$USAGE"
                        )
                    }
                }

                require(!worker.isNullOrBlank() &&
                        worker.none { it.isWhitespace() }) {
                    "Missing or invalid --worker.\n$USAGE"
                }

                return LaunchOptions(
                    worker = worker,
                    jdk = jdk,
                    parallelism = parallelism,
                    runsDirectory = runsDirectory,
                    prefix = prefix,
                    settings = environmentSettings + explicitSettings
                )
            }
        }
    }
}