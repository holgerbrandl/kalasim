# SMT Factory

How many circuit boards can an electronics factory produce per hour, if machines fail, products change, and components need to be delivered in time?

Surface-mount technology (SMT) lines assemble circuit boards automatically. The machines of a line are tightly coupled by short conveyors. So if one of them stops, its neighbors run out of work, or can't get rid of it, within a few minutes. This makes it difficult to predict the output from the data of the individual machines.

**Summary**

* This example models a line as a **chain of zones**, each of which is a [resource](../resource.md) with a capacity of 1. Blocking and starvation emerge from this structure without any additional logic.
* Circuit boards are the active [components](../component.md). Machines are passive and just have a [state](../state.md).
* Automated guided vehicles (AGVs) supply the lines with material, and use the same zone concept to avoid collisions.
* Layout and behavior are generated from master data, so the same model covers a single line as well as an entire factory.

The complete model is available in [`simulations/smt-factory-omniverse`](https://github.com/holgerbrandl/kalasim/tree/master/simulations/smt-factory-omniverse/src/main/kotlin/org/kalasim/demo/smt). A [video](https://www.youtube.com/watch?v=0TSA_eW4vJU) shows it in 3D, and an [article](../articles/2026-12-31-omniverse-visualization.md) explains how the scene is generated from the simulation.

## The production process

```mermaid
flowchart LR
    Loader --> Printer --> SPI --> P1[Placer 1] --> P2[Placer 2] --> Oven[Reflow oven] --> AOI --> Unloader
    Store[(Material store)] -. bare boards .-> Loader
    Store -. components .-> P1
    Store -. components .-> P2
    Unloader -. finished boards .-> Store
```

Dashed lines are transports by AGVs. All other connections are conveyors.

| Station | Task | Processing time | Changeover | Mean time between failures / to repair |
| --- | --- | ---: | ---: | ---: |
| Loader | Takes bare boards from a magazine | 8s | | |
| Printer | Prints solder paste | 18s | 60s | 90min / 4min |
| SPI | Inspects the solder paste | 14s | | |
| Placer 1 | Places components | 24s | 90s | 60min / 3min |
| Placer 2 | Places components | 23s | 90s | 60min / 3min |
| Reflow oven | Melts the solder | 240s | | |
| AOI | Inspects the finished board | 16s | | |
| Unloader | Collects boards in a magazine | 8s | | |

These values are illustrative. They are defined in `stations.csv` along with the dimensions of the machines. Another file, `products.csv`, lists the products with their lot size, and a factor for the processing time of the placers.

A few rules complete the picture:

* A magazine contains 20 boards of the same product. A box with components is sufficient for 40 boards.
* The product of each lot is selected randomly. A changeover is needed whenever a station gets a board of a different product.
* Processing times vary by up to 5%.
* Stations fail only while they are processing. After the repair, processing is continued.

## Model design

### Entities

```mermaid
classDiagram
    direction TB

    class SmtFactory {
        <<Environment>>
        masterData: MasterData
        completedBoards: Map
    }
    class Hall {
        zones: Map~LaneNode, Resource~
        supplyPlaces: Map~LoadPlace, Resource~
        finishedPlaces: Map~LoadPlace, Resource~
    }
    class Line {
        zones: List~Resource~
        outputOccupied: State~Boolean~
        launchBoard()
    }
    class Station {
        data: StationData
        state: State~EquipmentState~
        product: ProductData
        timeToFailure: Duration
    }
    class MaterialSupply {
        current: Load
        nextLoad: State~Load~
        takeUnit()
        replace()
    }
    class Board {
        <<Component>>
        product: ProductData
        process()
    }
    class Agv {
        <<Component>>
        state: State~EquipmentState~
        process()
    }
    class Dispatcher {
        pending: Queue~TransportTask~
        idle: List~Agv~
        submit(TransportTask)
    }
    class SupplyOrder {
        <<Component>>
        process()
    }
    class CollectionOrder {
        <<Component>>
        process()
    }
    class TransportTask {
        load: Load
        from: LoadPlace
        to: LoadPlace
    }

    SmtFactory *-- "1..*" Hall
    Hall *-- "1..10" Line
    Hall *-- "2..11" Agv
    Hall *-- "1" Dispatcher
    Line *-- "2..*" Station
    Line *-- "1..*" MaterialSupply
    Line "1" <-- "*" Board : passes
    Board ..> Station : is processed by
    Board ..> MaterialSupply : consumes
    MaterialSupply ..> SupplyOrder : creates
    Line ..> CollectionOrder : creates
    SupplyOrder ..> TransportTask : submits
    CollectionOrder ..> TransportTask : submits
    Dispatcher o-- "*" TransportTask
    Agv ..> Dispatcher : gets tasks from
```

<p align="center">
<i>Entities of the model. Those marked as Component have a process definition.</i>
</p>

Just four entities are active. All others are passive objects, resources or states:

| Element | Modeled as | Reasoning |
| --- | --- | --- |
| Board | [Component](../component.md) | Experiences the entire process, and thereby connects all stations |
| AGV | Component | Decides on its own what to do next |
| Supply order, collection order | Component | Wait for a free place in the store independently of the line |
| Position on a conveyor or in a machine | [Resource](../resource.md) | Has room for a single board |
| Position on an AGV lane, place in the store | Resource | Has room for a single AGV or load |
| Condition of stations and AGVs | [State](../state.md) | Is recorded over time for later analysis |
| Material at a machine, occupied output | State | Boards need to `wait()` for it |
| Station, material supply | Regular class | Has data, but no behavior of its own |

### Boards are active, machines are not

An obvious alternative would be to model each machine as a component, which takes boards from an input queue and puts them into an output queue. However, there is hardly any space between the machines of an SMT line. A machine can't start with the next board until the previous one has moved on.

With active boards, this comes for free. A board claims the next zone before it releases its current one. The [process definition](../component.md#process-definition) of a board is essentially a loop over the zones of the line (abridged):

```kotlin
override fun process() = sequence {
    request(line.zones.first())
    takeBoardFromMagazine()

    for(index in zones.indices) {
        line.stationAt(index)?.let { process(it) }

        if(index == zones.lastIndex) break

        request(line.zones[index + 1]) // wait until there is room for the board
        advance(index)                 // hold for the duration of the transport
        release(line.zones[index])     // make room for the next board

        if(index == 0) line.launchBoard()
    }

    release(line.zones.last())
}
```

If a placer fails, the board inside keeps its zone. The board behind it can't continue, and keeps its own zone as well. The congestion spreads upstream until the loader is blocked. After the repair, it resolves in the same way.

Zones are released with an explicit [`release()`](../resource.md#unscoped-usage) instead of a [request scope](../resource.md#request-scope), because the claims for two consecutive zones overlap.

The first station determines when boards enter the line: Each board launches its successor once it has left the loader. There is no arrival process, as the line always works at full capacity.

### Failures and changeovers

Failures depend on the processing time. A machine without work does not fail. Therefore, each station keeps track of the remaining processing time until its next failure:

```kotlin
while(timeToFailure < remaining) {
    hold(timeToFailure)
    remaining -= timeToFailure

    station.state.value = Down
    hold(exponential(data.mttr).sample())

    station.state.value = Processing
    timeToFailure = exponential(data.mtbf).sample()
}

station.timeToFailure = timeToFailure - remaining
hold(remaining)
```

As failures occur during processing only, they can be part of the board's process. There is no need to [interrupt](../component.md#interrupt) it.

### The reflow oven

The oven is different from all other stations, because boards are processed while they are transported. It is 6m long and divided into 12 zones of 0.5m. A board needs 20s for each of them, which adds up to 240s.

If zones were released after the transport as usual, each of them would be occupied for 40s, i.e. while a board is entering and while it is leaving. The oven would limit the line to a board every 40s, although it could process a lot more.

All boards in the oven move at the same speed. So it's safe to let the next one follow immediately, and a zone is released *before* the transport starts:

```kotlin
if(insideOven) release(line.zones[index])
advance(index)
if(!insideOven) release(line.zones[index])
```

Now, the oven accepts a new board about every 21s.

### Material supply

Loader and placers are supplied according to the two-bin principle: One load is in use, while the next one is waiting at the machine. As soon as the machine takes the second load, a replacement is ordered. If it arrives too late, the station is starved:

```kotlin
if(supply.nextLoad.value == null) {
    station.state.value = Starved
    wait(supply.nextLoad) { it != null }
}
```

The order is a component of its own. It requests a free place in the store, provides the load there, and submits a `TransportTask` to the dispatcher. It works the other way round for finished magazines.

### Transport with AGVs

Each hall has one AGV more than lines. Their process is a simple loop:

1. Get the oldest task from the dispatcher and execute it.
2. If there is none, return to the parking position. If a new task arrives in the meantime, stop at the next node and go back to step 1.
3. Once parked, [`passivate()`](../component.md#passivate) until the dispatcher wakes up the closest idle AGV with [`activate()`](../component.md#activate).

The lanes are modeled as a network of nodes, each of which is a resource. In the same way as boards, AGVs claim the next node before they release the current one. So they never collide.

!!! note "Why don't the AGVs block each other?"

    When vehicles hold one resource while waiting for the next, a deadlock is possible: If all nodes of a loop are occupied, nobody can move. The model rules this out by design. All lanes are one-way, and the fleet of a hall is smaller than the number of nodes in its shortest loop. In addition, orders reserve a free place at the destination before they are submitted, so that AGVs never need to wait for one.

### From a line to a factory

The layout is generated from master data. Zones, lanes, parking positions and the store follow from the dimensions of the stations and the number of lines. Another machine is just another row in `stations.csv`.

Up to 10 lines share a hall with its own store, dispatcher and AGVs. Larger factories consist of several independent halls. This limits traffic, and ensures that the reasoning about deadlocks also applies to large factories.

## Running the model

```kotlin
val masterData = MasterData.load(Path("masterdata"))
val factory = SmtFactory(masterData, numLines = 1)

factory.run(24.hours)

println(factory.completedBoards)
```

The model can also be started from the command line in `simulations/smt-factory-omniverse`:

```bash
./gradlew run --args="lines=1 duration=24h"
```

## Results

Without any disturbances, the output is determined by the slowest station. Placer 1 needs 23.3s per board on average across all products. Another 6s are needed to replace the finished board with the next one. This results in a cycle time of 29.3s, or 123 boards per hour.

What remains of it in practice? The following table shows the output of a single line, based on 10 simulated days for each case:

| Scenario | Boards per hour | Range |
| --- | ---: | ---: |
| No failures, no changeovers | 121.9 | 120.8 - 123.1 |
| Changeovers only | 114.1 | 111.0 - 117.3 |
| Failures only | 113.0 | 108.9 - 116.3 |
| Failures and changeovers | 104.8 | 101.8 - 108.3 |

The first scenario confirms the calculation. The small difference is mainly due to the first minutes, because each day starts with an empty line. Failures and changeovers have a similar impact, and reduce the output by 14% in total.

As the condition of each station is a `State`, its [timeline](../state.md#metrics) reveals where time is lost. The table shows the share of time in the last scenario:

| Station | Processing | Blocked | Idle | Changeover | Down |
| --- | ---: | ---: | ---: | ---: | ---: |
| Loader | 23.5% | 76.2% | | | |
| Printer | 54.1% | 34.0% | 6.5% | 2.5% | 3.0% |
| SPI | 41.2% | 50.4% | 8.4% | | |
| **Placer 1** | **77.4%** | 4.6% | 10.7% | 3.7% | 3.4% |
| Placer 2 | 74.7% | | 18.1% | 3.7% | 3.4% |
| Reflow oven | 96.6% | | 3.4% | | |
| AOI | 51.5% | | 48.5% | | |
| Unloader | 23.3% | | 76.4% | | |

Remaining shares of up to 0.3% are due to material handling. This is the typical pattern of a bottleneck: Stations before placer 1 are blocked, whereas those behind it are waiting for work. The oven is not a bottleneck despite its high share, because it can process several boards at once. The loader was practically never starved, so the AGVs are fast enough.

## Limitations

* The inspections never reject a board, so there is no scrap or rework.
* The oven has no temperature profile. Changeovers and failures are not supported for ovens, and boards that get stuck inside are not damaged.
* Repairs start immediately, as technicians are not modeled.
* The store never runs out of material, and AGVs don't need to be charged.
* Products are selected randomly instead of following a production plan.

## Exercises

* Changeover of the oven: Before a product with a different temperature profile can enter, the oven needs to run empty and to heat up or cool down. Hint: The oven now has a behavior of its own, so it should become a component.
* Technicians: Model them as a resource that is shared by all lines. How many are needed for 10 lines?
* Lot sizes: What is the impact of `magazines_per_lot` on the output?
