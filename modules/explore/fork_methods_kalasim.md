# **Kalasim simulation forking — architectural alternatives and feasibility**

## **1. Objective**

Introduce the ability to fork a running Kalasim simulation at a defined simulation time, preserving its current state and allowing multiple alternative futures to be explored independently.

The design should not assume CRaC as the only solution. Instead, it should evaluate alternative approaches according to their technical maturity, implementation complexity, runtime requirements, performance, portability and compatibility with existing Kalasim models.

A fundamental distinction is whether an approach preserves the **execution state of a simulation** or merely reconstructs an equivalent **logical simulation state**.

For Kalasim, the distinction is particularly important because a process-oriented simulation can contain suspended execution contexts, local variables, pending resource requests, scheduled events and arbitrary user-defined object graphs. Copying domain objects alone is not sufficient to reproduce that state.

## **2. Comparative assessment**

Technical readiness should be evaluated at two levels:

- **Technology maturity:** Does the underlying technology already exist and work reliably?
- **Kalasim readiness:** Can it be integrated without fundamentally changing the simulation programming model?

The following ratings are architectural assessments, not measured benchmark results.

### **Relative technical feasibility**

Higher scores indicate a more practical implementation path for Kalasim today.

Deterministic replay

5/5

CRaC / CRIU

4.5/5

CRaC / Warp

4.5/5

Hybrid checkpoint and replay

4/5

Virtual machine snapshots

3.5/5

Explicit state serialization

3/5

Persistent simulation state

2.5/5

Generic JVM object graph cloning

1.5/5

Compiler-based continuation capture

1.5/5

Native POSIX fork()

1/5

| Approach                 | Technology maturity     | Kalasim integration effort | Portability | Readiness    |
| ------------------------ | ----------------------- | -------------------------- | ----------- | ------------ |
| Deterministic replay     | High                    | Low–medium                 | High        | High         |
| CRaC / CRIU              | High                    | Low–medium                 | Low         | High         |
| CRaC / Warp              | Established             | Low–medium                 | Low         | High         |
| Hybrid checkpoint/replay | Established concepts    | Medium                     | Medium      | High         |
| VM snapshots             | High                    | Medium                     | Medium      | Medium       |
| Explicit serialization   | High                    | High                       | High        | Medium       |
| Persistent state         | High                    | Very high                  | High        | Medium–low   |
| Generic deep cloning     | Established techniques  | Very high                  | Medium      | Low          |
| Compiler transformation  | Established foundations | Very high                  | High        | Experimental |
| POSIX fork               | High at OS level        | Prohibitive for HotSpot    | Low         | Unsuitable   |

## **3. Option A — CRaC with CRIU**

**Readiness: High — basic feasibility experimentally verified.**

Checkpoint the entire JVM at a simulation branching point and restore separate JVM processes for each scenario.

Advantages include transparent preservation of heap objects, suspended execution contexts, RNG state and JIT-compiled code. Existing simulation models would require relatively few changes.

The limitations are specialized JDK requirements, Linux dependencies, privileged CRIU execution, checkpoint storage overhead and potential PID conflicts during concurrent restoration.

CRaC explicitly supports restoring multiple instances from a single checkpoint.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://docs.azul.com\&sz=32)

Coordinated Restore at Checkpoint (CRaC)+1



**Kalasim-specific assessment:** This is the strongest currently demonstrated option for transparent forking of existing models.

Our Ubuntu/WSL experiment established basic checkpoint and restore functionality. Concurrent branching, recursive checkpointing and simulation-state correctness still require dedicated validation.

## **4. Option B — CRaC with Azul Warp**

**Readiness: High — particularly promising for deployment.**

Warp provides the same CRaC programming model but replaces the underlying CRIU checkpoint engine.

| Characteristic              | CRIU                                 | Warp         |
| --------------------------- | ------------------------------------ | ------------ |
| CRaC API                    | Yes                                  | Yes          |
| Privileged helper           | Required                             | Not required |
| Linux support               | Yes                                  | Yes          |
| Preserves process identity  | Generally yes                        | No           |
| OpenJDK upstream engine     | Yes                                  | No           |
| Vendor dependency           | Low                                  | Higher       |
| Concurrent branch potential | PID isolation required in some cases | Promising    |

Warp became Azul Zulu's default CRaC engine in April 2026. It supports checkpoint and restore without additional privileges and does not preserve the original PID and thread IDs.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://docs.azul.com\&sz=32)

