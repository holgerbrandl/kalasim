# Parcel Sorting and Palletizing

In a distribution center, parcels are packed, sorted by destination and stacked on pallets. On their way, they pass 24 conveyors, a turntable, a shuttle, lifts, a sorter and robots before they are loaded on a truck. Each handover is a potential point of congestion. Where do parcels get stuck, and why?

<div class="video-wrapper">
  <iframe width="700" height="394" src="https://www.youtube.com/embed/vkZvEmQ05tU" title="Parcel Sorting and Palletizing: Simulation with kalasim" frameborder="0" allowfullscreen></iframe>
</div>

**Summary**

* All conveyors are modeled as **chains of zones**, which are [resources](../resource.md) with a capacity of 1. Queues and blocking emerge from this structure without any additional logic.
* Handovers between conveyors and devices follow **two simple rules, which rule out deadlocks**.
* The model publishes its movements as [events](../events.md). They are recorded, and **replayed in the browser** with [PixiJS](https://pixijs.com/).

The complete model is available in [`simulations/conveyor`](https://github.com/holgerbrandl/kalasim/tree/master/simulations/conveyor). For other ways to visualize a simulation, see the article [Discrete-Event Simulation Visualization in 2026](../articles/2026-12-31-des-visualization.md).

## Running the model

A JDK 25 is required. In `simulations/conveyor`, run

```bash
./gradlew run
```

This simulates one hour, starts a local web server, and opens the animation in the browser. The [README](https://github.com/holgerbrandl/kalasim/blob/master/simulations/conveyor/README.md) lists all options, such as the arrival rate or the random seed.

## The process

```mermaid
flowchart LR
    M[Merge] --> S[Scan] --> P[Pack] --> L[Lift] --> O[Sort] --> A[Palletize] --> D[Ship]
    S -->|unreadable| R[Recode] --> P
    O -->|congested| O
```

| Step | What happens | Main parameters |
| --- | --- | --- |
| Merge | Parcels from 3 infeeds compete for the main line | A parcel every 17s per infeed, exponentially distributed |
| Scan | Labels are read. If this fails, the parcel takes a detour to a manual recoding desk | 1s, 5% unreadable, 10s to 30s for recoding |
| Pack | A turntable directs parcels to the cell with the fewest parcels | 7s to 13s |
| Lift | A shuttle collects the parcels from all cells. Two lifts bring them to the mezzanine | 3 m/s, 1.5 m/s |
| Sort | Parcels circulate until they reach the chute of their destination. If it is congested, they take another round | 6 destinations, up to 32 parcels on the loop |
| Palletize | Robots stack parcels on pallets. Each one serves two lanes | 12 parcels per pallet |
| Ship | AGVs bring full pallets to a pallet line, where they are wrapped, labeled, and loaded on trucks | 2 AGVs, 3 pallets per truck |

Six machines may fail, on average after 25 minutes. All of them are repaired by the same technician, so a second failure has to wait. All values are illustrative.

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
    M[ConveyorPlant] -->|PlantEvent| R[Recorder]
    R --> F[conveyor.jsonl]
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

![Parcel sorting and palletizing in the browser, during a breakdown of the sorter and a palletizer](conveyor_files/viewer.png){: .center}

The browser loads the entire recording. For each frame, the viewer looks up the current movement of each parcel, and interpolates its position. It doesn't matter whether time runs forward, backward, or jumps, so the slider is easy to implement.

* Drag to pan, use the mouse wheel to zoom, and press space to pause
* Click a parcel or pallet to trace its route
* Parcels are outlined when they have been waiting for more than 3 seconds
* Red marks above the time slider indicate breakdowns

## Results

In the animation, the sorter attracts most of the attention. However, parcels mainly wait before and after the packers, and an experiment shows that the shuttle is the bottleneck. The [article](../articles/2026-12-31-des-visualization.md#what-the-eye-sees-and-what-it-misses) describes how to get from the animation to this conclusion.

## Limitations

* All devices move with constant speed, without acceleration.
* AGVs may pass through each other. See the [SMT factory](smt_factory.md#transport-with-agvs) for vehicles that avoid collisions.
* The viewer replays a completed run. It is not connected to a running simulation.

## Exercises

* A second technician: Does it reduce congestion, or are overlapping failures too rare?
* A second shuttle: Both would share the same track, so they must not pass each other. How can this be modeled with resources?
* Failed scans: How many unreadable labels can the recoding desk handle, before it blocks the main line?
