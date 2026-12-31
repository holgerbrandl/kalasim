# Loop Sorter

![Circular sorting conveyor with an unavailable chute A, on which parcels recirculate](loop_sorter.png){: .center}

In a busy sorting hub, a loop sorter carries parcels on a circular conveyor past several chutes. These are slides, one for each destination, through which parcels leave the conveyor. Now one of them fails, and its parcels start to recirculate on the conveyor. Should the sorter continue as usual, slow down, or divert parcels to manual sorting?

**Summary**

* This example demonstrates **counterfactual exploration of dynamic systems**: at the moment of the failure, the controller uses [`explore`](../exploration.md) to simulate each response from the current state of the sorter, and commits the best one.
* The repair time is unknown, so each of the 3 strategies is evaluated against 3 repair scenarios.
* Diverting parcels has the lowest expected cost, 39% below continuing as usual. For a short outage, continuing is cheapest.
* The same pattern is found in [many industries](#where-else-this-applies), from baggage handling to semiconductor fabs.

The complete model is available in [`LoopSorter.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/explore/src/test/kotlin/org/kalasim/explore/examples/parcels/LoopSorter.kt). The [case study](../articles/2026-12-20-loop-sorter-case-study.md) extends it to an entire warehouse.

This example is about the right decision after a failure. To see how an entire plant is modeled and animated, from the infeed to the truck, see [Parcel Sorting and Palletizing](parcel_sorting.md#comparison-with-the-loop-sorter).

## Industrial engineering context

A recirculating conveyor is a shared, finite buffer. It decouples induction from the chutes, but only as long as it has free slots. If one outlet fails, three effects reinforce each other:

* **Blocking**: parcels that cannot leave occupy slots, so upstream work has to wait.
* **Rework load**: each recirculation uses conveyor capacity without producing output.
* **Coupling**: products that do not need the failed resource are delayed as well.

This makes the response a control problem. The usual levers are releasing less work (`THROTTLE`), or routing work to an alternative resource at a higher unit cost (`DIVERT`). Which one is better depends on the current work in progress (WIP), the remaining capacity and the repair time. Static capacity calculations do not show how congestion builds up and recovers, but a simulation does.

## The model

Parcels enter a circular conveyor through an induction station and leave through chute A, B or C. A parcel that cannot leave recirculates and occupies a slot until its next attempt. A failure of chute A therefore affects the whole sorter: recirculating A parcels fill the conveyor, until parcels for the healthy chutes can no longer enter.

| Parameter | Value |
| --- | --- |
| Incoming parcels | 2 for A, 1 for B and 1 for C per minute |
| Conveyor capacity | 16 parcels |
| Induction capacity | 5 parcels/minute |
| Chute capacity | 3 parcels/minute per chute |
| Time to first chute / recirculation time | 2 minutes / 3 minutes |
| Failure of chute A | Minute 10 |
| Lookahead horizon | 30 minutes |

The controller can respond in three ways:

| Strategy | Behavior during the outage |
| --- | --- |
| `CONTINUE` | Keep inducting parcels at the normal rate. |
| `THROTTLE` | Reduce induction to one parcel per minute. |
| `DIVERT` | Keep A parcels off the conveyor and manually sort up to one per minute. |

## Exploring alternative futures

The outer `explore` covers the decision, the inner one the uncertain repair time. Each branch advances the entire sorter by 30 minutes and leaves the original trajectory unchanged:

```kotlin
val evaluations = explore(this@Controller, strategies) { strategy ->
    sorter.strategy = strategy

    val outcomes = explore(this@Controller, listOf(2, 10, 20)) { repairMinutes ->
        Repair(sorter, repairMinutes)
        hold(horizon)
        sorter.outcome(before, strategy, repairMinutes)
    }

    Evaluation(strategy, outcomes.map { it.result })
}

val best = evaluations.minBy { it.result.expectedCost }
sorter.strategy = best.alternative
```

The controller commits only the strategy. The repair time remains uncertain when the decision is made.

Outcomes are compared by an illustrative cost in EUR. `parcelMinutes` accumulates the parcels in the sorter at the end of each minute, and `remaining` counts those left at the horizon:

```kotlin
val cost: Double
    get() = 0.2 * parcelMinutes + 0.5 * recirculations +
        2.0 * manual + 5.0 * remaining
```

## Results

The expected cost assumes equally likely repair scenarios:

| Strategy | 2-minute repair | 10-minute repair | 20-minute repair | Expected cost |
| --- | ---: | ---: | ---: | ---: |
| `CONTINUE` | 94.60 | 260.50 | 687.80 | 347.63 |
| `THROTTLE` | 99.40 | 300.50 | 689.40 | 363.10 |
| `DIVERT` | 103.00 | 168.60 | 363.10 | **211.57** |

Each branch also returns the load of the sorter over time, so all nine futures can be compared:

![Waiting parcels and parcels on the conveyor over time, for each strategy and repair time](loop_sorter_files/explored_futures.png)

When continuing, the conveyor is full within four minutes of the failure, and the queue grows quickly. With diversion, the conveyor stays clear during the outage. It only fills up after the repair, when the waiting A parcels enter.

The 20-minute repair shows how the failure spreads:

| Metric | `CONTINUE` | `THROTTLE` | `DIVERT` |
| --- | ---: | ---: | ---: |
| Parcels sorted | 61 | 61 | 96 |
| B and C parcels sorted (healthy chutes) | 32 | 32 | 50 |
| Recirculations | 110 | 80 | 49 |
| Minutes with blocked induction | 19 | 3 | 4 |
| Manually sorted parcels | 0 | 0 | 20 |
| Parcels remaining | 67 | 67 | 32 |

When continuing, the healthy chutes sort only 32 parcels, compared to 50 with diversion. Throttling avoids most of the blocking, but only by holding parcels upstream.

## Run and replay

`LoopSorterLauncher` runs the exploration, which requires Linux or WSL2 and a [suitable JDK](../exploration.md). `LoopSorterReplay` replays the committed trajectory of the latest run in a regular JVM, for example to debug it. `LoopSorterPlots` creates the figure above from the same recording. To replay a single branch instead, see the [worked example](../exploration.md#worked-example-replay-another-speculative-branch-in-the-loop-sorter).

## Where else this applies

The pattern is a shared transport or buffer, several outlets, and a disruption of unknown duration. It is found in many industries. These are starting points for your own model, not case studies:

| Industry | Shared resource | Disruption | Possible responses |
| --- | --- | --- | --- |
| Airport baggage handling | Sorting loop, early bag store | Make-up position fails | Hold bags in the store, sort manually |
| Warehousing and e-commerce | Conveyor loop, AGV or shuttle aisles | Packing station or lift fails | Pause order release, use other stations |
| Semiconductor fabs | Overhead transport, stockers | Tool goes down | Hold lots, use a backup tool |
| Automotive | Paint shop and body buffers | Station stops | Resequence, build other variants |
| Food and beverage | Accumulation tables between machines | Filler or labeler stops | Slow down upstream, switch the line |
| Container terminals | Yard blocks, truck lanes | Crane fails | Limit gate entries, use another block |
| Hospitals | Emergency department beds | Ward cannot admit patients | Open extra beds, redirect arrivals |

Some extensions need only small changes to the model:

* **More outlets or a different product mix**: extend `Destination` and `Arrivals`.
* **Other responses**: add a `Strategy`, for example a second person for manual sorting. `explore` evaluates it along with the others.
* **Random arrivals and repair times**: sample them from [distributions](../basics.md#randomness-distributions), and add several futures per strategy.
* **Repeated decisions**: let the controller explore again every few minutes, instead of only at the time of the failure.

Before such a model supports real decisions, estimate its parameters from your own data, and [validate it against history](../articles/2026-12-20-predict-operational-decisions.md#validate-against-history).

## Lessons learnt

* **A local failure becomes a global one through shared capacity.** Chutes B and C work all the time. Still, with a 20-minute repair, they sort only 32 parcels if the sorter continues as usual, instead of 60 with a quick repair.
* **A better local metric is not a better system.** Throttling cuts the minutes with blocked induction from 19 to 3, but sorts exactly as many parcels as continuing. It moves the queue, and does not add capacity.
* **Protect the shared resource, even at a higher unit cost.** Manual sorting costs an extra EUR 2 per parcel, but results in the lowest total cost for the 10-minute and the 20-minute repair.
* **The best response depends on what you do not know yet.** For a 2-minute repair, continuing is the cheapest option. Comparing all strategies for the same scenarios makes this trade-off visible, and a better estimate of the repair time directly improves the decision.
* **The disruption does not end with the repair.** With diversion, the conveyor only fills up *after* chute A is back, when the waiting parcels are released. The recovery deserves its own strategy.
* **Record how a system evolves, not only its totals.** The totals show which strategy wins. The timeline shows why, and what to improve next.