Coordinated Restore at Checkpoint (CRaC)+1



For Kalasim, these differences could be beneficial because simulation correctness should not normally depend on native process identity.

**Kalasim-specific assessment:** Warp deserves an early evaluation alongside CRIU, especially for parallel branching and environments where privileged executables are prohibited.

It should be treated as an alternative CRaC backend, not a separate public simulation API.

## **5. Option C — Deterministic replay**

**Readiness: Very high — recommended portable baseline.**

Rather than copying the simulation, recreate it from its initial configuration and replay execution until the desired branching point.

Replay requires deterministic event ordering, controlled randomness, reproducible external inputs and consistent model initialization.

A possible implementation:

```
val factory = { createSimulation(seed = 42) }

val scenarios = listOf(
    Baseline,
    IncreasedCapacity,
    AlternativePolicy
)

val results = scenarios.map { scenario ->
    val simulation = factory()

    simulation.run(100.hours)

    scenario.applyTo(simulation)

    simulation.run(24.hours)

    collectResults(simulation)
}
```

The API is illustrative.

Advantages:

- Works on standard JVMs across operating systems.
- No checkpoint infrastructure.
- Minimal changes to Kalasim.
- Naturally supports independent parallel execution.
- Provides a correctness reference for other implementations.

Its principal disadvantage is repeated execution of potentially expensive simulation history.

**Kalasim-specific assessment:** This should be implemented first as a reference backend, even if CRaC ultimately becomes the preferred high-performance implementation.

## **6. Option D — Explicit simulation-state serialization**

**Readiness: Medium for constrained models; low for arbitrary existing models.**

Define a serializable representation of the simulation state, including:

- Simulation clock and event queue.
- Component state and scheduled activities.
- Resource claims and pending requests.
- Random number generator state.
- Monitoring data and statistics.
- User-defined model state.

The main difficulty is preserving suspended component processes.

Kalasim uses Kotlin sequence generators for component process definitions. These generators contain suspension points at which execution is interrupted and later resumed.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://www.kalasim.org\&sz=32)

discrete event simulator



Consider:

```
override fun process() = sequence {
    val order = receiveOrder()

    hold(10.minutes)

    val machine = selectMachine(order)

    request(machine) {
        hold(20.minutes)
        completeOrder(order)
    }
}
```

At the second `hold()`, a snapshot must preserve not only the component's fields but also the local variables, continuation position and active resource request context.

A serializable alternative would be an explicit state machine:

```
data class ProductionState(
    val phase: Phase,
    val orderId: String?,
    val machineId: String?
)

enum class Phase {
    WAITING,
    PREPARING,
    PROCESSING,
    COMPLETED
}
```

This is straightforward to serialize, but substantially changes the modeling experience.

**Kalasim-specific assessment:** Suitable for an opt-in snapshot-compatible modeling API, but not a transparent replacement for existing process definitions.

## **7. Option E — Generic JVM object graph cloning**

**Readiness: Low.**

Use reflection, deep-copy libraries, Kryo or custom graph traversal to duplicate the simulation's in-memory object graph.

Unlike explicit serialization, this approach attempts to avoid requiring model authors to declare snapshot-compatible state.

The difficulty is that a simulation contains more than ordinary data objects.

| Object type                      | Cloning feasibility               |
| -------------------------------- | --------------------------------- |
| Primitive values                 | High                              |
| Data classes                     | High                              |
| Collections                      | High                              |
| Cyclic object graphs             | Manageable                        |
| Shared object references         | Manageable with identity tracking |
| Kotlin closures                  | Difficult                         |
| Suspended continuations          | Very difficult                    |
| JVM threads and native resources | Generally unsupported             |
| Static and global state          | Not isolated                      |
| Dependency injection contexts    | Complex                           |

Even a successful clone of all reachable heap objects would not necessarily reproduce the execution semantics of the original simulation.

**Kalasim-specific assessment:** Potentially useful for individual domain objects, but not recommended as a general simulation-forking mechanism.

## **8. Option F — Persistent data structures and copy-on-write state**

**Readiness: Medium–low; attractive long-term architecture.**

Represent simulation state using immutable, persistent data structures. Multiple branches share unchanged state, while modifications create new versions.

Branches share unchanged data instead of duplicating the complete simulation.

Potential benefits include extremely cheap logical forks, efficient branching trees, reduced memory duplication and in-process scenario exploration.

