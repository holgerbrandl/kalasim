# Adaptive capacity planning

This example demonstrates **nested rolling-horizon capacity planning under stochastic demand**. A controller periodically evaluates alternative processing capacities, anticipates a subsequent capacity adjustment, and commits only the selected immediate decision to the original simulation.

The deliberately small domain model serves two purposes: it illustrates simulation-based decision making from the current system state, and it provides a regression test for the speculative exploration engine, including nested checkpoint/restore, result collection, state isolation and reproducibility.

## System model

A processing system receives a stochastic workload and processes as many jobs as its current capacity permits. Unfinished jobs accumulate in a backlog. Capacity is adjustable by a separate decision-making component.

| Parameter | Value |
| --- | --- |
| Arrival process | Discrete uniform demand of 1–5 jobs per minute |
| Expected demand | 3 jobs per minute |
| Initial processing capacity | 2 jobs per minute |
| First decision | Minute 10.5 |
| Decision interval | 10 simulation minutes |
| Decision cycles | 1 or 2 |
| Committed simulation horizon | 40.5 minutes |
| Initial random seed | 42 |

The backlog is represented by the difference between cumulative arrivals and cumulative completions. No individual job objects, service-time distributions or explicit queue discipline are required for this aggregate workload model.

```mermaid
flowchart LR
    A[Stochastic arrivals] --> B[Backlog]
    B --> C[Capacity-limited processing]
    C --> D[Completed jobs]
    B --> E[State and KPI observation]
    C --> E
    E --> F[Decision maker]
    F --> G[Speculative exploration]
    G --> F
    F -->|Commit selected capacity| C
```

The `Workload` component runs continuously, independently of the controller:

```kotlin
while (true) {
    val incoming = 1 + state.random.nextInt(5)
    hold(1.minutes)
    state.arrived += incoming
    state.completed += minOf(state.capacity, state.backlog)
}
```

The local variable `incoming` remains live across `hold()`. This is significant for checkpointing: when a decision occurs between workload events, the speculative future must preserve not only the shared model state but also the suspended process continuation and its already sampled arrival count.

## Decision objective

The controller minimizes a simple terminal-state cost:

```text
cost = 10 * backlog + 2 * capacity
```

A large backlog is penalized, while increasing capacity incurs a smaller penalty. This creates a basic trade-off between service performance and capacity provision. The objective is a terminal snapshot, not a time-integrated operating cost.

The typed evaluation result contains both the cost and the underlying workload metrics:

```kotlin
data class Metrics(
    val arrived: Int,
    val completed: Int,
    val backlog: Int,
    val capacity: Int
)

data class Evaluation(val metrics: Metrics, val cost: Int)
```

## Hierarchical rolling-horizon decisions

Each decision cycle contains two levels of exploration:

1. **Outer exploration:** evaluate four base-capacity scenarios, each with a specified random seed. The first and fourth scenarios are identical to test reproducibility.
2. **Inner exploration:** after five minutes of speculative operation, evaluate whether to retain the base capacity or increase it by two units. Each inner alternative is simulated for 30 minutes.
3. **Outer continuation:** return to the state at the inner decision point, apply the best inner adjustment, simulate another five minutes, and return the outer evaluation.
4. **Committed continuation:** return to the original decision point, select the best outer evaluation and commit only its base capacity. The random seed and the speculative inner adjustment are not committed.

```mermaid
flowchart TD
    R[Observe current system state] --> E[Outer explore: base capacity and seed]
    E --> A[Capacity 2 / seed 101]
    E --> B[Capacity 4 / seed 101]
    E --> C[Capacity 6 / seed 102]
    E --> D[Capacity 2 / seed 101 - duplicate]

    A --> A0[Add 0]
    A --> A2[Add 2]
    B --> B0[Add 0]
    B --> B2[Add 2]
    C --> C0[Add 0]
    C --> C2[Add 2]
    D --> D0[Add 0]
    D --> D2[Add 2]

    A0 --> JA[Select adjustment for A]
    A2 --> JA
    B0 --> JB[Select adjustment for B]
    B2 --> JB
    C0 --> JC[Select adjustment for C]
    C2 --> JC
    D0 --> JD[Select adjustment for D]
    D2 --> JD

    JA --> EA[Evaluate outer A]
    JB --> EB[Evaluate outer B]
    JC --> EC[Evaluate outer C]
    JD --> ED[Evaluate outer D]
    EA --> J[Rank outer evaluations]
    EB --> J
    EC --> J
    ED --> J
    J --> K[Commit selected base capacity]
    K --> L[Continue committed simulation]
```

