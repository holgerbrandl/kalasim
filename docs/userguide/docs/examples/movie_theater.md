# Movie Theater


Covers:

* [Resources](../resource.md), and in particular [depletable resources](../resource.md#depletable-resources)
* Nested requests
* [Reneging](../component.md#request) with a request timeout

This example models a movie theater with one ticket counter selling tickets for three movies (next show only). People arrive at random times and try to buy a random number (1–6) of tickets for a random movie. Those who can not get enough tickets leave without buying any.

The movie theater is just an object to assemble all the related data (the counter, the tickets left per movie, and the number of customers who left without a ticket). The counter is a resource with a capacity of one. The tickets of each movie are modeled as a depletable resource.

The process of a moviegoer (`Cineast`) first requests the counter. Once it is their turn, they request the desired number of tickets. As there is no point in waiting for more tickets, this request is configured with a timeout of 0 minutes. If it can not be honored immediately, `failed` is set, and the moviegoer leaves the theater. This may also happen before a movie is sold out completely, e.g. if someone tries to buy 5 tickets but only 3 are left.

Moviegoers are created by a [component generator](../component.md#component-generator), which also chooses the movie and the number of tickets.
```kotlin
//{!MovieRenege.kt!}
```

At the end of the simulation, the following summary is printed

```
Movie Julia Unchained sold out 46.17 minutes after ticket counter opening.
57 walked away after film was sold out.
Movie Kill Process sold out 30.8 minutes after ticket counter opening.
67 walked away after film was sold out.
Movie Pulp Implementation sold out 43.68 minutes after ticket counter opening.
62 walked away after film was sold out.
```

The example also details out how we could now easily plot the occupancy progressions using automatically captured [monitoring](../monitors.md) data.

![](occupancy_progressions.png)

Adapted from [SimJulia example](https://simjuliajl.readthedocs.io/en/stable/examples/2_movie_renege.html).
