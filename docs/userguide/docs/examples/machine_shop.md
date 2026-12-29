<!--## Machine Shop-->

In this example, we'll learn how to interrupt a process because of more important tasks. The example is adapted from the [SimPy Machine Shop Example](https://simpy.readthedocs.io/en/latest/examples/machine_shop.html).

The example covers [interrupt](../component.md#interrupt) and [preemptive resources](../resource.md#pre-emptive-resources).

The example comprises a workshop with `n` identical machines. A stream of jobs (enough to keep the machines busy) arrives. Each machine breaks down periodically. Repairs are carried out by one mechanic. The mechanic has other, less important tasks to perform, too. Broken machines preempt these tasks. The mechanic returns to them when done with the machine repair. The workshop works continuously.

There are two processes per machine:

1. `Machine` implements the actual behavior of the machine (producing parts).
2. `MachineWear` periodically interrupts the machine to simulate its failure, and requests its repair.

They are modeled as separate components, because a component can have just one active process at a time.

The other tasks of the mechanic are also modeled as a component, named `side jobs`. The mechanic is a [preemptive resource](../resource.md#pre-emptive-resources) with a capacity of `1`. Machine repairs are requested with the default priority `NORMAL` (0), and the side jobs with a lower priority of `-1`. Hence, a repair will bump a side job.

```kotlin
//{!MachineShop.kt!}
```