This is a form of hierarchical policy evaluation: the immediate capacity decision is assessed in conjunction with a possible future adjustment. The inner decision is part of the predicted policy, not a commitment to execute that policy later in the root simulation.

The nested process interaction is expressed directly through the normal Kalasim process API:

```kotlin
val evaluations = explore(this@DecisionMaker, candidates) { scenario ->
    state.capacity = scenario.capacity
    state.random.setSeed(scenario.seed)
    hold(5.minutes)

    val policies = explore(this@DecisionMaker, 0, 2) { extraCapacity ->
        state.capacity += extraCapacity
        hold(30.minutes)
        state.evaluation()
    }

    state.capacity += policies.minBy { it.result.cost }.alternative
    hold(5.minutes)
    state.evaluation()
}

val best = evaluations.minBy { it.result.cost }
state.capacity = best.alternative.capacity
```

The snippet omits the original regression assertions and optional wall-clock overlap probe for clarity. All branches use the existing simulation scheduler and its ordinary `hold()` semantics.

## Prediction horizons and simulation time

The committed simulation and speculative alternatives have independent timelines. At the first decision (minute 10.5), an outer branch advances to minute 15.5 and evaluates its inner alternatives through minute 45.5. Once their results have been collected, the outer branch resumes at minute 15.5 and advances only to minute 20.5. The root then resumes at minute 10.5.

```mermaid
flowchart LR
    subgraph ROOT[Committed trajectory]
        direction LR
        R0[0: initialize] --> R1[10.5: explore]
        R1 -->|Return at 10.5| R2[Commit capacity]
        R2 --> R3[20.5: next decision if enabled]
        R3 --> R4[40.5: main deadline]
    end

    subgraph OUTER[One outer alternative]
        direction LR
        O1[10.5: set capacity and seed] -->|Hold 5 min| O2[15.5: nested explore]
        O2 -->|Return at 15.5| O3[Apply best adjustment]
        O3 -->|Hold 5 min| O4[20.5: outer result]
    end

    subgraph INNER[One inner alternative]
        direction LR
        I1[15.5: apply adjustment] -->|Hold 30 min| I2[45.5: inner result]
    end

    R1 -->|Fork| O1
    O2 -->|Fork| I1
    I2 -.->|Result only| O3
    O4 -.->|Result only| R2
```

The inner horizon deliberately crosses the main deadline of minute 40.5. This tests that a deadline on the committed simulation does not prematurely terminate speculative futures. With two cycles, the second decision occurs at minute 20.5 and its inner predictions reach minute 55.5.

Speculative time is never added to the parent clock. Similarly, no speculative mutations are merged back into the parent model. Only typed evaluation results are transferred across the fork/join boundary.

## Execution segments and result collection

A logical alternative may require multiple execution segments. With the CRaC/Warp backend, reaching `explore()` checkpoints the active worker and releases its execution slot. The supervisor restores the checkpoint for each alternative. Once all required results are available, it restores the original parent continuation with those results.

For one decision cycle, the full execution structure contains four outer alternatives, eight inner evaluations, four resumed outer continuations, and one resumed root continuation, in addition to the initial root segment.

The diagram expands one representative outer alternative; the other three follow the same pattern. Segment labels are logical identifiers rather than actual numeric segment IDs, which depend on scheduling order.

```mermaid
flowchart TD
    R0[Initial root segment: outer explore]
    A[Outer A: nested explore]
    B[Outer B: nested explore]
    C[Outer C: nested explore]
    D[Outer D: nested explore]
    R0 -->|EVALUATE| A
    R0 -->|EVALUATE| B
    R0 -->|EVALUATE| C
    R0 -->|EVALUATE| D

    A -->|EVALUATE| A0[Inner A: add 0]
    A -->|EVALUATE| A2[Inner A: add 2]
    A -->|RESUME| AR[Outer A continuation]
    A0 -.->|Result| AR
    A2 -.->|Result| AR

    B --> BL[Two inner evaluations]
    B -->|RESUME| BR[Outer B continuation]
    BL -.-> BR
    C --> CL[Two inner evaluations]
    C -->|RESUME| CR[Outer C continuation]
    CL -.-> CR
    D --> DL[Two inner evaluations]
    D -->|RESUME| DR[Outer D continuation]
    DL -.-> DR

    R0 -->|RESUME| RR[Root continuation: commit capacity]
    AR -.->|Evaluation| RR
    BR -.->|Evaluation| RR
    CR -.->|Evaluation| RR
    DR -.->|Evaluation| RR
```

