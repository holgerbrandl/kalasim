package org.kalasim.analysis

import org.kalasim.*
import org.kalasim.misc.*
import org.kalasim.monitors.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.Instant

/**
 * Logs metrics for measuring load and event distribution on the internal bus.
 *
 * @property timelineInterval The duration interval in simulation time coordinates for measuring event rate in the timeline.
 * @property walltimeInterval The duration interval in walltime coordinates for measuring event rate in wall time. Rates are only logged while the simulation is running. Use `null` to disable.
 * @constructor Creates a BusMetrics instance.
 */
class BusMetrics(
    val timelineInterval: Duration = 1.minutes,
    val walltimeInterval: Duration? = 10.seconds
) : Component("BusMetrics") {

    // we measure 2 aspects overall event load and event distribution
    val eventDistribution = CategoryMonitor<String>("Event Types")

    var eventCount = 0
    // incremented by the simulation thread, but consumed by the wall-time logging thread
    private val eventCountWT = AtomicInteger()

    var eventsTotal = 0

    val evenRateTimeline = MetricTimeline("#Events/${timelineInterval}", 0)
    val eventRateWT = mutableListOf<Pair<Instant, Double>>()
    val wtLogger: Thread?

    init {
        env.addEventListener {
            eventDistribution.addValue(it.eventType)

            eventCount++
            eventCountWT.incrementAndGet()
            eventsTotal++
        }

        wtLogger = if(walltimeInterval != null) {
            thread(isDaemon = true) {
                while(true) {
                    try {
                        Thread.sleep(walltimeInterval.inWholeMilliseconds)

                        // always reset, so that events from an idle phase don't leak into the next run
                        val numEvents = eventCountWT.getAndSet(0)

                        if(!env.running) continue // do not log if simulation is not running

                        val eventsPerSecond = numEvents / walltimeInterval.toDouble(DurationUnit.SECONDS)
                        eventRateWT.add(Clock.System.now() to eventsPerSecond)

                        logger.info {
                            "${name}: ${eventsPerSecond.roundAny(2)} events processed on average per wall-time second"
                        }
                    } catch(_: InterruptedException) {
                        logger.info { "Stopped bus metrics" }
                        break
                    }
                }
            }
        } else null

    }

    override fun repeatedProcess() = sequence {
        hold(timelineInterval)

        evenRateTimeline.addValue(eventCount)

        logger.info { "${name}: $eventCount events processed in last $timelineInterval" }
        eventCount = 0
    }

    /** Stops the wall-time logging, and waits until its thread has terminated. Metrics in simulation time are not affected. */
    fun stop() {
        wtLogger?.interrupt()
        wtLogger?.join()
    }
}
