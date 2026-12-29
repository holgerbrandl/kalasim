<!--## Traffic-->

The following example integrates three simulation entities

* A gas station with a limited number of pumps
* A traffic light that prevents cars from driving, and is toggled every 6 minutes by a controller
* Multiple cars that need to pass the traffic light to reach the gas station. There, each car needs to refill, before it reaches the end of its life in the simulation.

The example illustrates how to establish a simple interplay of [states](../state.md) and [resources](../resource.md). It is realized elegantly with [dependency injection](../basics.md#dependency-injection).

```kotlin
//{!Traffic.kts!}
```

Here, we use both lazy injection with `inject<T>()` and instance retrieval with `get<T>()`. For details see [koin reference](https://insert-koin.io/docs/reference/koin-core/injection-parameters)