However, this would require a fundamental redesign of Kalasim's mutable object-oriented simulation model. Persistent collections alone cannot solve the continuation-state problem.

**Kalasim-specific assessment:** Interesting for a next-generation simulation kernel designed around branching, but disproportionately expensive as a retrofit.

## **9. Option G — Virtual machine snapshots**

**Readiness: Medium–high at infrastructure level.**

Run each simulation inside a lightweight virtual machine and capture the entire guest execution state.

Candidate technologies include QEMU/KVM and Firecracker.

Unlike CRaC, this approach can be largely independent of the Java runtime. It captures the guest operating system alongside the JVM.

| Aspect                   | VM snapshot   | CRaC                          |
| ------------------------ | ------------- | ----------------------------- |
| Requires specialized JVM | No            | Yes                           |
| Snapshot scope           | Guest machine | JVM process                   |
| Infrastructure overhead  | Higher        | Lower                         |
| Isolation                | Strong        | Process-level                 |
| Integration into Kalasim | External      | External or application-aware |
| Snapshot granularity     | Coarse        | Finer                         |

This approach is particularly interesting for a cloud-hosted simulation service where strong isolation is already a requirement.

**Kalasim-specific assessment:** A credible infrastructure alternative, but probably excessive for a general-purpose simulation library or local development workflow.

## **10. Option H — Native process fork**

**Readiness: Unsuitable for standard HotSpot.**

Linux `fork()` provides copy-on-write process memory, making it theoretically attractive for branching large simulation states.

The problem is that HotSpot is a multithreaded runtime. A native fork does not recreate all JVM threads in the child process, potentially leaving locks, garbage collection structures and runtime services inconsistent.

Calling `fork()` through JNI or the Foreign Function and Memory API does not resolve these problems.

A specialized JVM explicitly designed for fork-safe execution could potentially support this architecture, but that would be a JVM engineering project rather than a Kalasim feature.

**Kalasim-specific assessment:** Exclude from the near-term roadmap.

## **11. Option I — Compiler-assisted continuation capture**

**Readiness: Experimental.**

Use a Kotlin compiler plugin, IR transformation or dedicated simulation DSL to convert component process definitions into explicitly snapshot-compatible state machines.

For example, transform:

```
hold(10.minutes)
processOrder(order)
hold(20.minutes)
```

Into an internal representation conceptually resembling:

```
when (state.programCounter) {
    0 -> schedulePreparation()
    1 -> processOrder(state.order)
    2 -> scheduleCompletion()
}
```

This could preserve the existing process-oriented modeling syntax while making execution state explicit.

Potential advantages:

- Standard JVM compatibility.
- Portable snapshots.
- In-process branching.
- Fine-grained control over snapshot size.
- No privileged infrastructure.

The engineering challenges include compiler compatibility, captured local variables, nested suspension points, exception handling, arbitrary user-defined code and long-term maintenance across Kotlin releases.

**Kalasim-specific assessment:** A compelling research direction, but not a practical prerequisite for delivering simulation forking today.

## **12. Option J — Hybrid checkpointing and deterministic replay**

**Readiness: High once the two underlying backends exist.**

Combine periodic CRaC snapshots with deterministic replay between checkpoint locations.

Rather than checkpointing at every possible decision point, restore the nearest preceding checkpoint and replay only the remaining interval.

This provides a useful balance between checkpoint storage requirements and repeated computation.

It could also support:

- Historical simulation navigation.
- Recursive scenario trees.
- Rolling-horizon optimization.
- Monte Carlo tree search.
- Interactive simulation exploration.

**Kalasim-specific assessment:** Probably the strongest long-term architecture for computationally intensive branching workloads.

## **13. Performance comparison**

The relative attractiveness of each approach depends heavily on simulation history cost, snapshot size and branching frequency.

### **Replay versus CRaC cost model**

Illustrative assumptions for sequential branch execution.

Shared simulation history

**120 s**

Number of branches

**20**

Checkpoint overhead

**3 s**

Restore overhead

**1 s**

Execution per branch

**10 s**

Checkpoint image size

**500 MB**

Deterministic replay

**2.600 s**

CRaC checkpoint/restore

**343 s**

CRaC speedup

# **7.58×**

Shared image storage

# **500 MB**

Time saved

# **37.6 min**

Storage if copied per branch

# **10.0 GB**

For CRaC to outperform deterministic replay:

\\[ (N-1)W>C+NR \\]

