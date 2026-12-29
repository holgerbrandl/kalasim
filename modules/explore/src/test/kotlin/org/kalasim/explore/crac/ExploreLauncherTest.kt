package org.kalasim.explore.crac

import org.kalasim.explore.crac.ExploreLauncher.LaunchOptions
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ExploreLauncherTest {

    @Test
    fun parseGenericWorkerAndRecordSettings() {
        val options = LaunchOptions.parse(
            args = arrayOf(
                "--worker", "example.ModelKt",
                "--parallelism", "2",
                "--setting", "SEED=123",
                "--setting", "EXTRA=a=b",
                "--env-setting", "SEED=42",
                "--env-setting", "HORIZON=30",
                "--env-setting", "CYCLES=2"
            ),
            environment = mapOf(
                "SEED" to "9",
                "HORIZON" to "60"
            ),
            userHome = Path.of("home"),
            rootOverride = null
        )

        assertEquals("example.ModelKt", options.worker)
        assertEquals(2, options.parallelism)
        assertEquals(
            Path.of("home/kalasim-explore-runs"),
            options.runsDirectory
        )
        assertEquals("run-", options.prefix)
        assertNull(options.jdk)

        assertEquals(
            mapOf(
                "SEED" to "123",
                "EXTRA" to "a=b",
                "HORIZON" to "60",
                "CYCLES" to "2"
            ),
            options.settings
        )
    }

    @Test
    fun parseExplicitLauncherConfiguration() {
        val options = LaunchOptions.parse(
            args = arrayOf(
                "--worker", "example.Worker",
                "--jdk", "/opt/jdks/azul-crac",
                "--runs-dir", "/tmp/exploration",
                "--prefix", "experiment-",
                "--parallelism", "8"
            ),
            environment = emptyMap()
        )

        assertEquals("example.Worker", options.worker)
        assertEquals(Path.of("/opt/jdks/azul-crac"), options.jdk)
        assertEquals(Path.of("/tmp/exploration"), options.runsDirectory)
        assertEquals("experiment-", options.prefix)
        assertEquals(8, options.parallelism)
    }

    @Test
    fun rejectInvalidLauncherArguments() {
        val invalidArguments = listOf(
            arrayOf("--worker", "X", "--parallelism", "0"),
            arrayOf("--worker", "X", "--parallelism", "-1"),
            arrayOf("--setting", "key=value"),
            arrayOf("--worker", "X", "--setting", "bad"),
            arrayOf("--worker"),
            arrayOf("--worker", "X", "--unknown", "value")
        )

        invalidArguments.forEach { args ->
            assertFails(
                "Expected rejection of ${args.joinToString(" ")}"
            ) {
                LaunchOptions.parse(args, emptyMap())
            }
        }
    }

    @Test
    fun discoverByProbeAndDoNotSilentlyFallBackFromExplicitJdk() {
        if (!isLinux()) return

        withTempDirectory("kalasim-jdk-select-") { dir ->
            val bad = createExecutable(dir.resolve("regular/bin/java"))
            val good = createExecutable(dir.resolve("warp/bin/java"))

            val candidates = listOf(
                bad.parent.parent,
                good.parent.parent
            )

            val probe: (Path) -> String? = {
                if (it == good.toRealPath()) null else "not Warp"
            }

            assertEquals(
                good.toRealPath(),
                WarpJdk.select(null, candidates, probe)
            )

            assertEquals(
                good.toRealPath(),
                WarpJdk.select(good.toString(), candidates, probe)
            )

            assertFails {
                WarpJdk.select(
                    bad.parent.parent.toString(),
                    candidates,
                    probe
                )
            }

            assertFails {
                WarpJdk.select(null, listOf(bad), probe)
            }
        }
    }

    @Test
    fun probeChecksVersionAndRequiredWarpOptions() {
        if (!isLinux()) return

        withTempDirectory("kalasim-warp-probe-") { dir ->
            val warpOptions =
                "Warp keep_running checkpoint_exit_code direct_map"

            val good = fakeJava(dir, "good", 25, warpOptions)
            val old = fakeJava(dir, "old", 21, warpOptions)
            val regular = fakeJava(
                dir,
                "regular",
                25,
                "Unrecognized VM option CRaCEngine"
            )

            assertNull(WarpJdk.probe(good))

            assertEquals(
                "requires Java 25 or newer",
                WarpJdk.probe(old)
            )

            assertEquals(
                "Warp engine or required engine options unavailable",
                WarpJdk.probe(regular)
            )
        }
    }

    private fun fakeJava(
        directory: Path,
        name: String,
        version: Int,
        options: String
    ): Path {
        val file = directory.resolve(name)

        Files.writeString(
            file,
            """
            #!/bin/sh
            if [ "${'$'}1" = "-version" ]; then
                echo 'openjdk version "$version.0.1"' >&2
            else
                echo '$options'
            fi
            """.trimIndent() + "\n"
        )

        check(file.toFile().setExecutable(true))
        return file
    }

    private fun createExecutable(path: Path): Path {
        Files.createDirectories(path.parent)
        Files.createFile(path)
        check(path.toFile().setExecutable(true))
        return path
    }

    private fun withTempDirectory(
        prefix: String,
        block: (Path) -> Unit
    ) {
        val directory = Files.createTempDirectory(prefix)

        try {
            block(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun isLinux(): Boolean =
        System.getProperty("os.name")
            .contains("Linux", ignoreCase = true)
}