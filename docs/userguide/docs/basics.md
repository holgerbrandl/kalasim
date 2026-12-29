The beauty of discrete event simulation is its very limited vocabulary which still allows expressing complex system dynamics. In essence, `kalasim` relies on just a handful of elements to model real-world processes.

* [Components](component.md)
* [Resources](resource.md)
* [States](state.md)
* [Collections](collections.md)
* [Generators](component.md#component-generator)


## Simulation Environment

All entities in a simulation are governed by an environment context. Every simulation lives in exactly one such environment. The environment provides means for [controlled randomization](#randomness-distributions) and [dependency injection](#dependency-injection), and most importantly manages the [event queue](#event-queue).

The environment is an instance of `org.kalasim.Environment`. It is usually created with the builder `createSimulation`:

```kotlin
val sim: Environment = createSimulation {
    // enable logging of built-in simulation metrics
    enableComponentLogger()

    // Create simulation entities in here
    Car()
    Resource("Car Wash")
}

sim.run(5.minutes)
```

Within its environment, a simulation contains one or multiple [components](component.md) with [process definitions](component.md#process-definition) that define their behavior and interplay with other simulation entities.

Very often, it is convenient to define a custom environment, which provides direct access to its parameters and simulation entities:

```kotlin
class MySim(val numCustomers: Int = 5) : Environment() {
    val customers = List(numCustomers) { Customer(it) }
}

val sim = MySim(10)
sim.run()

// analyze customers
sim.customers.first().stateTimeline.printHistogram()
```

## Running a simulation

In a discrete event simulation, a clear distinction is made between real time and simulation time. With *real time* we refer to the wall-clock time. It represents the execution time of the experiment. The *simulation time* is an attribute of the simulator. It is available as `now`, and is of type `SimTime`, which is an alias for `kotlin.time.Instant`. By default, a simulation starts at `1970-01-01T00:00:00Z`. Another time can be configured with `createSimulation(startDate = ...)`.

As shown in the example above, a simulation is usually started with `sim.run(duration)`, where `duration` is an instance of `kotlin.time.Duration`. The simulation will progress by this duration, and may be continued by calling `run` again. By doing so, we may stop right in the middle of a [process](component.md#process-interaction).

```kotlin
sim.run(2.hours)

sim.run(1.4.days) // fractionals are supported as well
sim.run(until = sim.now + 3.hours) // run until a given simulation time

sim.run() // run until the event queue is empty
```

Events that are scheduled exactly for the end of the run are still executed.

!!! warning
    `run()` without arguments will not return if the event queue never becomes empty. This is the case if a model contains infinite processes, such as a [repeated process](component.md#2-extend-repeatedprocess) or an unlimited [component generator](component.md#component-generator).

For backward compatibility, and to write down examples without any specific time dimension, time can also be expressed in _ticks_. The duration of a tick is defined by the `tickDurationUnit` of the environment, which defaults to minutes. This API is deprecated, because the unit is not evident when reading the code.

```kotlin
sim.run(23) // run for 23 ticks

sim.run(until = sim.asSimTime(42)) // run until 42 ticks after the start of the simulation
```

!!! tip
    A component can always stop the current simulation by calling `stopSimulation()` in its [process definition](component.md#process-definition). See [here](https://github.com/holgerbrandl/kalasim/blob/master/src/test/kotlin/org/kalasim/examples/api/StopSimulation.kt) for a fully worked out example.


## Event Queue

The core of `kalasim` is an event queue ordered by scheduled execution time, that maintains a list of events to be executed. To provide good insert, delete and update performance, `kalasim` is using a [`PriorityQueue`](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/PriorityQueue.html) internally. Technically, event execution refers to the continuation of a component's [process definition](component.md#process-definition). Components are scheduled either actively by themselves, for example with [`hold`](component.md#hold), or passively by others, for example when a requested resource becomes available.

<figure>
  <img src="../basics_images/event_loop.svg"  alt="kalasim event model"/>
  <figcaption>kalasim Execution Model</figcaption>
</figure>


## Execution Order

In the real world, events often appear to happen *at the same time*. However, in fact events always occur at slightly differing times. Clearly the notion of *same* depends on the resolution of the used time axis. Birthdays will happen on the *same day* whereas the precise birth events will always differ in absolute timing.

Even if real-world processes may run "in parallel", a simulation is processed sequentially and deterministically. With the same random generator initialization, you will always get the same simulation results when running your simulation multiple times.

Although simulation time has a very high resolution, events will inevitably arise that are scheduled for the *same time*. Because of its single-threaded, deterministic execution model (like most DES frameworks), `kalasim` processes events sequentially – one after another. If two events with the same priority are scheduled for the same time, the one scheduled first will also be processed first (FIFO).

As pointed out in [Ucar, 2019](https://www.jstatsoft.org/article/view/v090i02), there are many situations where such simultaneous events may occur in simulation. To provide a well-defined behavior in such situations, [interaction methods](component.md#process-interaction) support user-provided schedule priorities. Events with higher priority are executed first if multiple events are scheduled for the same simulation time.

* `hold` and `activate` support a `priority` for the scheduled continuation of the process.
* `request` and `wait` support a `failPriority` for the timeout event. In contrast, the `priority` of a `request` defines the [order of requests](resource.md#request-priority) for the same resource.

There are different predefined priorities which correspond to the following sort levels

* `LOWEST` (-20)
* `LOW` (-10)
* `NORMAL` (0)
* `IMPORTANT` (20)
* `CRITICAL` (30)

The user can also create more fine-grained priorities with `Priority(23)`.

In contrast to other DES implementations, the user does not need to make sure that a resource `release()` is prioritized over a simultaneous `request()`. Pending requests are automatically re-evaluated when a resource is released.

So the key points to recall are

* Real world events may appear to happen at the same discretized simulation time
* Simulation events are processed one after another, even if they are scheduled for the same time
* Race conditions between events can be avoided by setting a `priority`


## Configuring a Simulation

To minimize initial complexity when creating an environment, some options can be enabled within the scope of an environment

* `enableTickMetrics()` - See [tick metrics](advanced.md#operational-control)
* `enableComponentLogger()` - Enable the [component logger](events.md#component-logger) to track component status
* `enableEventLog()` - Enable the [event log](events.md#event-log) to record all events

## Dependency Injection

`kalasim` is building on top of [koin](https://insert-koin.io/) to inject dependencies between elements of a simulation. This allows creating simulation entities such as resources, components or states conveniently without passing around references.

```kotlin
class GasStation : Resource()
class TrafficLight : State<String>("red")

class Car : Component() {

    // resolve the dependency when it is used for the first time
    val gasStation by inject<GasStation>()

    override fun process() = sequence {
        // resolve the dependency immediately
        val trafficLight = get<TrafficLight>()
        wait(trafficLight, "green")

        request(gasStation) {
            hold(2.minutes, "refill")
        }
    }
}

createSimulation {
    dependency { TrafficLight() }
    dependency { GasStation() }

    Car()
}
```

As shown in the example, the user can simply pull dependencies from the simulation environment using `get<T>()` or `inject<T>()`. The latter needs to be imported with `import org.koin.core.component.inject`. Dependencies must be registered with `dependency { ... }` before they are resolved.

Just one dependency can be registered per type. To register several dependencies of the same type, either define a subclass for each of them, or distinguish them with qualifiers:

```kotlin
class Car : Component() {

    val gasStation1: GasStation by inject(qualifier = named("gas_station_1"))
    val gasStation2: GasStation by inject(qualifier = named("gas_station_2"))

    override fun process() = sequence {
        // use the first gas station that is available
        request(gasStation1, gasStation2, oneOf = true) {
            hold(2.minutes, "refill")
        }
    }
}

createSimulation {
    dependency(qualifier = named("gas_station_1")) { GasStation() }
    dependency(qualifier = named("gas_station_2")) { GasStation() }

    Car()
}
```

New simulation entities also need to know their environment. It is resolved automatically from a thread-local `DependencyContext`, which is set when creating a new `Environment`, and restored when calling `run()`. Typically, this is fully transparent to the user. If needed, the environment can also be provided explicitly:

```kotlin
createSimulation {
    // implicit context provisioning (recommended)
    val inUse = State(true)

    // explicit context provisioning
    val inUse2 = State(true, envProvider = WrappedProvider(this))
}
```

The latter is usually neither needed nor recommended. A notable exception is when multiple environments are created in the same thread: New entities will be associated with the environment that was created or run most recently, unless specified otherwise.

### Threadsafe Registry

Because the dependency context is [thread-local](https://www.baeldung.com/java-threadlocal), `kalasim` allows for parallel simulations. That means, that even when running multiple simulations in parallel in different threads, the user does not have to provide an environment when creating new simulation entities (such as [components](component.md)).

For a simulation example with multiple parallel `Environment`s see [ATM Queue](examples/atm_queue.md#parallel-whatif)

### Simple Types

To inject simple variables such as numbers or strings, consider using a wrapper class. This avoids ambiguity, because dependencies are resolved by their type. Example

```kotlin
//{!api/SimpleInject.kts!}
```

For details about how to use lazy injection with `inject<T>()` and instance retrieval with `get<T>()` see [koin reference](https://insert-koin.io/docs/reference/koin-core/injection-parameters).

Examples

* [Traffic](examples/traffic.md)
* [Car Wash](examples/car_wash.md)
* [Gas Station](examples/gas_station.md)

## Randomness & Distributions

Experimentation in a simulation context relates to a large part to controlling randomness. With `kalasim`, this is achieved by using probabilistic [distributions](https://commons.apache.org/proper/commons-math/userguide/distribution.html) which are internally backed by [apache-commons-math](https://commons.apache.org/proper/commons-math/).

When creating a new simulation [environment](#simulation-environment), the user can provide a random seed, which is used to initialize the random generator of the simulation. The outcome of a simulation experiment will be the same if the same seed is being used. By default, `kalasim` is using a fixed seed of [`42`](https://en.wikipedia.org/wiki/42_(number)#The_Hitchhiker's_Guide_to_the_Galaxy). Setting a seed is in particular useful when running a simulation repetitively (possibly with [parallelization](examples/atm_queue.md)).

```kotlin
createSimulation(randomSeed = 123) {
    // the random generator of the simulation is used
    // automatically when creating distributions
    val normDist = normal(2)

    // sample the distribution
    val value: Double = normDist()
}
```

As shown in the example, distributions can be sampled with [invoke](https://kotlinlang.org/docs/operator-overloading.html#invoke-operator) `()`.

!!! important
    To benefit from controlled randomization, create distributions within the context of an `Environment` or a simulation entity, such as a [component](component.md). `kalasim` needs this context to associate the random generator of the simulation.

Controlled randomization is a **key** aspect of every process simulation. Make sure to always strive for reproducibility by not using randomization outside the [simulation context](#simulation-environment). For use cases not covered by distributions, such as shuffling a list, use the environment's `random`, which is an instance of `kotlin.random.Random`.


### Continuous Distributions

All distribution functions are defined as extension functions of `org.kalasim.SimContext`. This makes them accessible in [environment definitions](#simulation-environment), all simulation entities, as well as [process definitions](component.md#process-definition).

#### Numeric Distributions

The following continuous distributions can be used to model randomness in a simulation model

* `uniform(lower = 0, upper = 1)`
* `exponential(mean)`
* `normal(mean = 0, sd = 1, rectify = false)`
* `triangular(lowerLimit, mode, upperLimit)`
* `constant(value)`

Where shown, default values are used if a parameter is omitted.

The normal distribution can be [rectified](https://en.wikipedia.org/wiki/Rectified_Gaussian_distribution) with `rectify = true`, effectively replacing negative samples with 0. This allows for zero-inflated distribution models under controlled randomization, and is useful to model quantities which can not be negative, such as durations.

#### Constant Random Variables

The API also allows to model [constant random variables](https://en.wikipedia.org/wiki/Degenerate_distribution) using `constant(<some-value>)`. This is useful wherever a distribution is expected, but no randomness is wanted. E.g. consider a component generator with a fixed inter-arrival time:

```kotlin
ComponentGenerator(iat = constant(3.minutes)) { Customer() }
```

#### Duration Distributions

Typically, randomization in a discrete event simulation is realized by stochastic sampling of time durations. To provide a type-safe API for this very common use case, all continuous distributions can also be created from a `kotlin.time.Duration`. Examples:

```kotlin
// Create a uniform distribution between 3 days and 4 days and a bit
val timeUntilArrival = uniform(lower = 3.days, upper = 4.days + 2.hours)

// We can sample distributions by using invoke, that is ()
val someTime: Duration = timeUntilArrival()

// Other distributions that support the same style
exponential(mean = 3.minutes)

normal(mean = 10.days, sd = 1.hours, rectify = true)

triangular(lowerLimit = 0.days, mode = 2.weeks, upperLimit = 60.days)

constant(42.days)
```

A typical usage is to sample the duration of an activity:

```kotlin
class Clerk : Component() {
    val serviceTime = exponential(mean = 5.minutes)

    override fun repeatedProcess() = sequence {
        hold(serviceTime(), "serving customer")
    }
}
```

An exponential distribution can also be defined by its rate. For example, `exponential(2.perHour)` models 2 events per hour on average. Likewise, `perMinute` and `perSecond` are supported.

!!! tip
    In addition to dedicated duration distributions, all numeric distributions can be converted to duration distributions using the suffixes `seconds`, `minutes`, `hours` and `days`. E.g. `normal(23).days`


### Enumerations

Very often when working out simulation models, there is a need to sample with controlled randomization from discrete populations, such as integer ranges, IDs, enums or collections. `kalasim` supports integer distributions, uuid-sampling, as well as type-safe enumeration-sampling.

* `discreteUniform(lower, upper)` - Uniformly distributed integers in the provided interval, including both bounds
* `binomial(trials, probability)` - The number of successes in a series of independent trials
* `uuid()` - Creates a random-controlled - i.e. deterministic - [universally unique ID](https://en.wikipedia.org/wiki/Universally_unique_identifier) (backed by [`java.util.UUID`](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/UUID.html))

Apart from numeric distributions, distributions over arbitrary types are supported with `enumerated()`. This does not just work with [`enums`](https://kotlinlang.org/docs/enum-classes.html) but with arbitrary types including [data classes](https://kotlinlang.org/docs/data-classes.html).

```kotlin
enum class Fruit { Apple, Banana, Peach }

// create a uniform distribution over the fruits
val fruit = enumerated(Fruit.Apple, Fruit.Banana, Fruit.Peach)
// sample the fruits
val aFruit: Fruit = fruit()

// create a non-uniform distribution over the fruits
val biasedFruit = enumerated(mapOf(Fruit.Apple to 0.7, Fruit.Banana to 0.1, Fruit.Peach to 0.2))
// sample the distribution
biasedFruit()
```

!!! warning
    Weights must be provided as a map. When providing pairs directly, as in `enumerated(Fruit.Apple to 0.7, Fruit.Banana to 0.3)`, the result is a *uniform* distribution over these pairs.

### Custom Distributions

If the built-in distributions are not sufficient, any implementation of `org.apache.commons.math3.distribution.RealDistribution` can be used. This provides access to a much [wider variety](https://commons.apache.org/proper/commons-math/javadocs/api-3.6.1/org/apache/commons/math3/distribution/RealDistribution.html) of distributions. To use them as durations, add a unit such as `minutes`. For example

```kotlin
val iat = NakagamiDistribution(env.rg, 1.0, 0.3, NakagamiDistribution.DEFAULT_INVERSE_ABSOLUTE_ACCURACY)

ComponentGenerator(iat = iat.minutes) { Customer() }
```

Make sure to provide the random generator `env.rg` of the simulation. Otherwise, the distribution will use its own random generator, and the simulation will not be reproducible.
