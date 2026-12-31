# Welcome to `kalasim` { .banner-title }

![kalasim](images/logo/kalasim-banner.svg#only-light){ width=280 }
![kalasim](images/logo/kalasim-banner-dark.svg#only-dark){ width=280 }

[ ![Download](https://img.shields.io/github/v/release/holgerbrandl/kalasim) ](https://github.com/holgerbrandl/kalasim/releases)  [![Build Status](https://github.com/holgerbrandl/kalasim/workflows/build/badge.svg)](https://github.com/holgerbrandl/kalasim/actions?query=workflow%3Abuild)  [![slack](https://img.shields.io/badge/kotlinlang%20slack-kalasim-yellowgreen)](https://kotlinlang.slack.com/messages/kalasim/)
[![github-discussions](https://img.shields.io/badge/discuss-kalasim-orange)](https://github.com/holgerbrandl/kalasim/discussions)

`kalasim` is a [discrete event simulation](theory.md#what-is-discrete-event-simulation) framework for building digital
twins. Models are written in Kotlin with a compact, statically typed API, and come with dependency injection, persistence,
structured logging and automation built in.

It is made for simulation practitioners, process analysts and industrial engineers who need more than conventional
simulation tools offer to analyze and optimize business-critical processes. It is used in industry, from automotive supply
chain optimization to execution control in semiconductor manufacturing.

## Some Examples

[![Two electronics production lines with AGVs in 3D](images/showcase/smt_factory.jpg) **Manufacturing** SMT factory, in 3D with NVIDIA Omniverse](articles/2026-12-31-omniverse-visualization.md)
[![Parcel sorting with conveyors, palletizers and docks](images/showcase/conveyor.jpg) **Logistics** Parcel sorting and palletizing, in the browser with PixiJS](examples/parcel_sorting.md)
[![Elevators moving between the floors of an office building](images/showcase/office_tower.jpg) **Business Operations** Office tower, in 2D with OPENRNDR](examples/office_tower.md)
[![Harvesters searching for water deposits around a base](images/showcase/lunar_mining.jpg) **Resource Extraction** Lunar mining, in 2D with OPENRNDR](animation/lunar_mining.md)
{: .showcase }

[![Timeline of the rooms used by each doctor](images/showcase/emergency_room.jpg) **Healthcare** Emergency room schedule](examples/emergency_room.md)
[![Waiting orders and packers over time for three staffing policies](images/showcase/staffing.jpg) **Workforce Planning** Staffing policies compared](articles/2026-12-20-predict-operational-decisions.md)
[![Failed chutes, parcels on the belt and staged parcels for three strategies](images/showcase/loop_sorter.jpg) **Resilience** Loop sorter failures](articles/2026-12-20-loop-sorter-case-study.md)
[![Water reserves over time for 1 to 9 harvesters, with many runs each](images/showcase/fleet_sizing.jpg) **Capacity Planning** Harvester fleet sizing](animation/lunar_mining.md)
{: .showcase .showcase-charts }

## Why kalasim?

Unlike many simulation tools, `kalasim` is neither low-code nor no-code. It is _code-first_: models are plain, statically
typed code, so you can version, refactor, unit-test and deploy them like any other software. This also makes them well
suited for [development with AI coding agents](#build-models-with-ai).

`kalasim` is implemented in [Kotlin](https://kotlinlang.org/) and
uses [coroutines](https://kotlinlang.org/docs/reference/coroutines-overview.html) to express process definitions
naturally. It runs on the [JVM](https://github.com/openjdk/jdk), with event processing and memory management optimized for
large, complex systems. [koin](https://github.com/InsertKoinIO/koin) provides dependency injection,
and [Apache Commons Math](https://commons.apache.org/proper/commons-math/) provides statistics and probability
distributions. See the [acknowledgements](about.md#acknowledgements) for more.

We provide examples for integrating `kalasim` models with numerous visualization frameworks: for analytics,
[plotly.kt](https://github.com/mipt-npm/plotly.kt),
[lets-plot](https://github.com/JetBrains/lets-plot-kotlin) and [kravis](https://github.com/holgerbrandl/kravis); for animation,
[PixiJS](articles/2026-12-31-des-visualization.md#3-replay-in-the-browser)
and [NVIDIA Omniverse](articles/2026-12-31-omniverse-visualization.md).

For an introduction, watch
our [KotlinConf talk](https://kotlinconf.com/talks/389146/) "Make more money by modeling and optimizing your business
processes with Kotlin":

<div class="video-wrapper">
  <iframe width="750" height="500" src="https://www.youtube.com/embed/1pqVCOZp9Ko" frameborder="0" allowfullscreen></iframe>
</div>

[//]: # (https://www.youtube.com/watch?v=lo1BhmF5DVU)

## Core Features

`kalasim` is a [process-oriented](theory.md) discrete event simulation (DES) engine.

* [Simulation entities](component.md) with process descriptions that define how they interact with each other
* An expressive vocabulary for process interaction,
  including [hold](component.md#hold), [request](component.md#request), [wait](component.md#wait)
  and [passivate](component.md#passivate)
* An [event queue](basics.md#event-queue) that schedules future actions and drives the simulation
* [Monitoring](monitors.md) and [statistical analysis](analysis.md) throughout the API
* Experimental [speculative exploration](exploration.md) to branch a running simulation into several possible futures and
  compare their outcomes (optional module, requires Linux or WSL)

To learn more, start with the [basics](basics.md) of a `kalasim` simulation.

## First Example

Let’s start with a very simple model, which shows the core API and how components define their process. A single car drives
around for some time before it stops at a red traffic light.

```kotlin
//{!api/Car.kts!}
```

For an in-depth analysis, see the [car example](examples/car.md).

## Build Models with AI

You can write `kalasim` models by hand, or let an AI coding agent help you. Open a project with `kalasim` as
a [dependency](setup.md) in your agent, and describe the process and your question:

```text
Build a kalasim model of our packing station. Orders arrive at 24 per hour, and at 48 per
hour between 12:00 and 14:00. Three packers need 6 minutes per order on average.

How many extra packers do we need to keep the mean wait below 5 minutes?

List your assumptions first, and add a test which compares a simplified variant with
queueing theory.
```

Static types and explicit time units let the compiler catch many mistakes before a simulation is run. Repeatable random
streams, structured [events](events.md) and [metrics](monitors.md) help both you and the agent to verify the results.

!!! warning "A model that runs is not necessarily right"

    Agents can misread a process and still deliver code which compiles and runs. Review the assumptions, and
    [validate the model with historical data](articles/2026-12-20-predict-operational-decisions.md#validate-against-history).

For a complete example, see [Predict the Impact of Operational Decisions in Hours, Not Months](articles/2026-12-20-predict-operational-decisions.md).

## How to Contribute

`kalasim` has a growing community of researchers, practitioners and engineers, and contributions are welcome. Please submit
ideas and suggestions to the [issue tracker](https://github.com/holgerbrandl/kalasim/issues), or open a pull request.

## Support

For questions and discussions, please visit the [discussion forum](https://github.com/holgerbrandl/kalasim/discussions), or
join the `#kalasim` channel on [kotlinlang.slack.com](https://kotlinlang.slack.com).
