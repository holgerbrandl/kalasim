<!--## Customer Queue: A bank example-->

Queueing problems are a commonplace application of [discrete event simulation](../theory.md#what-is-discrete-event-simulation).

Often there are multiple ways to model a system. Here, we model the same problem - a customer queue - with resources, states and queues, using various configurations and interaction patterns.

## Simple Bank Office (1 clerk)

Let's start with a bank office with just **one** clerk. This clerk handles the arriving customers in a *first in first out* (FIFO) order.

We see the following processes:

* The customer generator that creates the customers, with an inter-arrival time between 5 and 15 minutes
* The customers
* The clerk, who serves each customer in 10 minutes. On average, this is exactly the time until the next customer arrives, so the clerk is working at the limit.

We need a queue for the customers to wait for service.

The model code is:

```kotlin hl_lines="17 19 33 35 36 47 69"
//{!bank/oneclerk/Bank1clerk.kt!}
```

Let's look at some details (marked in yellow for convenience).

With:

```kotlin
waitingLine.add(this@Customer)
```

the customer places itself at the tail of the waiting line.

Then, the customer checks whether the clerk is idle, and if so, activates them immediately:

```kotlin
if(clerk.isPassive) clerk.activate()
```

Once the clerk is active (again), they get the first customer out of the waiting line with:

```kotlin
val customer = waitingLine.poll()
```

and serve them for 10 minutes with:

```kotlin
hold(serviceTime)
```

After that hold the customer is activated and will terminate:

```kotlin
customer.activate()
```

In the main section of the program, we create the `CustomerGenerator`, the `Clerk` and a [`ComponentQueue`](../collections.md#queue) called `waiting line`. Here, the customer generator is implemented as a custom `Component` for educational purposes. Using the provided [`ComponentGenerator`](../component.md#component-generator) API would be more concise.

```kotlin
hold(uniform(5.minutes, 15.minutes).sample())
```

will do the statistical sampling and wait for that time till the next customer is created.

Since logging is enabled with `enableComponentLogger()`, the following log trace is being produced (here just the first half hour)

```
time      current               receiver              action                                                 info
--------- --------------------- --------------------- ------------------------------------------------------ ----------------------------------
.00                             CustomerGenerator.1   Created
.00                                                   Activated, scheduled for .00                           New state: scheduled
.00                             main                  Running; Hold +3000.00, scheduled for 3000.00          New state: scheduled
.00       CustomerGenerator.1   Clerk.1               Created
.00                                                   Activated, scheduled for .00                           New state: scheduled
.00                             Customer.1            Created
.00                                                   Activated, scheduled for .00                           New state: scheduled
.00                             CustomerGenerator.1   Hold +12.28, scheduled for 12.28                       New state: scheduled
.00       Clerk.1               Clerk.1                                                                      New state: passive
.00       Customer.1                                  Activating ; Activated, scheduled for .00              New state: scheduled
.00                             Customer.1                                                                   New state: passive
.00       Clerk.1                                     Left waiting line
.00                             Clerk.1               Hold +10.00, scheduled for 10.00                       New state: scheduled
10.00                           Customer.1            Activating ; Activated, scheduled for 10.00            New state: scheduled
10.00                           Clerk.1                                                                      New state: passive
10.00     Customer.1            Customer.1            Ended                                                  New state: data
12.27     CustomerGenerator.1   Customer.2            Created
12.27                                                 Activated, scheduled for 12.28                         New state: scheduled
12.27                           CustomerGenerator.1   Hold +11.83, scheduled for 24.11                       New state: scheduled
12.27     Customer.2            Clerk.1               Activating ; Activated, scheduled for 12.28            New state: scheduled
12.27                           Customer.2                                                                   New state: passive
12.27     Clerk.1                                     Left waiting line
12.27                           Clerk.1               Hold +10.00, scheduled for 22.28                       New state: scheduled
22.27                           Customer.2            Activating ; Activated, scheduled for 22.28            New state: scheduled
22.27                           Clerk.1                                                                      New state: passive
22.27     Customer.2            Customer.2            Ended                                                  New state: data
24.10     CustomerGenerator.1   Customer.3            Created
24.10                                                 Activated, scheduled for 24.11                         New state: scheduled
24.10                           CustomerGenerator.1   Hold +8.09, scheduled for 32.20                        New state: scheduled
24.10     Customer.3            Clerk.1               Activating ; Activated, scheduled for 24.11            New state: scheduled
24.10                           Customer.3                                                                   New state: passive
...
```

After the simulation is finished, the statistics of the queue are presented with:

```kotlin
waitingLine.statistics.printThis()
```

The statistics output looks like

```json
{
  "queue_length": {
    "all": {
      "duration": "2d 2h",
      "min": 0,
      "max": 3,
      "mean": 0.657,
      "standard_deviation": 0.766
    },
    "excl_zeros": {
      "duration": "1d 0h 22m 59.773831191s",
      "min": 1,
      "max": 3,
      "mean": 1.348,
      "standard_deviation": 0.52
    }
  },
  "name": "waiting line",
  "length_of_stay": {
    "all": {
      "entries": 290,
      "median": 6.62,
      "mean": 6.735,
      "ninety_pct_quantile": 17.287,
      "standard_deviation": 6.62,
      "ninetyfive_pct_quantile": 19.862
    },
    "excl_zeros": {
      "entries": 237,
      "median": 6.419,
      "mean": 8.241,
      "ninety_pct_quantile": 18.306,
      "standard_deviation": 6.419,
      "ninetyfive_pct_quantile": 20.382
    }
  },
  "type": "QueueStatisticsSnapshot",
  "timestamp": "1970-01-03T02:00:00Z"
}
```

Note that the `median` in the printed length-of-stay statistics mistakenly shows the standard deviation, see [monitors](../monitors.md#histograms).


## Bank Office with 3 Clerks

Now, let's add more clerks:

```kotlin
dependency { (1..3).map { Clerk() } }
```


And, every time a customer enters the waiting line, we need to make sure at least one passive clerk (if any) is activated:

```kotlin
for(c in clerks) {
    if(c.isPassive) {
        c.activate()
        break // activate at max one clerk
    }
}
```


As a single clerk was busy all the time with a service time of 10 minutes, each of the three clerks can now take 30 minutes per customer. The complete source of the bank office with three clerks:

```kotlin hl_lines="25-30 58"
//{!bank/threeclerks/Bank3Clerks.kt!}
```

## Bank Office with Resources

`kalasim` contains another useful concept for modeling: [resources](../resource.md). Resources have a limited capacity and can be claimed by components and released later.

In the model of the bank with the same functionality as the above example, the clerks are defined as a resource with capacity 3.

The model code is:

```kotlin hl_lines="12 21"
//{!bank/resources/Bank3ClerksResources.kt!}
```

Let's look at some details:

```kotlin
dependency { Resource("clerks", capacity = 3) }
```

This defines a resource with a capacity of `3`.

Each customer requests one unit (=clerk) from the resource with:

```kotlin
request(clerks)
```

By default, 1 unit will be requested. If the resource is not available, the customer needs to wait for it to become available (in order of arrival).

In contrast with the previous example, the customer now holds for 30 minutes. After this time, the customer releases the resource with:

```kotlin
release(clerks)
```

The effect is that `kalasim` then tries to honor the next pending request, if any.

In this case the release statement is not required, as claimed resources are automatically released when a process ends. A more concise alternative is a [request scope](../resource.md#request-scope).

Instead of a custom waiting line, the resource maintains two queues, called `clerks.requesters` and `clerks.claimers`. Both provide the same statistics as before. They can be printed along with all other metrics of the resource with `printStatistics()`.

##  Bank Office with Balking and Reneging

Now, we assume that customers do not join the queue if 5 customers are already waiting (balking). On top of that, a customer who is waiting for longer than 50 minutes will leave as well (reneging).

The model code is:

```kotlin hl_lines="34 46-58 72 75"
//{!bank/reneging/Bank3ClerksReneging.kt!}
```

Let's look at some details.

```kotlin
cancel()
```

This ends the process of the current component (a customer) if the queue length is `5` or more. The customer becomes a `DATA` component.

The *reneging* is implemented with a hold of 50 minutes. If a clerk can serve a customer, the clerk will take the customer out of the waiting line and activate them at that moment. The customer just has to check whether they are still in the waiting line. If so, they have not been served in time and thus will renege.

```kotlin
hold(50.minutes)

if(waitingLine.contains(this@Customer)) {
    waitingLine.remove(this@Customer)

    numReneged++
    log("reneged")
} else {
    passivate()
}
```


When starting to serve a customer, the clerk gets the next customer in line out of the queue (as before) and activates this customer. The effect is that the hold of the customer will end. The customer then waits passively until the clerk is done.

```kotlin
val customer = waitingLine.poll()
customer.activate() // get the customer out of it's hold(50)

hold(30.minutes) // service time
customer.activate() // signal the customer that's all's done
```


##  Bank Office with Balking and Reneging (resources)

Now we show how balking and reneging can be implemented with resources.

The model code is:

```kotlin hl_lines="18-22 24 26-28"
//{!bank/reneging_resources/Bank3ClerksRenegingResources.kt!}
```

As you can see, the balking part is exactly the same as in the example without resources.

For the reneging, all we have to do is to add a `failDelay`:

```kotlin
request(clerks, failDelay = 50.minutes)
```

If the request is not honored within 50 minutes, the process continues after that `request` statement. We check whether the request has failed with the built-in `Component` property:

```kotlin
if(failed) {
    numReneged++
    log("reneged")
}
```

This example clearly shows the advantage of the resource solution over the `passivate`/`activate` method in the [former](#bank-office-with-balking-and-reneging) example.

##  Bank Office with States

Another useful concept for modeling are [states](../state.md). In this case, we define a state called `worktodo`.

The model code is:

```kotlin hl_lines="23 36 51"
//{!bank/state/Bank3ClerksState.kt!}
```

Let's look at some details.

```kotlin
dependency { State(false, "worktodo") }
```

This defines a state with an initial value `false` and registers it as a dependency.

In the code of the customer, the customer tries to trigger one clerk with:

```kotlin
workTodo.trigger(true, max = 1)
```

The effect is that if there are clerks waiting for `worktodo`, the first clerk's wait is honored and that clerk continues its process after:

```kotlin
wait(workTodo, true)
```

Note that the clerk is only going to wait for `worktodo` after completion of a job if there are no customers waiting.


## Bank Office with Standby

The `kalasim` package contains yet another powerful process mechanism, called [standby](../component.md#standby). When a component is in [`STANDBY`](../component.md#lifecycle) mode, it will become current after *each* event. Normally, the standby will be used in a while loop where at every event one or more conditions are checked.

The model with standby is:

```kotlin
//{!bank/standby/Bank3ClerksStandby.kt!}
```

In this case, the condition is checked after each event with:

```kotlin
while(waitingLine.isEmpty())
    standby()
```

The rest of the code is very similar to the version with states.

<!--https://squidfunk.github.io/mkdocs-material/reference/admonitions-->

!!! warning

    This mechanism can have significant impact on performance, as the component becomes current after *each* event. In general, it is recommended to use [states](../state.md) or a more straightforward `passivate`/`activate` construction.


<!--TODO Document `Bank3ClerksData.kt`-->