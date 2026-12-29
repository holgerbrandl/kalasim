# Welcome to `kalasim`

[ ![Download](https://img.shields.io/github/v/release/holgerbrandl/kalasim) ](https://github.com/holgerbrandl/kalasim/releases)  [![Build Status](https://github.com/holgerbrandl/kalasim/workflows/build/badge.svg)](https://github.com/holgerbrandl/kalasim/actions?query=workflow%3Abuild)  [![slack](https://img.shields.io/badge/kotlinlang%20slack-kalasim-yellowgreen)](https://kotlinlang.slack.com/messages/kalasim/)
[![github-discussions](https://img.shields.io/badge/discuss-kalasim-orange)](https://github.com/holgerbrandl/kalasim/discussions)

**State your requirements, let an AI agent build the simulation, and validate it with your own data.**

`kalasim` is a [discrete event simulation](theory.md#what-is-discrete-event-simulation) engine for people and the AI
agents they work with. A model is plain [Kotlin](https://kotlinlang.org/): an agent can write it, compile it, test it, run
experiments with it and explain the outcome. You bring the process knowledge, ask the questions and decide what to trust.
Model building turns from a craft into a requirements process, with first results in hours instead of weeks or months.

Use it to plan capacity, compare operating policies, build digital twins, or predict the consequences of a decision before
you make it.

## Build Models with AI

Open a project with `kalasim` as a [dependency](setup.md) in your coding agent, and state what you need in your own words:

```text
Build a kalasim model of our packing station. Orders arrive at 24 per hour, and at 48 per
hour between 12:00 and 14:00. Three packers need 6 minutes per order on average.

How many extra packers do we need to keep the mean wait below 5 minutes?

List your assumptions first, and tell me what is missing. Add a test which compares a
simplified variant with queueing theory. Then compare the model with the shifts in orders.csv.
```

From there on, you work in a loop:

```mermaid
flowchart LR
    Q[State<br>requirements] --> M[Agent writes<br>model and tests]
    M --> X[Agent runs<br>experiments]
    X --> V[Agent compares<br>with past data]
    V --> R[You review assumptions,<br>changes and results]
    R -->|Refine| Q
    R -->|Accept| D[Merge and use]
```

`kalasim` suits this way of working because of how it is designed:

| Property | What it means for AI-assisted modeling |
| --- | --- |
| Models are text | Agents read and write them directly. Each change can be reviewed as a diff. |
| Static types and explicit time units | The compiler reports many mistakes to the agent before a simulation is run. |
| Processes read like their description | `request`, `hold` and `wait` can be checked by someone who knows the process, but not Kotlin. |
| Runs without a user interface | Agents and CI pipelines can run tests and experiments unattended. |
| Repeatable random streams | A reported result can be reproduced, and policies can be compared under the same conditions. |
| Structured [events](events.md) and [metrics](monitors.md) | Agents can investigate why a model behaves as it does. |

!!! warning "A model that runs is not necessarily right"

    Agents can misread a process and still deliver code which compiles and runs. Ask for assumptions and tests,
    [validate the model with historical data](articles/2026-12-20-predict-operational-decisions.md#validate-against-history), and
    keep a person responsible for decisions.

The article [Predict the Impact of Operational Decisions in Hours, Not Months](articles/2026-12-20-predict-operational-decisions.md) works through a complete
example, from the requirements to a controller that predicts the effect of its decisions, including measured results.

## From Model to Decision

A model can do more than answer a single question. With [speculative exploration](exploration.md), a running simulation
branches into several possible futures, compares their outcomes and continues with the best decision:

```kotlin
val outcomes = explore(listOf(0, 1, 2, 3)) { extraPackers ->
    station.flexPackers = extraPackers
    hold(90.minutes)
    station.result().cost
}

station.flexPackers = outcomes.minBy { it.result }.alternative
```

Exploration is an experimental, optional module, and currently requires Linux or WSL.

## Why Code-First?

`kalasim` is neither low-code nor no-code. It follows a _code-first_ philosophy, which enables version control, refactoring,
unit testing, and continuous integration and deployment (CI/CD). Writing the code used to be the price for these benefits.
With AI agents doing much of the writing, they are available to simulation practitioners, process analysts and industrial
engineers who are not software developers.

The engine is implemented in Kotlin and runs on the [JVM](https://github.com/openjdk/jdk). It
uses suspendable [coroutines](https://kotlinlang.org/docs/reference/coroutines-overview.html) for process
definitions, [koin](https://github.com/InsertKoinIO/koin) for dependency injection,
and [Apache Commons Math](https://commons.apache.org/proper/commons-math/) for statistical analysis and probability
distributions. It does not depend on a visualization framework, but provides integration examples
for [plotly.kt](https://github.com/mipt-npm/plotly.kt), [lets-plot](https://github.com/JetBrains/lets-plot-kotlin),
and [kravis](https://github.com/holgerbrandl/kravis). For additional technical references,
see [acknowledgements](about.md#acknowledgements).

`kalasim` has been deployed across industrial sectors, from automotive supply chain optimization to precision execution
control in semiconductor manufacturing.

---

!!! tip "KotlinConf Presentation"

We presented at [KotlinConf](https://kotlinconf.com/talks/389146/) in Amsterdam, joining technology leaders from cloud
computing, mobile development, and data science for collaborative knowledge exchange. Our presentation on "Make more
money by modeling and optimizing your business processes with Kotlin" was well-received by the professional community:


<div class="video-wrapper">
  <iframe width="750" height="500" src="https://www.youtube.com/embed/1pqVCOZp9Ko" frameborder="0" allowfullscreen></iframe>
</div>

[//]: # (https://www.youtube.com/watch?v=lo1BhmF5DVU)

---



## Core Features

`kalasim` is a comprehensive [process-oriented](theory.md) discrete event simulation (DES) engine designed for
industrial applications.

* [Simulation entities](component.md) employ generative process descriptions that define interactions and dependencies
  with other system entities
* A well-defined, expressive process interaction vocabulary,
  including [hold](component.md#hold), [request](component.md#request), [wait](component.md#wait),
  and [passivate](component.md#passivate) operations
* An [event trigger queue](basics.md#event-queue) that maintains scheduled future actions and serves as the primary
  mechanism for simulation state progression
* Integrated [monitoring](monitors.md) and [statistical analysis](analysis.md) capabilities throughout the entire API

Find out more about the [basics](basics.md) of a `kalasim` simulation.

## First Example

You do not need to write models by hand, but it helps to be able to read them. Let’s start with a very simple model. The example demonstrates the main mode of operation, the core API and the component process model implemented in `kalasim`. We want to build a simulation where a single car is driving around for a some time before stopping in front of a red traffic light.

```kotlin
//{!api/Car.kts!}
```

Curious about an in-depth analysis of this example? It's your lucky day, see [here](examples/car.md).

## How to Contribute

We welcome contributions from the community. Please submit ideas and suggestions to the
project [issue tracker](https://github.com/holgerbrandl/kalasim/issues).

Pull requests are always appreciated and will be reviewed promptly.

## Support

For questions and discussions, please visit the
project's [discussion forum](https://github.com/holgerbrandl/kalasim/discussions).

You are also invited to join our community on [kotlinlang.slack.com](http://kotlinlang.slack.com) in the `#kalasim`
channel.