Solid arrows from checkpoint-producing segments represent continuation ancestry; dotted arrows represent result dependencies. Inner results are collected in their original alternative order, independently of worker completion order. They are used to select the inner adjustment before each outer branch returns its own evaluation.

| Execution metric | One decision cycle | Two decision cycles |
| --- | ---: | ---: |
| Outer alternatives | 4 | 8 |
| Inner leaf evaluations | 8 | 16 |
| Checkpoints | 5 | 10 |
| Restores | 17 | 34 |
| Execution segments | 18 | 35 |

These are structural counts for successful complete runs, not measured execution times. Each additional decision cycle adds five checkpoints and 17 restores/segments to the same committed root trajectory.

## What the example validates

The model is designed to expose errors in the exploration infrastructure rather than merely demonstrate alternative ranking.

| Property | Validation mechanism |
| --- | --- |
| Nested continuation | An outer branch reaches an inner `explore()` and continues after the inner join. |
| Live process state | The workload keeps a sampled local variable across `hold()`. |
| Temporal isolation | Parent simulation time is checked before and after each exploration. |
| Observable state isolation | Parent workload metrics are checked before and after exploration. |
| Random-stream isolation | Final committed arrivals must match an uninterrupted reference RNG initialized with seed 42. |
| Reproducibility | Identical outer scenarios must return identical evaluation results. |
| Result ordering | Returned alternatives must match the original input order. |
| Independent horizons | Inner futures run beyond the committed main deadline. |
| Parallel execution | An optional wall-clock sleep makes overlapping worker execution easier to observe. |
| Typed result transfer | `Evaluation` and `Metrics` are reconstructed from serialized results. |
| Repeated exploration | One or two successive decision cycles exercise repeated checkpointing after restore. |

The assertions check observable model behavior and selected execution invariants; they are not a proof of arbitrary JVM state isolation or determinism for all models.

## Run the experiment

The example has two entry points in `AdaptiveCapacityPlanning.kt`. The worker object contains the actual simulation; the launcher object is only a typed convenience wrapper around the shared exploration infrastructure. Neither the workload nor the decision-making component needs any launcher-specific logic.

```kotlin
object AdaptiveCapacityPlanningLauncher {
    @JvmStatic
    fun main(args: Array<String>) {
        ExploreLauncher.launch(
            workerMainClass = AdaptiveCapacityPlanning::class,
            parallelism = 4,
            modelSettings = mapOf(
                "EXPLORATION_CYCLES" to (System.getenv("EXPLORATION_CYCLES") ?: "1"),
                "EXPLORATION_PROBE_MS" to (System.getenv("EXPLORATION_PROBE_MS") ?: "0")
            ),
            runsDirectory = Path.of(
                System.getProperty("user.home"),
                "kalasim-capacity-runs"
            ),
            prefix = "capacity-"
        )
    }
}
```

The launcher automatically discovers a compatible Azul CRaC JDK with Warp unless a JDK is explicitly configured. The controller itself can run on a regular JDK 25. Its model settings are persisted in the journal and recovered when replaying the experiment.

| Setting | Default | Meaning |
| --- | --- | --- |
| `EXPLORATION_CYCLES` | `1` | Number of decision cycles (1 or 2). |
| `EXPLORATION_PROBE_MS` | `0` | Optional wall-clock delay per outer and inner evaluation (0–60,000 ms); useful for observing concurrent workers. |
| `parallelism` | `4` | Maximum concurrent worker segments; configured on the launcher. |

### IntelliJ: run with Warp

Run `AdaptiveCapacityPlanningLauncher.main()` as an Application on a Linux/WSL2 target. Use the `modules:explore` example/test classpath, a Linux JDK 25, and no program arguments or CRaC VM options. The launcher prints the discovered Warp executable and the experiment directory, normally `~/kalasim-capacity-runs/capacity-...`.

Alternatively, run the generic `org.kalasim.explore.crac.ExploreLauncher` with these program arguments:

```text
--worker org.kalasim.explore.examples.AdaptiveCapacityPlanning
--parallelism 4
--env-setting EXPLORATION_CYCLES=1
--env-setting EXPLORATION_PROBE_MS=0
--prefix capacity-
```

The generic CLI uses its own default runs directory (`~/kalasim-explore-runs`) unless `--runs-dir` is supplied. Add `--jdk /path/to/azul-crac-jdk` if automatic discovery cannot find your installation.

### Worker lifecycle

