package org.kalasim.explore.examples.parcels

import kravis.*
import org.jetbrains.kotlinx.dataframe.api.toDataFrame
import org.kalasim.explore.*
import java.awt.Dimension
import java.nio.file.Files
import java.nio.file.Path

/**
 * Renders the figure of the loop sorter example from the latest run of [LoopSorterLauncher].
 * Requires R with ggplot2, see https://github.com/holgerbrandl/kravis
 */
object LoopSorterPlots {

    /** The evaluations of all strategies, as recorded by the exploration. */
    fun evaluations(run: ExplorationRun): List<Evaluation> = run.segments
        .mapNotNull { it.event?.result?.value }
        .filter { it.has("outcomes") }
        .map { Wire.mapper.treeToValue(it, Evaluation::class.java) }
        .sortedBy { it.strategy }

    data class LoadPoint(val strategy: String, val repair: String, val metric: String, val minute: Int, val parcels: Int)

    /** How does the sorter evolve in each of the explored futures? */
    fun exploredFutures(evaluations: List<Evaluation>): GGPlot = evaluations.flatMap { it.outcomes }.flatMap { outcome ->
        outcome.loads.flatMap { load ->
            val repair = "${outcome.repairMinutes} min"
            listOf(
                LoadPoint(outcome.strategy.name, repair, "Waiting", load.minute, load.waiting),
                LoadPoint(outcome.strategy.name, repair, "On conveyor", load.minute, load.conveyor)
            )
        }
    }.toDataFrame().plot(x = "minute", y = "parcels")
        .addCustom("geom_vline(xintercept = 10, linetype = 'dashed', linewidth = 0.3, color = '#999999')")
        .addCustom("geom_step(aes(color = factor(repair, c('2 min', '10 min', '20 min'))), linewidth = 0.5)")
        .addCustom("facet_grid(factor(metric, c('Waiting', 'On conveyor')) ~ factor(strategy, c('CONTINUE', 'THROTTLE', 'DIVERT')), scales = 'free_y', switch = 'y')")
        .addCustom("scale_color_manual(name = 'Repair after', values = c('2 min' = '#8fbcee', '10 min' = '#257de0', '20 min' = '#0b3c78'))")
        .addCustom("scale_y_continuous(limits = c(0, NA))")
        .addCustom("labs(x = 'Simulated minutes', y = NULL, title = 'Nine futures of the same hub', subtitle = 'Parcels at the end of each minute, by strategy and repair time. Dashed line: chute A fails.')")
        .themeMinimal(base_size = 8).addCustom(
            """theme(plot.title.position = 'plot', plot.title = element_text(face = 'bold', color = '#191919'),
                plot.subtitle = element_text(color = '#666666'), text = element_text(color = '#666666'),
                strip.text = element_text(hjust = 0, color = '#191919'), strip.placement = 'outside',
                panel.spacing = unit(1.2, 'lines'), panel.grid.minor = element_blank(),
                panel.grid.major = element_line(linewidth = 0.2, color = '#e6e6e6'),
                legend.position = 'top', legend.justification = 'left', legend.margin = margin(0, 0, 0, 0),
                plot.background = element_rect(fill = 'white', color = NA))"""
        )

    @JvmStatic
    fun main(args: Array<String>) {
        val directory = Files.createDirectories(Path.of(args.single()))
        val evaluations = evaluations(LoopSorterModel.latestRun())

        exploredFutures(evaluations).save(directory.resolve("explored_futures.png"), Dimension(900, 480))
    }
}
