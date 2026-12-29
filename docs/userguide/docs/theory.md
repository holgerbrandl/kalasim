# Simulation Theory

As defined by Shannon (1975),
> a simulation is the process of designing a model of a real system and conducting experiments with this model for the
purpose either of understanding the behavior of the system or of evaluating various strategies
(within the limits imposed by a criterion or a set of criteria) for the operation of the system.


## What is discrete event simulation?

A discrete event simulation (DES) is a tool to study the behavior of stochastic, dynamic and discretely evolving systems such as

* Factories
* Ports & airports
* Traffic
* Supply chains & logistics
* Controlling

In fact, every process that is founded on discrete state changes is suitable to be simulated with a discrete event simulation such as `kalasim`.

As described by [Ucar, 2019](https://www.jstatsoft.org/article/view/v090i02), the discrete nature of a system arises as soon as its behavior can be described in terms of events, which is the most fundamental concept in DES. An event is an instantaneous occurrence that may change the state of the system. Between events, all state variables remain constant.

<!-- see Ucar, 2019 page 2-->
There are several main DES paradigms:

* In *activity-oriented* DES, the simulation clock advances in fixed time increments. At each increment, all simulation entities are scanned and possibly reevaluated. Clearly, simulation performance degrades quickly with smaller increments and increasingly complex models.
* *Event-oriented* DES is built around a list of scheduled events ordered by future execution time. During a simulation, these events are processed sequentially to update the state of the model.
* *Process-oriented* DES refines the event-oriented approach by defining a vocabulary of interactions to describe the interplay between simulation entities. This vocabulary is used by the modeler to define the life cycle process of each simulation entity.

`kalasim` implements the process-oriented paradigm. Its vocabulary is described in the chapter about [process interaction](component.md#process-interaction).

To illustrate the difference, consider a customer who is served by a clerk. In an event-oriented model, the behavior is split into separate event handlers:

```mermaid
flowchart LR
    E1["Arrival handler"] -.->|schedules| E2["Service start handler"] -.->|schedules| E3["Service end handler"]
```

In a process-oriented model, it is written down as a single process:

```mermaid
flowchart LR
    P1["Customer arrives"] --> P2["request(clerk)"] --> P3["hold(5.minutes)"] --> P4["Customer leaves"]
```


## Applications of discrete event simulation

Depending on the system in question, DES and `kalasim` in particular can provide insights into the efficiency, risks or effectiveness of a process. In addition, it allows assessing alternative *what-if* scenarios. Very often, planning is all about estimating the effect of changes to a system, such as more or fewer drivers, machines, repair cycles, or cargo trolleys.

Typical applications of discrete event simulations are

* Production planning (such as bottleneck analysis)
* Dimensioning (How many drivers are needed? How many servers?)
* Process automation & visualization
* Digital twin development
* Project management

For in-depth primers about simulation see the [DSOL manual](https://simulation.tudelft.nl/dsol/manual/2-theory/introduction/) or [Ucar, 2019](https://www.jstatsoft.org/article/view/v090i02).


## Other Simulation Tools

There are too many simulation tools to list them all. In general, there are graphical tools and APIs. Graphical tools, such as [AnyLogic](https://www.anylogic.com/), excel by providing a flat learning curve and great visuals, but often lack interfaces for extensibility or automation. APIs are usually much more flexible, but often lack an intuitive approach to actually build simulations.

Out of the great number of APIs, we [pinpoint](about.md#acknowledgements) just those projects and products which served as a source of inspiration when developing `kalasim`.
