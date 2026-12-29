# Parcel Hub

A chute fails in a busy parcel sorting hub, and parcels start to recirculate on the conveyor. Should the hub continue as usual, slow down, or divert parcels to manual sorting?

![Circular sorting conveyor with an unavailable chute A, on which parcels recirculate](parcel_hub_sorting_loop.png){: .center}

The figure is schematic: it shows a third chute C, whereas the model below is limited to chutes A and B.

This example demonstrates **counterfactual exploration of dynamic systems**: What would happen if we made a different decision at a particular point in a running simulation?

With `explore`, a simulation can evaluate alternative futures from its current state. Each branch lets the system evolve, returns an outcome, and leaves the original trajectory unchanged. The results can be consumed directly in the simulation process to select a course of action.

This is particularly useful when the consequences of a decision emerge from interactions between components, rather than from an immediately computable objective function. The exploration launcher establishes the execution context, records the tree of counterfactual trajectories and provides an entry point for replay. The simulation model does not need to know whether it is being explored or replayed.

## Congestion control in a parcel sorting hub

Consider a parcel hub with a circular sorting conveyor. Parcels enter through an induction station and leave through one of two destination chutes. A parcel that cannot leave the conveyor recirculates, occupying a slot until its next attempt.

```mermaid
flowchart LR
    Q[Incoming parcels] --> I[Induction]
    I --> L[Sorting loop]
    L --> A[Chute A]
    L --> B[Chute B]
    L -->|Chute unavailable or full| L
    Q -->|Optional diversion of A parcels| M[Manual sorting]
    A --> F[Sorted parcels]
    B --> F
    M --> F
```

A failure of chute A does not merely delay parcels destined for A. As they recirculate, they consume shared conveyor capacity and eventually prevent even parcels destined for the healthy chute B from entering. A local disruption can thus propagate throughout the hub.

The controller can respond in three ways:

| Strategy | Behavior during the outage |
| --- | --- |
| `CONTINUE` | Keep inducting parcels at the normal rate. |
| `THROTTLE` | Reduce induction to one parcel per minute. |
| `DIVERT` | Keep A parcels off the conveyor and manually sort up to one per minute. Continue inducting B parcels. |

Continuing may be best if the chute is repaired quickly. Diversion incurs labor costs but may prevent system-wide congestion during a longer outage. The best response depends on the state of the hub and the uncertain duration of the failure.

## The simulation model

The model consists of independently scheduled arrival, sorting, manual sorting and induction processes. The following parameters are illustrative:

| Parameter | Value |
| --- | --- |
| Incoming parcels | 2 for A and 1 for B per minute |
| Conveyor capacity | 12 parcels |
| Normal induction capacity | 4 parcels/minute |
| Chute capacity | 3 parcels/minute per chute |
| Time to first chute encounter | 2 minutes |
| Recirculation time | 3 minutes |
| Manual sorting capacity | 1 parcel/minute |
| Failure time | Minute 10 |
| Lookahead horizon | 30 minutes |

Within each minute, arrivals occur first, followed by sorting, manual sorting and induction. This deliberately simplified model captures finite capacity, blocking, recirculation and recovery without modeling conveyor geometry.

The system runs normally for ten minutes. At the failure, six parcels are already on the conveyor. The controller explores from this dynamically evolved state, not from an empty hub.

## Launching the simulation

Define the model independently of the exploration mechanism:

```kotlin
fun simulateParcelHub(actualRepairMinutes: Int = 10) {
    createSimulation {
        val hub = ParcelHub()
        Arrivals(hub)
        Sorter(hub)
        ManualSorter(hub)
        Induction(hub)
        Controller(hub, actualRepairMinutes)
    }.run(40.minutes + 1.seconds)
}
```

The controller receives the realized repair duration as an ordinary model input. In the example it is ten minutes, but the controller does not use this information when ranking its strategies.

The launcher wraps the entire simulation, including its initial ten-minute warm-up:

```kotlin
val launcher = ExplorationLauncher { simulateParcelHub() }
val execution = launcher.run()
println(execution.tree)
```

The launcher syntax here is a **proposed API adapter**, not a verified signature. It assumes that the launcher can execute a model factory, expose an exploration tree and replay a branch by its path. Adapt these calls to the exploration implementation; no changes to the logistics model should be necessary.

Launching the model this way is important if `explore` requires an active exploration context. It also keeps replay concerns outside the model.

## Exploring alternative futures

