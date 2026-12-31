plugins {
    kotlin("jvm") version "2.4.21"
    application
}

group = "org.kalasim.examples"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    implementation("com.github.holgerbrandl:kalasim:1.4.1")

    testImplementation(kotlin("test"))
    testImplementation("io.kotest:kotest-assertions-core:6.0.7")
}

kotlin {
    jvmToolchain(25)
}

application {
    mainClass = "org.kalasim.examples.parcelsorting.ParcelSortingAppKt"
}

tasks.test {
    useJUnitPlatform()
}
