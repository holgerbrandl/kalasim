plugins {
    kotlin("jvm") version "2.4.21"
    `maven-publish`
}

group = "org.kalasim.examples.er"
version = "1.0-SNAPSHOT"


repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    api("com.github.holgerbrandl:kalasim-animation:1.3.6")
    api("com.github.holgerbrandl:kalasim-kravis:1.3.6")

    // needs to match the version used by kalasim-animation
    implementation("org.openrndr:openrndr-application:0.4.3")

    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(25)
}

tasks.test {
    useJUnitPlatform()
}
