<!--## Cars-->

A single car, a driver, and red traffic light in the middle of the night. 

![Red traffic light at night](trafficlight.jpg){: .center}

<p align="center">
<i><a href="https://pxhere.com/en/photo/385193">Red Light</a>, Matthias Ripp (CC BY 2.0)</i>
</p>

Let’s start with a very simple model. The example demonstrates the main mode of operation, the core API and the component process model implemented in `kalasim`. We want to build a simulation where a single car is driving around for some time before stopping in front of a red traffic light.

```kotlin
//{!api/Car.kts!}
```

<!--This example corresponds to the `Cars` `salabim` example https://www.salabim.org/manual/Modeling.html-->

For each active component we define a type such as:

```kotlin
class Car : Component()
```

The class inherits from [`org.kalasim.Component`](../component.md).

Our car depends on a [state](../state.md) `TrafficLight` and a [resource](../resource.md) `Driver` for operation. To implement that, we first declare these dependencies with `dependency { }` in the main body of the simulation, and secondly [inject](../basics.md#dependency-injection) them into our car with `get<T>()`. Note that we could also directly inject states and resources without subclassing, e.g. with `dependency { State("red") }`.

The behavior of a component is defined by its [process definition](../component.md#process-definition). The standard way to provide it is to override `process()`, which returns a `Sequence<Component>`. Within a process definition, we use [suspendable](https://kotlinlang.org/docs/coroutines-basics.html) interaction functions to hand over control to the centralized [event loop](../basics.md#event-queue).

In this example,

```kotlin
hold(30.minutes, description = "driving")
```

suspends execution control and *comes back* after 30 minutes (of simulated time). Apart from [`hold`](../component.md#hold), `kalasim` supports a rich vocabulary of interaction methods including [`passivate`](../component.md#passivate), [`request`](../component.md#request), [`wait`](../component.md#wait) and [`standby`](../component.md#standby).


The main body of every `kalasim` model usually starts with:
```kotlin
createSimulation {
    // ...
}
```

Here, we enable event logging with `enableComponentLogger()` to see the progress of the simulation on the console. After declaring our dependencies, we instantiate a single car with `Car()`. It is automatically assigned the name *Car.1*.

As `Car` overrides `process()`, its process will be activated automatically, by default at the current simulation time. It is possible to [start a process later](../component.md#activate), but this is by far the most common way.

With

```kotlin
run(5.hours)
```

we start the simulation and get back control after 5 simulated hours. A component called *main* is defined under the hood to get access to the main process.

When we run this program, we get the following output, with times displayed in minutes:

```
time      current               receiver              action                                                 info
--------- --------------------- --------------------- ------------------------------------------------------ ----------------------------------
.00                             TrafficLight.1        Created                                                Initial value: red
.00                             Driver.1              Created                                                capacity=1
.00                             Car.1                 Created
.00                                                   Activated, scheduled for .00                           New state: scheduled
.00                             main                  Running; Hold +300.00, scheduled for 300.00            New state: scheduled
.00       Car.1                 Car.1                 Requested 1.0 from 'Driver.1'
.00                                                   Claimed 1.0 from 'Driver.1'
.00                                                   Request honored by Driver.1; Activated, scheduled ... New state: scheduled
.00                                                   Driving; Hold +30.00, scheduled for 30.00              New state: scheduled
30.00                                                 Waiting, scheduled for <inf>                           New state: scheduled
```

After driving for 30 minutes, the car waits in front of the red traffic light until the end of the simulation, because the light never changes.

There are plenty of more advanced (that is more **fun**!) examples listed in the [examples](../examples.md) chapter.
