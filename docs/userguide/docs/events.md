# Events

Every simulation includes an internal _event bus_. Components can publish events to it, and any number of listeners can consume them.

Events are the main tool to study the dynamics of a simulation model. We may want to monitor [component](component.md) creation, the [event queue](basics.md#event-queue), or the [interplay](component.md#process-interaction) between simulation entities. We may want to trace which process caused an event, or which processes waited for a resource. Or a model may require custom, business-dependent events to be monitored.

## How to create an event?

To create a custom event type, extend `org.kalasim.Event`. Events are published to the event bus using `log()` in [process definitions](component.md#process-definition). Here's a simple [example](https://github.com/holgerbrandl/kalasim/blob/master/src/test/kotlin/org/kalasim/examples/api/CustomEvent.kts):

```kotlin
{!api/CustomEvent.kts!}
```

In this example, we have created a custom event type `MyEvent`, which stores some additional context detail about the process. This approach is very common: By using custom event types when building process models with `kalasim`, state changes can be consumed very selectively for analysis and visualization.

For simple messages, `log("some text")` can be used without defining an event type. It is published as an `InteractionEvent`.

## How to listen to events?

The event bus can be consumed with one or multiple `org.kalasim.EventListener`s, following the classical publish-subscribe pattern. Consumers can easily route events into arbitrary sinks such as consoles, files, rest-endpoints and databases, or perform in-place analytics.

```mermaid
flowchart LR
    C[Components] --> B((Event bus))
    R[Resources] --> B
    S[States] --> B
    B --> L["Custom listeners"]
    B --> E["Event collector"]
    B --> G["Event log"]
    B --> T["Component logger"]
```

An event handler is registered with `addEventListener()`. Typically, listeners do not want to consume all events, but just those of a specific type. This is supported by providing the type of interest:

```kotlin
createSimulation {
    // register to all events
    addEventListener { println(it) }

    // register to events of a specific type only
    addEventListener<MyEvent> { println(it.context) }

    // ... or by declaring the type of the lambda argument
    addEventListener { it: ResourceEvent -> println(it.amount) }
}
```

Any further filtering, for example by simulation entity, can be implemented in the listener itself.

Listeners just receive events that are published after their registration. So they are usually registered before running the simulation.

## Event Collector

An event collector gathers all events of a certain type in a list. It needs to be created before running the simulation (or from the moment when events shall be collected):

```kotlin
val sim = createSimulation {
    // create simulation entities ...
}

val myEvents: List<MyEvent> = sim.collect<MyEvent>()

// or collect with an additional filter condition
val myFilteredEvents: List<MyEvent> = sim.collect<MyEvent> {
    it.context.startsWith("foo")
}

// run the simulation, which will populate both lists
sim.run(5.hours)
```

Compared to the [event log](#event-log), an event collector usually has a much smaller memory footprint.

## Event Log

The event log is another built-in event listener, which simply records **all** events for later analysis. It is enabled with `enableEventLog()`. Event types that are not needed can be excluded with the optional `blackList`.

For example, to fetch all claims of resources in retrospect, we can filter by the corresponding event type:

```kotlin
//{!api/EventCollector.kts!}
```

Once enabled, the event log is also available as `sim.events`. To fetch all events of a specific type, use `sim.eventsInstanceOf<ResourceEvent>()`.

## Asynchronous Event Consumption

Sometimes, events should not be consumed in the simulation thread, but must be processed asynchronously. This is supported by `addAsyncEventListener`, which internally sends events through a [coroutines channel](https://kotlinlang.org/docs/channels.html). It can be parameterized with a custom [coroutine scope](https://kotlinlang.org/docs/coroutines-basics.html) if needed:

```kotlin
//{!analysis/LogChannelConsumerDsl.kts!}
```

A channel can be thought of as a pipe between two coroutines. For details see the great article [_Kotlin: Diving in to Coroutines and Channels_](https://proandroiddev.com/kotlin-coroutines-channels-csp-android-db441400965f).

Since events are processed asynchronously, some may still be pending when `run()` has returned.

## Internal Events

`kalasim` is using the event bus extensively to publish a rich set of built-in events. The most important ones are

* `EntityCreatedEvent` - A simulation entity was created
* `InteractionEvent` - An [interaction](component.md#process-interaction) or a log message. It is also the base type of the following four events.
* `ComponentStateChangeEvent` - The [lifecycle state](component.md#lifecycle) of a component has changed
* `RescheduledEvent` - A component was scheduled for later execution
* `StateChangedEvent` - The value of a [state](state.md) has changed
* `ResourceEvent` - A resource was requested, claimed or released. See [resource events](resource.md#events).
* `ResourceActivityEvent` - A scoped resource request was completed

![](event_hierarchy.png)

To speed up simulations, internal events can be [disabled](advanced.md#continuous-simulation).

### Component Logger

For internal events, the library provides a built-in textual logger. When enabled, `kalasim` will print a tabular listing of component state changes and interactions. For example, a car that requests a driver for one minute is logged as

```
time      current               receiver              action                                                 info
--------- --------------------- --------------------- ------------------------------------------------------ ----------------------------------
.00                             main                  Created
.00                             driver                Created                                                capacity=1
.00                             Car.1                 Created
.00                                                   Activated, scheduled for .00                           New state: scheduled
.00                             main                  Running; Hold +5.00, scheduled for 5.00                New state: scheduled
.00       Car.1                 Car.1                 Requested 1.0 from 'driver'
.00                                                   Claimed 1.0 from 'driver'
.00                                                   Request honored by driver; Activated, scheduled fo... New state: scheduled
.00                                                   Driving; Hold +1.00, scheduled for 1.00                New state: scheduled
1.00                                                  Released 1.0 from 'driver'
1.00                                                  ResourceActivityEvent(requested=1970-01-01T00:00:0...
1.00                                                  Ended                                                  New state: data
```

The time is shown in minutes. To keep the table compact, repeated values in the columns `current` and `receiver` are omitted.

Console logging is not active by default, as it would considerably slow down larger simulations. It can be enabled when creating a simulation, or later on with [`enableComponentLogger()`](basics.md#configuring-a-simulation).

```kotlin
createSimulation(enableComponentLogger = true) {
    // some great sim in here!!
}
```

!!! note
    The width of individual columns can be changed with `ConsoleTraceLogger.setColumnWidth()`, e.g. `setColumnWidth(EventsTableColumn.Action, 80)`

## Bus Metrics

By creating a `BusMetrics` within a simulation environment, statistics about the event bus (load and distribution) are computed and logged.

```kotlin
createSimulation {
    BusMetrics(timelineInterval = 3.seconds, walltimeInterval = null)
}
```

Here, the number of events is logged every 3 seconds in simulation time. By default, the interval is 1 minute. The recorded data are available via `evenRateTimeline` and `eventDistribution`.

Metrics are logged via the configured [logging framework](#logging-framework-support). Since `BusMetrics` is a component with a [repeated process](component.md#2-extend-repeatedprocess), the event queue will never be empty. So make sure to provide a duration when calling `run()`.

!!! warning
    `BusMetrics` also supports a `walltimeInterval` (10 seconds by default) to log the event rate per wall time second asynchronously. This does currently not provide meaningful results, as the reported rate is always 0. Also, it can not be stopped via `stop()`. Until this is resolved, it is recommended to disable it with `walltimeInterval = null`.

## Logging Framework Support

`kalasim` is using [kotlin-logging](https://github.com/oshai/kotlin-logging) on top of [`slf4j`](https://www.slf4j.org/) as logging abstraction layer. Simulation events are not logged by default, but can be easily forwarded to any logging library such as [log4j](https://logging.apache.org/log4j/2.x/) or the jdk-bundled [util-logger](https://docs.oracle.com/en/java/javase/17/docs/api/java.logging/java/util/logging/Logger.html). This is how it works:

```kotlin
//{!api/LoggingAdapter.kts!}
```

For an in-depth logging framework support discussion see [#40](https://github.com/holgerbrandl/kalasim/issues/40).

## Tabular Interface

A typesafe data structure is usually preferred for modeling. However, accessing data in a tabular format can also be helpful to enable statistical analyses. Using the `toDataFrame()` extension from [Kotlin DataFrame](https://kotlin.github.io/dataframe/), we can transform records, events and simulation entities easily into tables. This also provides a semantic compatibility layer with other DES engines (such as [simmer](about.md#simmer)) that are centered around tables for model analysis.

For example, we can extract all events relating to resources from the [event log](#event-log), and convert them to a csv file:

```kotlin
import org.jetbrains.kotlinx.dataframe.api.toDataFrame
import org.jetbrains.kotlinx.dataframe.io.writeCsv

// ... add your simulation here, and enable the event log with enableEventLog() ...

data class RequestRecord(
    val requester: String, val time: SimTime,
    val resource: String, val quantity: Double
)

val requests = sim.eventsInstanceOf<ResourceEvent>().map {
    val amountDirected = (if(it.type == ResourceEventType.RELEASED) -1 else 1) * it.amount
    RequestRecord(it.requester.name, it.time, it.resource.name, amountDirected)
}

// transform data into data-frame (for visualization and stats)
requests.toDataFrame().writeCsv(File("requests.csv"))
```

The transformation step is optional. A list of events can also be transformed with `toDataFrame()` directly.

## Events in Jupyter

When working with jupyter, we can harvest the kernel's built-in rendering capabilities to render events. Note that we need to filter for a specific event type to capture all attributes.

![](jupyter_event_log.png)

For a fully worked out example see one of the [example notebooks](https://github.com/holgerbrandl/kalasim/blob/master/docs/userguide/docs/examples/bridge_game.ipynb).
