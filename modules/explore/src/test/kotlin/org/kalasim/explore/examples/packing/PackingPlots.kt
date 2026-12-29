package org.kalasim.explore.examples.packing

import kravis.*
import org.jetbrains.kotlinx.dataframe.api.toDataFrame
import org.kalasim.Component
import org.kalasim.createSimulation
import org.kalasim.monitors.MetricTimeline
import java.awt.Dimension
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs

/** Result and decisions of a shift, as recorded with [PackingLauncher]. */
data class PredictedShift(val seed: Long, val cost: Double, val calls: List<Int>)

/** Repeats recorded decisions, to analyze a predictive shift on any JVM. */
class ScriptedCrew(station: PackingStation, val calls: List<Int>) : ShiftLead(station) {
    private var next = 0

    override suspend fun SequenceScope<Component>.decide() = calls[next++]
}

/**
 * Renders the figures of the article "Predict the Impact of Operational Decisions in Hours, Not Months".
 * Requires R with ggplot2, see https://github.com/holgerbrandl/kravis
 */
object PackingPlots {

    private val policies: Map<String, (PackingStation, PredictedShift) -> ShiftLead> = mapOf(
        "Reactive" to { station, _ -> ReactiveCrew(station, ordersPerPacker = 3) },
        "Timetable" to { station, _ -> TimetableCrew(station, targetLoad = 0.8) },
        "Predictive" to { station, shift -> ScriptedCrew(station, shift.calls) }
    )

    // Fixed order and color for each policy across all figures
    private const val POLICY_LEVELS = "c('Reactive', 'Timetable', 'Predictive')"
    private const val POLICY_COLORS = "c(Reactive = '#f47230', Timetable = '#00b894', Predictive = '#257de0')"

    fun recordedShifts(): List<PredictedShift> =
        javaClass.getResource("/packing/predictive_shifts.csv")!!.readText().trim().lines().drop(1).map { line ->
            val (seed, cost, calls) = line.trim().split(",")
            PredictedShift(seed.toLong(), cost.toDouble(), calls.split(" ").map { it.toInt() })
        }

    private fun simulate(policy: String, shift: PredictedShift): PackingStation {
        lateinit var station: PackingStation
        createSimulation {
            station = PackingStation(StationConfig(), shift.seed)
            OrderIntake(station)
            policies.getValue(policy)(station, shift)
        }.run(StationConfig().shift)

        if(policy == "Predictive") check(abs(station.result().cost - shift.cost) < 1e-6) {
            "Recorded decisions do not reproduce shift ${shift.seed}"
        }
        return station
    }

    private fun GGPlot.articleTheme() = themeMinimal(base_size = 8).addCustom(
        """theme(plot.title.position = 'plot', plot.title = element_text(face = 'bold', color = '#191919'),
            plot.subtitle = element_text(color = '#666666'), text = element_text(color = '#666666'),
            strip.text = element_text(hjust = 0, color = '#191919'), panel.spacing = unit(1.2, 'lines'),
            panel.grid.minor = element_blank(), panel.grid.major = element_line(linewidth = 0.2, color = '#e6e6e6'),
            legend.key.size = unit(0.8, 'lines'), legend.margin = margin(0, 0, 0, 0), legend.position = 'top', legend.justification = 'left',
            legend.title = element_blank(), plot.background = element_rect(fill = 'white', color = NA))"""
    )

    data class TimelinePoint(val policy: String, val metric: String, val hour: Double, val value: Double)

