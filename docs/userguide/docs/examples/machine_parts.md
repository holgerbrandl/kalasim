<!--## Machine Parts-->

This model demonstrates the use of *stacked* interrupts. It is adapted from an example of [salabim](https://github.com/salabim/salabim).

Each of two machines has three parts, that are subject to failure. If one or more of these parts have failed, the machine is stopped. Only when all parts are operational, the machine can continue its work (hold).

For a machine to work it needs the resource. If, during the requesting of this resource, one or more parts of that machine break down, the machine stops requesting until all parts are operational.

In this model the interrupt level frequently gets to 2 or 3 (all parts broken down).

Have a close look at the trace output to see what is going on.

```kotlin
//{!MachineWithParts.kt!}
```
