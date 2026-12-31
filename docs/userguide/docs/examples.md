<!--# Examples-->

There's nothing more intriguing than a good example. To provide an entry path into the `kalasim` API, the examples below are grouped by difficulty. This categorization is opinionated, so feel free to start with whatever topic interests you most.

Simple

* [Car](examples/car.md) - A single car, a driver, and a red traffic light in the middle of the night. The best place to start, with an extensive code walkthrough.
* [Traffic](examples/traffic.md) - Cars need to pass a traffic light to refill at a gas station with a limited number of pumps. Shows how states, resources and dependency injection work together.
* [Bank Office with 1 clerk](examples/bank_office.md#simple-bank-office-1-clerk) - A classic queue, where customers arrive at a bank and are served by a single clerk.
* [Bridge Game](examples/bridge_game.md) - A survival analysis of the deadly glass bridge game from the Netflix series Squid Game.

Moderate

* [Movie Theater](examples/movie_theater.md) - One ticket counter, three movies, and a limited number of seats. Customers leave the queue once their movie is sold out.
* [Car Wash](examples/car_wash.md) - A car wash with a limited number of machines, and a continuous stream of new customers.
* [Machine Parts](examples/machine_parts.md) - Machines consist of multiple parts that may fail, and work only if all of them are operational. Demonstrates stacked interrupts.
* [Machine Shop](examples/machine_shop.md) - A day in the life of a busy repairman. Broken machines need to be repaired first, while less important tasks have to wait. Demonstrates interrupts and preemptive resources.
* [The Ferryman](examples/ferryman.md) - A wild river, one boat only, and a patient ferryman transporting passengers across the water. Demonstrates how to consume a queue in batches.

Elaborate

* [ATM Queue](examples/atm_queue.md) - The canonical M/M/1 queue model, illustrated with a cash machine. Also shows how to compare different configurations by running multiple simulations in parallel.
* [Gas Station](examples/gas_station.md) - This time, the focus is on the station itself. Its pumps share a single fuel tank, which needs to be refilled in time to keep serving customers. Demonstrates depletable resources.
* [Bank Office](examples/bank_office.md#bank-office-with-resources) - The bank again, but now with multiple clerks and impatient customers. The same problem is solved in different ways using resources, states and standby.
* [Dining Philosophers](examples/dining_philosophers.md) - Philosophers sit at a round table with bowls of spaghetti, but need to share their forks to eat. A classic synchronization problem from computer science.
* [Office Tower](examples/office_tower.md) - A busy office building, where people need to get from floor to floor using a limited number of elevators.
* [Call Center](examples/callcenter.md) - How many agents does a support hotline need? A resource planning analysis to find out before the real customers do.
* [Emergency Room](examples/emergency_room.md) - Patients arrive unpredictably, injuries differ in severity, and doctors and operating rooms are limited. Who should be treated first, and which room should be prepared?
* [Lunar Mining](animation/lunar_mining.md) - A fleet of autonomous robots searches the moon for water deposits, and ships the water to a base with very thirsty astronauts. Includes a process animation.
* [SMT Factory](examples/smt_factory.md) - Circuit boards pass a line of tightly coupled machines, which are supplied by automated guided vehicles. Demonstrates how blocking, starvation and collision-free traffic emerge from a chain of resources.
* [Parcel Sorting and Palletizing](examples/parcel_sorting.md) - An entire plant, from the infeed to the truck. Parcels pass 24 conveyors, a turntable, a shuttle, lifts, a sorter and robots on their way to the truck. Demonstrates handovers without deadlocks, and an animation in the browser.

Speculative Exploration

These examples use the experimental [exploration](exploration.md) module to evaluate alternative futures from within a running simulation. An [animated article](articles/2026-12-31-simulation-snapshots.md) explains how it works.

* [Loop Sorter](examples/loop_sorter.md) - A chute of a loop sorter fails, so its parcels keep circulating and take up the space of all others. What would happen if we made a different decision right now?
* [Adaptive Capacity Planning](examples/adaptive-capacity-planning.md) - A controller periodically adjusts processing capacity under stochastic demand. Nested exploration allows it to anticipate its own next decision.
