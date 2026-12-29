# Resources

Resources are a powerful way of process interaction. Next to [process definitions](component.md#process-definition), they are usually the most important elements of a simulation. Resources model limited capacities, such as staff, machines, or storage space, which are omnipresent in business processes.

A resource always has a capacity, which can be zero but not negative. It is specified when creating the resource, and can be changed later with `r.capacity = newCapacity`. Increasing the capacity may allow pending requests to be honored right away.

<!--see org.kalasim.test.RequestTests#`it should reevaluate requests upon capacity changes`-->

There are two types of resources:

* [*Claimable resources*](#claimable-resources), where each claim is associated with a component (the claimer), and is given back when it is released. Claimed quantities do not need to be integers.
* [*Depletable resources*](#depletable-resources), where only the fill level is tracked. This is most useful for modeling tanks, stocks and other quantities that are consumed and refilled.

<!-- todo consider to add a dedicated container type instead of anonymous resources https://simpy.readthedocs.io/en/latest/topical_guides/resources.html#containers-->

## Claimable Resources

Claimable resources are declared with:

```kotlin
val clerks = Resource("clerks", capacity = 3)
```

The capacity defaults to `1`. Claimable resources have several properties to query their status

```kotlin
clerks.capacity   // current capacity
clerks.claimed    // currently claimed quantity
clerks.available  // currently available quantity
clerks.occupancy  // claimed / capacity

clerks.requesters // components waiting for their request to be honored
clerks.claimers   // components currently claiming from the resource
```

All these properties are read-only, except for the capacity which can be adjusted dynamically

```kotlin
clerks.capacity = 5.0
```

Reducing the capacity below the currently claimed quantity does not revoke any claims. New requests are honored once enough claims have been released.

Any [component](component.md) can [`request`](component.md#request) from a resource in its [process definition](component.md#process-definition). The process continues once the requested quantity is available. It is also possible to request from [several resources](#multiple-resources) at once.

In the following example, two customers compete for a single clerk. The second customer remains `REQUESTING` until the first one has released its claim:

```mermaid
sequenceDiagram
    participant A as Customer 1
    participant R as Clerk (capacity 1)
    participant B as Customer 2
    A->>R: request
    R-->>A: honored
    Note over A: hold for service
    B->>R: request
    Note over B: REQUESTING
    A->>R: release
    R-->>B: honored
    Note over B: hold for service
    B->>R: release
```

Both `requesters` and `claimers` are [queues](collections.md#queue). They are maintained by the engine and should not be modified, but are very useful for analysis.

Notes

* A component can only `request` for itself, and only within its process definition. Requests are not possible for data components or main.
* By default, a request must not exceed the capacity of a resource. See [capacity limit modes](#capacity-limit-modes) for alternatives.
* The property `failed` is reset with every `request`. It is `true` if the request was not honored in time, see [`request`](component.md#request).
* List each resource just once per request. To claim more than one unit, provide a [quantity](#quantity).

Some examples

* [Bank Office with Resources](examples/bank_office.md#bank-office-with-resources)
* [Car Wash](examples/car_wash.md)
* [Traffic](examples/traffic.md)
* [Gas Station](examples/gas_station.md)


## Depletable Resources

Depletable resources (sometimes also referred to as _anonymous_ resources) have a fill level. In contrast to claimable resources, components do not claim and release them, but consume and refill them.

* A depletable resource can be consumed with [`take()`](component.md#request). The component will wait until the resource contains the required quantity.
* A depletable resource can be refilled with [`put()`](component.md#request). The component will wait until there is enough space left in the resource.

To create a depletable resource, we specify its capacity and its initial fill level. The latter is optional and defaults to the capacity of the resource.

```kotlin
val tank = DepletableResource(capacity = 10, initialLevel = 3)

object : Component("tank truck") {
    override fun process() = sequence {
        put(tank, quantity = 5)
    }
}

object : Component("car") {
    override fun process() = sequence {
        // wait until the tank truck has refilled the tank
        take(tank, quantity = 6)
    }
}
```

In addition to the `Resource` properties, depletable resources have the following properties to streamline model
building

* `level` - The current fill level of the resource
* `isDepleted` - `true` if the resource is empty (that is `level == 0`)
* `isFull` - `true` if the resource is filled up to its capacity

When changing the capacity of a depletable resource, its level is preserved.

!!! info

    Both `put()` and `take()` are typesafe wrappers around [`request()`](component.md#request). Internally, `put()` is a request with a negated quantity. Quantities provided to `put()` and `take()` must not be negative.

Examples using depletable resources

* [Shipyard](https://github.com/holgerbrandl/kalasim/blob/master/modules/notebook/src/test/kotlin/org/kalasim/scratch/shipyard/ShipyardRequest.kt)
* [Lunar Mining](animation/lunar_mining.md) which models water deposits as depletable resources
* [Gas Station](examples/gas_station.md) where the central fuel storage is modeled as depletable resource


## Request Scope

The recommended `request` usage pattern for resources is the _request scope_ which

1. requests a resource,
2. executes some action,
3. and finally releases the claimed resources.

```kotlin
request(clerks) { //1
    hold(1.minutes, description = "doing something") //2
} //3
```

In the example, `kalasim` will release the clerks automatically at the end of the request scope.

When requesting from the same resource in a nested way, the claims are merged. At the end of the inner scope, just the quantity of the inner request is released.

## Unscoped Usage

The user can omit the request scope (not recommended and mostly not needed), and release claimed resources
with `release()`.

```kotlin
request(clerks)

hold(1.minutes, description = "doing something")

release(clerks)
```

Typically, this is only needed when claims need to be released step by step, or by another component.

```kotlin
customer.release(clerks)     // releases the entire quantity claimed from clerks
customer.release(clerks, 2)  // releases a quantity of 2 from clerks
```

After a release, all other requesting components will be checked whether their requests can be honored. When a process ends, all its remaining claims are released automatically.

## Quantity

Some requests may need more than 1 unit from a resource. The number of requested resource units is called _request quantity_. Quantities must not be negative, but may be non-integer.

```kotlin
// request 1 from clerks
request(clerks)

// request 2 from clerks
request(clerks, quantity = 2)

// also, an infix version is supported
request(clerks withQuantity 2)

// quantities can be decimals
request(clerks, quantity = 1.234)

// quantities must not be negative
request(clerks, quantity = -3) // will throw an exception!
```

## Request Honor Policies

When requesting, it may (and will) happen that a resource is currently fully claimed, and the request can not be honored right away. Requests may even queue up, if a resource is under more demand than it can serve. To resolve competing requests in an orderly fashion, `kalasim` supports different _honor policies_. An honor policy defines the order in which competing requests are honored.

Honor policies can be set for both [claimable](#claimable-resources) and [depletable resources](#depletable-resources).

```kotlin
val mechanics = Resource("mechanics", capacity = 5, honorPolicy = RequestHonorPolicy.SQF)
```

The following policies are provided by `org.kalasim.RequestHonorPolicy`:

* **Strict first come, first serve** (`StrictFCFS`, default): Honors requests in order of appearance. A "big" request at the head of the queue blocks all later requests, even if these are small enough to be honored already. This is the default policy, as we assume it to be the most intuitive behavior in most situations.
* **Relaxed first come, first serve** (`RelaxedFCFS`): Honors requests in order of appearance, but skips those which can not be honored at the moment. Hence, small requests may overtake larger ones that are waiting longer in line.
* **Smallest quantity first** (`SQF`): Honors requests by increasing quantity. This policy maximizes the number of honored requests, whereas large requests may need to wait for a long time. An example is a customer support, where jobs require one or multiple mechanics, and the company decides to serve the least staffing-intense requests first.
* **Weighted first come, first serve** (`WeightedFCFS`): Orders requests by `alpha * waiting time / quantity`, where the waiting time is measured in whole minutes. The policy prefers smaller requests, but ensures that larger requests are honored eventually. The impact of waiting time and quantity can be limited with the optional parameters `capTimeDiffAt` and `capQuantityAt`. The weight is configured with `WeightedFCFS(alpha = 0.4)`. Since it scales all requests equally, its actual value does not affect their order.
* **Random order** (`RANDOM`): Honors requests in a random order. Sometimes real world processes lack a structured policy to resolve concurrent demand, so it may help to understand the current situation, before working out a better planning strategy.

See [`HonorPolicy.kts`](https://github.com/holgerbrandl/kalasim/blob/master/src/test/kotlin/org/kalasim/examples/api/HonorPolicy.kts) for an example to compare the different policies.

It is not possible to provide custom `RequestHonorPolicy` implementations. More sophisticated request regimes need to be implemented as part of the model.

!!! important

    [Priorities](#request-priority) always take precedence over the honor policy of a resource. Requests with a higher priority are considered first. The honor policy defines the order of requests with the same priority.

!!! note

    A smallest quantity first policy could also be realized by using the negated quantity as request priority. However, for sake of clarity it is recommended to use priorities to reflect actual business/domain needs, and to use the provided `SQF` as honor policy.


## Request Priority

As multiple components may request the same resource, it is important to prioritize requests. This is possible by providing a request priority

```kotlin
request(clerks, priority = IMPORTANT)

// or equivalently using the infix syntax
request(clerks withPriority IMPORTANT)
```

Irrespective of the used [honor policy](#request-honor-policies), requests with a higher priority are considered first.

The following priorities are predefined in `org.kalasim.Priority`

| Priority    | Value       |
|-------------|-------------|
| `LOWEST`    | -20         |
| `LOW`       | -10         |
| `NORMAL`    | 0 (default) |
| `IMPORTANT` | 20          |
| `CRITICAL`  | 30          |

More fine-grained priorities can be created with `Priority(23)`.

## Capacity Limit Modes

It may happen that the quantity of a `request()`, `take()` or `put()` exceeds the capacity of a resource, so that it could never be honored. The `capacityLimitMode` of a request defines how to handle such situations:

1. `FAIL` - Fail with a `CapacityLimitException`. This is the default.
2. `SCHEDULE` - Queue the request anyway, hoping for a later capacity increase.
3. `CAP` - Fill up the resource to its capacity, and discard the remaining quantity. This mode is supported for `put()` only.

```kotlin
put(tank, quantity = 100, capacityLimitMode = CapacityLimitMode.CAP)
```

Claimable resources can also define a default mode for all their requests with `Resource(capacity = 10, defaultLimitMode = CapacityLimitMode.SCHEDULE)`.

A `put()` that is smaller than the capacity but larger than the space left will simply wait until enough has been taken from the resource.

## Multiple resources

It is also possible to request several resources at once. To do so in a typed manner, there is a small builder API consisting of `withQuantity`, `withPriority`, and `andPriority`. The following request is honored once 10 units from `fireBrigade` **AND** 1 from `ambulance` **AND** 3 from `police` are available.

```kotlin
request(
    fireBrigade withQuantity 10,
    ambulance withPriority IMPORTANT,
    police withQuantity 3 andPriority IMPORTANT
) {
    hold(2.hours, "rescue")
}
```

If just one of multiple resources is needed, we can use `oneOf = true`. The following request is honored once 1 unit from `r1` **OR** 3 units from `r2` are available.

```kotlin
request(r1 withQuantity 1, r2 withQuantity 3, oneOf = true) {
    // ...
}
```

The resources can also be provided as a `List`.

```kotlin
//{!api/ResourceGroups.kts!}
```

Typical use cases are staff models, where certain colleagues have similar but not identical qualification. In case of the same qualification, a single resource with a `capacity` equal to the staff size is usually the better solution.

## Resource Selection

<!--https://r-simmer.org/reference/select.html-->
<!--Equivalent of simmer::select (See Ucar2019,p12) with multiple select policies-->

With `oneOf = true` a component will take whatever resource becomes available first. For more control, `selectResource()` selects a resource from a list of resources using a `ResourceSelectionPolicy`:

* `ShortestQueue`: The resource with the shortest queue of requesters is selected.
* `RoundRobin`: Resources are selected in a cyclical order.
* `FirstAvailable`: The first available resource is selected. If all resources are in use, the component waits for one to become available.
* `RandomAvailable`: An available resource is selected randomly. An error is raised if all resources are in use.
* `RandomOrder` (default): A resource is selected randomly, irrespective of its availability.

The policies `FirstAvailable` and `RandomAvailable` consider a resource as available if it can provide the requested `quantity` (defaulting to `1`).

!!! warning

    Currently, `FirstAvailable` just works if a resource has _more_ than the requested quantity available. If the available quantity matches exactly, e.g. when requesting `1` from a resource with a capacity of `1`, the selection fails with a `NoSuchElementException`.

`selectResource` just selects a resource. It won't actually [request](component.md#request) it.

```kotlin
//{!api/ResourceSelection.kts!}
```

Round-robin selection can also be [implemented](https://github.com/holgerbrandl/kalasim/blob/master/src/test/kotlin/org/kalasim/examples/api/ResourceSelectionClassic.kts) more directly with an iterator.

## Events

Resources log their changes with 2 [event](events.md) types, both of which are located in the package `org.kalasim.analysis`.

### Resource Event

A `ResourceEvent` indicates a change of a resource as it occurs. It includes the following fields

* `time: SimTime`
* `type: ResourceEventType` - Either `REQUESTED`, `CLAIMED`, `RELEASED`, `PUT` or `TAKE`
* `requestId: Long` - A unique id, that allows tracing requests over time
* `requester: Component`
* `resource: Resource`
* `amount: Double` - The quantity of the request
* `priority: Priority?`
* `bumpedBy: Component?` - The component that caused the release of a [pre-emptive resource](#pre-emptive-resources)
* `current: Component?` - The component that was current when the event was created

In addition, it provides the state of the resource at the time of the event with `capacity`, `claimed`, `occupancy`, and the number of `requesters` and `claimers`.

### Resource Activity Event

A `ResourceActivityEvent` is logged at the end of a [request scope](#request-scope). It includes the following fields

* `requested: SimTime`
* `honored: SimTime`
* `released: SimTime`
* `requester: Component`
* `resource: Resource`
* `activity: String?` - The `description` of the request
* `quantity: Double`

## Activity Log

The property `activities` of a resource provides a history of [scoped requests](#request-scope) as a `List<ResourceActivityEvent>`. It can be visualized with the extension function `display()`, which is provided by the [visualization](visualization.md) modules. The equivalent plot could also be created with `kravis`:

```kotlin
r1.activities
    .plot(
        y = { resource.name }, yend = { resource.name },
        x = { honored }, xend = { released },
        color = { activity }
    )
    .geomSegment(size = 10.0)
    .yLabel("Resource")
```

![](resource_timeline.png)

There's also a [notebook](https://github.com/holgerbrandl/kalasim/blob/master/simulations/notebooks/ResourceTimeline.ipynb) with a complete example.

## Timeline

The property `timeline` of a resource reports the progression of its major metrics as a `List<ResourceTimelineSegment>`. It covers the entire lifespan of the resource as step functions per `ResourceMetric`:

* `Capacity` - The capacity of the resource
* `Claimed` - The claimed quantity
* `Occupancy` - The claimed quantity divided by the capacity
* `Requesters` - The number of components waiting for the resource
* `Claimers` - The number of components claiming from the resource
* `Availability` - The available quantity. Currently, this metric mistakenly reports the occupancy, so use the `availabilityTimeline` [monitor](#monitors) instead.

The timeline can also be visualized with `display()`. To visualize selected metrics only, we can simply filter it. Example (from the [example notebook](https://github.com/holgerbrandl/kalasim/blob/master/simulations/notebooks/ResourceTimeline.ipynb)):

```kotlin
r.timeline
    .filter { listOf(ResourceMetric.Capacity, ResourceMetric.Claimed).contains(it.metric) }
    .plot(x = { start }, y = { value }, color = { metric })
    .geomStep()
    .facetWrap("color", ncol = 1, scales = FacetScales.free_y)
```

![](timeline_example.png)

## Monitors

Resources have a number of [monitors](monitors.md):

* `requesters` and `claimers`, each with
    * `queueLengthTimeline`
    * `lengthOfStayStatistics`
* `capacityTimeline`
* `claimedTimeline`
* `availabilityTimeline`
* `occupancyTimeline`
* `levelTimeline` (depletable resources only)

By default, all monitors are enabled.

The mean occupancy of a resource can be obtained with

```kotlin
r.occupancyTimeline.statistics().mean
```

If the capacity changes over time, it is recommended to weigh the occupancy by capacity:

```kotlin
r.claimedTimeline.statistics().mean!! / r.capacityTimeline.statistics().mean!!
```

While the capacity of a resource is `0`, its occupancy is not a finite number, so the first method does not provide a meaningful mean.

A summary of the current state, including all requesters and claimers, is printed with `r.printSummary()`:

```json
{
  "requestedBy": [
    {
      "component": "Customer.290",
      "quantity": 1
    },
    {
      "component": "Customer.291",
      "quantity": 1
    }
  ],
  "claimedQuantity": 3,
  "creationTime": "1970-01-01T00:00:00Z",
  "now": "1970-01-03T02:00:00Z",
  "name": "clerks",
  "claimedBy": [
    {
      "first": "Customer.287",
      "second": null
    },
    {
      "first": "Customer.288",
      "second": null
    },
    {
      "first": "Customer.289",
      "second": null
    }
  ],
  "capacity": 3
}
```

The key statistics of all monitors are printed with `r.printStatistics()`. The following output was created by running a model with 3 clerks, a service time of 30 minutes, and a new customer arriving every 5 to 15 minutes:

```json
{
  "availableQuantity": {
    "duration": "2d 2h",
    "min": 0,
    "max": 3,
    "mean": 0.125,
    "standard_deviation": 0.377
  },
  "claimedQuantity": {
    "duration": "2d 2h",
    "min": 0,
    "max": 3,
    "mean": 2.875,
    "standard_deviation": 0.377
  },
  "occupancy": {
    "duration": "2d 2h",
    "min": 0,
    "max": 1,
    "mean": 0.958,
    "standard_deviation": 0.126
  },
  "name": "clerks",
  "requesterStats": {
    "queue_length": {
      "all": {
        "duration": "2d 2h",
        "min": 0,
        "max": 3,
        "mean": 0.564,
        "standard_deviation": 0.727
      },
      "excl_zeros": {
        "duration": "21h 23m 11.441936551s",
        "min": 1,
        "max": 3,
        "mean": 1.319,
        "standard_deviation": 0.49
      }
    },
    "name": "requesters of clerks",
    "length_of_stay": {
      "all": {
        "entries": 289,
        "median": 6.402,
        "mean": 5.791,
        "ninety_pct_quantile": 16.461,
        "standard_deviation": 6.402,
        "ninetyfive_pct_quantile": 18.345
      },
      "excl_zeros": {
        "entries": 205,
        "median": 6.196,
        "mean": 8.163,
        "ninety_pct_quantile": 17.752,
        "standard_deviation": 6.196,
        "ninetyfive_pct_quantile": 19.747
      }
    },
    "type": "QueueStatisticsSnapshot",
    "timestamp": "1970-01-03T02:00:00Z"
  },
  "type": "ResourceStatistics",
  "timestamp": "1970-01-03T02:00:00Z",
  "claimerStats": {
    "queue_length": {
      "all": {
        "duration": "2d 2h",
        "min": 0,
        "max": 3,
        "mean": 2.875,
        "standard_deviation": 0.377
      },
      "excl_zeros": {
        "duration": "2d 1h 47m 43.461791980s",
        "min": 1,
        "max": 3,
        "mean": 2.887,
        "standard_deviation": 0.329
      }
    },
    "name": "claimers of clerks",
    "length_of_stay": {
      "all": {
        "entries": 286,
        "median": 0,
        "mean": 30,
        "ninety_pct_quantile": 30,
        "standard_deviation": 0,
        "ninetyfive_pct_quantile": 30
      },
      "excl_zeros": {
        "entries": 286,
        "median": 0,
        "mean": 30,
        "ninety_pct_quantile": 30,
        "standard_deviation": 0,
        "ninetyfive_pct_quantile": 30
      }
    },
    "type": "QueueStatisticsSnapshot",
    "timestamp": "1970-01-03T02:00:00Z"
  },
  "capacity": {
    "duration": "2d 2h",
    "min": 3,
    "max": 3,
    "mean": 3,
    "standard_deviation": 0
  }
}
```

!!! note

    In the printed length-of-stay statistics, the `median` mistakenly shows the standard deviation. See [monitors](monitors.md#histograms) for details.

## Pre-emptive Resources

<!--see salabim change-log version 19.0.9  2019-10-08-->

A resource can be made preemptive, by adding `preemptive = true` when creating it.

```kotlin
val mechanic = Resource("mechanic", preemptive = true)
```

<!--todo learn from https://simpy.readthedocs.io/en/latest/topical_guides/resources.html#preemptiveresource-->

If a component requests from a preemptive resource, it may bump components that are claiming from the resource, provided these have a strictly lower [priority](#request-priority). If a component is bumped, its claim is released and the component is activated. That is, its current interaction (usually `hold` or `passivate`) ends prematurely, and its process continues with the next statement.

Therefore, a component claiming from a preemptive resource should check whether it was bumped at any point where this may happen. This can be done with `isBumped(resource)`, or its opposite `isClaiming(resource)`.

```kotlin
request(mechanic, priority = Priority.LOW)
hold(30.minutes, "side job")

if(isBumped(mechanic)) {
    log("side job was interrupted by something more important")
} else {
    release(mechanic)
}
```

It is not possible to request a preemptive resource together with other resources.

Examples using preemptive resources

* [Machine Shop](examples/machine_shop.md)
