package org.kalasim.demo.smt

import java.nio.file.Path
import kotlin.io.path.readLines
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * A station of a production line.
 *
 * @property type Determines the behavior in the simulation, and the 3D model in the visualization
 * @property process Processing time per board. For ovens, it is the time that a board needs to pass through.
 * @property setup Duration of a product changeover
 * @property mtbf Mean processing time between failures, or `null` if the station does not fail
 * @property mttr Mean time to repair
 * @property boardsPerLoad How many boards can be processed with one load of material, or `null` if none is needed. For
 * the last station, it is the number of boards per magazine.
 */
data class StationData(
    val name: String,
    val type: String,
    val length: Double,
    val width: Double,
    val height: Double,
    val process: Duration,
    val setup: Duration,
    val mtbf: Duration?,
    val mttr: Duration?,
    val boardsPerLoad: Int?
) {
    val isOven get() = type == "reflow_oven"
}

/** @property processFactor Scales the processing times of the placers */
data class ProductData(val name: String, val magazinesPerLot: Int, val processFactor: Double)

/** Describes the production system. Layout, simulation and visualization are derived from it. */
data class MasterData(val stations: List<StationData>, val products: List<ProductData>) {

    init {
        require(stations.map { it.name }.distinct().size == stations.size) { "station names must be unique" }
        require(stations.size >= 2) { "a line needs at least a first and a last station" }
        require(stations.first().boardsPerLoad != null && stations.last().boardsPerLoad != null) {
            "boards_per_load is required for the first and the last station"
        }
        require(stations.all { it.length > 0 && it.width > 0 && it.width <= 2 }) {
            "stations need a positive length, and a width of up to 2m"
        }
        require(stations.all { (it.mtbf == null) == (it.mttr == null) }) { "mtbf_min and mttr_min must be set together" }
        require(products.isNotEmpty()) { "at least one product is required" }
    }

    companion object {
        /** Reads `stations.csv` and `products.csv`. */
        fun load(directory: Path): MasterData {
            val stations = readCsv(directory.resolve("stations.csv")) { row ->
                StationData(
                    row.getValue("station"),
                    row.getValue("type"),
                    row.getValue("length_m").toDouble(),
                    row.getValue("width_m").toDouble(),
                    row.getValue("height_m").toDouble(),
                    row.getValue("process_s").toDouble().seconds,
                    row.getValue("setup_s").toDouble().seconds,
                    row.getValue("mtbf_min").toDoubleOrNull()?.minutes,
                    row.getValue("mttr_min").toDoubleOrNull()?.minutes,
                    row.getValue("boards_per_load").toIntOrNull()
                )
            }

            val products = readCsv(directory.resolve("products.csv")) { row ->
                ProductData(
                    row.getValue("product"),
                    row.getValue("magazines_per_lot").toInt(),
                    row.getValue("process_factor").toDouble()
                )
            }

            return MasterData(stations, products)
        }

        private fun <T> readCsv(file: Path, transform: (Map<String, String>) -> T): List<T> {
            val lines = file.readLines().filter { it.isNotBlank() }.map { line -> line.split(",").map { it.trim() } }
            val header = lines.first()

            return lines.drop(1).map { values ->
                require(values.size == header.size) { "expected ${header.size} columns in $file, but found: $values" }
                transform(header.zip(values).toMap())
            }
        }
    }
}