The controller explores each response strategy against three possible repair durations. Each branch advances the entire simulation for 30 minutes, allowing all other components to interact normally.

```kotlin
hold(10.minutes)
hub.failed = true
val before = hub.counters
val horizon = 30.minutes

val evaluations = explore(Strategy.entries.toList()) { strategy ->
    hub.strategy = strategy

    val outcomes = explore(listOf(2, 10, 20)) { repairMinutes ->
        Repair(hub, repairMinutes)
        hold(horizon)
        hub.outcome(before, strategy, repairMinutes)
    }

    Evaluation(strategy, outcomes.map { it.result })
}
```

The outer `explore` describes controllable decisions. The inner `explore` describes uncertain future events. All strategies are evaluated against the same repair scenarios. Neither loop represents concurrent physical copies of the hub: each branch is a separate counterfactual trajectory.

The inner exploration returns `List<ExplorationResult<Int, Outcome>>`. Mapping each wrapper to its result produces a `List<Outcome>`, which is consumed by `Evaluation`. The outer exploration returns `List<ExplorationResult<Strategy, Evaluation>>`. We retain those wrappers and access their typed payloads through `.result` when comparing strategies. This keeps the outer exploration results available for further inspection. The structure can be nested further if additional decisions arise during execution. This example uses `.result` as the payload accessor; check the `ExplorationResult` declaration in your Kalasim version.

## Consuming the results

Each outcome records the operational consequences of a branch. We define a simple cost function combining parcel waiting and circulation time, recirculations, manual handling and unfinished parcels at the horizon:

```kotlin
val cost: Double
    get() = 0.2 * parcelMinutes + 0.5 * recirculations +
        2.0 * manual + 5.0 * remaining
```

`parcelMinutes` is the sum of the number of parcels in the upstream queue and on the conveyor at the end of each minute. `remaining` counts both locations at the horizon. The coefficients are illustrative euro costs, not calibrated industrial estimates.

The results are aggregated per strategy:

```kotlin
data class Evaluation(val strategy: Strategy, val outcomes: List<Outcome>) {
    val expectedCost: Double
        get() = outcomes.map { it.cost }.average()
}

val best = evaluations.minBy { it.result.expectedCost }.result

// Commit the chosen strategy in the original trajectory.
hub.strategy = best.strategy
```

The mean assumes equally likely repair scenarios. In a real application, scenario probabilities could be estimated from repair history and used to calculate a weighted expected cost. Risk-sensitive objectives such as worst-case cost are equally possible.

Crucially, the controller commits only the strategy, not the repair duration. The latter is an external event that remains uncertain when the decision is made.

## Understanding the exploration tree

```mermaid
flowchart TD
    R[Chute A fails at minute 10]
    R --> C[Continue]
    R --> T[Throttle]
    R --> D[Divert]
    C --> C2[2 min: EUR 72.60]
    C --> C10[10 min: EUR 221.30]
    C --> C20[20 min: EUR 548.60]
    T --> T2[2 min: EUR 73.90]
    T --> T10[10 min: EUR 237.60]
    T --> T20[20 min: EUR 539.40]
    D --> D2[2 min: EUR 81.00]
    D --> D10[10 min: EUR 134.00]
    D --> D20[20 min: EUR 312.40]
    classDef selected fill:#dbeafe,stroke:#2563eb,color:#1e40af
    class R,D,D2,D10,D20 selected
```

The nine leaves represent complete 30-minute lookahead trajectories. The selected subtree is `DIVERT`, not a single leaf, because the repair duration is not a decision variable.

| Strategy | 2-minute repair | 10-minute repair | 20-minute repair | Expected cost |
| --- | ---: | ---: | ---: | ---: |
| Continue | 72.60 | 221.30 | 548.60 | 280.83 |
| Throttle | 73.90 | 237.60 | 539.40 | 283.63 |
| Divert | 81.00 | 134.00 | 312.40 | **175.80** |

Continuing is cheapest for a short outage. Diversion is preferable in expectation, reducing the illustrative expected cost by 37.4% relative to continuing. This is not a comparison of static plans: the costs arise from the simulated interactions and their evolution over time.

## Exploring why a branch performs poorly

For the 20-minute repair scenario, the following metrics reveal the cascading effect of the outage:

| Metric | Continue | Throttle | Divert |
| --- | ---: | ---: | ---: |
| Parcels sorted | 44 | 45 | 70 |
| B parcels sorted (healthy chute) | 15 | 15 | 24 |
| Recirculations | 84 | 74 | 42 |
| Minutes with blocked induction | 20 | 11 | 4 |
| Manually sorted parcels | 0 | 0 | 20 |
| Parcels remaining (queue + conveyor) | 52 | 51 | 26 |

