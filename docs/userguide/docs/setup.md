# Installation

`kalasim` requires Java 25 or higher. If you need to stay with Java 21, use version `1.3.5`.

## Gradle

To get started, simply add it as a dependency to your `build.gradle.kts`:

```kotlin
dependencies {
    implementation("com.github.holgerbrandl:kalasim:1.4.0")
}
```

Releases are hosted on [Maven Central](https://central.sonatype.com/artifact/com.github.holgerbrandl/kalasim), supported by the great folks at [Sonatype](https://www.sonatype.com/).

Optional modules are published separately under the same version. For example, to [visualize](visualization.md) simulation results, add one of the following

```kotlin
dependencies {
    // visualization with kravis (which requires a local R installation with ggplot2)
    implementation("com.github.holgerbrandl:kalasim-kravis:1.4.0")

    // or visualization with lets-plot
    implementation("com.github.holgerbrandl:kalasim-letsplot:1.4.0")
}
```

## Jitpack Integration

In the past, development snapshots were also provided via [JitPack](https://jitpack.io/#holgerbrandl/kalasim). However, JitPack currently fails to build recent versions of `kalasim`. To use the latest development version, build it from sources instead.

## How to build it from sources?

To build `kalasim` and install it into your local Maven repository, simply clone the repo and run

```bash
./gradlew :publishToMavenLocal -x signMavenPublication
```

To use it in your project, add `mavenLocal()` to the `repositories` in your `build.gradle.kts`.
