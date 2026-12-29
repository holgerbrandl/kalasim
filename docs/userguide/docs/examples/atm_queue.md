<!--## ATM Queue-->

## Simple Queue Model

Let's explore the expressiveness of `kalasim`s process description using a *traditional queuing* example, the [M/M/1](https://en.wikipedia.org/wiki/M/M/1_queue). This [Kendall's notation](https://en.wikipedia.org/wiki/Kendall%27s_notation) describes a single server - here an ATM - with exponentially distributed inter-arrival times, exponential service times and an infinite queue.
<!--see Ucar2019, 4.1 for more details-->

![](https://upload.wikimedia.org/wikipedia/commons/thumb/6/65/Mm1_queue.svg/440px-Mm1_queue.svg.png)

The basic parameters of the system are

* λ - the rate at which people arrive at the ATM
* µ - the rate at which the ATM serves them

If λ/µ > 1, the queue is referred to as *unstable* since there are more arrivals than the ATM can handle. The queue will grow indefinitely.

The ATM example is inspired by the `simmer` paper [Ucar et al. 2019](https://www.jstatsoft.org/article/view/v090i02).

To get started, we load `kalasim` and its `kravis` module for visualization.

```kotlin
@file:DependsOn("com.github.holgerbrandl:kalasim:1.3.6")
@file:DependsOn("com.github.holgerbrandl:kalasim-kravis:1.3.6")
```

```kotlin
import kotlinx.coroutines.*
import kravis.*
import org.jetbrains.kotlinx.dataframe.api.toDataFrame
import org.kalasim.*
import org.kalasim.misc.*
import org.kalasim.plot.kravis.display
import kotlin.time.Duration.Companion.minutes
```

Let's start simply, and work out the basic model without much code reusability in mind. Here, λ and µ are rates per minute. Since `exponential()` expects a mean and not a rate, we need to provide their inverse.

```kotlin
createSimulation {
    val lambda = 1.5
    val mu = 1.0
    val rho = lambda / mu

    println(
        "rho is ${rho}. With rho>1 the system is unstable, " +
                "because there are more arrivals than the ATM can serve."
    )

    val atm = Resource("atm", 1)

    class Customer : Component() {
        val ed = exponential(1 / mu).minutes

        override fun process() = sequence {
            request(atm) {
                hold(ed.sample())
            }
        }
    }

    ComponentGenerator(iat = exponential(1 / lambda).minutes) { Customer() }

    run(2000.minutes)

    atm.occupancyTimeline.display()
    atm.requesters.queueLengthTimeline.display()
    atm.requesters.lengthOfStayStatistics.display()

    println("mean waiting time: ${atm.requesters.lengthOfStayStatistics.statistics().mean}")
}
```

```
rho is 1.5. With rho>1 the system is unstable, because there are more arrivals than the ATM can serve.
mean waiting time: 339.56684787394266
```

On average, customers had to wait for more than 5 hours, and it would become worse the longer we simulate.

## Simple WhatIf

To explore the impact of `lambda` and `mu` on these statistics, we rework the example to become a bit more generic.


```kotlin
class AtmCustomer(val mu: Double, val atm: Resource) : Component() {
    val ed = exponential(1 / mu).minutes

    override fun process() = sequence {
        request(atm) {
            hold(ed.sample())
        }
    }
}

class AtmQueue(val lambda: Double, val mu: Double) : Environment() {
    val atm = dependency { Resource("atm", 1) }

    init {
        ComponentGenerator(iat = exponential(1 / lambda).minutes) {
            AtmCustomer(mu, atm)
        }
    }
}
```

Then, we evaluate a parameter grid.


```kotlin
// build parameter grid
val lambdas = (1..20).map { 0.25 }.cumSum()
val mus = (1..20).map { 0.25 }.cumSum()

// run a simulation for each of the 400 combinations
val atms = cartesianProduct(lambdas, mus).map { (lambda, mu) ->
    AtmQueue(lambda, mu).apply { run(100.minutes) }
}.toList()
```

We now extract the ATM parameters along with the mean queue length of each ATM instance into a data frame.


```kotlin
data class QueueStats(val lambda: Double, val mu: Double, val meanQueueLength: Double)

fun AtmQueue.queueStats() =
    QueueStats(lambda, mu, atm.requesters.queueLengthTimeline.statistics().mean!!.roundAny(2))

atms.map { it.queueStats() }.toDataFrame()
```

The first rows of this table are

| lambda | mu | meanQueueLength |
|---|---|---|
| 0.25 | 0.25 | 4.68 |
| 0.25 | 0.5 | 0.31 |
| 0.25 | 0.75 | 0.13 |
| 0.25 | 1.0 | 0.05 |
| 0.25 | 1.25 | 0.02 |

## Parallel WhatIf

Very often, simulation models are complex, so running different simulations in parallel helps to minimize the overall execution time.

First, we build a number of simulations and then run them in parallel using Kotlin coroutines.


```kotlin
val parallelAtms = cartesianProduct(lambdas, mus).map { (lambda, mu) ->
    // instantiate sequentially to simplify dependency injection
    AtmQueue(lambda, mu)
}.toList()

// define parallelization helper
fun <A, B> Iterable<A>.pmap(f: suspend (A) -> B): List<B> = runBlocking {
    map { async(Dispatchers.Default) { f(it) } }.awaitAll()
}

// simulate in parallel
parallelAtms.pmap { it.run(100.minutes) }
```

Something really cool has just happened. We have run as many simulations in parallel as there are cores on this computer.

Next, we can summarize our findings by visualizing the results in a heatmap.


```kotlin
// extract stats and visualize
parallelAtms.map { it.queueStats() }
    .plot(x = { lambda }, y = { mu }, fill = { meanQueueLength })
    .geomTile()
    .title("Mean ATM Queue Length vs Lambda and Mu")
    .xLabel("Lambda").yLabel("Mu")
```

![jpeg](atm_queue_files/atm_queue_14_0.jpg)

As expected, long queues form if the arrival rate exceeds the service rate, which is the area below the diagonal.

## Conclusion

In this example we have explored a simple simulation model. In fact, we have not built just a single model, but instead we have modelled a range of ATMs with different settings to better understand the dynamics of the process at hand.

For complete sources, also see the plain [Kotlin sources](https://github.com/holgerbrandl/kalasim/blob/master/modules/notebook/src/test/kotlin/org/kalasim/examples/atm/Atm.kt). An older version of this example is available as jupyter [notebook](https://nbviewer.org/github/holgerbrandl/kalasim/blob/master/docs/userguide/docs/examples/atm_queue.ipynb). Feel welcome to [get in touch](../index.md#support) for support, suggestions, and questions.
