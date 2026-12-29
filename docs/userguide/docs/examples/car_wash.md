<!--## Car Wash-->

In this example, we'll learn how to wait for resources. The example is adapted from the [SimPy example](https://simpy.readthedocs.io/en/latest/examples/carwash.html).

We simulate a carwash with a limited number of machines and a number of cars that arrive at the carwash to get cleaned. The limited number of washing machines is modeled as a [resource](../resource.md).

When a car arrives at the carwash, it requests a machine. Once it got one, it is washed for 5 minutes. It finally releases the machine and leaves.

After creating three initial cars, a [component generator](../component.md#component-generator) creates new cars after a random time interval as long as the simulation continues.

```kotlin
//{!CarWash.kt!}
```
