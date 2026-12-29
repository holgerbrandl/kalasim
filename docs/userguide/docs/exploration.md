# Rolling-horizon decision making with speculative exploration

Discrete-event simulation (DES) is commonly used to assess the performance of a system under alternative configurations or operating policies. **Rolling-horizon decision making** goes a step further: at a decision point, evaluate the consequences of several possible actions from the current system state, select an action, advance the system and repeat the evaluation as new information becomes available.

Kalasim supports this pattern through **speculative exploration** (`explore()`). Instead of building a separate simulation model for each prediction, a running model branches into alternative futures and uses the resulting performance indicators to make its next decision. The speculative futures are discarded; only their evaluation results are returned to the original simulation.

The primary motivation is adaptive planning and control in systems where future performance depends on the interaction of resources, queues, ongoing activities, operational constraints and uncertainty.

> **Experimental feature:** Exploration is an optional module. The execution backend uses Azul CRaC with Warp on Linux/WSL. Recorded execution segments can be debugged through deterministic replay on a standard JVM. The API is experimental; replay is not yet a second full exploration engine.

## Document Outline

We follow a progression from industrial engineering concepts to implementation:

1. Rolling-horizon decision making — motivation, prediction horizons, decision intervals and adaptive control.
2. Industrial engineering applications — 13 use cases covering scheduling, production planning, logistics, maintenance and predictive diagnostics.
3. Operations research foundations — academic references to simulation optimization, dynamic scheduling, model predictive control and rollout algorithms.
4. Alternative approaches and trade-offs — comparison with mathematical programming, dispatch heuristics, reinforcement learning and conventional simulation experiments.
5. Modeling API — rolling-horizon controllers, nested exploration and stochastic scenario evaluation.
6. Experiment execution — differences between ordinary Kalasim runs and exploration-enabled experiments.
7. Technical architecture — CRaC/Warp snapshotting, process lifecycle, parallel execution and recursive result collection.
8. Deterministic replay — segment reconstruction and IntelliJ debugging.

The central positioning is rolling-horizon decision making as the application concept, speculative exploration as the modeling primitive, and CRaC/Warp as the execution technology.
## 1. Rolling-horizon decisions

Consider a production line with several machines, shared operators, jobs already in progress, uncertain processing times and new orders arriving throughout the day. A controller needs to decide whether to retain its current schedule, resequence jobs or reallocate capacity.

A static planning approach computes a schedule for the entire shift. A dispatching heuristic may instead decide which job to process next using its due date or processing time. A predictive controller evaluates how alternative decisions affect the system over a future interval, taking the current queues, resource commitments and expected demand into account.

For instance, every 15 simulated minutes the controller evaluates candidate policies for the next two hours. It applies the selected policy for the next 15 minutes, observes the resulting state and replans. A machine failure or an urgent order could also trigger a new decision rather than waiting for the next periodic interval.

```mermaid
flowchart TD
    S["Current system state"] --> A["Generate feasible actions or plans"]
    A --> E["Explore alternative futures over horizon H"]
    E --> K["Compare predicted cost, service and risk"]
    K --> C["Commit immediate action or policy"]
    C --> R["Advance system until next decision"]
    R --> S
```

The following time intervals serve different purposes:

| Interval | Meaning | Example |
| --- | --- | --- |
| Experiment horizon | Total duration of the committed simulation | One production shift |
| Prediction horizon H | Future simulated by each candidate evaluation | Two hours |
| Decision interval D | Time until the next planning decision | 15 minutes |
| Wall-clock budget | Actual computation time available to compare candidates | Before a dispatch decision is due |

Typically, the prediction horizon is longer than the decision interval. A plan may contain decisions for the entire prediction horizon, but only its immediate action or committed prefix is applied. Subsequent decisions are reconsidered from the updated state. Kalasim also supports event-triggered decisions and branches with model-defined stopping conditions; neither a fixed prediction horizon nor a periodic decision interval is mandatory.

```mermaid
flowchart LR
    T0["Decision at t"] --> T1["Decision at t + D"] --> T2["Decision at t + 2D"] --> T3["Later committed state"]
    T0 -.-> P0["Predict from t to t + H"]
    T1 -.-> P1["Predict from t + D to t + D + H"]
    T2 -.-> P2["Predict from t + 2D to t + 2D + H"]
```

The solid path represents the committed trajectory. The dotted paths are temporary predictions from the successive states. The simulation clock does not advance on the committed path while alternatives are being evaluated, even though the computation consumes wall-clock time.

### Why evaluate from the current state?

A conventional simulation experiment can establish which staffing or dispatch policy works best on average across representative shifts. That policy may not be the best choice given the specific work in progress, machine status and order backlog now. Exploration preserves the history that led to this particular state, including unfinished operations and scheduled events, without rerunning that history for every candidate.

| Conventional simulation experiment | Rolling-horizon exploration |
| --- | --- |
| Compare system designs or policies over complete replications. | Compare actions from a particular state during a replication. |
| Parameters are typically selected before the run. | Decisions are selected as the simulated system evolves. |
| Useful for strategic design, calibration and policy benchmarking. | Useful for operational planning, rescheduling and adaptive control. |
| Produces run-level statistics. | Produces conditional forecasts and decisions at successive decision points. |

The two modes complement one another. Independent full replications remain necessary to assess whether the adaptive policy actually improves performance over a fixed policy across different demand, failure and initial-state realizations.

## 2. Industrial engineering applications

Exploration can evaluate a discrete action, a candidate schedule, a parameter configuration or a future control policy. The following applications are supported **as modeling patterns** by the general API, rather than as prebuilt scheduling or forecasting products. The bundled runnable examples demonstrate queueing/capacity control and adaptive production.

| Application | Candidate decisions or scenarios | Prediction and selection criteria |
| --- | --- | --- |
| Finite-capacity scheduling | Assign jobs to eligible machines, choose operation sequences and start times | Makespan, weighted tardiness, feasibility, setup losses |
| Dynamic dispatching | FIFO, earliest due date, shortest processing time, priority weights | Flow time, throughput, on-time delivery, starvation |
| Schedule repair | Freeze running jobs, reroute or resequence pending operations after disruptions | Recovery time, delivery performance, deviation from original plan |
| Workforce planning | Staff a shift, reallocate skilled operators, authorize overtime | Labor cost, skill coverage, backlog, service level |
| Capacity and bottleneck management | Enable parallel machines, redistribute resources, change buffer capacity | Marginal throughput, WIP, blocking, starvation, cost |
| Order release and workload control | Change release timing, WIP limits, admission or batch thresholds | Cycle time, workload balance, throughput |
| Lot sizing and changeovers | Split or consolidate batches, group product families | Inventory, setup time, lead time, tardiness |
| Material and inventory planning | Expedite replenishment, allocate scarce parts, alter order quantities | Stockout exposure, fill rate, holding and shortage cost |
| Transport and warehouse operations | Vehicle allocation, routes, dock sequence, picking policies | Congestion, waiting, transport cost, delivery reliability |
| Maintenance planning | Service an asset now or later, choose maintenance windows, reroute work | Downtime, failure exposure, maintenance cost, lost production |
| Resilience and disruption management | Compare responses to supplier delays, breakdowns, demand surges | Unmet demand, recovery time, recovery cost |
| Energy-aware scheduling | Move flexible work to different periods, adjust operating modes | Energy cost, peak demand, delivery constraints |
| Service systems | Reallocate staff, redirect customers, modify queue priorities | Waiting times, abandonment, service levels, overtime |

