# Parcel Sorting and Palletizing

In a distribution center, parcels are packed, sorted by destination and stacked on pallets. On their way, they pass 24 conveyors, a turntable, a shuttle, lifts, a sorter and robots before they are loaded on a truck. Each handover is a potential point of congestion. Where do parcels get stuck, and why?

<div class="video-wrapper">
  <iframe width="700" height="394" src="https://www.youtube.com/embed/vkZvEmQ05tU" title="Parcel Sorting and Palletizing: Simulation with kalasim" frameborder="0" allowfullscreen></iframe>
</div>

The video shows a run of exactly this model. The numbers of the process steps below are the same as in the video.

**Summary**

* Parcels are sorted by destination, and **stacked on pallets by robots**. Vehicles bring full pallets to the wrapper, and trucks pick them up.
* The sorter looks busiest, but **the shuttle is the [bottleneck](#results)**.
* All conveyors are modeled as **chains of zones**, which are [resources](../resource.md) with a capacity of 1. Queues and blocking emerge from this structure without any additional logic.
* Handovers between conveyors and devices follow **two simple rules, which rule out deadlocks**.
* The model publishes its movements as [events](../events.md). They are recorded, and **replayed in the browser** with [PixiJS](https://pixijs.com/).

The complete model is available in [`simulations/parcel-sorting`](https://github.com/holgerbrandl/kalasim/tree/master/simulations/parcel-sorting). For other ways to visualize a simulation, see the article [Discrete-Event Simulation Visualization in 2026](../articles/2026-12-31-des-visualization.md).

!!! note "Not to be confused with the Loop Sorter"

    The [Loop Sorter](loop_sorter.md) is a separate model with a different purpose. See [below](#comparison-with-the-loop-sorter) for a comparison.

## Running the model

A JDK 25 is required. In `simulations/parcel-sorting`, run

```bash
./gradlew run
```

This simulates one hour, starts a local web server, and opens the animation in the browser. The [README](https://github.com/holgerbrandl/kalasim/blob/master/simulations/parcel-sorting/README.md) lists all options, such as the arrival rate or the random seed.

## The process

![Parcel sorting and palletizing in the browser, during a breakdown of the sorter and a palletizer](parcel_sorting_files/viewer.png){: .center}

```mermaid
flowchart LR
    M[1. Merge] --> S[2. Scan] --> P[3. Pack] --> L[4. Lift] --> O[5. Sort] --> A[6. Palletize] --> D[7. Wrap and ship]
    S -->|unreadable| R[Recode] --> P
    O -->|congested| O
```

| Step | What happens | Main parameters |
| --- | --- | --- |
| 1. Merge | Parcels from 3 infeeds compete for the main line | A parcel every 17s per infeed, exponentially distributed |
| 2. Scan | Labels are read. If this fails, the parcel takes a detour to a manual recoding desk | 1s, 5% unreadable, 10s to 30s for recoding |
| 3. Pack | A turntable directs parcels to the cell with the fewest parcels | 7s to 13s |
| 4. Lift | A shuttle collects the parcels from all cells. Two lifts bring them to the mezzanine | 3 m/s, 1.5 m/s |
| 5. Sort | Parcels circulate until they reach the chute of their destination. If it is congested, they take another round | 6 destinations, up to 32 parcels on the loop |
| 6. Palletize | Robots stack parcels on pallets. Each one serves two lanes. AGVs replace full pallets | 3 robots, 12 parcels per pallet, 2 AGVs |
| 7. Wrap and ship | Pallets are wrapped, labeled, and loaded on trucks | 25s for wrapping, 6s for labeling, 3 pallets per truck |

Six machines may fail, on average after 25 minutes. All of them are repaired by the same technician, so a second failure has to wait. All values are illustrative.

## From parcel to pallet to truck

Up to the sorter, everything revolves around single parcels. From then on, the pallet takes over. It is a component with its own process, just like a parcel.

### Stacking parcels

Each destination has its own lane, with a pallet at its end. The first parcel in the lane waits until the pallet is ready, and requests the robot, which it shares with the neighboring lane:

```kotlin
wait(lane.isPalletReady, true)
val pallet = lane.pallet!!

request(robot)
awaitRunning(robot)
moveAll(position, robot.speed, robot)
moveAll(pallet.nextSlot(), robot.speed, robot, this@Parcel)
release(robot)

pallet.parcels += this@Parcel
```

`nextSlot()` provides the position on the pallet. A layer has 3 x 2 parcels, so 12 parcels make two layers. The last parcel closes the lane by changing the [state](../state.md) `isPalletReady`, and activates the pallet.

### Replacing the pallet

The full pallet orders one of two automated guided vehicles (AGVs). The AGV picks it up, and an empty pallet arrives 12 seconds later. Until then, the robot can't stack any parcels for this destination. If the lane fills up in the meantime, parcels take another round on the sorter.

The AGV hands over its load to the pallet line. There is a single transfer station, so the second vehicle may have to wait in the aisle.

### Wrapping, labeling and loading

Pallets advance on the pallet line in the same way as parcels do on any other conveyor. They stop at the wrapper and the labeler, and continue to one of three docks. Each dock serves two destinations.

A truck departs with 3 pallets, which are 36 parcels. The next pallet has to wait until another truck has arrived at the dock.

## Model design

### Claim the next zone first

Each conveyor is divided into zones, which have room for a single parcel. A parcel claims the next zone before it leaves the current one:

```kotlin
suspend fun SequenceScope<Component>.advance(next: Zone, priority: Priority = Priority.NORMAL) {
    request(next, priority = priority)
    zone?.let { awaitRunning(it.belt) }
    awaitRunning(next.belt)
    moveAll(next.position, next.belt.speed, this@Item)
    occupy(next) // releases the previous zone
}
```

If the next zone is occupied, the parcel waits and keeps its own zone, so the one behind it has to wait as well. That's all it takes to model a queue on a conveyor. The [SMT factory](smt_factory.md#boards-are-active-machines-are-not) uses the same principle for circuit boards.

Merging conveyors don't need special treatment either. They simply share a zone, which is requested from both sides. On the sorter loop, circulating parcels have a higher [priority](../resource.md#request-priority) than those which are about to enter.

### Handovers without deadlocks

Whenever something holds one resource while waiting for another, a deadlock is possible. Two rules prevent this:

1. **Destination before transport.** A parcel claims its target zone before it requests the shuttle, a lift or the turntable. A loaded device can thus always be unloaded.
2. **Never fill a loop.** The sorter has 72 zones, but accepts 32 parcels only. There is always a free zone, so the loop keeps moving. For the same reason, recoded parcels return to the main line *behind* the scanner instead of passing it again.

A test confirms this. It overloads the plant for 40 minutes, stops the arrivals, and expects all parcels to end up on a pallet, for several random seeds.

### Breakdowns

Each machine has a [state](../state.md) that tells whether it is running. The failure process changes it, and [requests](../resource.md#request-scope) the technician for the repair:

```kotlin
while(true) {
    hold(timeToFailure(), "operating")
    machine.running.value = false

    request(technicians) {
        hold(repairTime(), "repairing")
    }

    machine.running.value = true
}
```

Parcels `wait()` for this state before they use a machine. A movement that has already started is completed, which is a simplification.

## Visualization

```mermaid
flowchart LR
    M[SortingPlant] -->|PlantEvent| R[Recorder]
    R --> F[parcel-sorting.jsonl]
    F --> S[Web server<br>of the JDK]
    S --> V[Viewer<br>PixiJS]
```

### The model reports movements

Movements are published as custom events at the time of departure. The time of arrival is already known, because it is the end of the following `hold()`:

```kotlin
log(MoveEvent(now, name, from = position, to = to, arrival = now + duration))
hold(duration, "moving")
```

The model does not know who consumes these events. `Recorder` is a regular [event listener](../events.md), which writes them to a file with one JSON object per line. As parcels move from zone to zone, it combines successive movements in the same direction.

```json
{"type":"spawn","t":7.737,"id":"Parcel.2","kind":"parcel","group":4,"at":[0,4,0]}
{"type":"move","t":7.737,"t1":17.737,"id":"Parcel.2","from":[0,4,0],"to":[10,4,0]}
```

The first line of the file contains the layout of the plant. The viewer draws what it finds there, so most changes of the model don't require changes of the viewer.

### The viewer calculates the state at any time

The browser loads the entire recording. For each frame, the viewer looks up the current movement of each parcel, and interpolates its position. It doesn't matter whether time runs forward, backward, or jumps, so the slider is easy to implement.

* Drag to pan, use the mouse wheel to zoom, and press space to pause
* Click a parcel or pallet to trace its route
* Parcels are outlined when they have been waiting for more than 3 seconds
* Red marks above the time slider indicate breakdowns

## Results

In the animation, the sorter attracts most of the attention. However, parcels mainly wait before and after the packers. Are the packers too slow, or the shuttle behind them? An experiment with 20 runs of one hour for each option provides the answer:

| Option | Parcels on conveyors, average | Palletized per hour |
| --- | ---: | ---: |
| As is | 40 | 590 |
| Packers need 20% less time | 47 | 582 |
| Lifts twice as fast | 45 | 590 |
| **Shuttle twice as fast** | **27** | **608** |

The shuttle is the bottleneck. If it is faster, there are a third fewer parcels on the conveyors. The other options have no measurable effect. The [article](../articles/2026-12-31-des-visualization.md#what-the-eye-sees-and-what-it-misses) describes how to get from the animation to this conclusion.

## Comparison with the Loop Sorter

Parcels circulate on a sorting conveyor in the [Loop Sorter](loop_sorter.md) example, too. But it is a different model, which answers a different question:

| | Parcel Sorting and Palletizing | [Loop Sorter](loop_sorter.md) |
| --- | --- | --- |
| Question | Where is the bottleneck of the plant? | A chute has just failed. What is the best response? |
| Purpose | Design and analysis | Decisions during operation |
| Scope | Entire plant, from infeed to truck | A single sorting loop with 3 chutes |
| Level of detail | Each parcel, robot, AGV, pallet and truck, with positions in meters | Number of waiting and circulating parcels, minute by minute |
| Failures | Six machines fail at random | Chute A fails at minute 10 |
| Method | Animation, and separate runs for each option | [`explore`](../exploration.md) simulates each response from the current state |
| Result | The shuttle is the bottleneck | Manual sorting of the affected parcels has the lowest expected cost |

## Limitations

* All devices move with constant speed, without acceleration.
* AGVs may pass through each other. See the [SMT factory](smt_factory.md#transport-with-agvs) for vehicles that avoid collisions.
* The viewer replays a completed run. It is not connected to a running simulation.

## Exercises

* A second technician: Does it reduce congestion, or are overlapping failures too rare?
* A second shuttle: Both would share the same track, so they must not pass each other. How can this be modeled with resources?
* Failed scans: How many unreadable labels can the recoding desk handle, before it blocks the main line?
