# Gas Station

This example models a gas station and cars that arrive at the station for refueling.

Covers:

* [Depletable Resources](../resource.md#depletable-resources)
* Process Interaction, in particular [waiting](../component.md#wait) for other processes

The gas station has a limited number of fuel pumps, and a fuel tank that is shared between the fuel pumps. The gas pumps are modeled as `Resource`. The shared fuel tank is modeled with a `DepletableResource`.

![Vintage Gas Pump](Vintage_Gas_Pump_Unsplash.jpg){: .center}

<p align="center">
<i><a href="https://commons.wikimedia.org/wiki/File:Vintage_Gas_Pump_(Unsplash).jpg">Vintage Gas Pump</a>, (CC0 1.0)</i>
</p>


Vehicles arriving at the gas station first request a fuel pump from the station. Once they acquire one, they try to take the desired amount of fuel from the fuel pump. They leave when they are done.

The gas stations fuel level is regularly monitored by gas station control. When the level drops below a certain threshold, a tank truck is called to refuel the gas station itself.


The example is a true classic and its implementation below was adapted from [salabim](https://github.com/salabim/salabim/blob/master/sample%20models/Gas%20station.py)'s and [SimPy](https://simpy.readthedocs.io/en/latest/examples/gas_station_refuel.html)'s gas stations.

To begin with, we declare required dependencies. Only `kalasim` (for obvious reasons) and its module for [kravis](https://github.com/holgerbrandl/kravis) (for visualization) are needed here.


```kotlin
@file:DependsOn("com.github.holgerbrandl:kalasim:1.3.6")
@file:DependsOn("com.github.holgerbrandl:kalasim-kravis:1.3.6")
```

Next, we import required classes.


```kotlin
import org.kalasim.*
import org.kalasim.monitors.printHistogram
import org.kalasim.plot.kravis.display
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import kotlin.time.Duration.Companion.seconds
```

The configuration and constants of the simulation model are grouped into a dedicated section.


```kotlin
val GAS_STATION_SIZE = 200.0  // liters
val THRESHOLD = 25.0  // Threshold for calling the tank truck (in %)
val FUEL_TANK_SIZE = 50.0  // liters
val FUEL_TANK_LEVEL_RANGE = 5..25
val REFUELING_SPEED = 2.0  // liters / second
val TANK_TRUCK_TIME = 300.seconds  // Time it takes the tank truck to arrive
val INTER_ARRIVAL_TIME_RANGE = 10..100  // Create a car every [min, max] seconds
val SIM_TIME = 20000.seconds  // Simulation time
```

Now, we implement the domain model by detailing out the [lifecycle processes](../component.md#process-definition) of the cars and the gasoline trucks.


```kotlin
val FUEL_TANK = "fuel_pump"

/** Arrives at the gas station after a certain delay and refuels it.*/
class TankTruck : Component() {
    val fuelPump: DepletableResource by inject(qualifier = named(FUEL_TANK))

    val unloaded = State(false)

    override fun process() = sequence {
        hold(TANK_TRUCK_TIME)

        // fill but cap when tank is full
//        put(fuelPump, quantity = GAS_STATION_SIZE, capacityLimitMode = CapacityLimitMode.CAP)

        // same effect, but different approach is to refill the missing quantity
        put(fuelPump, quantity = fuelPump.capacity - fuelPump.level)
        unloaded.value = true
    }
}

/** A car arrives at the gas station for refueling.
*
* It requests one of the gas station's fuel pumps and tries to get the
* desired amount of gas from it. If the stations reservoir is
* depleted, the car has to wait for the tank truck to arrive.
*/
class Car(
    val tankSize: Double = FUEL_TANK_SIZE,
) : Component() {

    // Sample an initial level
    val fuelTankLevel = discreteUniform(FUEL_TANK_LEVEL_RANGE)()

    // Resolve dependencies
    val fuelPump = get<Resource>()
    val stationTank: DepletableResource by inject(qualifier = named(FUEL_TANK))

    override fun process() = sequence {
        request(fuelPump, description = "waiting for free pump") {
            val litersRequired = tankSize - fuelTankLevel

            take(stationTank, quantity = litersRequired)
            hold((litersRequired / REFUELING_SPEED).seconds)
        }
    }
}

```

To conclude the implementation, we bind domain entities into simulation environment. To do so we add a [component generator](../component.md#component-generator) to provide new customers, and an anonymous component to realize a control process that will order a new tank truck if the station starts running low on gasoline supply.


```kotlin
class GasStation : Environment() {
    val tank = dependency(qualifier = named(FUEL_TANK)) { DepletableResource(FUEL_TANK, GAS_STATION_SIZE) }

    val fuelPumps = dependency { Resource(capacity = 2) }

    init {
        // Generate new cars that arrive at the gas station.
        ComponentGenerator(iat = with(INTER_ARRIVAL_TIME_RANGE) { uniform(first, last).seconds }) { Car() }

        //Periodically check the level of the *fuel_pump* and call the tank truck if the level falls below a threshold.
        object : Component("gas_station_control") {
            override fun repeatedProcess() = sequence {
                // Order a new truck if the station runs out of fuel
                if(tank.level / tank.capacity * 100 < THRESHOLD) {
                    log("Running out of fuel (remaining ${tank.level}). Ordering new fuel truck...")
                    wait(TankTruck().unloaded, true)
                }

                hold(10.seconds) // check every 10 seconds
            }
        }
    }
}
```

!!! note

    When defining this model in a Kotlin script or notebook, the anonymous component may be rejected by the compiler, because it is nested in another class (see this [issue](https://github.com/Kotlin/kotlin-jupyter/issues/126)). The model runs without any problems as regular Kotlin program, see [`GasStation.kt`](https://github.com/holgerbrandl/kalasim/blob/master/modules/notebook/src/test/kotlin/org/kalasim/examples/gasstation/GasStation.kt).

Here, we use both lazy injection with `inject<T>()` and instance retrieval with `get<T>()`. For details see [koin reference](https://insert-koin.io/docs/reference/koin-core/injection-parameters)


Let's run the simulation


```kotlin
val gasStation = GasStation()

gasStation.run(SIM_TIME)
```

## Analysis

To analyze the dynamics of the model, we first inspect the fuel level of the station.


```kotlin
val tank = gasStation.tank

// print some stats
tank.levelTimeline.printHistogram()

tank.levelTimeline.display()
```

```
Summary of: 'Level of fuel_pump'
{"duration":"5h 33m 20s","min":2,"max":200,"mean":26.266,"standard_deviation":29.912}
Histogram of: 'Level of fuel_pump'
              bin | entries |  pct |
[2.00, 21.80]     |     578 |  .58 | ***********************
[21.80, 41.60]    |     316 |  .32 | *************
[41.60, 61.40]    |      31 |  .03 | *
[61.40, 81.20]    |      20 |  .02 | *
[81.20, 101.00]   |      13 |  .01 | *
[101.00, 120.80]  |       8 |  .01 |
[120.80, 140.60]  |      28 |  .03 | *
[140.60, 160.40]  |       3 |  .00 |
[160.40, 180.20]  |       1 |  .00 |
[180.20, 200.00]  |       2 |  .00 |
```

![Fuel level over time](gas_station_files/tank_level.jpg)

The station is running low on fuel most of the time. While the truck is on its way, cars have to wait at the pumps. Once it has arrived, the waiting cars consume most of its delivery right away.

Also inspect if the gas station is equipped with enough gas pumps to serve customers


```kotlin
gasStation.fuelPumps.claimedTimeline.statistics()
```

```json
{
  "duration": "5h 33m 20s",
  "min": 0,
  "max": 2,
  "mean": 1.968,
  "standard_deviation": 0.23
}
```

Both pumps are occupied almost all the time. However, this is not due to a lack of pumps, but mostly because cars are waiting for fuel while blocking a pump.

## Conclusion

In this example we have explored how a [depletable resource](../resource.md#depletable-resources) can be consumed by multiple clients.
