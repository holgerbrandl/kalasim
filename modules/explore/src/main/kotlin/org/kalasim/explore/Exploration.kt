package org.kalasim.explore

import org.kalasim.Component
import org.kalasim.Environment
import org.kalasim.ExplorationProvider
import org.kalasim.ExplorationResult
import org.kalasim.dependency

/** Register the backend and its private runtime in the owning environment before running. */
fun Environment.enableExploration(backend: ExplorationBackend): ExplorationRuntime {
    check(getOrNull<ExplorationProvider>() == null && getOrNull<ExplorationBackend>() == null) {
        "Exploration is already configured"
    }
    val registered = dependency<ExplorationBackend> { backend }
    val runtime = ExplorationRuntime(this, registered)
    dependency<ExplorationProvider> { runtime }
    return runtime
}

/** Explicit C1 API, including when a process helper is defined outside a Component subclass. */
suspend inline fun <P, reified R : Any> SequenceScope<Component>.explore(
    component: Component,
    alternatives: Iterable<P>,
    noinline branch: suspend SequenceScope<Component>.(P) -> R
): List<ExplorationResult<P, R>> = with(component) {
    this@explore.explore(alternatives, branch)
}

/** Vararg convenience for two or more alternatives. Requiring two fixed
 * arguments prevents ambiguity with the Iterable overload (which also accepts one alternative).
 */
suspend inline fun <P, reified R : Any> SequenceScope<Component>.explore(
    component: Component,
    first: P,
    second: P,
    vararg remaining: P,
    noinline branch: suspend SequenceScope<Component>.(P) -> R
): List<ExplorationResult<P, R>> = explore(component, listOf(first, second) + remaining.asList(), branch)
