# State

States provide a powerful tool for process interaction.

A state has a value at any given time. In its simplest form, a component can [`wait()`](component.md#wait) for a specific value of a state. Once that value is reached, the component will be resumed.

## Examples

* [Traffic](examples/traffic.md)
* [Bank Office with States](examples/bank_office.md#bank-office-with-states)
* [Bank Office with Balking and Reneging](examples/bank_office.md#bank-office-with-balking-and-reneging)

## Usage

A new state is defined with its initial value. Here, the initial value is `false`, meaning the door is closed:

```kotlin
val doorOpen = State(false)
```

To open the door, we change the value of the state:

```kotlin
doorOpen.value = true
```

If we want a person to wait for an open door, we can use

```kotlin
wait(doorOpen, true)
```

The person's [process definition](component.md#process-definition) will be suspended until the door is open.

We can obtain the current value (e.g. for logging) with

```kotlin
println("door is ${if(doorOpen.value) "open" else "closed"}")
```

To react to state changes outside of a process definition, register a listener with `onChange`. It is invoked whenever the value has changed:

```kotlin
doorOpen.onChange { println("door state changed to ${it.value}") }
```

## State Change Triggers

If we want to let at most one person enter, we can use `trigger()`:

```kotlin
doorOpen.trigger(true, max = 1)
```

The following will happen:

1. The state is temporarily changed to the provided value,
2. up to `max` components waiting for this value are rescheduled for immediate process continuation (or fewer if there are not enough), and
3. the previous state value is restored.

By default, `max` is unlimited. To continue with another value instead of the previous one, provide it with `valueAfter`.

If there are more waiting components than `max`, those with a higher `triggerPriority` are considered first. It can be configured when calling [`wait()`](component.md#wait).

## Type Support

States support generics, so we could equally well use any other type to model the value. For example, a traffic light could be modeled with a `String` state:

```kotlin
// initially the traffic light is red
val light = State("red")

// toggle its value to green
light.value = "green"
```

Or define a numeric state:

```kotlin
val level = State(0.0)

level.value += 10
```

Since `State<T>` is a generic type, the compiler will reject invalid values such as

```kotlin
level.value = "red"
```

This won't compile because the type of `level` is `State<Double>`.

To model a limited set of values, an enum class is often the best choice, as shown in the [traffic example](examples/traffic.md).

## Metrics

States have a number of [monitors](monitors.md):

* `timeline` tracks the value of the state over time
* `queueLength` tracks the number of waiting components over time
* `lengthOfStay` tracks how long components have been waiting for the state

To print histograms of these metrics, use `printHistograms()`. The names of the currently waiting components are available via `doorOpen.snapshot.waiters`.

## Process interaction with `wait()`

A component can [`wait()`](component.md#wait) for a state to get a certain value. In its most simple form this is done with

```kotlin
wait(doorOpen, true)
```

Once the `doorOpen` state is `true`, the component will be scheduled for process continuation. If it is `true` already, the component continues without delay.

In contrast to a claimed [resource](resource.md), a state is not used up by the components waiting for it. A single change of its value resumes all components whose condition is met:

```mermaid
sequenceDiagram
    participant A as Person 1
    participant B as Person 2
    participant S as State doorOpen
    participant D as Doorman
    Note over S: value is false
    A->>S: wait for true
    B->>S: wait for true
    Note over A,B: WAITING
    D->>S: set value to true
    S-->>A: resume
    S-->>B: resume
```

As with [`request`](component.md#request), it is possible to set a timeout with `failAt` or `failDelay`:

```kotlin
wait(doorOpen, true, failDelay = 10.minutes)
if(failed) log("impatient ...")
```

In this example, the process will wait at most 10 minutes. If the condition was not met until then, the process continues with the `failed` flag being set. Note that a successful `wait()` does [not reset](component.md#wait) this flag.

There are two ways to test for a value

* Value testing
* Predicate testing

### Value Testing

It is possible to test for a certain value:

```kotlin
wait(light, "green")
```

Or for multiple states at once:

```kotlin
wait(light turns "green", engineRunning turns true)
```

Here, the wait is honored as soon as the light is `green` AND the engine is running.

It is also possible to wait for any of the conditions to be satisfied, by adding `all = false`:

```kotlin
wait(light turns "green", light turns "yellow", all = false)
```

Here, the wait is honored as soon as the light is `green` OR `yellow`.

### Predicate testing

This is a more versatile way of specifying the condition. Instead of a value, a predicate function `(T) -> Boolean` is provided.

#### Example 1

```kotlin
val state = State("foo")
wait(state) { it in listOf("bar", "test") }
```

The wait is honored if the state becomes either `bar` or `test`.

#### Example 2

```kotlin
val temperature = State(20.0)
wait(temperature) { it > 80 }
```

In this example, the wait is honored as soon as the temperature exceeds 80.
