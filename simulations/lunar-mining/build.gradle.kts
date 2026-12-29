plugins {
    kotlin("jvm") version "2.4.21"
    `maven-publish`
}

group = "org.kalasim.demo"
version = "1.0-SNAPSHOT"

// needs to match the version used by kalasim-animation, which also provides the core modules of OPENRNDR
val openrndrVersion = "0.4.3"

repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    api("com.github.holgerbrandl:kalasim-animation:1.3.6")

    // video recording
    implementation("org.openrndr:openrndr-ffmpeg:$openrndrVersion")

    // live coding
    implementation("org.openrndr.extra:orx-olive:$openrndrVersion")

    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(25)
}

tasks.test {
    useJUnitPlatform()
}


publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}
