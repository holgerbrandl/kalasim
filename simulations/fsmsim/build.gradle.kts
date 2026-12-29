plugins {
    kotlin("jvm") version "2.4.21"
}

group = "org.kalasim.examples"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    testImplementation(kotlin("test"))
    implementation("io.jumpco.open:kfsm-jvm:1.6.1")

    implementation("com.github.holgerbrandl:kalasim:1.3.6")
    implementation("com.github.holgerbrandl:kalasim-kravis:1.3.6")
}

kotlin {
    jvmToolchain(25)
}

tasks.test {
    useJUnitPlatform()
}
