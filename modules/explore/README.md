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
- `src/test/kotlin/.../examples`: queueing, adaptive-production and loop-sorter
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
```


The normal tests require no CRaC engine. The exploration examples require
Linux and a Warp-capable Azul CRaC JDK. Run their `*Launcher.main()` entry
points using the module's test classpath. Each worker implements
`ExplorableModel`; its history lives under `$KALASIM_EXPLORE_ROOT/<model-id>`
(default root `~/kalasim-explore-runs`). Debug the corresponding `*Replay.main()`
entry point in a standard JVM, or use `model.latestRun().replay(ReplayTarget.ROOT)`
and `ReplayTarget.segment(id)`. The existing low-level CLI and replay properties
remain supported. See the user guide for setup, history and segment selection.