Where \\(N\\) is the branch count, \\(W\\) is the shared simulation history cost, \\(C\\) is checkpoint overhead and \\(R\\) is restore overhead.

This model excludes parallel scheduling, memory contention, image copying and JVM warm-up differences. These should be included in empirical benchmarks.

## **14. Recommended architecture**

Rather than committing Kalasim to one checkpoint technology, introduce a **pluggable simulation branching abstraction**.

**Kalasim simulation model**

Existing process-oriented modeling API

**Simulation branching API**

Scenario definitions · Branch identity · Results · RNG policy

**Replay backend**

Portable reference

**CRaC backend**

Transparent snapshots

**State backend**

Opt-in serializable models

**VM backend**

Infrastructure isolation

**Execution orchestration**

Local processes · Parallel workers · Distributed execution

An illustrative abstraction:

```
interface ForkBackend {

    val capabilities: ForkCapabilities

    fun checkpoint(
        request: CheckpointRequest
    ): SnapshotHandle

    fun restore(
        snapshot: SnapshotHandle,
        scenario: ScenarioSpec
    ): BranchHandle
}
```

Backend capabilities should be explicitly declared rather than assumed:

```
data class ForkCapabilities(
    val transparentStateCapture: Boolean,
    val concurrentRestore: Boolean,
    val recursiveCheckpoint: Boolean,
    val portableSnapshots: Boolean,
    val requiresSpecializedJvm: Boolean,
    val requiresElevatedPrivileges: Boolean
)
```

The API must accommodate the fact that checkpointing may terminate the current process. The orchestration layer should therefore own the overall branching lifecycle rather than assume that every checkpoint operation behaves like a normal in-process function call.

## **15. Development roadmap**

| Priority | Deliverable                                   | Relative effort | Risk        |
| -------- | --------------------------------------------- | --------------- | ----------- |
| P0       | Deterministic replay reference implementation | Low             | Low         |
| P0       | CRaC sequential branching prototype           | Low–medium      | Low–medium  |
| P0       | Simulation-state equivalence tests            | Medium          | Medium      |
| P1       | Evaluate Warp versus CRIU                     | Low–medium      | Low–medium  |
| P1       | Common branching API                          | Medium          | Medium      |
| P1       | Scenario-specific RNG policies                | Medium          | Medium      |
| P2       | Concurrent branch restoration                 | Medium–high     | Medium–high |
| P2       | Recursive branching                           | Medium–high     | Medium      |
| P2       | Hybrid checkpoint/replay                      | Medium          | Medium      |
| P3       | Explicit serializable model support           | High            | High        |
| Research | Persistent simulation kernel                  | Very high       | High        |
| Research | Compiler-assisted continuation capture        | Very high       | Very high   |

## **16. Acceptance criteria**

Before declaring any backend production-ready, verify:

- Identical simulation time at the branching point.
- Identical component states and suspended local variables.
- Identical event queue and event ordering.
- Preservation of resource claims and waiting queues.
- Reproducible RNG behavior.
- Isolation of branch-specific modifications.
- Correct handling of monitors and accumulated statistics.
- Independent output files and external resources.
- Multiple restorations from a single checkpoint.
- Recursive checkpointing and concurrent branching where supported.

Deterministic replay should serve as the reference against which restored simulation trajectories are compared.

## **17. Final architectural recommendation**

| Role                                       | Technology                                   |
| ------------------------------------------ | -------------------------------------------- |
| Portable default                           | Deterministic replay                         |
| High-performance transparent forking       | CRaC                                         |
| Open-source checkpoint engine              | CRIU                                         |
| Privilege-free checkpoint engine candidate | Warp                                         |
| Large-scale decision tree exploration      | Hybrid checkpoint/replay                     |
| Specialized cloud isolation                | VM snapshots                                 |
| Long-term native snapshot architecture     | Explicit state machines and persistent state |

**The strongest strategy for Kalasim is a dual-backend architecture combining deterministic replay and CRaC.**

Replay provides portability, reproducibility and a correctness baseline. CRaC provides transparent execution-state preservation and avoids expensive repeated simulation history. Together, they enable a useful branching feature without requiring a fundamental rewrite of Kalasim's process-oriented modeling API.

The other approaches should remain documented as architectural alternatives rather than immediate implementation commitments.

The readiness ratings are engineering estimates. Kalasim's documented sequence-based process model and CRaC's documented capabilities support the assessment, but a full Kalasim source-code audit, Warp evaluation and comparative performance benchmarks have not yet been performed.