These problems often have substantial combinatorial structure, but their actual performance also depends on stochastic durations, shared resources and feedback between subsystems. Exploration is particularly useful when an analytic score is insufficient to distinguish competing feasible decisions. For instance, reducing the queue at one machine may increase congestion downstream, while a longer planned maintenance window may protect against a more costly unplanned outage.

Candidate schedules can originate from dispatch heuristics, a constraint solver, a mathematical optimization model or a simple parameter grid. Kalasim evaluates their consequences; the model or the candidate generator must encode the corresponding feasibility constraints, including resource eligibility, precedence, non-preemption, safety limits and calendars.

### Predictive diagnostics and counterfactual analysis

Rolling-horizon exploration is also useful when the goal is to **understand a developing problem**, rather than immediately optimize a schedule:

- Predict bottleneck migration, queue overflow, missed orders or stockouts if current policies remain unchanged.
- Compare hypothetical disturbances, such as a machine outage, material delay or demand surge, and estimate their operational impact.
- Test whether relieving a suspected constraint materially improves system performance, rather than relying on utilization alone.
- Compare mitigation strategies and identify where a small intervention produces the largest predicted improvement.

For example, compare the current schedule with scenarios involving a delayed supplier shipment, a temporary capacity increase and a priority change for critical orders. Return the predicted time of the first stockout, the most affected order groups, and the estimated recovery time. Under the assumed model, these forecasts help explain why particular interventions matter.

This is model-based predictive and counterfactual diagnosis, not automatic causal identification, sensor analytics or failure prediction. A digital-twin application would additionally require reliable synchronization with physical system state, forecast inputs, validated failure models, external decision interfaces and a latency budget. The current module operates on the state of a running simulation; it does not supply these integrations or actuate a physical system.

## 3. Relationship to operations research

Speculative exploration is an execution primitive for **state-dependent simulation evaluation**. Several established operations-research approaches motivate how it can be used:

