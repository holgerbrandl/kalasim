package org.kalasim.explore.examples.parcels

import kravis.*
import org.jetbrains.kotlinx.dataframe.api.toDataFrame
import java.awt.Dimension
import java.nio.file.Files
import java.nio.file.Path

/** Renders the figures of the loop sorter case study. Requires R with ggplot2, see https://github.com/holgerbrandl/kravis */
object ParcelWarehousePlots {

    private const val STRATEGY_LEVELS = "c('CONTINUE', 'THROTTLE', 'DIVERT')"
    private const val STRATEGY_COLORS = "c(CONTINUE = '#f47230', THROTTLE = '#00b894', DIVERT = '#257de0')"

    private fun GGPlot.caseStudyTheme() = themeMinimal(base_size = 8).addCustom(
        """theme(plot.title.position = 'plot', plot.title = element_text(face = 'bold', color = '#191919'),
            plot.subtitle = element_text(color = '#666666'), text = element_text(color = '#666666'),
            strip.text = element_text(hjust = 0, color = '#191919'), strip.placement = 'outside',
            panel.spacing = unit(1.2, 'lines'), panel.grid.minor = element_blank(),
            panel.grid.major = element_line(linewidth = 0.2, color = '#e6e6e6'),
            plot.background = element_rect(fill = 'white', color = NA))"""
    )

    data class LoadPoint(val strategy: String, val metric: String, val hour: Double, val value: Int)

    /** What happens during the worst shift? */
    fun shiftTimeline(shift: List<WarehouseResult>, shifts: Int): GGPlot = shift.flatMap { result ->
        result.loads.flatMap { load ->
            listOf("Failed" to load.failedChutes, "On belt" to load.onBelt, "Staged" to load.staged)
                .map { (metric, value) -> LoadPoint(result.strategy.name, metric, load.minute / 60.0, value) }
        }
    }.toDataFrame().plot(x = "hour", y = "value", color = "strategy")
        .addCustom("geom_step(linewidth = 0.4)")
        .addCustom("facet_grid(factor(metric, c('Failed', 'On belt', 'Staged')) ~ factor(strategy, $STRATEGY_LEVELS), scales = 'free_y', switch = 'y')")
        .addCustom("scale_color_manual(values = $STRATEGY_COLORS, guide = 'none')")
        .addCustom("scale_x_continuous(breaks = seq(0, 8, 2))")
        .addCustom("scale_y_continuous(limits = c(0, NA), breaks = function(x) unique(floor(pretty(x, 3))), labels = scales::comma)")
        .addCustom("labs(x = 'Hours into the shift', y = NULL, title = 'Same trucks, same failures, three responses', subtitle = 'Failed chutes, parcels on the belt and staged parcels in the worst of $shifts simulated shifts')")
        .caseStudyTheme()

    data class ShiftPoint(val strategy: String, val rank: Int, val missed: Int)

    /** How often does a strategy pay off? */
    fun missedParcels(results: List<WarehouseResult>): GGPlot = results.groupBy { it.seed }.values
        .sortedBy { shift -> shift.single { it.strategy == Strategy.CONTINUE }.missed }
        .flatMapIndexed { index, shift -> shift.map { ShiftPoint(it.strategy.name, index + 1, it.missed) } }
        .toDataFrame().plot(x = "rank", y = "missed")
        .addCustom("geom_point(aes(fill = factor(strategy, $STRATEGY_LEVELS), shape = factor(strategy, $STRATEGY_LEVELS)), size = 2, color = 'white', stroke = 0.3)")
        .addCustom("scale_fill_manual(values = $STRATEGY_COLORS)")
        .addCustom("scale_shape_manual(values = c(CONTINUE = 24, THROTTLE = 22, DIVERT = 21))")
        .addCustom("scale_y_continuous(limits = c(0, NA), labels = scales::comma)")
        .addCustom("labs(x = 'Shifts, ordered by missed parcels if the hub continues as usual', y = 'Missed parcels', title = 'Parcels that miss the last departure', subtitle = '${results.map { it.seed }.distinct().size} simulated shifts, each with all three strategies')")
        .caseStudyTheme()
        .addCustom("theme(legend.position = 'top', legend.justification = 'left', legend.title = element_blank())")

    fun save(results: List<WarehouseResult>, directory: Path) {
        Files.createDirectories(directory)
        val worst = results.filter { it.strategy == Strategy.CONTINUE }.maxBy { it.missed }.seed
        shiftTimeline(results.filter { it.seed == worst }, shifts = results.distinctBy { it.seed }.size).save(directory.resolve("warehouse_shift.png"), Dimension(900, 540))
        missedParcels(results).save(directory.resolve("warehouse_missed.png"), Dimension(900, 480))
    }
}
