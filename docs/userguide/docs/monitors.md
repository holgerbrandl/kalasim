# Monitors

Monitors are a built-in mechanism of `kalasim` to collect data from a simulation. They automatically collect metrics for [resources](resource.md), [components](component.md), [states](state.md) and [collections](collections.md). On top of that, users can define their own monitors.

Monitors allow capturing and visualizing the dynamics of a simulation model. There are two types of monitors:

* [**Level monitors**](#level-monitors) collect data about a variable that keeps its value over a certain length
  of time, such as the length of a queue or the color of a traffic light. Statistics are weighted by duration.
* [**Value monitors**](#value-monitors) collect distributional statistics without a time dimension. Examples are the length of stay in a queue, or the number of processing steps of a part.

For both types, there is an implementation for numerical and for categorical data. All of them are located in the package `org.kalasim.monitors`.

|             | Value monitor             | Level monitor      |
|-------------|---------------------------|--------------------|
| Numerical   | `NumericStatisticMonitor` | `MetricTimeline`   |
| Categorical | `CategoryMonitor`         | `CategoryTimeline` |

Values are added to a monitor with `addValue()`.

Numerical monitors support a wide range of statistical properties via `m.statistics()` including

* `mean`
* `standardDeviation`
* `min` and `max`
* `median` and percentiles (value monitors only)
* `duration` (level monitors only)

To exclude zero entries, use `m.statistics(excludeZeros = true)`.

Monitors can be disabled temporarily. While being disabled, a monitor ignores all added values.

```kotlin
m.disable()   // stop collecting data
m.enable()    // continue to collect data

m.enabled     // check the current status
```

Note that a level monitor is not aware of changes that happened while it was disabled. Its last known level is assumed to persist until the next value is added. To start over with a correct level, reset it with `m.reset(initialValue)` after enabling it.

A disabled level monitor can neither be reset nor queried for its value at a specific time.

## Value Monitors

Value monitors collect values which do not reflect a level, e.g. the processing time of a part.

```kotlin
val processingTime = NumericStatisticMonitor("processing time")

listOf(0, 1.5, 2, 2.5, 3, 3.5, 4, 8).forEach { processingTime.addValue(it) }

processingTime.values            // all collected values
processingTime.statistics().mean // 3.0625
```

A `CategoryMonitor` counts how often each value was added. These counts are available as `m.statistics`, and the fraction of a single value with `m.getPct(value)`.

Calling `m.reset()` will clear all collected values.

## Level Monitors

Level monitors track a level along with the current simulation time, e.g. the number of parts a machine is working on. They always have a value, so an initial value must be provided when creating them.

```kotlin
val queueLength = MetricTimeline("queue length", initialValue = 0)

run(2.minutes)
queueLength.addValue(2)

run(2.minutes)
queueLength.addValue(6)

run(4.minutes)
```

A level monitor can be queried for its value at a specific time, and for the total duration of a level

```kotlin
queueLength[now]                 // current value: 6
queueLength[now - 5.minutes]     // value 5 minutes ago: 2

queueLength.total(2)             // total time with a value of 2: 2 minutes
queueLength.statistics().mean    // mean weighted by duration: 3.5
```

For custom analyses, `stepFun()` provides the progression of the level as a list of records with `time` and `value`.

[//]: # (**{todo}** implement off tallying)
<!--When monitoring is disabled, an off value (see table above) will be tallied. All statistics will ignore the periods from this-->
<!--off to a non-off value. This also holds for the `xduration()` method, but NOT for xt() and tx(). Thus,-->
<!--the x-arrays of `xduration()` are not necessarily the same as the x-arrays in xt() and tx(). This is-->
<!--the reason why there's no x() or t() method. |n|-->
<!--It is easy to get just the x-array with `xduration()[0]` or `xt()[0]`.-->

<!--It is important that a user *never* tallies an off value! Instead use Monitor.monitor(False)-->

<!--With the monitor method, a level monitor can be enbled or disabled.-->

<!--Also, the current monitor status (enabled/disabled) can be retrieved.-->

Calling `m.reset(initialValue)` will clear all collected values and timestamps, and starts over with the given value. Similarly, `m.resetToCurrent()` keeps just the current value.

## Histograms

The statistics of a numerical monitor can be printed with `println(m.statistics())`. For the `processingTime` from above, this will print

```json
{
  "entries": 8,
  "median": 2.352,
  "mean": 3.063,
  "ninety_pct_quantile": 8,
  "standard_deviation": 2.352,
  "ninetyfive_pct_quantile": 8
}
```

!!! warning

    Currently, the `median` in printed statistics of value monitors mistakenly shows the standard deviation. Use `m.statistics().median` instead to obtain the correct value (`2.75` in the example).

To also print a histogram use `printHistogram()`. The number of bins is optional. At least 3 values are needed to print a histogram of a `NumericStatisticMonitor`.

```kotlin
processingTime.printHistogram(binCount = 5)
```

In addition to the statistics, this will print

```
Histogram of: 'processing time'
              bin | entries |  pct |                                         
[.00, 1.60]       |       2 |  .25 | **********                              
[1.60, 3.20]      |       3 |  .38 | ***************                         
[3.20, 4.80]      |       2 |  .25 | **********                              
[4.80, 6.40]      |       0 |  .00 |                                         
[6.40, 8.00]      |       1 |  .12 | *****                                   
```

Histograms of categorical monitors show values instead of bins.

```kotlin
enum class Brand { AUDI, VW, PORSCHE, TOYOTA }

val m = CategoryMonitor<Brand>("cars")

m.addValue(AUDI)
m.addValue(AUDI)
m.addValue(VW)
repeat(4) { m.addValue(PORSCHE) }

m.printHistogram()
```

The output of this:

```
Summary of: 'cars'
# Records: 7
# Levels: 3

Histogram of: 'cars'
              bin |  values |  pct |                                         
AUDI              |    2.00 |  .29 | ***********                             
VW                |    1.00 |  .14 | ******                                  
PORSCHE           |    4.00 |  .57 | ***********************                 
```

It is also possible to specify the values to be shown:

```kotlin
m.printHistogram(values = listOf(AUDI, TOYOTA))
```

All other values are aggregated as `rest`, and listed values are displayed even if they were not observed.

```
Histogram of: 'cars'
              bin |  values |  pct |                                         
AUDI              |    2.00 |  .29 | ***********                             
TOYOTA            |     .00 |  .00 |                                         
rest              |    5.00 |  .71 | *****************************           
```

To sort the histogram by weight, that is by the number of entries (or the duration for a `CategoryTimeline`), use

```kotlin
m.printHistogram(sortByWeight = true)
```

The output of this:

```
Histogram of: 'cars'
              bin |  values |  pct |                                         
PORSCHE           |    4.00 |  .57 | ***********************                 
AUDI              |    2.00 |  .29 | ***********                             
VW                |    1.00 |  .14 | ******                                  
```

The histogram of a `MetricTimeline` is weighted by duration. For the `queueLength` from [above](#level-monitors), `queueLength.printHistogram()` will print

```
Histogram of: 'queue length'
              bin | entries |  pct |                                         
[.00, .60]        |     256 |  .26 | **********                              
[.60, 1.20]       |       0 |  .00 |                                         
[1.20, 1.80]      |       0 |  .00 |                                         
[1.80, 2.40]      |     264 |  .26 | ***********                             
[2.40, 3.00]      |       0 |  .00 |                                         
[3.00, 3.60]      |       0 |  .00 |                                         
[3.60, 4.20]      |       0 |  .00 |                                         
[4.20, 4.80]      |       0 |  .00 |                                         
[4.80, 5.40]      |       0 |  .00 |                                         
[5.40, 6.00]      |     480 |  .48 | *******************                     
```

Here, the bins are estimated by sampling 1000 values from the observed distribution, so the entries are approximate. To show the exact duration per value instead of bins use

```kotlin
queueLength.printHistogram(valueBins = true)
```

The output of this, with durations in ticks:

```
Histogram of: 'queue length'
              bin |  values |  pct |                                         
0.0               |    2.00 |  .25 | **********                              
2.0               |    2.00 |  .25 | **********                              
6.0               |    4.00 |  .50 | ********************                    
```


##  Monitors Arithmetics

Metric timelines can be combined with each other, or with a constant

```kotlin
val mtA = MetricTimeline("a", initialValue = 1)
val mtB = MetricTimeline("b", initialValue = 2)

// we can do all types of arithmetics
mtA + mtB
mtA - mtB
mtA * mtB
mtA / mtB

mtA * 3

// or work out their sum or average over time
listOf(mtA, mtB).sum()
listOf(mtA, mtB).mean()
```

The result is a new `MetricTimeline<Double>`, which does not reflect later changes of the original timelines.

It is also possible to merge the counts of multiple `CategoryMonitor`s

```kotlin
val monitorA = CategoryMonitor<Brand>()
val monitorB = CategoryMonitor<Brand>()

// ... run simulation

val mergedStats: FrequencyTable<Brand> = listOf(monitorA, monitorB).mergeStats()
```

A `FrequencyTable<T>` is simply a `Map<T, Double>`.

See [`MonitorTests`](https://github.com/holgerbrandl/kalasim/blob/master/src/test/kotlin/org/kalasim/test/MonitorTests.kt) for more examples.

## Slicing of monitors

Level monitors can be sliced to analyze a specific time range. Use cases for slicing are

* to get statistics with respect to a given time period, most likely a subrun
* to get statistics with respect to a recurring time period, like hour 0-1, hour 1-2, etc.

A `CategoryTimeline` can be summarized for a time range

```kotlin
val light = CategoryTimeline("light", initialValue = "red")

run(1.hours)
light.addValue("green")

run(2.hours)
light.addValue("red")

run(1.hours)

// compute the total duration per value for a range: {green=1h, red=1h}
light.summed(now - 2.hours, now)

// same but as relative frequencies
val dist: EnumeratedDistribution<String> = light.valueDistribution(now - 2.hours, now)
```

To extract a time range from a `MetricTimeline` as a new timeline, use `clip()`

```kotlin
val lastHour = queueLength.clip(start = now - 1.hours, end = now)

lastHour.statistics().mean
```

##  Summarizing a monitor

The `statistics()` of numerical monitors are a snapshot, which does not change when the simulation continues, or when the monitor is reset. This is particularly useful for persisting monitor statistics for later analysis, e.g. by converting them with `m.statistics().toJson()`.

## Visualization

It is possible to render monitors with the extension function `display()`

```kotlin
import org.kalasim.plot.kravis.display

NumericStatisticMonitor.display()
MetricTimeline.display()
CategoryTimeline.display()
```

![](monitors_images/monitor.png)

It is provided by the modules `kalasim-kravis` and `kalasim-letsplot`, see [visualization](visualization.md#framework-support).

When displaying multiple monitors, `kravis` allows navigating back and forth between them in its plotting window with the arrow keys.

Note that monitor visualization just works in retrospect. It is not (yet) possible to view the progression while a simulation is still running.
