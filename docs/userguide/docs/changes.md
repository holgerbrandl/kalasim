# Release History

This page documents all notable changes to `kalasim`. For each release, it lists changes that affect simulation models first, followed by improvements and documentation updates. Entries marked as *breaking* may require adjustments to existing models. The highlights of major releases are also summarized in the [articles](articles/articles.md) section.

Unless stated otherwise, dates refer to the release tags in the [repository](https://github.com/holgerbrandl/kalasim/tags).

## v1.4.0 {#140}

Released 2026-12-29. See the [release article](articles/2026-12-29-kalasim-v14.md).

Speculative exploration (experimental)

* Added `explore()`, which evaluates several alternatives from the current state of a running simulation. Each alternative is simulated in isolation, and only its result is returned. See [speculative exploration](exploration.md).
  ```kotlin
  val results = explore(listOf(2, 4, 6)) { capacity ->
      production.capacity = capacity
      hold(60.minutes)
      production.cost()
  }

  production.capacity = results.minBy { it.result }.alternative
  ```
* Explorations can be nested, e.g. to assess each decision under several scenarios
* Added the optional module `kalasim-explore`, which runs the alternatives in parallel. It requires Linux or WSL2, and an Azul Zulu JDK 25 with CRaC and Warp. Without a registered backend, `explore()` fails with an `ExplorationNotEnabledException`.
* Recorded explorations can be [replayed](exploration.md#7-execution-journal-and-deterministic-replay) and debugged in a regular JVM on any platform

Improvements and fixes

* Fixed the wall-time event rate of `BusMetrics`, which was always reported as 0. Rates are now logged only while the simulation is running, and intervals below one second are supported.
* Fixed `BusMetrics.stop()`, which did not terminate the logging thread
* *Breaking*: `BusMetrics.eventRateWT` now uses `kotlin.time.Instant` instead of `kotlinx.datetime.Instant`, and the counter `eventCountWT` is no longer public
* *Breaking*: Updated to Kotlin 2.4.21. Projects that use `kalasim` need Kotlin 2.3 or later.

Documentation

* Revised the user guide, including the chapters about [components](component.md), [resources](resource.md), [states](state.md) and [monitors](monitors.md)
* Added the examples [Loop Sorter](examples/loop_sorter.md) and [adaptive capacity planning](examples/adaptive-capacity-planning.md)
* Added [articles](articles/articles.md) about agentic simulation development, operational decisions and semiconductor manufacturing, a warehouse case study, and summaries of earlier releases
* Migrated the COVID-19, state machine, hospital and lunar mining simulations to the current API

## v1.3.6

Released 2026-11-01

* *Breaking*: Java 25 is required. Projects that depend on Java 21 can use v1.3.5.
* Updated dependencies, including Kotlin 2.3.21

## v1.3.1 to v1.3.5

Released between 2026-04-02 and 2026-04-10

* Added the [binomial distribution](basics.md#numeric-distributions), e.g. to sample the number of defective items in a lot: `binomial(trials = 100, probability = 0.02)`
* Added `defaultLimitMode` to `Resource`, which defines how requests that exceed the capacity are handled by default. See [capacity limit modes](resource.md#capacity-limit-modes).
* A `request()` with an empty list of resources is now honored immediately
* Fixed the processing of pending requests for resources whose requesters no longer have an active request
* Added the parameters `enableInternalMetrics` and `keepHistory` to `MM1Queue`, and `keepHistory` to `MMcQueue`
* *Breaking*: `CapacityLimitMode` is now a top-level type, and no longer nested in `Component`

## v1.3

Released 2026-03-04. See the [release article](articles/2026-03-04-kalasim-v13.md).

Changes to the API

* *Breaking*: `SimTime` is now an alias for `kotlin.time.Instant` from the Kotlin standard library, and no longer for `kotlinx.datetime.Instant`
* *Breaking*: Reworked `Rate`. It is now based on `DurationUnit`, and can be created with `perSecond`, `perMinute` and `perHour`, e.g. `exponential(12.perHour)`.
* Exponential and normal distributions can be defined without a simulation context, and thus be passed as parameters to a model
  ```kotlin
  val sim = EmergencyRoom(
      patientArrival = exponential(8.minutes)
  )

  sim.run(3.days)
  ```
* The `description` of an interaction can be provided as a lambda. It is evaluated only if needed, which reduces the run time of models with many interactions.
  ```kotlin
  hold(
      3.hours,
      description = { "Surgery of patient $patient by doctor $doctor" }
  )
  ```
* Added `clip()` to extract a time range from a [`MetricTimeline`](monitors.md#slicing-of-monitors) or a `CategoryTimeline`
  ```kotlin
  val firstDay = timeline.clip(end = env.startDate + 1.days)
  ```

Bundled models

* Fixed `MMcQueue` and `MM1Queue`, which interpreted the arrival and service rates as mean durations. Results obtained with earlier versions should be recomputed.
* Disabled internal metrics by default in `MMcQueue`

Documentation

* Extended the [emergency room](examples/emergency_room.md) example with a description of the process, its objectives, and visualizations

## v1.2 {#12}

Released 2026-01-03. See the [release article](articles/2026-01-03-kalasim-v12.md).

* Considerably reduced the time to create components, in particular for models with more than a million [components](component.md)
    * Process definitions are detected once per class, and cached
    * The consistency check of process definitions is limited to the [assertion mode](advanced.md#internal-state-validation) `FULL`
* *Breaking*: Introduced the interface `EnvProvider` to connect components with their simulation environment. It replaces the constructor parameter `koin` of components, resources, states and collections.

## v1.1.1 and v1.1.2 {#112}

Released 2026-01-02

* *Breaking*: Java 21 is required
* Fixed `interrupt()` and `resume()` for components that are [waiting](component.md#wait) for a state
* Updated dependencies

## v1.1.0 {#110}

Released 2025-11-28

* *Breaking*: Registering a second [dependency](basics.md#dependency-injection) of the same type (and qualifier) in an `Environment` is now rejected with an error
* *Breaking*: Removed the deprecated properties `nowWT` and `nowTT` from `Environment`. Use `now` instead.
* Updated dependencies, including Koin 4.1 and Kotlin 2.2

## v1.0.1 to v1.0.6 {#103}

Released between 2024-11-21 and 2025-06-11

* *Breaking*: Java 17 is required (v1.0.1)
* Added slicing to `CategoryTimeline`. The methods `summed()` and `valueDistribution()` accept a time range. See [slicing of monitors](monitors.md#slicing-of-monitors) (v1.0.3).
* Fixed the event order for listeners that log events themselves. All listeners now receive events in the same order (v1.0.4).
* Added internal accessors for the event queue and the event listeners of an `Environment`, to support the inspection of running simulations (v1.0.6)

## v1.0 {#10}

Released 2024-10-15. See the [release article](articles/2024-10-15-kalasim-v10.md).

* *Breaking*: Moved visualization and notebook support into separate modules. The core library no longer depends on plotting libraries. See [visualization](visualization.md).
* Exponential distributions can be defined by a `Rate`, i.e. by the number of events per time unit
* Added `Environment.runtime`, which provides the simulation time elapsed since the start of the simulation
* Deprecated further functions that accept plain numbers as durations
* Updated to Kotlin 2.0, and migrated the tests to JUnit 5

## v0.12

Released 2023-12-19 as v0.12.100, with updates until v0.12.109 on 2024-06-13. See the [release article](articles/2023-12-19-kalasim-v012.md).

Changes to the API

* *Breaking*: Simulation time is now expressed by `org.kalasim.SimTime`, an alias for `kotlinx.datetime.Instant`. Models can thus use calendar dates and times directly. `org.kalasim.TickTime` is still available for backward compatibility, but requires an opt-in, or the use of `TickedComponent`.
* Simplified the configuration of [tracking](advanced.md#continuous-simulation) for timelines and statistics. It can be set with constructor parameters, in addition to the defaults of the environment.
* [#68](https://github.com/holgerbrandl/kalasim/issues/68) Extended the [arithmetics of metric timelines](monitors.md#monitors-arithmetics) to support numbers as operands
* [#65](https://github.com/holgerbrandl/kalasim/issues/65) Added [statistics](events.md#bus-metrics) about the internal event bus
* [#69](https://github.com/holgerbrandl/kalasim/issues/69) Processes with arguments can be [activated](component.md#activate) in a type-safe manner

Improvements

* [#71](https://github.com/holgerbrandl/kalasim/issues/71) Fixed `join()`, which did not wait for the given components
* [#51](https://github.com/holgerbrandl/kalasim/issues/51) Added `description` to [`wait()`](component.md#wait) for more informative event logs
* [#56](https://github.com/holgerbrandl/kalasim/issues/56) Improved the support for [duration distributions](basics.md#duration-distributions)
* [#54](https://github.com/holgerbrandl/kalasim/issues/54) Metric timelines can be visualized for a selected time range
* [#67](https://github.com/holgerbrandl/kalasim/issues/67), [#64](https://github.com/holgerbrandl/kalasim/issues/64) Added checks to prevent context violations when branching component processes
* Added `Environment.getOrNull<T>()` to check if a dependency has been registered
* Fixed the rectification of normal distributions, which ensures that sampled values are not negative (v0.12.104)
* Listeners for [state](state.md) changes can be removed (v0.12.108)

Documentation

* [#46](https://github.com/holgerbrandl/kalasim/issues/46) Clarified the use of `collect()` with a filter
* Completed the [call center](examples/callcenter.md) example

## v0.11

Released 2023-08-30, with updates until v0.11.6 on 2023-10-19. See the [release article](articles/2023-08-30-kalasim-v011.md).

* Improved the performance of event processing
* Added `join(components: List<Component>)` to wait for other components to finish. Note that it does not work as intended before v0.12, see [#71](https://github.com/holgerbrandl/kalasim/issues/71).
* Added the extension `Int.weeks` to express durations in weeks
* Added `sum()` for lists of metric timelines (v0.11.5)

Documentation

* New example: Shipyard, a model of multi-level assembly

## v0.10

Released 2023-06-13. See the [release article](articles/2023-06-13-kalasim-v010.md).

* *Breaking*: Renamed `enableConsoleLogger` to `enableComponentLogger`
* Tick metrics and the component logger can be [configured](basics.md#configuring-a-simulation) within the scope of an environment
* Normal and triangular distributions can be defined by durations
* Added `MMcQueue`, which generalizes `MM1Queue` to multiple servers
* Made [dependency injection](basics.md#dependency-injection) more robust
* Added a benchmark suite and reporting based on JMH

Documentation

* Continued the migration from `Number` to `Duration` in `hold()`, `wait()` and other interactions

## v0.9

Released 2023-04-14. See the [release article](articles/2023-04-14-kalasim-v09.md).

Major changes

* *Breaking*: [#49](https://github.com/holgerbrandl/kalasim/issues/49) The API favors `kotlin.time.Duration` to express durations. Previously, plain numbers were used, which was a frequent source of confusion in larger simulation models. Every simulation environment now has a `DurationUnit`, which defaults to minutes.
* Introduced [opt-in](https://kotlinlang.org/docs/opt-in-requirements.html) annotations to discourage the use of plain numbers as durations in interaction functions such as `hold()`
* *Breaking*: Replaced `java.time.Instant` with `kotlinx.datetime.Instant`
* Durations can be sampled directly from distributions
  ```kotlin
  val serviceTime = uniform(5.minutes, 2.hours)
  serviceTime() // returns a Duration
  ```

Improvements

* `shuffled()` and `random()` for collections use the random generator of the simulation when called within simulation entities. This makes randomized decisions reproducible.
* Added listeners for [state](state.md) changes

## v0.8

Released 2022-09-27. See the [release article](articles/2022-09-27-kalasim-v08.md).

Major changes

* Added [honor policies](resource.md#request-honor-policies) to configure the order in which pending requests are honored
  ```kotlin
  val r = Resource(honorPolicy = RequestHonorPolicy.StrictFCFS)
  ```
* Added [arithmetics for timelines](monitors.md#monitors-arithmetics), to combine metric timelines with each other
* Added [capacity limit modes](resource.md#capacity-limit-modes) for requests that exceed the capacity of a resource
  ```kotlin
  val tank = DepletableResource(capacity = 100, initialLevel = 60)

  put(tank, 50, capacityLimitMode = CapacityLimitMode.CAP)
  ```
* [#23](https://github.com/holgerbrandl/kalasim/issues/23) Added support for the duration extensions of [Kotlin 1.6](https://blog.jetbrains.com/kotlin/2021/11/kotlin-1-6-0-is-released/), such as `2.hours` or `3.minutes`. `java.time.Instant` and `kotlin.time.Duration` can be used in `Component.hold()` and `Environment.run()`.
  ```kotlin
  createSimulation {
      object : Component() {
          val driver = Resource(capacity = 2)

          override fun process() = sequence {
              request(driver) {
                  hold(23.minutes)
              }
              hold(3.hours)
          }
      }
  }.run(2.5.days) // fractional values are supported
  ```

Improvements

* [#37](https://github.com/holgerbrandl/kalasim/issues/37) Simplified the [activation of processes](component.md#activate) in process definitions
* [#34](https://github.com/holgerbrandl/kalasim/issues/34) Added [triangular distributions](basics.md#continuous-distributions)
* [#43](https://github.com/holgerbrandl/kalasim/issues/43) `wait()` accepts [predicates](state.md#predicate-testing) directly
* [#27](https://github.com/holgerbrandl/kalasim/issues/27) Made resource events more informative and consistent. They include a request id to simplify bottleneck analyses.
* Added `RequestScopeContext` to the honor block of `request()`, which includes the time `requestingSince`
* [#35](https://github.com/holgerbrandl/kalasim/pull/35) Improved the support for asynchronous event consumption (contributed by [pambrose](https://github.com/pambrose))
* Reduced the memory requirements of [resource](resource.md) monitoring by 50%, by deriving `occupancy` and `availability` with [timeline arithmetics](monitors.md#monitors-arithmetics)
* [#38](https://github.com/holgerbrandl/kalasim/issues/38) Extended the API for [depletable resources](resource.md#depletable-resources)
* Added `ComponentQueue.asSortedList()`, which returns a sorted copy of the underlying priority queue
* Migrated data frame support from [krangl](https://github.com/holgerbrandl/krangl) to [Kotlin DataFrame](https://github.com/Kotlin/dataframe)
* [#47](https://github.com/holgerbrandl/kalasim/issues/47) Added [automatic indexing](component.md) of entity names, to allow for more descriptive names
* [#50](https://github.com/holgerbrandl/kalasim/pull/50) Fixed [`trigger()`](state.md#state-change-triggers)
* Added more event types, and improved [structured logging](events.md)
* [#28](https://github.com/holgerbrandl/kalasim/pull/28) Added an API to [sample UUIDs](basics.md#enumerations) with the random generator of the simulation
* Added `capacity` to [component collections](collections.md)
* Reworked the [distribution API](basics.md#randomness-distributions) to simplify controlled randomization in process models
* [#53](https://github.com/holgerbrandl/kalasim/issues/53) `MetricTimeline` is generic with respect to its [value type](analysis.md#monitors)

Breaking changes

* Renamed all `info` attributes to `snapshot`, to better convey their purpose
* Unified the names of [resource](resource.md) attributes
* Removed `Resource.release()`, because its semantics were incomplete and unclear

Documentation

* [#38](https://github.com/holgerbrandl/kalasim/issues/38) Rewrote the [gas station](examples/gas_station.md) example to illustrate the use of [depletable resources](resource.md#depletable-resources)
* New example: [Lunar Mining](animation/lunar_mining.md), which illustrates the animation module
* New example workbook: [Extended Traffic](https://datalore.jetbrains.com/view/notebook/k1y5ufCMLdAWZOu1ztU2fV)
* Added a model description and an animation to [The Office Tower](examples/office_tower.md)

## v0.7

Released 2021-11-27. See the [release article](articles/2021-11-27-kalasim-v07.md).

Major changes

* Reworked the API for events and metrics logging
* Introduced [`ComponentList`](collections.md#list)
* [#9](https://github.com/holgerbrandl/kalasim/issues/9) Added a monitor for [tick metrics](advanced.md#operational-control)
* Added the attributes [`timeline`](resource.md#timeline) and [`activities`](resource.md#activity-log) to resources, to simplify the analysis of usage and capacity
* [#18](https://github.com/holgerbrandl/kalasim/issues/18) Extended `display()` to all major components and their collections, including `Resource`, `Component`, `List<Component>` and `MetricTimeline`
* [#20](https://github.com/holgerbrandl/kalasim/issues/20) Added a thread-local context registry, based on [Koin context isolation](https://insert-koin.io/docs/reference/koin-core/context-isolation/), to run simulations in parallel
* Considerably improved the simulation performance

Improvements

* A simulation can be [stopped](basics.md#running-a-simulation) from a process definition with `stopSimulation()`
* Introduced `AssertMode` (`FULL`, `LIGHT`, `OFF`) to configure internal [consistency checks](advanced.md#internal-state-validation). Disabling them improves performance by up to 20%, depending on the simulation logic.
* Improved the API for request priorities
* `ClockSync` can be reconfigured at run time, to adjust the simulation speed
* `ComponentQueue` is no longer limited to subtypes of `Component`
* Fixed `oneOf` in `request()`
* Added `RealDistribution.clip()`, to support zero-inflated distributions with controlled randomization

Breaking changes

* The `honorBlock` of `request()` returns `Unit`, and provides the claimed resource as `it`
  ```kotlin
  request(doctorFoo, doctorBar, oneOf = true) { doctor ->
      println("patient treated by $doctor")
  }
  ```
* Removed `components` from `Environment`. The optional `componentCollector` serves as a replacement.
* [#15](https://github.com/holgerbrandl/kalasim/issues/15) Updated to Koin 3.1, and replaced `GlobalContext` with `DependencyContext`
* Introduced `TickTime` across the entire API, including `Component.now` and `Environment.now`, to distinguish points in time from durations. Durations are still modeled as `Double`.
* Removed the redundant parameter `speedUp` from `ClockSync`
* Renamed `Component.status` to `Component.componentState`, so that `status` can be used in domain models
* It is no longer required to implement `info` in `SimulationEntity`
* Moved the API for stochastic distributions from `Component` to `SimulationEntity`
* Removed `Component.setup()`. Use an `init { }` block instead.
* Migrated the release channel from JCenter to [Maven Central](https://central.sonatype.com/artifact/com.github.holgerbrandl/kalasim)

Documentation

* New chapter about [collections](collections.md)
* Revised the chapter about [resources](resource.md)
* Rewrote the [ATM queue](examples/atm_queue.md) example to better illustrate parallelization and generators
* New example: [Bridge Game](examples/bridge_game.md)
* New example: [Emergency Room](examples/emergency_room.md), a more complex simulation model

## v0.6

Released 2021-02-13, with updates until v0.6.6 on 2021-05-05. See the [release article](articles/2021-02-13-kalasim-v06.md).

Major changes

* Added `selectResource()` to [select a resource](resource.md#resource-selection) with a policy
  ```kotlin
  val doctors = List(3) { Resource() }
  val selected = selectResource(doctors, policy = ShortestQueue)
  ```
* Added the interaction [`batch()`](collections.md#batching) to group a stream of entities into batches
  ```kotlin
  val queue = ComponentQueue<Customer>()
  val customers: List<Customer> = batch(queue, 4, timeout = 10.minutes)
  ```
* Added `TickTransform` to convert between simulation time and wall clock time
* Added [lifecycle records](analysis.md#component-status) to analyze the states of components
* `ComponentGenerator` can generate arbitrary types, and not just components
  ```kotlin
  ComponentGenerator(uniform(0, 1).minutes) { counter -> "order $counter" }
  ```
* Added `forceStart` to `ComponentGenerator`, which defines if the first arrival takes place upon activation
* *Breaking*: The scheduling priority is expressed by the type `Priority` (with the defaults `LOW`, `NORMAL` and `HIGH`) instead of `Int` in all interactions
* Added `MM1Queue`, a model of an [M/M/1 queue](https://en.wikipedia.org/wiki/M/M/1_queue), as first bundled simulation for experimentation and demonstration
* Added support for multiple [visualization](visualization.md) libraries. Currently, [kravis](https://github.com/holgerbrandl/kravis) and [lets-plot](https://github.com/JetBrains/lets-plot-kotlin) are supported. See the [M/M/1 queue analysis](https://nbviewer.jupyter.org/github/holgerbrandl/kalasim/blob/master/simulations/notebooks/simu-letsplot.ipynb) for an example.

Improvements

* Components with equal priority are ordered by arrival time in a `ComponentQueue`
* Added `priority` to `wait()` (v0.6.6)

Documentation

* New example: [The Ferryman](examples/ferryman.md)
* New example: [Office Tower](examples/office_tower.md)

## v0.5

Released 2021-01-12. See the [release article](articles/2021-01-12-kalasim-v05.md).

* Added [depletable resources](resource.md#depletable-resources)
* Added an API for [statistical distributions](basics.md#randomness-distributions)
* Introduced structured [event logging](events.md)
* Added support for [real-time simulation](advanced.md#clock-synchronization)
* Added `dependency { }` to register dependencies in the simulation context
* Fixed `failAt` in `request()`

Documentation

* First [Jupyter notebook](https://github.com/holgerbrandl/kalasim/blob/master/simulations/notebooks/dining.ipynb) example
* New example: [Dining Philosophers](examples/dining_philosophers.md)
* New example: [Movie Theater](examples/movie_theater.md)

## v0.4

Released 2021-01-05. See the [release article](articles/2021-01-05-kalasim-v04.md).

* Added the interactions [`interrupt()`](component.md#interrupt) and [`standby()`](component.md#standby)
* Interactions suspend the process internally, which simplifies process definitions
  ```kotlin
  // before
  override fun process() = sequence { yield(hold(1)) }

  // now
  override fun process() = sequence { hold(1) }
  ```
* `request()` accepts a block, and releases the resource automatically at its end
  ```kotlin
  // before
  override fun process() = sequence {
      request(r)
      hold(1)
      release(r)
  }

  // now
  override fun process() = sequence {
      request(r) {
          hold(1)
      }
  }
  ```
* [Monitors](monitors.md) can be disabled and enabled
* *Breaking*: `scheduledTime` is `null` if a component is not scheduled, and no longer `Double.MAX_VALUE`
* `Environment.toString()` provides a description in JSON format
* Various bug fixes

Documentation

* Reworked the documentation and examples

## v0.3

Released 2020-12-20

* Reimplemented monitors
* Continued the reimplementation of the core API of salabim
* Simulations use separate Koin application contexts, and are thus independent of each other

## v0.2

* Reimplemented the core examples of salabim in Kotlin
* Started the user guide

## v0.1

* Reimplemented the component lifecycle of [salabim](https://www.salabim.org/)
* Added a timing API
