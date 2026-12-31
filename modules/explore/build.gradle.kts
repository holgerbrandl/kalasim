import org.gradle.process.CommandLineArgumentProvider

plugins {
    kotlin("jvm") version "2.4.21"
    `java-library`
    `maven-publish`
    signing
}

version = rootProject.version

kotlin { jvmToolchain(25) }

dependencies {
    api(project(":"))
    api("com.fasterxml.jackson.module:jackson-module-kotlin:2.19.2")
    implementation("org.crac:crac:1.5.0")
    testImplementation(kotlin("test"))
    testImplementation(project(":modules:kravisutil")) // figures of the packing example
}

// Tests with real checkpoints need Linux and a Warp-capable JDK, and are therefore never part of `test` or `check`.
tasks.test { useJUnitPlatform { excludeTags("warp") } }

tasks.register<Test>("warpTest") {
    group = "verification"
    description = "Runs exploration tests with real Warp checkpoints (requires Linux and an Azul CRaC JDK)"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("warp") }
    onlyIf("Warp requires Linux") { System.getProperty("os.name").contains("Linux", ignoreCase = true) }
    // The discovered worker JDK is not a task input.
    outputs.upToDateWhen { false }
}

java {
    withSourcesJar()
    withJavadocJar()
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            artifactId = "kalasim-explore"
            pom {
                name.set("kalasim-explore")
                description.set("Optional speculative simulation exploration for Kalasim")
                url.set("https://www.kalasim.org")
                scm {
                    connection.set("scm:git:github.com/holgerbrandl/kalasim.git")
                    url.set("https://github.com/holgerbrandl/kalasim.git")
                }
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://raw.githubusercontent.com/holgerbrandl/kalasim/master/LICENSE")
                    }
                }
                developers {
                    developer {
                        id.set("holgerbrandl")
                        name.set("Holger Brandl")
                    }
                }
            }
        }
    }
}

signing { sign(publishing.publications["maven"]) }
//// Keep demonstration models out of the published library. All tasks use the same launcher.
//// Presets supply model settings; --setting on the command line overrides these defaults.
//val exploreExamplePackage = "org.kalasim.explore.examples"
//val exploreTasks = mapOf(
//    "runExplore" to emptyList(),
//    "runQueueDemo" to listOf("--worker", "$exploreExamplePackage.MainKt",
//        "--env-setting", "EXPLORATION_PROBE_MS=0", "--env-setting", "EXPLORATION_CYCLES=1"),
//    "runProductionDemo" to listOf("--worker", "$exploreExamplePackage.ProductionDemoKt",
//        "--env-setting", "PRODUCTION_SCALE=2", "--env-setting", "PRODUCTION_CYCLES=2",
//        "--env-setting", "PRODUCTION_HORIZON_MINUTES=60", "--env-setting", "PRODUCTION_REPLICATIONS=2"),
//    "runLoopSorterDemo" to listOf("--worker", "$exploreExamplePackage.parcels.LoopSorterModel",
//        "--env-setting", "LOOP_SORTER_REPAIR_MINUTES=10")
//)
//exploreTasks.forEach { (taskName, preset) ->
//    tasks.register<JavaExec>(taskName) {
//        group = "verification"
//        description = "Run a Warp exploration experiment (requires Linux and an Azul CRaC JDK)"
//        dependsOn(tasks.testClasses)
//        classpath = sourceSets["test"].runtimeClasspath
//        mainClass.set("org.kalasim.explore.crac.ExploreLauncher")
//        // Unlike args(), providers are retained when Gradle's --args replaces ordinary arguments.
//        argumentProviders.add(CommandLineArgumentProvider { preset })
//        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
//    }
//}
