---
description: Why a simulation should look ahead before it makes a decision, what you gain from it, and how little it takes. With an animated example.
image: articles/2026-12-31-simulation-snapshots_files/social_preview.jpg
---

# Let Your Simulation Try Every Option Before It Decides

*Better decisions inside your model, without inventing yet another rule. December 31, 2026*

!!! abstract "Abstract"

    Discrete-event simulations contain decisions, and most models make them with fixed rules. An alternative is to try each option from the current state, and to continue with the best one. This *nested prediction* requires a copy of the running simulation, which is hard to create for most simulators. With `explore()`, `kalasim` takes a snapshot of the entire program instead, using CRaC and the Warp engine of the Azul JDK. Models are written as usual, and a look-ahead is a function call that returns ordinary values. In a packing station, it reduced the costs per shift by 16% compared to the best of three tuned rules. We describe the problem, related work, the method and its limits.

![Timeline: at 10:00, the simulation predicts the cost of three options, goes back, and continues with the best one. Below, the objects, tracking metrics and processes of the simulation change from minute to minute, and have to be copied as they are at 10:00](2026-12-31-simulation-snapshots_files/going_back.svg){: .center #nested-prediction}

<p align="center">
<i>The simulation tries three options, goes back, and continues with the best one. This is only possible with a copy of its full state.</i>
</p>

## Introduction

A loop sorter moves parcels in a circle, until each one leaves through the exit for its destination. Now, one of these exits fails. Should the sorter continue, slow down, or should people sort by hand? If you are building a simulation of this sorter, you have to answer this question, because the model needs to know what to do next.

Usually, the answer is a rule: *if more than 20 parcels are waiting, sort by hand*. But why 20? And is it still right if the repair takes only two minutes?

What if the model could simply try all three, starting from exactly this situation, and pick the best one?

Every model contains decisions: which job is next, when to call additional people, how to respond to a breakdown. As a simulation practitioner, you probably know these three ways to deal with them, and their limits:

* **Write a rule.** It reacts to what it sees now, such as the length of a queue. It does not see the consequences, and somebody has to find good thresholds.
* **Compare complete runs.** Run the model once per strategy, and take the best. This tells you which strategy is best *on average*, but not which one is best *right now*.
* **Restart for each option.** To test three options at noon, simulate the morning three times. For one decision, this is fine. But every further decision multiplies the number of runs.

The common problem is that you can't stop a running model, try something, and go back.

This article is about a model that can. A simulation is a prediction. If it tries its options before it decides, it makes *predictions within a prediction*, or nested predictions. Afterwards, it goes back to the moment of the decision, and continues with the best option, as shown in the [chart above](#nested-prediction). In `kalasim`, this is what `explore()` does.

We first look at [why this is difficult](#problem-statement-replicating-the-state-of-a-running-simulation), and at [how others approach it](#related-work). Then, we explain [how `explore()` works](#method), show [results](#results) from two models, and [discuss](#discussion) what they mean in practice.

## Problem statement: replicating the state of a running simulation

To go back to the moment of a decision, a simulation needs a copy of its state at this moment. The state evolves with every step. When an exit of the loop sorter fails after 10 minutes, all processes are in the middle of something. Copying some numbers is easy. But a running simulation is more than its numbers. Take the process that sorts parcels once per minute:

```kotlin
var minute = 0
while (true) {
    sorter.sort(minute++)
    hold(1.minutes)     // <- paused here when the exit fails
}
```

At this moment, the process is paused in the middle of its code. To copy it, you need the line at which it stopped, *and* its local variable `minute`. The same applies to all other processes, their scheduled events, the queues, claimed resources, and the state of the random number generators.

Programming languages usually provide no way to copy a paused function. This is why many simulators can't do it, or require you to write the model in a different way.

For four processes, you could still find a workaround. But a model of a real plant can have thousands of them, along with queues, claimed resources and scheduled events that refer to each other. Their state changes with every step, and copying it piece by piece is not realistic.

There are three technical options to replicate the state:

| Option | How it works | Strength | Weakness |
| --- | --- | --- | --- |
| **Persistence** | The model writes its objects to a file or a database, and loads them again | Small files, which can be inspected and kept | Each part of the model has to support it. Paused processes usually can't be saved |
| **Forking** | The operating system duplicates the running process, for example with `fork()` on Linux | Very fast, and includes paused processes | The copy exists only while it runs. Programs with several threads, such as a JVM, can't be forked safely |
| **Snapshotting** | The entire process is written to an image, and restored from it | Includes everything, and can be restored as often as needed, also later | Images are large, and the runtime environment has to support it |

Persistence works on the level of the model, so the effort grows with its complexity. Forking and snapshotting work on the level of the process, and don't need to know what is inside. `kalasim` runs on the JVM, and therefore uses [snapshots](#snapshots-of-the-entire-program).

Replicating the state is only one part. To be useful in everyday modeling, we expect four things from a solution:

1. **No instrumentation.** Processes, resources and your own classes are written as usual.
2. **The model decides.** Any process can branch the simulation at any time, without a script from outside.
3. **Results come back.** They are ordinary values, and the next line of code can use them.
4. **It works at any depth.** A future can explore its own futures.

## Related work

### Online simulation, cloning, and rollout

Looking ahead with a simulation is not a new idea. Researchers in industrial engineering and simulation have worked on it for decades:

* **Simulation as a controller.** In 1989, Wu and Wysk [used simulation to control a flexible manufacturing system](https://doi.org/10.1080/00207548908942642). It compares several dispatching rules for the current state of the shop floor, and applies the best one.
* **Cloning.** In 1997, Hybinette and Fujimoto proposed to [clone parallel simulations](https://www.informs-sim.org/wsc97papers/0444.PDF) at decision points, to compute "different futures".
* **Online simulation.** Here, a simulation runs alongside the real system, and forecasts are started from its current state. Hanisch, Tolujew and Schulze [described this in 2005](https://www.informs-sim.org/wsc05papers/222.pdf) with a parent model, from which child models are created. They also named the obstacle: "not all simulation software is capable of creating a copy of the running model".
* **Symbiotic simulation.** Simulation and real system support each other. Aydt and others [showed in 2008](https://doi.org/10.1109/WSC.2008.4736137) how to start a what-if analysis *before* a critical situation occurs, with an example from semiconductor manufacturing.
* **Rollout.** This method from optimization starts with a simple rule. It tries each option for the next step, continues with the simple rule afterwards, and picks the best. Under certain conditions, the result is [guaranteed to be better](https://www.mit.edu/~dimitrib/Rollouts_Survey.pdf) than the simple rule, or at least as good. The [packing station](2026-12-20-predict-operational-decisions.md) works like this.

So the value of looking ahead is well established. What makes it difficult in practice is the copy of the running model.

The user guide has [more references](../exploration.md#3-relationship-to-operations-research), for example about rolling-horizon planning and simulation optimization.

### Nested prediction support across simulation tools

How do existing tools support this, and what is left for you to do? We looked at public documentation and papers about well-known tools in December 2026:

| Approach | For example | What you have to do |
| --- | --- | --- |
| **Save and load the state** | [AnyLogic](https://anylogic.help/anylogic/running/snapshots.html), [Simulink/SimEvents](https://www.mathworks.com/help/simevents/ug/save-simevents-simulation-operating-point.html), [FlexSim](https://forums.autodesk.com/t5/flexsim-forum/saving-model-with-3d-run-completion/m-p/13507684), [GAMA](https://gama-platform.org/wiki/next/Save-and-restore-simulations) | Save the state, load it for each option, and collect the results, by hand or with a script |
| **Reset the model** | SLX, as described in a [paper from 2005](https://www.informs-sim.org/wsc05papers/222.pdf) | Set a checkpoint, simulate one option, reset the model, and repeat for the next one |
| **Run copies as separate processes** | [Siemens Plant Simulation](https://www.siemens.com/en-us/products/tecnomatix/plant-simulation-software/), described in the [same paper](https://www.informs-sim.org/wsc05papers/222.pdf) under its former name eM-Plant | Create child models from a running parent model, let them run ahead in parallel, and compare their forecasts |
| **Make the model serializable** | [SerializableSimpy](https://doi.org/10.21105/joss.08502), [MASON](https://people.cs.gmu.edu/~eclab/projects/mason/classdocs.22/sim/engine/SimState.html), also AnyLogic | Write the model such that all of its objects can be saved. SerializableSimpy replaces paused processes with functions for this reason |
| **Fork the process yourself** | [SimPy](https://groups.google.com/g/python-simpy/c/2BUnpxDWbO4) with `os.fork()`, [gem5](https://gem5.googlesource.com/public/gem5/+/master/src/python/m5/simulate.py) for computer architectures | Write the branching yourself, and in SimPy also a way to get the results back. SimPy has no built-in methods for this |
| **Branch within the library** | [Aivika](https://hackage.haskell.org/package/aivika-branches) for Haskell | Write the model with special types that support branches. Results are returned, as with `explore()` |
| **`explore()`** | `kalasim` | Call it, and return a result |

For Plant Simulation, we rely on the paper from 2005, as we did not find the feature in the current public documentation.

Several of these tools can create a copy. But we found none that meets all four requirements, apart from `explore()`. The closest relative we found is Aivika, which also returns results from branches. There, a model has to be written for this purpose, whereas `explore()` works with ordinary code. In addition, it runs futures in parallel, and records them for [replay](../exploration.md#7-execution-journal-and-deterministic-replay).

This is a brief survey and not a complete one. If you know of a similar tool, please [tell us](https://github.com/holgerbrandl/kalasim/issues).

## Method

`explore()` combines a small programming interface with snapshots of the entire program. We start with what you write, and then look at what happens when it runs.

### Programming interface

If you can write a process in `kalasim`, you can use `explore()`. This is the decision about the failed sorter exit:

```kotlin
val results = explore(strategies) { strategy ->
    sorter.strategy = strategy
    Repair(sorter, 10)
    hold(30.minutes)
    sorter.outcome(before, strategy, 10).cost
}

sorter.strategy = results.minBy { it.result }.alternative
```

In plain words: for each strategy, repair the exit after 10 minutes, simulate the next half hour, and return the cost. Then use the strategy with the lowest cost.

After that, the simulation continues at minute 10, as if nothing had happened. Of everything that was tried, only the results remain: 260.50 for continuing, 300.50 for slowing down, and 168.60 for sorting by hand.

If you develop models, you will notice what is *not* in this code: no snapshots, no files, no processes to start, and nothing to clean up. There is not much to learn either:

* **It reads like a loop.** It is similar to `strategies.map { ... }`, but each strategy gets its own copy of the simulation.
* **The block is ordinary model code.** Use `hold()`, `request()`, and all your components, just like anywhere else. You can change whatever you like, because the original will not notice.
* **Results have a type.** Return a number or your own data class. The compiler knows what it is, and so does the auto-completion of your IDE.
* **The rest of the model stays as it is.** No base class, no annotations, no `save()` and `load()`. You can add a look-ahead to an existing model by changing just the process that makes the decision.
* **It can be debugged.** Set a breakpoint in the block, and replay the future you are interested in. This works on any operating system with a regular JDK.

What remains is some setup, once per model. The start of the program needs to enable the exploration:

```kotlin
val launch = WorkerRun.open("example.MyModelKt", args)

createSimulation {
    enableExploration(launch.backend)
    // your model
}
```

The simulation is then run with a small launcher. The user guide shows a [complete example](../exploration.md#worker-entry-point).

### Snapshots of the entire program

`kalasim` does not try to copy the individual parts of a simulation. It takes a snapshot of the **entire program**, no matter how complex the model is:

![Content of the snapshot: model objects, event queue, paused processes, call stack and the Java runtime](2026-12-31-simulation-snapshots_files/snapshot_content.png){: .center}

<p align="center">
<i>The snapshot is written by <code>explore()</code> at minute 10, and contains everything the program knows.</i>
</p>

This is possible thanks to the **Azul JDK**. Azul initiated [CRaC](https://www.azul.com/products/components/crac/) (Coordinated Restore at Checkpoint), an OpenJDK project to start Java applications faster: a running program is saved once, and then restored whenever it is needed. The Azul Zulu builds of OpenJDK with CRaC also include [Warp](https://docs.azul.com/crac/usage/crac-engines), the engine that `explore()` uses to write and to restore its snapshots. It does not need any additional privileges, so you can run it as a normal user.

A snapshot can be started as often as needed, and each copy continues at the very same line. CRaC was made for faster starts. We use it to start *futures*.

### Execution of a single decision

The animation shows how a snapshot is used to try three strategies, and how the simulation continues:

<iframe src="../2026-12-31-simulation-snapshots_files/explore_animation.html" title="Animation: how explore() copies a running simulation" style="width: 100%; aspect-ratio: 16 / 10; border: 0; border-radius: .3rem" allow="fullscreen" allowfullscreen loading="lazy"></iframe>

<p align="center">
<i>Press play, or step through it with the arrows. It takes about 90 seconds. <a href="../2026-12-31-simulation-snapshots_files/explore_animation.html" target="_blank">Open in a new tab</a></i>
</p>

With `explore()`, the simulation is handed over from one **model instance** to the next. Each instance is a complete and independent copy of the model, which runs in its own Java process (JVM). This is why the animation shows them separately: they share nothing, so whatever happens in one of them has no effect on the others. Each instance executes one **segment** of the code:

```kotlin
// instance 1
hold(10.minutes)
sorter.failed = true
val before = sorter.counters

val results = explore(strategies) { strategy ->
    // ---- snapshot: instance 1 ends, 2, 3 and 4 start here ----
    sorter.strategy = strategy
    Repair(sorter, 10)
    hold(30.minutes)
    sorter.outcome(before, strategy, 10).cost
    // ---- result: instance 2, 3 and 4 end ----
}

// ---- instance 5 starts from the snapshot, and continues here ----
sorter.strategy = results.minBy { it.result }.alternative
Repair(sorter, 10)
hold(30.minutes)
```

| Instance | Starts from | Simulates | Ends with |
| --- | --- | --- | --- |
| 1 | The start of the program | Minute 0 to 10 | The snapshot |
| 2, 3, 4 | The snapshot, and "try this strategy" | Minute 10 to 40 | A result |
| 5 | The same snapshot, and the three results | Minute 10 to the end | The end of the simulation |

The key is what happens inside of `explore()`. Instance 1 calls it, but never returns from it. All other instances wake up in the middle of this call, because this is where the snapshot was taken. Then, each of them is told how to go on:

![Three model instances are started from the same snapshot, and each one is told to try another option](2026-12-31-simulation-snapshots_files/try_option.png){: .center}

<p align="center">
<i>Instance 2, 3 and 4 start from the same snapshot, but each one is told to try another strategy.</i>
</p>

* **"Try this strategy."** The instance enters the block. At its end, it hands over the result, and is gone. It never gets to the code below.
* **"Here are the results."** The instance skips the block, and `explore()` returns the results.

![Instance 5 continues with the best option at minute 10, while all other instances have ended](2026-12-31-simulation-snapshots_files/continuation.png){: .center}

<p align="center">
<i>Instance 5 continues at minute 10 with the best strategy. All other instances are gone, only their results are left.</i>
</p>

This is why the model can be written as if it were a single program. Instance 5 has no memory of the futures, because it was never part of them. Its clock still shows minute 10, and its parcels are where they were when the exit failed.

### Independent components that look ahead at the same time

Real models contain more than one decision, and often in different components. Here, `SorterControl` responds to the failed sorter exit at minute 10, and `ShiftLead` calls additional packers at minute 25. Both use `explore()`, and neither knows about the other.

What if one of them has to decide while the other one is still looking ahead? `SorterControl` looks 30 minutes ahead, until minute 40. So `ShiftLead` has to decide *within* its futures:

<iframe src="../2026-12-31-simulation-snapshots_files/two_components.html" title="Animation: one component calls explore() while another one is looking ahead" style="width: 100%; aspect-ratio: 16 / 10; border: 0; border-radius: .3rem" allow="fullscreen" allowfullscreen loading="lazy"></iframe>

<p align="center">
<i>ShiftLead looks ahead within the futures of SorterControl. <a href="../2026-12-31-simulation-snapshots_files/two_components.html" target="_blank">Open in a new tab</a></i>
</p>

A snapshot always contains the entire simulation, and not just the component that calls `explore()`. So `ShiftLead` is part of each future of the sorter, reaches its own `explore()` there, and creates futures of a future:

| Instance | Starts from | Simulates | Ends with |
| --- | --- | --- | --- |
| 1 | The start of the program | Minute 0 to 10 | Snapshot 1, by `SorterControl` |
| 2, 3 | Snapshot 1, and a sorter strategy | Minute 10 to 25 | Snapshot 2 and 3, by `ShiftLead` |
| 4 to 7 | Snapshot 2 or 3, and a number of packers | Minute 25 to 35 | A result for `ShiftLead` |
| 8, 9 | Snapshot 2 or 3, and the results for `ShiftLead` | Minute 25 to 40 | A result for `SorterControl` |
| 10 | Snapshot 1, and the results for `SorterControl` | Minute 10 to 25 | Snapshot 4, by `ShiftLead` |
| 11, 12 | Snapshot 4, and a number of packers | Minute 25 to 35 | A result for `ShiftLead` |
| 13 | Snapshot 4, and the results for `ShiftLead` | Minute 25 to 40 | The end of the simulation |

Instance 1, 10 and 13 are the actual simulation. All others are futures. Two things are worth noting:

* **Futures contain good decisions, too.** `SorterControl` compares its strategies under the assumption that `ShiftLead` will respond in the best way.
* **`ShiftLead` decides again.** What it chose in the futures is gone with them. In the actual simulation, it looks ahead once more, from the actual situation at minute 25.

You don't have to write any code for this. The simulation clock determines which component is next, and thus whether one look-ahead takes place within another. If `SorterControl` looked only 10 minutes ahead, its futures would end before minute 25. Then, both decisions would simply follow each other, with 7 instances instead of 13.

!!! warning "The inner look-ahead has to end first"

    If `SorterControl` looked 20 minutes ahead, its block would end at minute 30, while `ShiftLead` is still looking ahead until minute 35. This is currently not supported, and the run stops with the error "Wrong branch completion". So choose the time spans such that the look-ahead that starts later ends earlier, or that they don't overlap at all. The user guide has more about [several controllers](../exploration.md#several-explore-calls-in-different-component-processes).

## Results

We use two models, which are both part of the [examples](#examples-and-source-code). The first one makes a single decision under uncertainty, and the second one decides again and again.

### Loop sorter: one decision, unknown repair time

An exit of the sorter fails, and nobody knows how long the repair will take. The [full example](../examples/loop_sorter.md) combines three strategies with three repair times, which results in nine futures of the same moment:

![Waiting parcels and parcels on the conveyor over time, for each strategy and repair time](../examples/loop_sorter_files/explored_futures.png)

| Strategy | Average cost |
| --- | ---: |
| Continue | EUR 348 |
| Slow down | EUR 363 |
| **Sort by hand** | **EUR 212** |

No strategy is always right. Continuing is the cheapest option if the repair takes 2 minutes. For 10 or 20 minutes, it is sorting by hand.

The spread matters as well. Continuing costs between EUR 95 and 688, depending on the repair, and sorting by hand between EUR 103 and 363. So sorting by hand is slightly more expensive if all goes well, but a much safer choice. A single forecast would have hidden this.

### Packing station: a decision every 30 minutes

In the [packing station](2026-12-20-predict-operational-decisions.md), the model decides when to call additional people. We compared it with three tuned rules, for the same station and the same 20 test shifts:

| Decision by | Cost per shift |
| --- | ---: |
| Best of three tuned rules | EUR 661 |
| **Looking ahead every 30 minutes** | **EUR 552** |

This is 16% less. Looking ahead was not better every time, though: in the three busiest shifts, a simple timetable won.

## Discussion

### What this means for predictions

An ordinary simulation run answers the question: *what happens if everybody follows the rules in the model?* With nested predictions, the model can also answer: *what happens next if we do this, and what if we do that?* This improves the result in three ways:

* **Predictions start from the present.** An average over many runs describes a typical day. A decision at 10:00 is about *this* day, with these parcels on the conveyor and these machines occupied. Each future starts with all of it, so there is no warm-up and no simplified copy of the state.
* **They show how certain the consequences are.** As in the loop sorter, each option can be tried in several scenarios, to find one that is good in most of them.
* **They include good decisions.** The performance of a system depends on how it is controlled. If a model contains a poor rule, it predicts the performance of the poor rule, and you may buy capacity which you don't need.

Even the futures can look ahead, because `explore()` can be used within `explore()`. So a prediction can take into account that you will be able to react later on.

### Limitations

A snapshot of everything has its price:

* **It needs Linux or WSL2**, and an [Azul JDK with CRaC](https://www.azul.com/downloads/?package=jdk-crac#zulu) and its Warp engine. Replay works everywhere.
* **Results need to be convertible to JSON.** This is the case for numbers, texts, and simple data classes.
* **Snapshots are large, and numbers multiply.** Each one contains the entire program. 10 options with 10 scenarios each already require 122 model instances, one after another or in parallel. For a small model, it can be faster to start each option from the beginning.
* **Only the memory is copied.** Files, databases and network calls are not undone.
* **It tries what you suggest.** Finding good options, and enough scenarios, is still up to you.
* **It is not connected to the real system.** `explore()` starts from the state of the simulation, and not from live data. This connection is up to you.

## Examples and source code

All examples are part of the [`kalasim` repository](https://github.com/holgerbrandl/kalasim/tree/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples). Start with the first one:

| Example | Decision | Nested | Source |
| --- | --- | :---: | --- |
| **Hello explore** | How fast to drive with a limited amount of fuel? | | [`HelloExplore.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/HelloExplore.kt) |
| **[Loop sorter](../examples/loop_sorter.md)** | How to respond if an exit of the sorter fails? | yes | [`LoopSorter.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/parcels/LoopSorter.kt) |
| **[Adaptive capacity planning](../examples/adaptive-capacity-planning.md)** | How much capacity to provide for a random workload? | yes | [`AdaptiveCapacityPlanning.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/AdaptiveCapacityPlanning.kt) |
| **[Packing station](2026-12-20-predict-operational-decisions.md)** | When to call additional people? | | [`PackingStation.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/packing/PackingStation.kt) |
| **Production line** | How to staff three stages, and which job to do next? | yes | [`ProductionDemo.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/ProductionDemo.kt) |

The user guide covers the details:

* [Modeling a controller](../exploration.md#4-modeling-a-rolling-horizon-controller) with `explore()`
* [Setup](../exploration.md#5-running-an-exploration-experiment) of the JDK, WSL2 and IntelliJ
* [How it works internally](../exploration.md#6-technical-execution-concept-crac-and-warp), including several controllers in one model
* [Replay and debugging](../exploration.md#7-execution-journal-and-deterministic-replay) of a single future

## Conclusion: why nested prediction matters

**Why it is needed.** Many decisions in a simulation depend on the situation, and a fixed rule can't foresee what they lead to. If the rule is poor, so is the prediction of the entire model. Trying the options from the current state replaces guesswork with a comparison. In the packing station, this reduced the costs by 16% compared to the best tuned rule.

**What makes it special.** Other tools can save, reset or copy a running model, and research has asked for this for decades. But we found no other tool that combines all of it: ordinary model code without any preparation, a decision made by the model itself, results as ordinary values, and futures that can explore their own futures.

**Why it is exciting.** Your model can stop at any moment, visit several futures, and come back with the answer. A complete running program is copied for this, with every queue, every half-finished process and every random number generator. In your code, it is one function call.

**Where it helps.** Use it for decisions *during* a run: which job to do next, how to respond to congestion, when to call additional people, or whether to service a machine now or later. To compare fixed designs, such as three or four machines, complete runs are still the better tool.

So the next time you are about to write `if (queue.size > 20)`, let your simulation find out instead.

---

*This article was written by Holger Brandl and Claude (AI). The AI also created the animations. Curves, costs and results were computed with the loop sorter example, extended by a small packing station for the second animation. For the animations, each future was computed on a standard JVM by repeating the run up to the decision, instead of restoring a snapshot. The conveyor in the first scene is an illustration.*