Even the healthy chute suffers when A parcels occupy the shared conveyor. Diversion limits this propagation. Throttling alone reduces blocking but holds parcels upstream and does not restore the failed chute's capacity.

The initial six parcels plus 90 arrivals account for all 96 parcels in each lookahead, including those sorted and those remaining.

## Replaying a specific branch

A particularly interesting trajectory is continuing induction when repair takes 20 minutes. Its logical decision path is `[CONTINUE, 20]`.

The exploration tree is not simply a list of nine results. It retains the nesting of the two decisions, so a replay can target the corresponding leaf:

```mermaid
flowchart TD
    R[Chute A fails]
    R -->|0| C[CONTINUE]
    R -->|1| T[THROTTLE]
    R -->|2| D[DIVERT]
    C -->|0| C2[2 minutes]
    C -->|1| C10[10 minutes]
    C -->|2| C20[20 minutes]
    T --> T2[2 minutes]
    T --> T10[10 minutes]
    T --> T20[20 minutes]
    D --> D2[2 minutes]
    D --> D10[10 minutes]
    D --> D20[20 minutes]
    classDef replay fill:#fee2e2,stroke:#dc2626,color:#991b1b
    class R,C,C20 replay
```

With the illustrative zero-based path convention used by the launcher adapter, this leaf is `[0, 2]`: the first strategy and the third repair scenario.

```kotlin
launcher.replay(path = listOf(0, 2))
```

The example launcher also accepts the same path from the command line:

```text
--replay 0.2
```

The launcher must resolve this path at the corresponding nested exploration sites. In a real implementation, use the native branch identifier or path emitted by the launcher if it differs from this convention. Positional paths are only stable while the alternatives and their order remain unchanged.

Replay is a diagnostic operation: it should reproduce the selected counterfactual trajectory from the same initial conditions and allow inspection up to that branch's outcome. It must not be confused with committing the selected counterfactual strategy in the original run. If the engine resumes the parent after replay, the trace of the replayed branch and the parent's subsequent execution must be distinguished. If the engine requires the original run's recording or seed, provide it to replay rather than assuming a path alone is sufficient.

The expected outcome of this branch is 84 recirculations and 52 unfinished parcels, with an operational cost of EUR 548.60. Enabling event logging or monitoring the conveyor occupancy and upstream queue length makes it possible to diagnose how the failure propagates through the hub.

Notice that no `if (replay != null)` is needed inside the controller. It does not force a strategy or repair time, bypass `explore`, or implement its own branch selection. The same simulation definition is used for exploration and replay.

## Why counterfactual exploration?

A conventional optimizer could select a control policy, but it would still need an evaluation model to capture the consequences of conveyor saturation, recirculation, blocking and uncertain recovery. The simulation already provides that model.

`explore` makes it possible to use the model itself as a predictive decision engine. Alternatives are introduced where decisions arise in the simulation, and their consequences are evaluated by letting the entire system evolve. The same model supports analysis, explanation and decision-making without a separate approximation of the dynamic system.

This pattern is useful wherever local decisions can produce system-wide effects: baggage handling, automated warehouse traffic, container terminals, hospital patient flow or network congestion control.

## Execution semantics

The model and the launcher have separate responsibilities. `CounterfactualParcelHub.kt` contains the simulation and its predictive controller. `ParcelHubLauncher.kt` contains the proposed launcher integration and command-line replay selection.

The example assumes `explore` returns `List<ExplorationResult<A, R>>`, permits suspension, isolates nested branches and restores the entire parent simulation state, including component continuations, the event queue, simulation time, model data and random state. External side effects require separate handling. The controller checks that the observable hub state is restored after exploration; this is a useful diagnostic but does not prove complete engine-level state isolation.

For deterministic replay, the launcher must retain or reconstruct the relevant starting conditions, random inputs and branch decisions. The supplied model uses deterministic arrivals and processing times, making this easier to illustrate. The realized ten-minute repair is independent of the hypothetical repair durations evaluated by `explore`.

The exact launcher class, `run`, tree accessor and `replay` signature have not been verified against the exploration-enabled Kalasim development branch. They are intentionally isolated in a small proposed adapter. The `.result` accessor is also assumed. The Kotlin example has not been compiled against that build. The numerical outcomes are unchanged from the independently calculated minute-resolution model.