    /** What happens during a single shift? */
    fun shiftTimeline(shift: PredictedShift): GGPlot {
        fun MetricTimeline<*>.points(policy: String, metric: String, station: PackingStation, offset: Int = 0) =
            stepFun().map {
                TimelinePoint(policy, metric, 10 - station.minutesSince(it.time) / 60, it.value.toDouble() - offset)
            }

        return policies.keys.flatMap { policy ->
            val station = simulate(policy, shift)
            station.packers.requesters.queueLengthTimeline.points(policy, "Waiting orders", station) +
                    station.packers.capacityTimeline.points(policy, "Flex packers", station, station.config.corePackers)
        }.toDataFrame().plot(x = "hour", y = "value", color = "policy")
            .addCustom("geom_step(linewidth = 0.4)")
            .addCustom("facet_grid(factor(metric, c('Waiting orders', 'Flex packers')) ~ factor(policy, $POLICY_LEVELS), scales = 'free_y', switch = 'y')")
            .addCustom("scale_color_manual(values = $POLICY_COLORS, guide = 'none')")
            .addCustom("scale_x_continuous(breaks = seq(0, 10, 2))")
            .addCustom("scale_y_continuous(breaks = function(x) unique(floor(pretty(x))))")
            .addCustom("labs(x = 'Hours into the shift', y = NULL, title = 'Same orders, three ways to staff', subtitle = 'One simulated shift with 347 orders. Forecast peaks: hours 2 to 4 and 6 to 8.')")
            .articleTheme().addCustom("theme(strip.placement = 'outside')")
    }

    data class ShiftCost(val policy: String, val orders: Int, val cost: Double)

    /** When does looking ahead pay off? */
    fun costByDemand(shifts: List<PredictedShift>) = shifts.flatMap { shift ->
        policies.keys.map { policy -> simulate(policy, shift).result().let { ShiftCost(policy, it.arrived, it.cost) } }
    }.toDataFrame().plot(x = "orders", y = "cost")
        .addCustom("geom_point(aes(fill = factor(policy, $POLICY_LEVELS), shape = factor(policy, $POLICY_LEVELS)), size = 2, color = 'white', stroke = 0.3)")
        .addCustom("scale_fill_manual(values = $POLICY_COLORS)")
        .addCustom("scale_shape_manual(values = c(Reactive = 24, Timetable = 22, Predictive = 21))")
        .addCustom("scale_y_continuous(limits = c(0, NA), labels = scales::comma)")
        .addCustom("labs(x = 'Orders in the shift', y = 'Cost per shift (EUR)', title = 'Looking ahead pays off, but not on the busiest days', subtitle = '20 simulated shifts, each with all three policies')")
        .articleTheme()

    data class BacktestShift(val case: String, val rank: Int, val low: Double, val high: Double, val recorded: Double, val covered: String)

    /** Can the model be trusted? */
    fun backtest(): GGPlot = listOf(6.0, 6.6).flatMap { actual ->
        val history = PackingBacktest.syntheticHistory(shifts = 60, actual)
        history.map { it to PackingBacktest.predictionInterval(it) }
            .sortedBy { (_, interval) -> interval.start + interval.endInclusive }
            .mapIndexed { rank, (shift, interval) ->
                BacktestShift(
                    if(actual == 6.0) "Packing takes 6.0 min, as assumed" else "Packing takes 6.6 min",
                    rank + 1, interval.start, interval.endInclusive, shift.meanWaitMinutes,
                    if(shift.meanWaitMinutes in interval) "Recorded, within the interval" else "Recorded, outside"
                )
            }
    }.toDataFrame().plot(x = "rank")
        .addCustom("geom_linerange(aes(ymin = low, ymax = high), color = '#c8c8c8', linewidth = 1.1)")
        .addCustom("geom_point(aes(y = recorded, fill = covered, shape = covered), size = 1.6, color = 'white', stroke = 0.25)")
        .addCustom("scale_fill_manual(values = c('Recorded, outside' = '#f47230', 'Recorded, within the interval' = '#257de0'))")
        .addCustom("scale_shape_manual(values = c('Recorded, outside' = 24, 'Recorded, within the interval' = 21))")
        .addCustom("facet_wrap(~ case)")
        .addCustom("labs(x = 'Past shifts, ordered by predicted wait', y = 'Mean wait (minutes)', title = 'A backtest exposes a wrong assumption', subtitle = 'Bars: 80% prediction interval of the model. Points: recorded wait (synthetic history).')")
        .articleTheme()

    @JvmStatic
    fun main(args: Array<String>) {
        val directory = Files.createDirectories(Path.of(args.single()))
        val shifts = recordedShifts()

        shiftTimeline(shifts.single { it.seed == 1011L }).save(directory.resolve("shift_timeline.png"), Dimension(900, 480))
        costByDemand(shifts).save(directory.resolve("cost_by_demand.png"), Dimension(900, 540))
        backtest().save(directory.resolve("backtest.png"), Dimension(900, 480))
    }
}
