package org.kalasim

import kotlin.reflect.KType

/** An alternative and its evaluation, in the order supplied to explore(). */
data class ExplorationResult<P, R>(val alternative: P, val result: R)

class ExplorationNotEnabledException : IllegalStateException(
    "No exploration backend registered in this environment. Add kalasim-explore and call enableExploration(backend) before explore()."
)

/** Optional provider contract. Core knows neither checkpoints nor serialization.
 * Implementations must isolate speculative state and restore the caller before returning results.
 * Register one provider per environment; this SPI is experimental.
 */
interface ExplorationProvider {
    fun <R : Any> fork(component: Component, count: Int, resultType: KType): ExplorationStep<R>
}

/** The provider either selects a branch or supplies the ordered results to the parent. */
sealed interface ExplorationStep<R : Any> {
    /** Completion must end this speculative continuation, never return to its parent. */
    data class Evaluate<R : Any>(val index: Int, val finish: (R) -> Nothing) : ExplorationStep<R>
    data class Resume<R : Any>(val results: List<R>) : ExplorationStep<R>
}

@PublishedApi
internal suspend fun <P, R : Any> SequenceScope<Component>.exploreWithProvider(
    component: Component,
    alternatives: Iterable<P>,
    resultType: KType,
    branch: suspend SequenceScope<Component>.(P) -> R
): List<ExplorationResult<P, R>> {
    // Fail before evaluating the alternatives or taking a snapshot.
    val provider = component.env.getOrNull<ExplorationProvider>() ?: throw ExplorationNotEnabledException()
    check(component.isCurrent && component.env.currentComponent === component) {
        "explore() requires the current component"
    }
    val candidates = alternatives.toList()
    require(candidates.isNotEmpty()) { "At least one alternative is required" }
    val forkTime = component.env.now
    val step = provider.fork<R>(component, candidates.size, resultType)
    check(component.isCurrent && component.env.currentComponent === component && component.env.now == forkTime) {
        "Exploration did not preserve the current scheduler event"
    }
    return when (step) {
        is ExplorationStep.Evaluate -> {
            require(step.index in candidates.indices) { "Invalid alternative index: ${step.index}" }
            step.finish(branch(candidates[step.index]))
        }
        is ExplorationStep.Resume -> {
            check(step.results.size == candidates.size) { "Unexpected number of exploration results" }
            candidates.zip(step.results) { alternative, result -> ExplorationResult(alternative, result) }
        }
    }
}
