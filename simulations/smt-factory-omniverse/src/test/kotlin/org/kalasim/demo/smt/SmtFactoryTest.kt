package org.kalasim.demo.smt

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.kalasim.collect
import kotlin.io.path.*
import kotlin.test.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

class SmtFactoryTest {

    private val masterData = MasterData.load(Path("masterdata"))

    /** Stations without failures, changeovers and differences between products. */
    private val idealMasterData = MasterData(
        masterData.stations.map { it.copy(setup = 0.seconds, mtbf = null, mttr = null) },
        listOf(ProductData("test", 1, 1.0))
    )

    @Test
    fun `lines should be generated from master data`() {
        val line = FactoryLayout(masterData, 1).halls.single().lines.single()

        line.stations.map { it.id } shouldBe masterData.stations.map { "H1_L1_${it.name}" }
        line.conveyors shouldHaveSize masterData.stations.size - 1
        line.zones.zipWithNext { a, b -> b.position.x shouldBeGreaterThan a.position.x }
    }

    @Test
    fun `halls should enclose their lines and must not overlap`() {
        val halls = FactoryLayout(masterData, 32).halls
        halls.map { it.lines.size } shouldBe listOf(10, 10, 10, 2)

        halls.forEach { hall ->
            hall.lines.flatMap { it.stations }.forEach {
                (it.center.y + it.data.width / 2 < hall.corner.y + hall.depth) shouldBe true
                (it.center.x + it.data.length / 2 < hall.corner.x + hall.width) shouldBe true
            }

            (halls - hall).none {
                it.corner.x < hall.corner.x + hall.width && hall.corner.x < it.corner.x + it.width &&
                        it.corner.y < hall.corner.y + hall.depth && hall.corner.y < it.corner.y + it.depth
            } shouldBe true
        }
    }

    @Test
    fun `it should reject incomplete master data`() {
        shouldThrow<IllegalArgumentException> {
            masterData.copy(stations = masterData.stations.drop(1))
        }
    }

    @Test
    fun `every port should be reachable from the store and vice versa`() {
        FactoryLayout(masterData, 13).halls.forEach { hall ->
            hall.lines.flatMap { it.stations }.mapNotNull { it.port }.forEach { port ->
                hall.supplyPlaces.forEach { FactoryLayout.findRoute(it.node, port.node) }
                hall.finishedPlaces.forEach { FactoryLayout.findRoute(port.node, it.node) }
            }
        }
    }

    @Test
    fun `throughput should be determined by the slowest station`() {
        val factory = SmtFactory(idealMasterData)
        factory.run(2.hours)
        val before = factory.completedBoards.values.sum()
        factory.run(10.hours)

        // The first placer takes 24s on average. In addition, the finished board needs to leave to the conveyor, before
        // the next one can enter. This is a distance of 1.5m each, and takes 6s in total.
        val cycleTime = 10.0 * 3600 / (factory.completedBoards.values.sum() - before)
        cycleTime shouldBeGreaterThan 29.8
        30.4 shouldBeGreaterThan cycleTime
    }

    @Test
    fun `all lines of a full hall should be supplied`() {
        val factory = SmtFactory(idealMasterData, numLines = 10)
        factory.run(2.hours)
        val before = factory.completedBoards.toMap()
        factory.run(8.hours)

        // with a cycle time of 30s, a line can produce 960 boards
        factory.completedBoards.keys shouldHaveSize 10
        factory.completedBoards.forEach { (line, boards) ->
            boards - before.getValue(line) shouldBeGreaterThan 900
        }
    }

    @Test
    fun `AGVs should keep their distance`() {
        val factory = SmtFactory(masterData, numLines = 10)

        repeat(2 * 3600) {
            factory.run(1.seconds)
            val positions = factory.agvs.map { it.currentPosition }

            positions.forEachIndexed { i, position ->
                positions.drop(i + 1).forEach { it.distance(position) shouldBeGreaterThan 1.4 }
            }
        }
    }

    @Test
    fun `movements should be continuous and must not overlap`() {
        val factory = SmtFactory(masterData, numLines = 3)
        val movements = factory.collect<MovementEvent>()
        factory.run(4.hours)

        // loads are excluded, because they are also moved by AGVs
        val ownMovements = movements.filter { it.objectId.contains("AGV") || it.objectId.startsWith("Board") }

        ownMovements.groupBy { it.objectId }.values.forEach { moves ->
            moves.zipWithNext { previous, next ->
                next.from shouldBe previous.to
                (next.time - previous.time > previous.duration - 0.001.seconds) shouldBe true
            }
        }
    }

    @Test
    fun `boards should never overlap`() {
        val factory = SmtFactory(masterData)
        val movements = mutableMapOf<String, MovementEvent>()
        factory.addEventListener<MovementEvent> { if(it.objectId.startsWith("Board")) movements[it.objectId] = it }
        factory.addEventListener<DisappearEvent> { movements -= it.objectId }

        repeat(4 * 3600) {
            factory.run(1.seconds)

            val positions = movements.values.map {
                val progress = ((factory.now - it.time) / it.duration).coerceAtMost(1.0)
                it.from.x + progress * (it.to.x - it.from.x)
            }.sorted()

            // the length of a board is 0.34m
            positions.zipWithNext { a, b -> b - a shouldBeGreaterThan 0.36 }
        }
    }

    @Test
    fun `exports should be complete and reproducible`() {
        fun export() = createTempDirectory("smt-factory").also { directory ->
            val factory = SmtFactory(masterData, numLines = 2)
            val trace = CsvTrace(factory)
            factory.run(2.hours)
            trace.export(directory)
        }

        val (first, second) = export() to export()
        val files = first.listDirectoryEntries().map { it.name }.sorted()

        files shouldBe listOf("attachments.csv", "meta.csv", "movements.csv", "objects.csv", "states.csv")
        files.forEach { first.resolve(it).readText() shouldBe second.resolve(it).readText() }

        fun ids(file: String) = first.resolve(file).readLines().drop(1).map { it.substringBefore(",") }

        val objects = ids("objects.csv")
        objects.distinct() shouldHaveSize objects.size

        listOf("attachments.csv", "movements.csv", "states.csv").forEach { file ->
            ids(file).shouldNotBeEmpty()
            (ids(file) - objects.toSet()).shouldBeEmpty()
        }
    }
}
