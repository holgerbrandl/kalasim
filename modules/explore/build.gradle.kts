plugins {
    kotlin("jvm") version "2.3.21"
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
}

tasks.test { useJUnitPlatform() }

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
// Keep demonstration models out of the published library.
listOf(
    "runQueueDemo" to "org.kalasim.explore.examples.QueueDemoLauncher",
    "runProductionDemo" to "org.kalasim.explore.examples.ProductionDemoLauncher"
).forEach { (taskName, entryPoint) ->
    tasks.register<JavaExec>(taskName) {
        group = "verification"
        description = "Run a nested Warp exploration example (requires Linux and an Azul CRaC JDK)"
        dependsOn(tasks.testClasses)
        classpath = sourceSets["test"].runtimeClasspath
        mainClass.set(entryPoint)
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    }
}
