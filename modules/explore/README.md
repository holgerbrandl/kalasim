# kalasim-explore (experimental)

Optional continuation-based speculative exploration for Kalasim. See the
[speculative exploration user guide](../../docs/userguide/docs/exploration.md)
for the modeling API, setup, examples and replay debugging.

## Implementation layout

- Core: `org.kalasim.ExplorationProvider`, typed `ExplorationResult` and
  `Component.explore(Iterable, branch)`. No CRaC or Jackson dependencies.
- `Exploration.kt`: explicit C1 process extensions (iterable and 2+ varargs)
  and environment-scoped backend/provider registration through Koin.
- `ExplorationRuntime.kt`: private branch stack, typed continuation handling,
  optional technical root deadline, and one scheduler invocation.
- `ExplorationBackend.kt`: experimental execution SPI; no default backend.
- `Protocol.kt`: JSON wire contract and result codec.
- `Replay.kt`: journal, path reconstruction, recorded result substitution,
  debugger hook and model-input loading on a standard JVM.
- `crac/`: Warp backend, restore entry, parallel tree supervisor, worker setup,
  shared `ExploreLauncher` and Warp JDK discovery.
- `src/test/kotlin/.../examples`: queueing, adaptive-production and parcel-hub
  demos. Tests exercise fail-fast lookup, C1/varargs, native
  delegation, nested replay paths and bounded parallel scheduling.

The core API fails at first use if no provider is registered; no NoOp backend,
no exploration fields in Environment, no special component superclass, no
branch-specific simulation events and no separate lookAhead wrapper. The
private runtime stack is not a simulated component. When a root duration is
requested a private technical deadline component is scheduled, avoiding
branch-aware conditions in application components.

## Local verification

```bash
./gradlew :modules:explore:test
./gradlew :modules:explore:runProductionDemo --args='--parallelism 4'
./gradlew :modules:explore:runParcelHubDemo --args='--prefix parcel-hub-'
```

The normal tests require no CRaC engine. The examples require Linux and an
Azul Warp-capable CRaC JDK supporting nested restores and checkpoints. Replay
is a debugging backend, not yet a full exploration engine. Use
`kalasim.replay.segment=first`, `root`, or a positive segment number. The
shared launcher auto-detects Warp or accepts `--jdk` / `CRAC_JAVA_HOME`.
See the user guide for IntelliJ setup and branch-specific replay examples.
