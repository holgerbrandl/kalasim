# Component

Components are the key elements of a simulation. A component models an entity such as a customer, a machine or a vehicle. Its [process definition](#process-definition) describes what the entity does over time, and how it interacts with other simulation entities.

A component is always in exactly one [lifecycle](#lifecycle) state. Without a process definition, it is a passive `DATA` component. This is useful to model entities without own behavior, such as production material:

```kotlin
val component = Component()
```

A component with a process definition is scheduled for execution when it is created. It becomes `DATA` once it reaches the end of its process definition, or when it is [cancelled](#cancel). A `DATA` component can be started again with [`activate()`](#activate).

Components interact with each other through a well-defined vocabulary of [process interaction](#process-interaction) methods.

!!! info
    By default, components are named automatically using the pattern `[Class Name].[Instance Number]`. A custom name can be provided with `Component(name = "Foo")`. If the provided name ends with a dash `-`, dot `.` or underscore `_`, it is _auto-indexed_. For example, the first `Component("Foo-")` will be named `Foo-1`, the second one `Foo-2`, and so on.

## Process Definition

To give a component behavior, extend `Component` and provide a _process definition_ which describes its life cycle.

!!! important
    The process definition of a component defines its dynamics and interplay with other simulation entities. Writing down the process definition is the **key** modeling task when using `kalasim`.

There are 3 supported methods to provide a process definition.

### 1. Extend `process`

The most common method is to override `process()`:

```kotlin
class Car : Component() {
    override fun process() = sequence {
        wait(customerArrived, true)

        request(driver) {
            hold(4.minutes, "driving")
        }
    }
}
```

`val car = Car()` creates the component and [activates](#activate) it, which means that its process is scheduled in the simulation's [event queue](basics.md#event-queue) for the current simulation time.

To start the process later, pass `at` (a simulation time) or `delay` (a duration) to `Component`:

```kotlin
class Car(delay: Duration? = null) : Component(delay = delay) {
    override fun process() = sequence {
        hold(4.minutes, "driving")
    }
}

val car = Car(delay = 10.minutes)
```

A process definition must return a `Sequence<Component>`, which is typically created with `sequence { ... }`. Each interaction, such as `hold()` or `request()`, is a suspension point at which the component hands back control to the simulation engine. There is usually no need to call [`yield`](https://kotlinlang.org/api/latest/jvm/stdlib/kotlin.sequences/-sequence-scope/yield.html) directly, because the [process interaction](#process-interaction) methods take care of it.

!!! info
    To create a component without starting its process, use `Component(process = Component::none)`. The component will then be `DATA`, even if it overrides `process` or `repeatedProcess`. To start it later, the process must be provided explicitly, as in `car.activate(process = Car::process)`.

### 2. Extend `repeatedProcess`

Many processes are executed iteratively. This could be modeled with a loop in [`process`](#1-extend-process):

```kotlin
class Machine : Component() {
    override fun process() = sequence {
        while(true) {
            wait(hasMaterial, true)
            hold(7.minutes, "drilling")
        }
    }
}
```

This can be expressed more concisely with `repeatedProcess`:

```kotlin
class Machine : Component() {
    override fun repeatedProcess() = sequence {
        wait(hasMaterial, true)
        hold(7.minutes, "drilling")
    }
}
```

A component can override either `process` or `repeatedProcess`, but not both.

### 3. Process Reference

A component can also start with another process definition method of its class. To do so, pass a reference to this method via the `process` parameter of `Component`. Further process definitions may be started later with [`activate()`](#activate):

```kotlin
//{!api/CraneProcess.kts!}
```

Here, `crane1` and `crane2` are started in the same way.

### Inlining Subprocesses

To run another process definition of the same component as part of the current one, use [`yieldAll(subProcess())`](https://kotlinlang.org/api/latest/jvm/stdlib/kotlin.sequences/-sequence-scope/yield-all.html). The calling process continues once the subprocess has completed:

```kotlin
{!api/ConsumeSubProcess.kts!}
```

For smaller building blocks, see [how to extract interactions into a function](#usage-of-process-interaction-methods-within-a-function-or-method).

### Toggling processes

The process definition of a component can be replaced at runtime using [`activate()`](#activate). In contrast to inlining, the previous process is abandoned. This can be done

1. from within the component's own process definition,
2. from within the process definition of another component, or
3. outside of any process definition.

The following example illustrates all three, as well as [process inlining](#inlining-subprocesses):

```kotlin
//{!api/Restaurant.kts!}
```

Note that process arguments are provided in a type-safe manner.

## Lifecycle

A component is always in one of the following states, modeled by `org.kalasim.ComponentState`:

* `CURRENT` - The component's process is currently being executed
* `SCHEDULED` - The component is [scheduled](basics.md#event-queue) for future execution
* `PASSIVE` - The component is idle, and will remain so until another entity interacts with it
* `REQUESTING` - The component is waiting for a [resource](resource.md) requirement to be met
* `WAITING` - The component is [waiting](#wait) for a [state](state.md) predicate to be met
* `STANDBY` - The component was put on [standby](#standby)
* `INTERRUPTED` - The component was [interrupted](#interrupt)
* `DATA` - The component has no process, or its process has ended or was cancelled

The following diagram shows how a component typically moves between these states while executing its process definition. For all possible transitions, including timeouts, `standby`, `cancel` and `interrupt`, see [process interaction](#process-interaction).

```mermaid
stateDiagram-v2
    [*] --> SCHEDULED: created with process
    SCHEDULED --> CURRENT: scheduled time reached
    CURRENT --> SCHEDULED: hold
    CURRENT --> PASSIVE: passivate
    PASSIVE --> SCHEDULED: activate
    CURRENT --> REQUESTING: request
    REQUESTING --> SCHEDULED: request honored
    CURRENT --> WAITING: wait
    WAITING --> CURRENT: condition met
    CURRENT --> DATA: process end
```

The current state is available as `component.componentState`. Its history is tracked with a [level monitor](monitors.md#level-monitors) named `component.stateTimeline`, unless disabled in the [tracking configuration](advanced.md#continuous-simulation).

The timeline can be used to check how long a component has been in a particular state, or to look up its state at a given time:

```kotlin
val passiveDuration = component.stateTimeline.total(ComponentState.PASSIVE)
val stateBefore = component.stateTimeline[now - 5.minutes]
```

It is also possible to print a histogram of the time spent in each state:

```kotlin
component.stateTimeline.printHistogram()
```

Accumulated durations are provided by `summed()`. After converting them to numbers, they can be printed to the console, or displayed with the selected [graphics backend](visualization.md):

```kotlin
val minutesInState = component.stateTimeline.summed()
    .mapValues { it.value.toDouble(DurationUnit.MINUTES) }

minutesInState.printConsole()
minutesInState.display()
```

![](component_state_summed.png)

## Process Interaction

The table below shows which interactions and events move a component from one state (rows) to another (columns):

|     from/to     |         data          |         current          |              scheduled              |      passive       |     requesting     |      waiting       |      standby       |      interrupted      |
|:---------------:|:---------------------:|:------------------------:|:-----------------------------------:|:------------------:|:------------------:|:------------------:|:------------------:|:---------------------:|
|    **data**     |                       |                          |              activate               |                    |                    |                    |                    |                       |
|   **current**   | process end<br>cancel |                          |    hold<br>activate<sup>1</sup>     |     passivate      |      request       |        wait        |      standby       |                       |
|  **scheduled**  |        cancel         |  scheduled time reached  |          hold<br>activate           |     passivate      |                    |                    |                    |       interrupt       |
|   **passive**   |        cancel         |                          |          hold<br>activate           |                    |                    |                    |                    |       interrupt       |
| **requesting**  |        cancel         |         timeout          | request honored<br>hold<br>activate |     passivate      |                    |                    |                    |       interrupt       |
|   **waiting**   |        cancel         | condition met<br>timeout |          hold<br>activate           |     passivate      |                    |                    |                    |       interrupt       |
|   **standby**   |        cancel         |        next event        |          hold<br>activate           |     passivate      |                    |                    |                    |       interrupt       |
| **interrupted** |                       |                          |   activate<br>resume<sup>2</sup>    | resume<sup>2</sup> | resume<sup>2</sup> | resume<sup>2</sup> | resume<sup>2</sup> | interrupt<sup>3</sup> |

1. Requires a `process` argument
2. Restores the state at the time of the interrupt
3. Increases the interrupt level

When called for the `CURRENT` component within its process definition, `hold`, `activate`, `passivate`, `cancel`, `standby`, `request` and `wait` suspend its execution.

Some interactions can also be applied to other components, for example `machine.hold(5.minutes)`, `machine.activate()`, `machine.passivate()`, `machine.cancel()` or `machine.interrupt()`. In contrast, `standby`, `request` and `wait` can only be called by a component for itself. Calling them on behalf of another component, for example using `with(machine) { standby() }`, will fail with an error.

If a component is `REQUESTING` or `WAITING`, then `hold()`, `activate()`, `passivate()` and `cancel()` terminate the pending request or wait, and set the component's `failed` property to `true`.

Several interactions support a `priority`, which determines the [execution order](basics.md#execution-order) of events scheduled for the same time. Higher priorities are executed first. Predefined values are `LOWEST`, `LOW`, `NORMAL` (default), `IMPORTANT` and `CRITICAL`.

!!! note
    Several methods also accept an `urgent` flag. It currently has no effect on the execution order. Use `priority` instead.

### hold

`hold()` suspends a component for a given duration of simulation time. The component becomes `SCHEDULED`, and its process continues once the time has elapsed. This makes it the principal method to model activities that take time:

```kotlin
object : Component("Something") {
    override fun process() = sequence {
        hold(10.minutes, description = "some action")
        // ^^ This is telling kalasim to suspend execution of this process
        // for 10 simulation minutes

        // ... 10 minutes later ...
        // After these 10 minutes, it will continue execution of the process
        hold(1.minutes, description = "some other action")
    }
}
```

Supported parameters are

* `duration` - The duration for which the component should be held.
* `until` - The simulation time until which the component should be held.
* `description` - An optional description of the hold operation.
* `priority` - The [priority](#process-interaction) of the scheduled event. Defaults to `NORMAL`.

Either `duration` or `until` must be specified, but not both.

#### State Contract

The [state](#lifecycle) contract when calling `hold()` is as follows

* If the component is `CURRENT`, it suspends execution and becomes `SCHEDULED` for the specified time.
* If the component is `PASSIVE` or `STANDBY`, it becomes `SCHEDULED` for the specified time.
* If the component is `SCHEDULED`, it is rescheduled for the specified time.
* If the component is `REQUESTING` or `WAITING`, the request or wait is terminated, `failed` is set, and the component becomes `SCHEDULED`.
* If the component is `INTERRUPTED` or `DATA`, an error is thrown. An interrupted component needs to be [resumed](#interrupt) first.

To reschedule another component, it is recommended to use the more versatile [`activate()`](#activate).

### activate

`activate()` schedules a component for execution. If no time is specified, it is scheduled for the current simulation time.

* With a `process` argument, this process is *started*, or *restarted* if it is already active.
* Without a `process` argument, the current process *continues* where it was suspended. If the component is `DATA`, its most recent process is started again from the beginning, using the same arguments as before.

The following example assumes that `Car` passes its `process` parameter on to `Component`, as shown [above](#3-process-reference):

```kotlin
Car()                           // start the default process
Car(process = Component::none)  // no process, which makes the car DATA

val car = Car(process = Car::driving) // start car in driving mode

// stop driving (if still ongoing) and start the refilling process
car.activate(process = Car::refilling)

// continue the current process, or start it again if it has ended
car.activate()
```

It is also possible to activate a component at a certain time or with a delay:

```kotlin
ship1.activate(at = now + 2.hours)
ship2.activate(delay = 50.minutes)
```

#### Parameters

Supported parameters are

* `process` - The process definition to be started.
* `processArgument` - The argument to be passed to the process. A second argument may follow for process definitions with two parameters.
* `at` - The simulation time at which the component is scheduled. Defaults to the current time.
* `delay` - A delay which is added to `at`. Defaults to `Duration.ZERO`.
* `priority` - The [priority](#process-interaction) of the scheduled event. Defaults to `NORMAL`.
* `keepRequest`, `keepWait` - If `true`, a pending request or wait is not terminated right away, but remains pending until the activated process starts. If it is still unmet at that time, it is terminated and `failed` is set. Both default to `false`, and are only considered if a `process` is provided.

#### State Contract

The [state](#lifecycle) contract when calling `activate()` is as follows

* If the component is `CURRENT`, a `process` must be provided. The current process is abandoned, and the new one is scheduled for the specified time.
* If the component is `DATA`, the provided `process` is scheduled, or its most recent process if none is provided. If the component never had a process, the simulation will fail with an error when trying to execute it.
* If the component is `PASSIVE`, `SCHEDULED` or `STANDBY`, it becomes `SCHEDULED` for the specified time.
* If the component is `REQUESTING` or `WAITING`, the request or wait is terminated, `failed` is set, and the component becomes `SCHEDULED`. See `keepRequest` and `keepWait` for exceptions.
* If the component is `INTERRUPTED`, it becomes `SCHEDULED` for the specified time without having to be resumed.

#### Misc

!!! important
    It is not possible to `activate()` the `CURRENT` component without providing a `process` argument. `kalasim` will throw an error in this situation, to prevent the user from unintentionally rescheduling the current component. To continue the current process at a later time, use [`hold()`](#hold) instead.

To restart the current process from within, provide it explicitly:

```kotlin
activate(process = Car::process)
```

!!! note
    It is possible to use `activate()` outside of a process definition, e.g. to [toggle processes](#toggling-processes) after some time

    ```kotlin
    sim.run(10.minutes)
    car.activate(process = Car::repair)
    sim.run(10.minutes)
    ```

    However, in most situations this is better modeled within a [process definition](#process-definition).

### passivate

`passivate()` makes a component `PASSIVE`. It will remain idle until it is reactivated, typically by another component calling [`activate()`](#activate).

* If the component is `CURRENT`, it suspends execution and becomes `PASSIVE`.
* If the component is `SCHEDULED` or `STANDBY`, it becomes `PASSIVE`.
* If the component is `REQUESTING` or `WAITING`, the request or wait is terminated, `failed` is set, and the component becomes `PASSIVE`.
* If the component is already `PASSIVE`, `INTERRUPTED` or `DATA`, an error is thrown. Use `isPassive` to check beforehand if needed.

### cancel

`cancel()` ends the process of a component, which becomes `DATA`.

* If the component is `CURRENT`, its execution ends at this point. Subsequent statements of the process definition are not executed.
* If the component is `PASSIVE`, `SCHEDULED` or `STANDBY`, it becomes `DATA`.
* If the component is `REQUESTING` or `WAITING`, the request or wait is terminated, `failed` is set, and the component becomes `DATA`.
* If the component is `INTERRUPTED` or `DATA`, an error is thrown. An interrupted component needs to be [resumed](#interrupt) first.

!!! warning
    When a process definition ends regularly, all resources still claimed by the component are released. This is not the case with `cancel()`. Make sure to [release](resource.md#unscoped-usage) claimed resources before cancelling a component.

Examples

* [Bank Office with Reneging](examples/bank_office.md#bank-office-with-balking-and-reneging)

### standby

`standby()` suspends the current component until the next simulation event has been processed. It is typically used in a loop to re-evaluate a condition after each event:

```kotlin
while(waitingLine.isEmpty()) standby()
```

Since the component is executed again after each event, this may slow down larger simulations. If possible, prefer [`wait()`](#wait), or [`passivate()`](#passivate) along with [`activate()`](#activate).

Examples

* [Bank Office with Standby](examples/bank_office.md#bank-office-with-standby)

### request

`request()` claims a quantity from one or multiple [resources](resource.md). If the request can not be honored immediately, the component remains `REQUESTING` until it is.

```kotlin
request(clerk) {
    hold(5.minutes, "service")
} // the clerk is released automatically
```

If multiple resources are requested, all requests need to be honored by default. To continue as soon as any of them is honored, set `oneOf = true`. See [resources](resource.md) for quantities, priorities, honor policies and the use of `request` without a block.

By default, there is no limit on the time to wait for a resource. To limit it, use either `failAt` (a simulation time) or `failDelay` (a duration). If the request is not honored in time, it is terminated, the component continues its process, and `failed` is set. This is also known as *reneging*:

```kotlin
request(clerk, failDelay = 50.minutes)

if(failed) {
    log("reneged")
} else {
    hold(30.minutes, "service")
    release(clerk)
}
```

!!! warning
    If a block is provided along with `failAt` or `failDelay`, it is executed even if the request has timed out. Either check `failed` inside the block, or use `request` without a block as shown above. Do not combine a block with both a timeout and `oneOf = true`, because the process will end prematurely if the request times out.

A pending request can also be terminated by another component using [`activate()`](#activate), [`hold()`](#hold), [`passivate()`](#passivate) or [`cancel()`](#cancel). In all these cases `failed` is set as well. The flag is reset by the next `request()`.

For different ways to model reneging, see the bank office examples `Bank3ClerksReneging`, `Bank3ClerksRenegingResources` and `Bank3ClerksRenegingState`.

### wait

`wait()` suspends the current component until a [state](state.md) meets a given condition. If the condition is not met already, the component becomes `WAITING`.

```kotlin
// wait for a specific value
wait(engineOn, true)

// wait for a predicate
wait(temperature) { it > 80 }

// wait for multiple states
wait(engineOn turns true, doorOpen turns false)
```

Supported parameters are

* `state` - A state variable
* `waitFor` - The state value to wait for. Alternatively, a `predicate` can be provided.
* `description` - The description of the wait request.
* `triggerPriority` - The queue priority to be used along with a [state change trigger](state.md#state-change-triggers)
* `failAt` - The simulation time at which the wait is terminated if the condition was not met. By default, it will not time out.
* `failDelay` - As `failAt`, but expressed as a duration relative to the current time. Only one of both can be specified.
* `failPriority` - The [priority](#process-interaction) of the timeout event.
* `all` - When waiting for multiple states, defines if all conditions (`true`, default) or any of them (`false`) must be met.

If the condition was not met in time, the component continues its process and `failed` is set. The flag is also set if the wait is terminated by another component using [`activate()`](#activate), [`hold()`](#hold), [`passivate()`](#passivate) or [`cancel()`](#cancel).

!!! warning
    A successful `wait()` does not reset `failed`. If an earlier request or wait of the same component has failed, the flag may still be `true` afterwards.

To wait for the completion of other components, use `join(component)`. It suspends the current component until all provided components are `DATA`.

Examples

* [Gas Station](examples/gas_station.md)

### interrupt

`interrupt()` temporarily suspends another component, for example to model the breakdown of a machine. The component becomes `INTERRUPTED` until `resume()` is called:

```kotlin
class Mechanic(val machine: Component) : Component() {
    override fun process() = sequence {
        machine.interrupt()
        hold(2.hours, "repair")
        machine.resume()
    }
}
```

When resumed, the component returns to its previous state:

* If it was `SCHEDULED`, it continues with the remaining time.
* If it was `REQUESTING` or `WAITING`, it continues to do so with the remaining time until its timeout (if any). Requests and waits are not honored while being interrupted, but are re-evaluated when resuming.
* If it was `PASSIVE` or `STANDBY`, it returns to this state.

A component can be interrupted multiple times. Each call increases its interrupt level, and the component resumes only after the same number of `resume()` calls. To resume regardless of the level, use `resume(all = true)`.

`CURRENT` and `DATA` components can not be interrupted. `resume()` can only be called for `INTERRUPTED` components.

Examples

* [Machine Parts](examples/machine_parts.md)
* [Machine Shop](examples/machine_shop.md)

## Usage of process interaction methods within a function or method

To reuse a series of interactions, or to structure a longer process definition, interactions can be extracted into a separate method. Since they suspend execution, they can not be called from a regular method. Instead, define a `suspend` extension function on `SequenceScope<Component>`:

```kotlin
class Machine : Component() {
    override fun process() = sequence {
        setup()
        hold(7.minutes, "drilling")

        setup()
        hold(5.minutes, "milling")
    }

    private suspend fun SequenceScope<Component>.setup() {
        hold(3.minutes, "setup")
    }
}
```

All process interactions, including `passivate`, `request` and `wait`, can be used that way.

## Component Generator

The creation of components is a key function of most simulations. A `ComponentGenerator` creates components according to a given inter-arrival time (or distribution):

```kotlin
ComponentGenerator(iat = exponential(5.minutes)) {
    Customer()
}
```

The following arguments are required

* `iat` - The inter-arrival time between two generated components. Either a fixed duration or a [duration distribution](basics.md#duration-distributions).
* `builder` - A function of type `Environment.(counter: Int) -> T` which creates the objects. The `counter` starts at 0, and can be used to name the objects accordingly.

There are also additional arguments to support more advanced use-cases:

* `startAt` - Time at which the generator starts its operation. If omitted, `now` is used.
* `forceStart` - If `false` (default), the first component is generated one inter-arrival time after the start. If `true`, it is generated at the start.
* `until` - Time up to which (inclusive) components are generated. If omitted, there is no end.
* `total` - Maximum number of components to be generated. If omitted, there is no limit.
* `name` - Name of the generator. The same [auto-indexing](#component) rules apply as for other components.
* `priority` - The [priority](#process-interaction) with which the start of the generator is scheduled.
* `keepHistory` - If `true`, references to all generated objects are stored, and can be accessed with `history`. Defaults to `false`.
* `envProvider` - Provides the simulation environment to be used by the generator.

The generated objects are not required to extend `org.kalasim.Component`, but can be of arbitrary type.

Usage:

```kotlin
//{!api/ComponentGeneratorExamples.kts!}
```

More examples

* [Car Wash](examples/car_wash.md)
* [Gas Station](examples/gas_station.md)
* [ATM Queue](examples/atm_queue.md)
