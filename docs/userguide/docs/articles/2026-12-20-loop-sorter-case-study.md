# Case Study: From a Loop Sorter to an Entire Warehouse

*Eight questions, two models, and what happens when a chute breaks down. December 20, 2026*

A chute fails in a busy sorting hub. Its parcels cannot leave the conveyor, so they keep circling. Should the sorter continue as usual, slow down, or sort the affected parcels by hand?

![Circular sorting conveyor with an unavailable chute A, on which parcels recirculate](../examples/loop_sorter.png){: .center}

This case study follows the eight steps of the [guide to agentic simulation development](2026-12-29-agentic-simulation-development.md), first for a single conveyor, and then for an entire warehouse. All numbers are invented, but the effect is well known to anyone who has worked with a sorter.

!!! abstract "In short"

    * **A single failed chute can bring down the entire sorter**, because all parcels share the same conveyor.
    * **Sorting the affected parcels by hand is the best response** in both models, although it is extra work.
    * **In most shifts, the response hardly matters. In a few, it decides everything.** An average hides this.

Both models are part of the `kalasim` repository. They were built there before the [template](https://github.com/holgerbrandl/kalasim-starter) existed, so their requirements are summarized here in its format.

## The requirements

| | Question | Answer for the loop sorter |
| --- | --- | --- |
| 1 | **Purpose** | How to respond when a chute fails |
| 2 | **Process** | Parcels enter the conveyor at the induction, travel to their chute, and leave. If the chute is closed or full, they take another round. |
| 3 | **Entities** | Parcels, each with a destination |
| 4 | **Resources** | Slots on the conveyor, induction, chutes, people for manual sorting |
| 5 | **Decision variables** | The strategy during the outage: `CONTINUE`, `THROTTLE` (let fewer parcels in) or `DIVERT` (sort by hand) |
| 6 | **Numbers** | Arrivals, capacities and travel times. The repair time is not known when the decision is made. |
| 7 | **Objective** | Few delayed parcels, without unnecessary manual work |
| 8 | **Checks** | No parcel gets lost, and all strategies face the same parcels and failures |

Question 5 is easy to get wrong. The repair time has a large influence on the result, but it is *not* a decision variable. Nobody can choose it. It belongs to the numbers, as an uncertain one.

## Model 1: One conveyor, one failure

The first model answers the question for a single moment. The sorter has one conveyor with 16 slots and three chutes. After ten minutes, chute A fails. The controller then simulates each strategy for a repair after 2, 10 and 20 minutes, and picks the one with the lowest expected cost:

| Strategy | 2-minute repair | 10-minute repair | 20-minute repair | Expected cost |
| --- | ---: | ---: | ---: | ---: |
| `CONTINUE` | 94.60 | 260.50 | 687.80 | 347.63 |
| `THROTTLE` | 99.40 | 300.50 | 689.40 | 363.10 |
| `DIVERT` | 103.00 | 168.60 | 363.10 | **211.57** |

![Waiting parcels and parcels on the conveyor over time, for each strategy and repair time](../examples/loop_sorter_files/explored_futures.png)

If the sorter continues as usual, the conveyor is full within four minutes, and the queue in front of it starts to grow. The [Loop Sorter](../examples/loop_sorter.md) example describes the model in detail, including how it [looks into possible futures](../exploration.md) while it is running.

## Model 2: The entire warehouse {#warehouse}

Does the answer still hold for a complete shift, with trucks, staff and several failures? The second model covers the operation from the inbound dock to the departure:

```mermaid
flowchart LR
    T[Trucks] --> D[Docks and<br>unloading]
    D --> S[Staging]
    S --> I[Induction]
    I --> B[Conveyor]
    B --> C[20 chutes<br>per line]
    B -->|Chute closed or full| B
    I -->|DIVERT| M[Manual<br>sorting]
    B -->|DIVERT| M
    C --> L[Loading]
    M --> L
    L --> O[Hourly<br>departures]
```

| Part of the operation | Per sorter line |
| --- | --- |
| Inbound | 60 trucks with 500 parcels each, 8 docks |
| Sorting | 3 induction stations, 200 conveyor slots, 20 chutes with 40 slots each |
| Failures | Each chute fails every 20 hours on average, and is repaired in 25 minutes by a single technician |
| Staff | 20 loaders, 4 people for manual sorting |
| Shift | 8 hours, departures every hour |

It needs no special module and runs on any JVM. Each parcel is a component with its own process, just as the customer of the ATM in the [guide](2026-12-29-agentic-simulation-development.md#build-the-model). This is its core, slightly shortened:

```kotlin
request(line.induction)
request(line.belt)              // a full belt blocks the induction
hold(config.inductionTime)
release(line.induction)
hold(chute.travelTime)

while (!chute.accepts && !divert) {
    warehouse.recirculations++
    hold(config.loopTime)       // take another round
}
```

### Results for 20 shifts

We simulated 20 shifts, each with the same trucks, parcels and failures for all three strategies. These are the averages per shift:

| Strategy | Parcels | Missed the last departure | Extra rounds | Sorted by hand | Time in the warehouse |
| --- | ---: | ---: | ---: | ---: | ---: |
| `CONTINUE` | 30,000 | 711 | 8,702 | 0 | 51.5 min |
| `THROTTLE` | 30,000 | 1,618 | 5,986 | 0 | 62.1 min |
| `DIVERT` | 30,000 | **4** | 0 | 882 | 38.1 min |

Sorting 3% of the parcels by hand almost eliminates the missed ones. Throttling makes things worse. It keeps the conveyor clear, but it also keeps parcels out that could have been sorted.

The averages hide the most important finding, though:

![Missed parcels per shift for the three strategies, for 20 simulated shifts](2026-12-20-loop-sorter-case-study_files/warehouse_missed.png)

In most shifts, all parcels leave in time if the warehouse just continues. In the worst one, more than 11,000 are left behind. A manager who has not seen such a shift yet may conclude that nothing has to be done.

This is what happens on that day:

![Failed chutes, parcels on the conveyor and staged parcels during the worst shift](2026-12-20-loop-sorter-case-study_files/warehouse_shift.png)

Several chutes are down at the same time, because there is only one technician. With `CONTINUE`, their parcels fill all 200 slots, and nothing else gets in. With `DIVERT`, the same failures are hardly visible on the conveyor.

### Growing the model

The warehouse grows by the number of sorter lines, which share docks, staff and technicians. One parameter is enough:

| Sorter lines | Chutes | Parcels per shift | Time to simulate |
| ---: | ---: | ---: | ---: |
| 1 | 20 | 30,000 | less than 1 s |
| 4 | 80 | 120,000 | 1 to 2 s |
| 16 | 320 | 480,000 | 11 to 13 s |

The times were measured on a laptop, and yours will differ. To keep a model of this size fast, it records only what the analysis needs, instead of [all events and metrics](../advanced.md).

### How we checked it

* Without failures, all parcels are shipped, and all strategies give the same result.
* The same seed gives the same shift, and other seeds do not.
* The average number of parcels on the conveyor matches [Little's law](https://en.wikipedia.org/wiki/Little%27s_law), within 3%.
* A warehouse with three lines ships three times as many parcels.

What the tests cannot show is whether the numbers fit *your* warehouse. In particular, the result depends on having people for manual sorting available right away.

## How it was built {#how-we-work}

The maintainer of `kalasim` provided the requirements, and Claude built the models, the analysis and the documentation. These requests, slightly condensed, turned a simple example into this case study:

| Requirement of the maintainer | What the agent did |
| --- | --- |
| *Include chute C in the model.* | Extended the model, and scaled the shared capacity to the additional parcels. Reported this as its own assumption, to be confirmed. |
| *Use the same structure as the other examples.* | Restructured how the example is launched and replayed, and updated the documentation that refers to it. |
| *Shorten the page, and add a summary.* | Rewrote the page, and recomputed all numbers for the new model. A second, independent implementation gave the same results. |
| *Show data from a simulation run.* | Noticed that runs only recorded totals. Extended the model to record the load of the sorter over time, ran the exploration, replayed it with an identical result, and created the figure. |
| *Model the entire warehouse, in a scalable way, and without the exploration module.* | Built the second model with its tests, compared the strategies for 20 shifts, and created the figures. The first figure showed an ordinary shift, in which nothing happened. It was replaced by the worst one, and labeled as such. |

None of the requests says *how*. A request for a figure, for example, turned into a change of the model, a new run and a new analysis. The maintainer decides what is worth building, whether an assumption is acceptable, and what is published.

## Lessons learnt

* **Look for the shared resource.** The chute is not the bottleneck. The conveyor is, as soon as parcels cannot leave it.
* **Extra work can be the cheapest option.** Manual sorting costs time for a few parcels, and saves it for all others.
* **Limiting the inflow is not a cure.** It treats the symptom, a full conveyor, and not the cause.
* **Look at the bad days.** The average shift gives no reason to act.
* **Start small.** The first model has 16 slots and one failure. It was enough to understand the effect, and the large model confirmed it.

## Try it yourself

| Model | Code | How to run it |
| --- | --- | --- |
| Loop sorter | [`LoopSorter.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/parcels/LoopSorter.kt) | `LoopSorterLauncher`, needs Linux or WSL2, see [the example](../examples/loop_sorter.md#run-and-replay) |
| Warehouse | [`ParcelWarehouse.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/parcels/ParcelWarehouse.kt), [tests](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/parcels/ParcelWarehouseTest.kt) | Run configuration `ParcelWarehouse` in IntelliJ, on any system. The figures require R. |

For your own process, start with the [template](https://github.com/holgerbrandl/kalasim-starter). The [Loop Sorter example](../examples/loop_sorter.md#where-else-this-applies) lists other industries with the same pattern, from baggage handling to hospitals.

---

*This article was written by an AI (Claude), with some help from the maintainer of the `kalasim` repository. The AI also wrote the models and their tests, and ran the experiments behind the reported results.*