The `AdaptiveCapacityPlanning` worker is launched as a separate JVM by the supervisor. Its `main` method obtains a `WorkerRun` with `WorkerRun.open(AdaptiveCapacityPlanning::class.java.name, args)`, reads both recorded settings, registers the backend inside `createSimulation`, and runs the scheduler through `runtime.run(40.minutes + 30.seconds) { ... }`. The summary callback validates the final simulation time, decision count and RNG trajectory.

```mermaid
flowchart TD
    IDE[Run launcher in IntelliJ] --> L[AdaptiveCapacityPlanningLauncher]
    L --> API[ExploreLauncher.launch]
    API --> D[Discover Warp JDK and create run directory]
    D --> S[Supervisor]
    S --> W[AdaptiveCapacityPlanning worker]
    W --> R[WorkerRun.open and enableExploration]
    R --> M[runtime.run: ordinary Kalasim scheduler]
    M --> E[Checkpoint, evaluate and resume]
    E --> M
    M -->|Complete| J[Journal and summary]
```

If you previously ran the example using `MainKt`, note that the worker class has now changed. Existing journals retain their original worker class name. To replay them, keep the old compatible worker entry point or generate a new recording. Any existing Gradle task or IntelliJ configuration referencing `org.kalasim.explore.examples.MainKt` must be updated to the new worker class; no changes to `ExploreLauncher` are necessary.

## Deterministic replay and debugging

An exploration journal makes it possible to investigate a particular worker segment using an ordinary JVM and IntelliJ, without restoring Warp images.

For example, replaying the inner `+2` alternative of outer scenario A reconstructs the root up to its first exploration, enters A, advances five simulated minutes, and enters the selected inner alternative. Replaying the outer A continuation instead reconstructs the same prefix but returns the two recorded inner results without re-executing either inner alternative.

```mermaid
flowchart TD
    S[Reconstruct initial model and workload] --> F[Outer explore]
    F -->|EVALUATE A| A[Configure capacity 2 and seed 101]
    A --> H[Hold 5 min]
    H --> N[Inner explore]
    N -->|EVALUATE +2| I[Debug inner alternative]
    N -->|RESUME with recorded results| O[Debug outer continuation]
    F -->|RESUME with recorded results| R[Debug committed root continuation]
    I --> IE[End selected segment]
    O --> OE[End selected segment]
    R --> RE[Continue to selected root boundary]
```

Create a separate IntelliJ Application debug configuration with main class `org.kalasim.explore.examples.AdaptiveCapacityPlanning` (the worker, not the launcher). Use a standard JDK 25, the exploration module's example/test classpath, no program arguments and the following VM options:

```text
-Dkalasim.exploration.backend=replay
-Dkalasim.replay.journal=/path/to/run/journal.json
-Dkalasim.replay.segment=7
```

Press Debug (Shift+F9). Replace `7` with the actual segment identified from the journal and its per-segment records. A segment number alone does not determine the selected alternatives. With the symbolic replay-target extension, `first` selects the initial root segment and `root` selects the final committed continuation of a completed run. The latter reconstructs the entire committed trajectory while substituting recorded exploration results.

Set an ordinary breakpoint in the model, or use `org.kalasim.explore.ReplayDebug.isTargetSegment` as a breakpoint condition to skip the reconstructed history. Replay requires compatible code and deterministic inputs; it reconstructs logical simulation state rather than original native JVM memory.

## Operations research interpretation and limitations

The example relates to adaptive capacity planning, stochastic simulation optimization, rolling-horizon control, hierarchical policy evaluation and counterfactual analysis. It is intentionally a technical demonstrator, not a validated production optimization method.

In particular:

- The base capacities use different demand seeds, which confounds capacity effects with demand variability. A more rigorous study would evaluate every capacity against the same set of demand scenarios and aggregate their expected costs or risk measures.
- The terminal cost does not account for cumulative labor cost, backlog duration, service-level violations or switching costs. These would be appropriate additions for an industrial model.
- The long inner horizon informs a shorter outer evaluation. This asymmetry deliberately tests independent horizons; a production controller should choose prediction horizons and objective functions that reflect the actual operational decision.
- The committed controller applies only the base capacity. If the future adjustment is operationally relevant, the committed model should reconsider or implement it at the appropriate decision point.
- The optional `Thread.sleep()` is a wall-clock concurrency probe, not a simulated processing delay or a performance optimization.

The modeling principle is nevertheless broadly applicable: evaluate feasible interventions from the actual current system state, collect comparable predicted outcomes, commit an immediate decision, and repeat as conditions evolve.
