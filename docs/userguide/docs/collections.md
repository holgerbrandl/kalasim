# Collections

A very common element of discrete simulation models are queues of elements that are consumed by downstream components. A basic example is the [waiting line in a bank](examples/bank_office.md#simple-bank-office-1-clerk).

`kalasim` provides its own queue and list implementations, `ComponentQueue` and `ComponentList`. They are backed by standard JVM collections, but add metrics and tracking to allow for statistical analysis. If such functionality is not needed in a particular simulation model, any other JVM or Kotlin collection can be used as well.

The elements of a collection are typically [components](component.md), but can be of arbitrary type.

## Queue

`ComponentQueue` is an instrumented queue on top of the JVM's [PriorityQueue](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/PriorityQueue.html) to model waiting lines etc. Conceptually, it is very similar to `salabim`'s [queue](https://www.salabim.org/manual/Queue.html).

```kotlin
val waitingLine = ComponentQueue<Customer>("waiting line")

waitingLine.add(customer)

if(waitingLine.isNotEmpty()) {
    val nextCustomer = waitingLine.poll()
}
```

`poll()` removes and returns the first element of the queue. It fails if the queue is empty, so make sure to check with `isEmpty()` or `isNotEmpty()` beforehand.

A typical use case is a generator process (material, customers, etc.) whose elements are consumed by other components. In the following example, a generator creates new `Customer`s, which enter a waiting line. The queue is consumed by a clerk, who takes one customer at a time and goes on [`hold`](component.md#hold) for processing. See [here](https://github.com/holgerbrandl/kalasim/blob/master/src/test/kotlin/org/kalasim/examples/bank/oneclerk/Bank1clerk.kt) for the complete implementation.

```mermaid
sequenceDiagram
EventLoop->>CustomerGenerator: Continue generator process
CustomerGenerator->>Customer: Create new Customer
CustomerGenerator-->>EventLoop: Reschedule for later

Customer->>Queue: Enter waiting line
Clerk->>Queue: Pull next customer
Clerk-->>EventLoop: hold for n time units for processing
```

Examples

* [ATM Queue](examples/atm_queue.md)

### Comparator

By default, a `ComponentQueue` is sorted by priority and enter time. The priority can be provided when adding an element. Elements with a higher priority are polled first:

```kotlin
waitingLine.add(customer, priority = Priority.IMPORTANT)
```

The order of elements with the same priority and the same enter time is not defined.

To provide a custom ordering scheme, a comparator can be supplied. It compares queue elements of type `CQElement`, which provide the `component` along with its `enterTime` and `priority`:

```kotlin
val cq = ComponentQueue(comparator = compareBy<CQElement<Patient>> { it.component.severity })

// or using a chained comparator
val cq2 = ComponentQueue(
    comparator = compareBy<CQElement<Patient>> { it.component.severity }.thenBy { it.enterTime }
)
```

As usual in Kotlin, `compareBy` sorts in ascending order, so here the patient with the lowest `severity` is polled first. If a property used by the comparator changes while an element is queued, call `updateOrderOf(element)` to update its position.

### Batching

Queues can be consumed in a *batched* manner using `batch()`. See ["The Ferryman"](examples/ferryman.md) for a worked out example and its API documentation.

## List

As an alternative to the ordered queue, `kalasim` also provides a similarly instrumented list with `ComponentList`. It implements `MutableList`, and preserves the order in which elements were added. For basic first-in-first-out consumption, it supports `poll()`, which returns `null` if the list is empty.

`ComponentList` is intended for more sophisticated use cases that can not be modeled with a single ordered queue. Examples are

* Machine scheduling with more than one machine
* Service models with different types of servers

In such cases, a `Comparator` (even a chained one) is often insufficient to model the complex scheduling requirements. With a list, the consumer can inspect all elements, and [remove](https://kotlinlang.org/api/latest/jvm/stdlib/kotlin.collections/-mutable-list/remove.html) the one it has selected.

!!! warning
    Metrics are only tracked by `add(element)`, `remove(element)` and `poll()`. Other modifications such as `addAll()` or `clear()` are not reflected in the metrics. Also, removing an element that was not added with `add(element)` will fail.

## Metrics

Both `ComponentList` and `ComponentQueue` provide a similar set of built-in metrics.

[Monitors](monitors.md)

* `sizeTimeline` tracks the size of the collection over time. For queues, it is also available as `queueLengthTimeline`.
* `lengthOfStayStatistics` tracks how long elements have stayed in the collection. It is updated when an element is removed, and is expressed in [ticks](basics.md#running-a-simulation), i.e. by default in minutes.
* `capacityTimeline` tracks the [capacity](#capacity) over time

Statistics

* `statistics` - Summary statistics regarding size and length of stay
* `snapshot` - The current state of the collection

Both can be converted to json with `toJson()`. To print histograms of size and length of stay, use `printHistogram()`.

Tracking of size and length of stay can be [disabled](advanced.md#continuous-simulation) to speed up larger simulations.

## Capacity

Collections support an optional `capacity`, which is unlimited by default:

```kotlin
val queue = ComponentQueue<Customer>(capacity = 5)
```

If the capacity is exceeded, a `CapacityLimitException` is thrown.

!!! warning
    The capacity is currently checked *before* adding an element. Because of that, a collection accepts one element more than its `capacity` before the exception is thrown.

    Although `capacity` can be modified, it currently rejects any value larger than the current collection size with a `CapacityLimitException`. It is thus recommended to configure the capacity when creating the collection. To model a limited capacity that changes over time, consider using a [resource](resource.md).