- **Rolling-horizon planning:** periodically solve a limited-horizon planning problem and carry near-term decisions forward. See Glomb, Liers and Rösel, [A rolling-horizon approach for multi-period optimization](https://doi.org/10.1016/j.ejor.2021.07.043) (2022), and Tiacci and Saetta, [Demand forecasting, lot sizing and scheduling on a rolling horizon basis](https://doi.org/10.1016/j.ijpe.2012.02.007) (2012).
- **Dynamic scheduling:** revise schedules when operational conditions change. Ouelhadj and Petrovic's [survey of dynamic scheduling in manufacturing systems](https://doi.org/10.1007/s10951-008-0090-8) (2009) provides a useful overview. Kim and Kim's [simulation-based real-time scheduling in a flexible manufacturing system](https://doi.org/10.1016/0278-6125(94)90024-8) (1994) is a particularly close precedent for simulation-based dispatch-rule selection.
- **Simulation optimization:** search for decisions using simulated objectives and constraints, including when those evaluations are stochastic. See Amaran et al., [Simulation optimization: a review of algorithms and applications](https://doi.org/10.1007/s10479-015-2019-x) (2016). Exploration provides evaluations; it does not implement the optimization algorithms surveyed there.
- **Model predictive control (MPC):** repeatedly optimize future behavior from the current state and implement a near-term control action. Kalasim supports an analogous predictive decision loop for discrete-event models, but does not implement an MPC solver or its formal stability and feasibility guarantees. See Rawlings, Mayne and Diehl, [Model Predictive Control: Theory, Computation, and Design](https://sites.engineering.ucsb.edu/~jbraw/mpc/).
- **Rollout policies:** evaluate a candidate immediate action by following a base policy into the future. This can be used to improve dispatch decisions without enumerating every possible future action sequence. See Bertsekas, Tsitsiklis and Wu, [Rollout Algorithms for Combinatorial Optimization](https://doi.org/10.1023/A:1009635226865) (1997). Their improvement guarantees have assumptions; the exploration API itself provides no such guarantee.

### Alternatives and trade-offs

Rolling-horizon decision making is a planning pattern, not a particular solver. Mathematical programming, heuristics and simulation evaluation can all implement parts of the same decision loop.

| Approach | Advantages | Limitations and relationship to exploration |
| --- | --- | --- |
| Static or periodic dispatch heuristics | Fast, transparent, inexpensive; suitable for tight decision deadlines | Limited foresight into downstream effects; useful as candidate or base policies for rollouts |
| MILP / constraint programming | Explicit decision variables and constraints; can generate feasible schedules and bounds under the formulation | Rich stochastic dynamics may be expensive or difficult to formulate; combine solver-generated schedules with DES evaluation. See [OR-Tools job-shop scheduling](https://developers.google.com/optimization/scheduling/job_shop). |
| Stochastic programming / robust optimization | Explicit uncertainty, risk or worst-case constraints | Scenario growth and modeling complexity; exploration can independently evaluate proposed plans under modeled uncertainty |
| Classical DES experiment / restart | Portable, simple to replicate and debug; suitable for whole-policy comparisons | Reconstructs or reruns historical state when evaluating from an intermediate decision point |
| Model-level cloning / serialization | Potentially portable and smaller than a JVM image when all state is explicitly represented | Must reconstruct executable continuations, event ordering, resource ownership and RNG state correctly |
| CRaC/Warp exploration | Reuses the existing executable DES model at a live decision point, including in-progress work; parallel independent futures | Native runtime dependency, snapshot and restore overhead, external side-effect constraints; no search or optimality guarantee |
| Reinforcement learning | Potentially fast inference after training; can learn policies for repeated decisions | Requires training data or simulated experience, reward design and generalization validation; exploration can evaluate a learned policy or refine its immediate decisions |

A pragmatic combination for scheduling is to generate a few feasible schedules using a solver or heuristics, evaluate them with speculative DES, and commit the best acceptable near-term action. If only a simple queue rule is needed and the available decision time is very small, the overhead of exploration may not be justified.

## 4. Modeling a rolling-horizon controller

The API is a suspending process interaction on an ordinary Kalasim `Component`. Each candidate is evaluated by the same scheduler, using the existing process operations such as `hold()`, `request()` and `wait()`. A fixed-horizon evaluation is just a `hold(horizon)` followed by KPI collection; no separate look-ahead API is needed.

The following illustrative model fragment assumes application-defined `production`, `feasiblePolicies()`, `cost()` and `applyPolicy()` helpers. They are not built-in Kalasim functions.

```kotlin
import org.kalasim.*
import org.kalasim.explore.*
import kotlin.time.Duration.Companion.minutes

// Inside a controller's process sequence { ... }
repeat(8) {
    val baseline = production.cost()
    val candidates = feasiblePolicies() // Include the current policy.

    val evaluations = explore(candidates) { policy ->
        production.applyPolicy(policy)
        hold(120.minutes)
        production.cost() - baseline
    }

    // Back at the original decision point: only the results survived.
    val best = evaluations.minBy { it.result }
    production.applyPolicy(best.alternative)
    hold(15.minutes)
}
```

This code evaluates each policy for two hours and implements the selected policy for 15 minutes before replanning. For a schedule rather than a policy, commit only the appropriate immediate actions or frozen prefix.

`explore(candidates) { ... }` is the core convenience member extension on the process's `SequenceScope<Component>`. The optional module also supplies the explicit C1 form, including a vararg overload:

```kotlin
val results = explore(this@Controller, candidates) { candidate ->
    // Configure the candidate, advance the simulation, return a KPI.
    evaluate(candidate)
}

val costs = explore(this@Controller, 2, 4, 6, 8) { capacity ->
    production.capacity = capacity
    hold(60.minutes)
    production.cost()
}
```

The vararg form accepts at least two alternatives; use an iterable for one alternative or a dynamically generated set. The non-null result type is inferred from the lambda and can be a number or a Jackson-serializable DTO, including parameterized types. Results are returned in input order as `List<ExplorationResult<P, R>>`, independent of worker completion order. Alternatives and executable lambdas themselves remain in the snapshot and are reconstructed by ordinary execution during replay.

### Uncertainty and nested evaluations

A useful extension of the planning loop is to compare each candidate under several future demand or failure scenarios. Nested exploration can evaluate the scenarios independently without disturbing the candidate's own state.

```kotlin
// Inside a controller's process sequence; model-specific helpers.
val baseline = production.cost()
val scenarioSeeds = listOf(101L, 102L, 103L, 104L)

val evaluations = explore(feasiblePlans()) { plan ->
    production.applyPlan(plan)

    val trials = explore(scenarioSeeds) { seed ->
        production.reseedFutureDemand(seed)
        hold(120.minutes)
        production.cost() - baseline
    }

    trials.map { it.result.toDouble() }.average()
}

production.commitFirstActions(evaluations.minBy { it.result }.alternative)
```

In this pattern the outer alternatives are decisions; the inner alternatives are uncertainty realizations. A policy-selection problem might instead nest dispatch rules within staffing plans. Nesting does not turn these possibilities into a built-in stochastic optimizer: aggregation, risk criteria and selection are part of the controller's logic.

A checkpoint preserves the RNG state as well as already realized model events. To compare candidates fairly, use shared exogenous scenarios where appropriate and independent replications to estimate uncertainty. Merely using identical seeds may not align stochastic events if different policies consume random numbers in different orders; separate streams for demand, processing and failures can help. See Glasserman and Yao, [Some guidelines and guarantees for common random numbers](https://business.columbia.edu/faculty/research/some-guidelines-and-guarantees-common-random-numbers) (1992).

Practical experiment design considerations:

- Include the current policy as a baseline, discard infeasible candidates and use consistent incremental KPIs across branches.
- Choose an appropriate horizon: too short can shift problems beyond its end, while too long increases cost and forecast uncertainty. Penalize terminal backlog, WIP or commitments when relevant.
- Account for schedule churn, switching costs and resource commitments when replanning. Use risk measures and service constraints alongside expected cost as needed.
- Do not let decisions use future random events as if they were already observed. Apply the same information assumptions to competing policies; if a scenario contains a future disturbance, the policy should react only when that information becomes available.
- Validate the resulting adaptive policy over independent full simulation replications and monitor computation time against the decision deadline. Limit candidate counts, nesting and scenario replications; the current supervisor fails on limits or worker errors rather than returning a partial ranking.

## 5. Running an exploration experiment

An ordinary Kalasim application constructs its model and starts the scheduler directly:

```kotlin
fun main() {
    val env = createSimulation {
        // Construct ordinary model components.
    }
    env.run(150.minutes)
}
```

With exploration, ordinary model components and the scheduler retain their existing semantics. Only the decision-making components call `explore()`. The experiment entry point and scheduler invocation change to support checkpointed workers and result collection.

Add the optional `kalasim-explore` module (`implementation(project(":modules:explore"))` in this repository; use a matching-version artifact when published). Core provides a lightweight `ExplorationProvider` contract and `Component.explore()` without depending on CRaC or Jackson. If no provider has been registered, the first `explore()` call fails with `ExplorationNotEnabledException`, before enumerating alternatives or taking a snapshot.

### Worker entry point

The worker selects its backend and reads model inputs using `WorkerRun`. Register the backend once in the environment's dependency registry before running. The same worker entry point is used by CRaC and replay. Individual components do not need a special superclass, backend constructor parameter or branch identity.

```kotlin
// File: example/MyModel.kt, package example
import org.kalasim.*
import org.kalasim.explore.*
import org.kalasim.explore.crac.WorkerRun
import kotlin.time.Duration.Companion.minutes

fun main(args: Array<String>) {
    val launch = WorkerRun.open("example.MyModelKt", args)
    lateinit var runtime: ExplorationRuntime

    val env = createSimulation {
        runtime = enableExploration(launch.backend)
        // Construct the model using launch.settings, including its controller.
    }

    runtime.run(mainDuration = 150.minutes) {
        mapOf("simulationTime" to env.now.toString())
    }
}
```

`runtime.run()` owns one scheduler invocation and reports the terminal root summary. An optional main duration installs a private technical deadline component; it stops the committed root but does not truncate a speculative future that crosses the deadline. It can be omitted for naturally terminating models. The runtime keeps branch bookkeeping separate from the model's semantic state. Separate environments require separate dependency contexts.

### Experiment launcher

On Linux or WSL2, start the shared launcher `org.kalasim.explore.crac.ExploreLauncher` rather than running the worker's `main()` directly. The launcher can run on a standard Java 25 JDK; it starts separate Warp-enabled worker JVMs, manages their lifecycle and writes the final committed summary. No application-specific launcher class is required.

For a custom worker on the module's test classpath, run:

```bash
./gradlew :modules:explore:runExplore \
  --args='--worker example.MyModelKt --setting demandSeed=42 --parallelism 4'
```

The same options work in an IntelliJ Application configuration or with `java -cp <model-and-library-classpath> org.kalasim.explore.crac.ExploreLauncher ...`. In a different application module use that application's runtime classpath. The library's programmatic `Launcher` remains available for applications requiring custom JVM arguments or supervisor limits.

| Launcher argument | Meaning |
| --- | --- |
| `--worker` | Required fully qualified worker main class (a top-level `main` in `MyModel.kt` becomes `MyModelKt`). |
| `--jdk` | Optional Linux Warp-capable JDK home or `bin/java` executable. |
| `--parallelism` | Maximum concurrent worker segments; default 4. |
| `--runs-dir` | Parent directory for fresh run directories; defaults to `kalasim.explore.root`, `KALASIM_EXPLORE_ROOT` or `~/kalasim-explore-runs`, in this order. |
| `--prefix` | Run directory prefix; default `run-`. |
| `--setting NAME=VALUE` | Explicit model setting to record; repeat for additional settings. |
| `--env-setting NAME=DEFAULT` | Record a named environment variable, or the supplied default if it is absent. Repeat as needed. An explicit `--setting` wins. |

Use `--help` to display the command-line options. The launcher resolves settings before it writes the journal, passes the initial worker's event-file path, and prints the actual run directory and worker JDK. The worker must consume those settings through `WorkerRun`; recording a seed is not sufficient if the model ignores it. The launcher deliberately does not capture the entire environment.

#### Install and select a Warp-capable JDK

The project targets Java 25. Install a Linux Azul Zulu **CRaC** JDK (not the ordinary Zulu JDK or a Windows build) with Warp support. See [Azul's CRaC setup instructions](https://docs.azul.com/crac/usage/running-crac.html), [engine overview](https://docs.azul.com/crac/usage/crac-engines), and [engine options](https://docs.azul.com/crac/usage/vm-options). Warp does not require the extra privileges of CRIU.

For Windows, use a WSL2 distribution such as Ubuntu. Check `wsl --list --verbose` in PowerShell; install a distribution with `wsl --install -d Ubuntu` if needed. Inside WSL, download the Linux archive matching your CPU architecture from [Azul's download site](https://www.azul.com/downloads/), select a CRaC build, and extract it, for example to `~/jdks`, `~/.jdks` or `/opt/jdks`. Use the real extracted path below (the path is illustrative):

```bash
export CRAC_JAVA_HOME=/opt/jdks/zulu25-crac-linux_x64
"$CRAC_JAVA_HOME/bin/java" -version
"$CRAC_JAVA_HOME/bin/java" -XX:CRaCEngine=warp -XX:CRaCEngineOptions=help
```

The engine help should report Warp and list `keep_running`, `checkpoint_exit_code` and `direct_map`. A successful help probe is a capability check, not a proof that a particular model's open resources are checkpointable. The examples require repeated checkpoints after restore and independent parallel restores.

If `--jdk` is omitted, the launcher first honors `CRAC_JAVA_HOME`. If neither is configured, it tests the controller's `java.home`, `JAVA_HOME`, `java` binaries on `PATH`, and common Linux JDK locations (`/opt/jdks`, `/usr/lib/jvm`, `~/.jdks`, `~/jdks`, SDKMAN, Gradle's provisioned JDKs, `/opt/azul`, `/opt/java` and direct JDK installations under `/opt`). It selects the first suitable Java 25+ runtime in that order, after deduplicating paths and probing actual Warp options. It does not choose the newest installation by version number. A configured but invalid JDK fails explicitly rather than silently selecting a different one; use `--jdk` to resolve ambiguity. For custom locations set `CRAC_JAVA_HOME` or pass `--jdk`.

#### IntelliJ IDEA: Windows project, Linux WSL worker

IntelliJ's WSL run target allows compiling a Windows-hosted project with a normal JDK while executing the controller and workers inside WSL. Alternatively, open the repository directly from the WSL filesystem. See the [JetBrains WSL guide](https://www.jetbrains.com/help/idea/how-to-use-wsl-development-environment-in-product.html) and [run targets documentation](https://www.jetbrains.com/help/idea/run-targets.html).

1. Import the Gradle project. In **Project Structure → SDKs** and **Settings → Build, Execution, Deployment → Build Tools → Gradle**, configure a regular JDK 25 for the project/Gradle build. Keep the Gradle JDK separate from the CRaC worker runtime if build tooling is incompatible with the CRaC JDK.
2. In **Run → Edit Configurations**, add an **Application** configuration. For a Windows-hosted project, choose **Run on → New targets → WSL**, select your distribution, and configure its Java runtime using the Linux path to the installed Azul CRaC JDK (or a standard Linux JDK 25 if the worker JDK will be discovered separately). For a WSL-hosted project, select the corresponding Linux JDK directly. Do not select a Windows JDK for a Linux target.
3. Set the main class to `org.kalasim.explore.crac.ExploreLauncher` and select the `modules:explore` **test** classpath for bundled examples (the exact module display name depends on IntelliJ's Gradle import). For your own model, select its runtime classpath. Set the working directory to the project root on the target.
4. For the parcel-hub example, enter the following in **Program arguments**. Adapt the Linux paths and omit `--jdk` if auto-detection finds your installation. `--env-setting` records the effective repair duration in the journal even when no environment variable is set.

    ```text
    --worker org.kalasim.explore.examples.parcels.CounterfactualParcelHubKt
    --env-setting PARCEL_HUB_REPAIR_MINUTES=10
    --parallelism 4
    --runs-dir /home/user/kalasim-explore-runs
    --prefix parcel-hub-
    ```

5. Leave CRaC-specific **VM options** empty: the launcher sets the correct checkpoint and restore flags for each worker. In **Shorten command line**, prefer `none` where the platform permits it, so `java.class.path` contains the real application paths. The launcher's child processes must be able to access those files using Linux paths. If IDE staging or classpath mapping is unreliable, run the Gradle task from the WSL terminal using a checkout on the Linux filesystem.
6. Use **Run** (Shift+F10) to execute the experiment. Keep the generated `journal.json` and segment records. For normal source debugging, create a second Application configuration for deterministic replay (see below). In **Settings → Build Tools → Gradle → Build and run using**, select **IntelliJ IDEA** if Gradle delegation prevents a normal Application debugger from attaching.

Prefer the native WSL filesystem over `/mnt/c` for checkpoints and run directories, for predictable Linux file semantics and performance. [Sharing runs between Windows and WSL2](#windows-development-with-wsl2) describes how to access them from Windows, and when a shared Windows directory is an acceptable trade-off. If IntelliJ stages many dependencies under `/tmp`, monitor its available space. Do not remove staging files during an active run or while planning to restore a native image. Do not inject a JDWP agent into the checkpointed workers; replay uses the standard JVM debugger instead.

#### Windows development with WSL2

A worker object that implements `ExplorableModel` can be launched with `model.launch()` and replayed with `model.latestRun().replay()`, without copying run paths. Its recordings are stored in `<exploration root>/<modelId>`. The exploration root is resolved in this order:

1. JVM property `kalasim.explore.root`
2. Environment variable `KALASIM_EXPLORE_ROOT`
3. `kalasim-explore-runs` in the user's home directory

On Windows, a common workflow runs `model.launch()` in a Linux JVM under WSL2 (for CRaC/Warp) and `model.latestRun().replay()` in a standard Windows JVM under the IntelliJ debugger. The two JVMs have different home directories and path syntax, so their default roots differ. `latestRun()` only finds the recordings if both roots refer to the same physical directory.

```mermaid
flowchart TD
    E[Explore in WSL2] --> L[Root as Linux path]
    D[Debug in Windows] --> W[Root as Windows path]
    L --> R[Same physical exploration root]
    W --> R
    R --> M[Model-specific directory]
    M --> J[Recorded runs and journals]
```

The root is resolved in the current JVM. `kalasim` neither translates WSL paths nor supports a separate checkpoint root. Set `KALASIM_EXPLORE_ROOT` in both run configurations, using one of these layouts (paths assume the default drive mounts and an `Ubuntu` distribution):

| Storage location | WSL2 JVM (exploration) | Windows JVM (replay) | Suitable for |
| --- | --- | --- | --- |
| Windows drive | `/mnt/c/kalasim-explore-runs` | `C:\kalasim-explore-runs` | Convenient setup, small experiments |
| WSL filesystem | `/home/user/kalasim-explore-runs` | `\\wsl.localhost\Ubuntu\home\user\kalasim-explore-runs` | I/O-intensive experiments |

Set the shared **root**, not the directory of an individual model, because `ExplorableModel` appends its `modelId`. Remove any conflicting `-Dkalasim.explore.root=...` option. `ExploreLauncher`'s command line writes directly to the root or to `--runs-dir`, without a model directory; open such runs with `model.openRun(...)`.

!!! warning "Checkpoint I/O on a Windows drive"
    WSL2 accesses `/mnt/c` more slowly than its native filesystem, and CRaC/Warp can generate substantial checkpoint I/O. Before using a Windows drive for large experiments, benchmark your model and verify that checkpoint and restore work there. See [Microsoft's filesystem performance guidance](https://learn.microsoft.com/en-us/windows/wsl/filesystems#file-storage-and-performance-across-file-systems).

**Keep runs on the WSL filesystem.** Windows can read the journals through a UNC path, while the checkpoints stay on the native filesystem. Determine the Windows path inside WSL:

```bash
export KALASIM_EXPLORE_ROOT="$HOME/kalasim-explore-runs"
mkdir -p "$KALASIM_EXPLORE_ROOT"
wslpath -w "$KALASIM_EXPLORE_ROOT"   # use the output as Windows replay root
```

**Share a Windows directory.** When launching WSL from Windows, `WSLENV` can translate the path automatically. In PowerShell:

```powershell
$env:KALASIM_EXPLORE_ROOT = 'C:\kalasim-explore-runs'
$entries = @($env:WSLENV -split ':' | Where-Object {
    $_ -and $_ -notmatch '^KALASIM_EXPLORE_ROOT(/.*)?$'
})
$env:WSLENV = ($entries + 'KALASIM_EXPLORE_ROOT/p') -join ':'
wsl.exe -- printenv KALASIM_EXPLORE_ROOT
```

The last command should print `/mnt/c/kalasim-explore-runs`. The `/p` flag translates the path between Windows and WSL. To persist the setup, save both variables as Windows user environment variables, preserving other `WSLENV` entries, and restart IntelliJ. If the IDE does not forward them to the WSL target, set the variable explicitly in both run configurations. See [Microsoft's WSL interoperability guide](https://learn.microsoft.com/en-us/windows/wsl/filesystems#share-environment-variables-between-windows-and-wsl-with-wslenv).

**Copy a recording.** Without a shared root, copy `journal.json` and all `segment-N/replay.json` files to a Windows directory, preserving the directory layout, and open the copy with `model.openRun(...)`. Replay does not require the CRaC images.

In all cases, the model code and its external inputs must be compatible with the replay environment. See [Execution journal and deterministic replay](#7-execution-journal-and-deterministic-replay).

```mermaid
flowchart LR
    subgraph Ordinary["Ordinary run"]
        M["Model main"] --> R["Environment.run()"] --> S["Final state"]
    end
    subgraph Exploration["Exploration run"]
        L["Experiment launcher"] --> W["Initial worker"]
        W --> B["Register backend and runtime.run()"]
        B --> X["Checkpoint or terminal event"]
        X --> L
        L --> Y["Restore additional workers"]
        Y --> L
        L --> Z["Final root summary"]
    end
```

The model still executes an ordinary DES; the external process supervisor is responsible for the additional execution infrastructure. During replay, run the worker directly under the debugger instead of starting the launcher.

## 6. Technical execution concept: CRaC and Warp

The key difficulty in branching a process-oriented simulation is that its state is more than a collection of model variables. A process suspended in `hold()` or waiting for a resource also has an executable continuation, live local variables and a position in the scheduler. Reconstructing only the component objects or the event queue is insufficient.

[Coordinated Restore at Checkpoint (CRaC)](https://crac.org/about/about-crac/) provides an API for coordinating a Java application's checkpoint and restore. [Warp](https://docs.azul.com/crac/usage/crac-engines) is Azul's Linux checkpoint engine that captures and restores the Java process. Kalasim uses this mechanism not primarily to shorten application startup, but to reproduce the **live simulation execution state at a decision point**. A compatible engine must allow multiple independent restores from the same image and repeated checkpointing in restored workers.

A checkpoint preserves the model's in-memory state, pending events, resource claims, live stack and suspended sequence continuations, subject to the JVM and engine's resource compatibility. It also retains existing random-generator state. Each restore creates a separate OS process with its own speculative future. Open files, sockets and other external resources may need explicit CRaC lifecycle handling; a snapshot is not a transaction over the outside world.

### One exploration: checkpoint, fork, join, resume

```mermaid
sequenceDiagram
    participant L as External launcher
    participant P as Parent JVM
    participant I as Checkpoint image
    participant A as Worker A
    participant B as Worker B
    participant R as Restored parent
    L->>P: Start model and scheduler
    P->>P: Call explore(A, B) at time t
    P->>L: EXPLORE event (two alternatives)
    P->>I: Core.checkpointRestore()
    Note over P: Parent process exits after checkpoint
    par Evaluate A
        L->>A: Restore image with EVALUATE(0)
        A->>I: Load image
        A->>A: Execute branch A, advance simulated time
        A->>L: RESULT(0, scoreA), exit
    and Evaluate B
        L->>B: Restore image with EVALUATE(1)
        B->>I: Load image
        B->>B: Execute branch B, advance simulated time
        B->>L: RESULT(1, scoreB), exit
    end
    L->>L: Validate and order results
    L->>R: Restore same image with RESUME(results)
    R->>I: Load original image
    R->>R: explore() returns at time t
    R->>R: Commit selected action, continue scheduler
```

The API defines the precise boundaries of the computation:

| Boundary | What happens |
| --- | --- |
| `runtime.run()` | Starts the scheduler invocation for the root model. |
| Call to `explore()` | Materializes the alternatives, verifies the requesting component is current, checkpoints at that scheduler event. |
| Branch lambda entry | An `EVALUATE` instruction selects exactly one alternative after restore. Its body runs on the active component's original sequence. |
| Branch lambda return | The typed value is encoded as a result and the worker exits. The speculative continuation never falls through to the parent's code after `explore()`. |
| `explore()` return | A `RESUME` instruction restores the checkpointed parent and supplies the ordered results. No branch lambda executes in this continuation. |
| Root scheduler completion | The runtime collects the final summary and the launcher completes the experiment. |

Internally, the CRaC backend publishes an `EXPLORE` event immediately before `Core.checkpointRestore()`. The initial worker uses a checkpoint directory template and `keep_running=false` so it terminates after snapshotting. The launcher waits for a successful checkpoint exit and resolves the image. When restoring, the CRaC restore-time entry point delivers an instruction-file path; it does not start a second simulation. Execution continues at the existing `checkpointRestore()` call with either `EVALUATE` or `RESUME`.

The prototype uses Warp with `-XX:CRaCEngine=warp`, checkpoint options `keep_running=false,checkpoint_exit_code=42` and restore option `direct_map=false`. Checkpoint-specific options are not passed during restoration. Image files must remain available for the independent restores. See the [Azul CRaC documentation](https://docs.azul.com/crac/) for platform and resource requirements.

### Read execution segments at the API boundary

A segment is a physical worker execution, not a Kalasim component and not necessarily an entire logical branch. It starts at the model entry point or at a restored `explore()` call; it ends at the next checkpoint, the return of a speculative lambda, or root completion. The original component's stack and all other component continuations are captured together. The labels S1, S2, etc. below are illustrative IDs; the journal provides the actual IDs. Solid arrows denote checkpoint ancestry, dotted arrows denote result dependencies.

#### Example 1: a single `explore()`

```kotlin
// Within one component's process sequence; evaluate() is model-specific.
hold(10.minutes)
val results = explore(listOf("A", "B")) { alternative ->
    applyAlternative(alternative)
    hold(5.minutes)
    evaluate()
}
commit(results.minBy { it.result }.alternative)
hold(10.minutes)
```

```mermaid
flowchart TD
    S1["S1: root initialization and hold; ends at explore() at t=10"]
    S2["S2: A lambda entry at t=10; return KPI at t=15"]
    S3["S3: B lambda entry at t=10; return KPI at t=15"]
    S4["S4: explore() returns at t=10; commit; continue to root completion"]
    S1 -->|EVALUATE index 0| S2
    S1 -->|EVALUATE index 1| S3
    S1 -->|RESUME| S4
    S2 -.->|KPI A| S4
    S3 -.->|KPI B| S4
```

The parent is not waiting at t=15: its clock is still t=10 when it receives the results. Replaying `first` targets S1; replaying S2 enters only alternative A; replaying `root` reconstructs S1 then S4 and skips both lambdas. The exact segment ID of S4 can also be selected numerically.

### Nested exploration and result collection

The following model fragment illustrates a nested fork, with a second decision only within alternative A:

```kotlin
val results = explore(listOf("A", "B")) { choice ->
    applyAlternative(choice)
    if (choice == "A") {
        val nested = explore(listOf("A0", "A1")) { scenario ->
            applyScenario(scenario)
            hold(5.minutes)
            score()
        }
        nested.minOf { it.result }
    } else {
        hold(5.minutes)
        score()
    }
}
commit(results.minBy { it.result }.alternative)
```

A's continuation returns its aggregate result only after the nested outcomes have been collected; the code after the outer `explore()` is executed only by the resumed root.

A speculative lambda may itself call `explore()`. For example, an outer staffing alternative can run for 15 minutes, explore several dispatch policies from its new state, choose a policy from those results, continue its own simulated future, and finally return an outer evaluation. The original root will still resume at the outer decision point.

```mermaid
flowchart TD
    S1["S1: root checkpoint"] -->|EVALUATE A| S2["S2: A, nested checkpoint"]
    S1 -->|EVALUATE B| S3["S3: B returns"]
    S2 -->|EVALUATE A0| S4["S4: A0 returns"]
    S2 -->|EVALUATE A1| S5["S5: A1 returns"]
    S2 -->|RESUME A| S6["S6: A continues and returns"]
    S1 -->|RESUME root| S7["S7: root continues"]
    S4 -.->|result| S6
    S5 -.->|result| S6
    S6 -.->|result| S7
    S3 -.->|result| S7
```

This illustrative execution graph shows two distinct dependencies. Solid arrows identify the checkpoint from which a segment is restored. Dotted arrows identify the evaluations needed to construct a parent's `RESUME` instruction. For example, S6 restores S2, not S4 or S5. It receives their results but not their model mutations.

A **segment** is one OS process execution, ending at a checkpoint, branch result or final root completion. A logical branch may span several segments when it contains nested explorations. Segment IDs are assigned by the launcher and their actual numbering can depend on parallel completion order.

The supervisor maintains a frame for each outstanding exploration and associates results with the frame and alternative index. Once all required results arrive, it orders them by index and schedules a parent restore. A checkpointing worker releases its execution slot before children are scheduled; no worker waits for its own children. This permits bounded parallelism across the entire tree, including nested exploration with parallelism one.

For a complete successful run with F exploration calls across the tree and k_i alternatives at call i, the number of segments is `1 + sum(k_i + 1)` over those calls. Each call creates one checkpoint and requires k_i evaluation restores plus one parent restore. Nested decisions can therefore grow the total work rapidly. Checkpoint cost, image size, restore latency, actual DES runtime and available memory all matter. The prototype bounds worker concurrency, nesting depth, segment count and per-worker runtime; it does not automatically prune candidates or choose an optimal computational budget.

### Several `explore()` calls in different component processes

Exploration belongs to the whole running environment, not to an isolated component. A process definition is not an OS process, and the Kalasim scheduler determines which component reaches the next fork. Consider two independently scheduled controllers, with model-specific configuration and evaluation functions:

```kotlin
class ControllerA : Component() {
    override fun process() = sequence {
        hold(10.minutes)
        val a = explore(listOf("A1", "A2")) { candidate ->
            applyA(candidate)
            hold(2.minutes)
            scoreA()
        }
        commitA(a.minBy { it.result }.alternative)
    }
}

class ControllerB : Component() {
    override fun process() = sequence {
        hold(20.minutes)
        val b = explore(listOf("B1", "B2")) { candidate ->
            applyB(candidate)
            hold(3.minutes)
            scoreB()
        }
        commitB(b.minBy { it.result }.alternative)
    }
}
```

Here A's speculative horizons end at minute 12, before B is scheduled to explore at minute 20. Both controllers share the same environment. The two forks are sequential on the committed path, even though their callers are different components.

```mermaid
flowchart TD
    S1["S1: root reaches ControllerA.explore() at t=10"]
    S2["S2: A1 lambda t=10 to 12; RESULT"]
    S3["S3: A2 lambda t=10 to 12; RESULT"]
    S4["S4: A explore returns at t=10; commit A; B reaches explore at t=20"]
    S5["S5: B1 lambda t=20 to 23; RESULT"]
    S6["S6: B2 lambda t=20 to 23; RESULT"]
    S7["S7: B explore returns at t=20; commit B; root COMPLETE"]
    S1 -->|EVALUATE A1| S2
    S1 -->|EVALUATE A2| S3
    S1 -->|RESUME A| S4
    S2 -.-> S4
    S3 -.-> S4
    S4 -->|EVALUATE B1| S5
    S4 -->|EVALUATE B2| S6
    S4 -->|RESUME B| S7
    S5 -.-> S7
    S6 -.-> S7
```

`root` reconstructs S1 → S4 → S7 in one standard JVM, injecting both sets of results. To debug B1, select S5: replay follows S1 → S4 → S5, substituting A's results and executing B1. None of A's speculative branches or B2 is recomputed.

If A instead simulates far enough into the future to reach B's decision event, B's `explore()` runs **inside A's speculative future** and creates a nested fork there. A separate B decision may still occur later on the committed trajectory. The global scheduler, not component identity or source-code nesting, determines the actual segment tree. Two decisions scheduled for the same simulation time are still processed in the scheduler's event order, not as concurrent scheduler calls. Control horizons and event ordering when designing such controllers to avoid unintended recursive exploration and excessive segment growth.

## 7. Execution journal and deterministic replay

Every journaled CRaC experiment records the worker entry point, explicit model settings, the segment ancestry, continuation instructions and observed worker events. The run directory contains:

```text
journal.json
segment-1/
    replay.json
    event.json
    results.json       # when this segment produced an exploration frame
segment-2/
    replay.json
    instruction.json
    event.json
...
images/                # native JVM snapshots
summary.json           # final committed summary
```

These artifacts support inspection and deterministic replay. Replay is a standard-JVM debugging backend rather than a checkpoint engine or a full optimizer. Given a segment ID, it follows recorded checkpoint ancestry back to the initial worker, reconstructs the model from the beginning and executes only the instructions on that path:

- For `EVALUATE`, enter the recorded alternative's lambda.
- For `RESUME`, deserialize the recorded results and continue without reevaluating any sibling branches.
- At the selected segment, invoke a stable debugger hook and execute until its recorded boundary (next checkpoint, result or root completion).

For example, to debug S6 in the graph above, replay runs the root to S1, enters alternative A to reconstruct S2, substitutes the results of A0 and A1, then continues with S6. It does not need to execute B, A0 or A1 or load any image files.

```mermaid
flowchart TD
    J["Journal + segment ID S6"] --> P["Resolve ancestry S1 → S2 → S6"]
    P --> M["Recreate model and run to root fork"]
    M --> E["EVALUATE A"]
    E --> F["Reach nested fork"]
    F --> R["RESUME with recorded A0/A1 results"]
    R --> D["Debug S6 in normal JVM"]
    D --> V["Validate terminal result or boundary"]
```

The benefit is ordinary source-level debugging of short-lived speculative workers without attaching a debugger to a restored JVM. JDWP-based debugging directly across native checkpoints has proven problematic in the tested Warp configuration. Replay avoids that dependency, although it reconstructs logical simulation state rather than restoring identical native memory.

### Choose a replay target

The target is a **physical execution segment**, except that `root` is a convenient alias for the completed committed trajectory. Use the same `kalasim.replay.segment` property for all three modes:

| Value | Reconstructed execution | Where replay stops |
| --- | --- | --- |
| `first` (or `1`) | Start the initial model from scratch; no exploration results are substituted. | At its first checkpoint (or root completion if it never explores). |
| `root` | Start the model from scratch and follow only its committed `RESUME` ancestry, injecting recorded results at every encountered exploration. | At final root completion. |
| Positive integer, e.g. `10` | Follow the recorded ancestry into that exact segment, entering `EVALUATE` branches and substituting `RESUME` results as required. | At the selected segment's next checkpoint, branch result or root completion. |

`root` scans the journal's segment records for the unique `COMPLETE` event and verifies that the checkpoint ancestry never enters an `EVALUATE` branch. It does not assume the highest numbered segment is the root. This works with existing journals and does not change the journal format. An incomplete run may have no `COMPLETE` record; use `first` or an existing numeric segment to investigate it instead. In particular, replaying segment 1 does **not** reach code after its first `explore()` call, while `root` does.

### Debug an experiment in IntelliJ, step by step

1. Run the desired experiment with `ExploreLauncher`. Copy the printed run directory. The run must contain `journal.json` and the relevant `segment-N/replay.json` files. For `root` retain all the segment records so the completed root can be found. `images/`, `event.json`, `instruction.json` and `results.json` are not needed by replay itself.
2. Create a separate **Application** configuration in **Run → Edit Configurations**. Use the **worker** class from `journal.json`, not `ExploreLauncher`. For the parcel-hub example this is `org.kalasim.explore.examples.parcels.CounterfactualParcelHubKt`; for production it is `org.kalasim.explore.examples.ProductionDemoKt`. Select the test classpath of `modules:explore` for these examples, a regular Java 25 JDK, and leave **Program arguments** empty. No Warp JVM arguments, `CRAC_JAVA_HOME` or remote JDWP attachment are required.
3. Select a JVM that can read the journal's path. Run locally on Windows with a Windows-accessible copy of the journal and all `segment-N/replay.json` files (preserving directory names), or select the WSL target and a Linux JDK to read the original Linux path. To avoid copying, [share the exploration root](#windows-development-with-wsl2) between both environments. For example, enter these **VM options** for a WSL replay:

    ```text
    -Dkalasim.exploration.backend=replay
    -Dkalasim.replay.journal=/home/user/kalasim-explore-runs/parcel-hub-123456/journal.json
    -Dkalasim.replay.segment=root
    ```

    Replace the journal path with the actual run path; quote it if it contains spaces. On Windows use the path to the copied `journal.json` instead. `WorkerRun.open()` loads the backend and the original model settings, including the actual repair duration, from that journal. You do not need to re-enter the settings as environment variables.
4. Set breakpoints in the model and press **Debug** (Shift+F9). Use an unconditional breakpoint for initialization or any point along the whole committed trajectory. For a selected physical segment, set a breakpoint inside `org.kalasim.explore.ReplayDebug.onTargetReached()` to stop just before its continuation, or add this Kotlin condition to model breakpoints:

    ```kotlin
    org.kalasim.explore.ReplayDebug.isTargetSegment
    ```

    That condition is true only in the selected **physical** segment, even when the target is `root`; it is not true during reconstruction of earlier root segments. It is also not set until the replay runtime starts. Remove the condition to debug earlier model initialization and committed decisions. `ReplayDebug.currentSegment` can be inspected to see the currently reconstructed segment. Disable Gradle delegation if it prevents normal Application debugging.
5. Inspect the console's `REPLAY path`, `REPLAY EVALUATE`, `REPLAY RESUME` and `REPLAY TARGET` messages. Step through the model as in any standard JVM. The target finishes at its recorded boundary. Replay validates the checkpoint structure (IDs, counts and times when available) and terminal JSON outcomes. Add `-Dkalasim.replay.strictResults=false` only when intentionally changing the model's terminal result; structural checks remain enabled.

### Worked example: replay another speculative branch in the parcel hub

The counterfactual parcel-hub controller reaches its first `explore()` at minute 10, after a chute failure. The outer alternatives are `CONTINUE`, `THROTTLE` and `DIVERT`, in that order. Each strategy calls another `explore()` over repair durations 2, 10 and 20 minutes. The nine leaves run the hub for a 30-minute horizon and return an `Outcome`; the three resumed strategy segments aggregate them into `Evaluation` objects. Finally the committed root chooses the strategy with minimum expected cost and creates `Repair(hub, actualRepairMinutes)`. A successful complete experiment produces 17 segments (1 root start + 3 outer evaluations + 9 leaf evaluations + 3 outer resumes + 1 root resume). Exact intermediate IDs depend on worker completion order.

For the committed trajectory, leave the target as `root` and set a breakpoint on `val best = evaluations.minBy { it.result.expectedCost }` or `Repair(hub, actualRepairMinutes)`. All nine counterfactual outcomes are supplied from the recorded outer `RESUME` instruction. No alternative lambda runs. With `first`, both breakpoints are beyond the target and will not be reached.

To investigate a particular counterfactual, for instance **THROTTLE with a 10-minute repair**, select its numeric leaf segment rather than the root. Use the following in a WSL terminal (`jq` is optional, install it through your distribution if necessary):

```bash
RUN=/home/user/kalasim-explore-runs/parcel-hub-123456
cat "$RUN/journal.json"
# Columns: segment, source checkpoint, instruction, alternative index, event
jq -r '[.id, (.sourceSegment // "-"), (.instruction.kind // "START"),
        (.instruction.alternativeIndex // "-"), (.event.kind // "PENDING")] | @tsv' \
    "$RUN"/segment-*/replay.json | sort -n
```

The indices are zero-based. First find the outer `EVALUATE` of index 1 (THROTTLE) whose `sourceSegment` is 1. Its nested checkpoint produced the repair alternatives; find its child `EVALUATE` of index 1 (10 minutes). The following query performs those two ancestry lookups on this particular model without assuming the actual numeric IDs:

```bash
jq -s -r '
  (map(select(.sourceSegment == 1 and .instruction.kind == "EVALUATE"
        and .instruction.alternativeIndex == 1)) | .[0].id) as $outer
  | .[] | select($outer != null and .sourceSegment == $outer
      and .instruction.kind == "EVALUATE" and .instruction.alternativeIndex == 1) | .id
' "$RUN"/segment-*/replay.json
```

If this prints `10`, inspect `cat "$RUN/segment-10/replay.json"` and change only the target VM option to `-Dkalasim.replay.segment=10`. If it prints another number, use that number. The replay path reconstructs the original root to its failure, enters the outer THROTTLE lambda, reaches the nested decision, and executes the 10-minute repair trial. Set a breakpoint on the inner `Repair(hub, repairMinutes)`, in `ParcelHub.sort()` or `ParcelHub.induct()`, or on `hub.outcome(before, strategy, repairMinutes)`. The controller never reaches the actual committed repair in this leaf replay: it ends when the speculative `Outcome` is returned.

```mermaid
flowchart TD
    J["Select leaf by journal ancestry"] --> A["Recreate root to failure at t=10"]
    A --> B["EVALUATE THROTTLE"]
    B --> C["Reach nested explore repair durations"]
    C --> D["EVALUATE repair=10; target breakpoint"]
    D --> E["Run 30 simulated minutes; return Outcome"]
    E --> F["Validate recorded leaf result; stop"]
```

To investigate why the expected cost for THROTTLE was aggregated as it was, instead select the `RESUME` child of that strategy's checkpoint. It reconstructs the outer strategy and injects its three recorded repair outcomes before running the code after the inner `explore()`. For a model with several sequential decision points the same mechanism injects earlier committed decisions before entering a later speculative branch. This is path-based replay, not rerunning or restoring every sibling.

Replay requires deterministic model execution with compatible source code, settings, external inputs, seeds and event ordering. Its structural and terminal checks are not a complete proof that reconstructed model state is identical. Replay does not automatically record arbitrary external inputs or undo side effects, and it reconstructs logical simulation state rather than native memory.

## 8. Examples and practical constraints

The optional module contains runnable examples in [`modules/explore/src/test/kotlin/org/kalasim/explore/examples/`](https://github.com/holgerbrandl/kalasim/tree/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples):

- `Main.kt`: adaptive queueing and capacity control, nested alternatives, repeated seeds and speculative horizons beyond the main deadline.
- `ProductionDemo.kt`: three production stages, stochastic demand, independent machines, staffing alternatives and nested dispatch-policy evaluations. The default configuration evaluates 60 leaf alternatives over two decision cycles.

The `parcels/CounterfactualParcelHub.kt` example models a sorting-hub chute failure, evaluates three mitigation strategies under three repair-duration scenarios, and commits the selected strategy. All three examples use the same launcher; the Gradle tasks only supply worker class and setting presets.

Run from the repository root on Linux or WSL with stable Linux classpaths. The JDK is auto-detected unless `--jdk` or `CRAC_JAVA_HOME` is provided:

```bash
./gradlew :modules:explore:test
./gradlew :modules:explore:runQueueDemo
./gradlew :modules:explore:runProductionDemo --args='--parallelism 4 --prefix production-'
./gradlew :modules:explore:runParcelHubDemo --args='--prefix parcel-hub- --setting PARCEL_HUB_REPAIR_MINUTES=10'
```

The production task records `PRODUCTION_SCALE`, `PRODUCTION_CYCLES`, `PRODUCTION_HORIZON_MINUTES` and `PRODUCTION_REPLICATIONS` (defaults 2, 2, 60 and 2). The queueing task records `EXPLORATION_CYCLES` and `EXPLORATION_PROBE_MS` (defaults 1 and 0); the parcel task records `PARCEL_HUB_REPAIR_MINUTES` (default 10). All can be overridden with environment variables or explicit `--setting NAME=VALUE` options. Former example-specific launcher classes are replaced by `ExploreLauncher`; use named options rather than the old positional JDK/parallelism/directory arguments. Normal tests use replay and synthetic workers; actual Warp runs are separate integration checks.

Keep the following boundaries in mind:

- **Model isolation:** speculative JVM-resident state and time are discarded; the parent receives evaluation values only. Database writes, file changes and network calls are not rolled back. Avoid or isolate such effects, especially when integrating real systems.
- **Execution environment:** the current CRaC launcher targets Warp on Linux/WSL, not stock CRIU or a shared notebook/server JVM. Compatible checkpoint resources and stable classpaths are required. Separate replay runs can use a standard JVM on other platforms if model inputs and code are portable.
- **Resource management:** snapshots can be large and contain sensitive data. Use private run directories, monitor storage and remove unneeded images after the run. Automatic snapshot garbage collection is not part of this prototype.
- **Decision quality:** exploration evaluates the supplied candidates; feasibility, scenario quality, objective selection, statistical validity, real-time guarantees and optimization strategy remain application responsibilities.

The resulting separation is deliberate: the **model** defines the operational system and its rolling-horizon decisions, the **exploration API** defines the speculative future and its evaluation, and the **execution backend** reproduces the relevant state and collects results. This enables predictive planning and diagnostics without embedding checkpoint-specific mechanisms into ordinary simulation components.
