package org.kalasim.examples.parcelsorting

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.json.JSONObject
import org.kalasim.Event
import org.kalasim.EventListener
import org.kalasim.SimTime
import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SortingPlantTest {

    private fun simulate(config: PlantConfig, duration: Duration): Pair<SortingPlant, List<Event>> {
        val events = mutableListOf<Event>()
        val plant = createPlant(config) { events += it }
        plant.env.run(duration)
        return plant to events
    }

    @Test
    fun `it should palletize all parcels once arrivals have stopped`() {
        // Overload the plant to provoke congestion, and to ensure that it recovers without a deadlock
        for(seed in 1..5) {
            val config = PlantConfig(meanInterArrival = 6.seconds, arrivalsUntil = 40.minutes, randomSeed = seed)
            val (plant, _) = simulate(config, 5.hours)

            withClue("seed $seed: ${plant.kpis}") {
                plant.inducted shouldBeGreaterThan 800
                plant.backlog shouldBe 0
                plant.palletized shouldBe plant.inducted
                plant.sorterSlots.claimed shouldBe 0.0
                plant.belts.flatMap { it.zones }.filter { it.belt != plant.palletLine && !it.isFree }.shouldBeEmpty()

                // just incomplete pallets remain
                plant.shipped shouldBe plant.palletized - plant.lanes.sumOf { it.pallet!!.parcels.size }
            }
        }
    }

    @Test
    fun `it should keep parcels apart`() {
        val (_, events) = simulate(PlantConfig(meanInterArrival = 8.seconds), 30.minutes)

        val parcels = events.filterIsInstance<SpawnEvent>().filter { it.kind == "parcel" }
        val moves = events.filterIsInstance<MoveEvent>().groupBy { it.id }
        val palletizedAt = parcels.associate { p ->
            // from the robot onwards, parcels are stacked
            p.id to moves[p.id].orEmpty().firstOrNull { it.from.y >= 22 && it.from.x > 50 }?.time
        }

        fun positionAt(parcel: SpawnEvent, time: SimTime): Position? {
            if(time < parcel.time || palletizedAt[parcel.id]?.let { time >= it } == true) return null
            val move = moves[parcel.id]?.lastOrNull { it.time <= time } ?: return parcel.position
            val f = ((time - move.time) / (move.arrival - move.time)).coerceAtMost(1.0)
            return Position(
                move.from.x + f * (move.to.x - move.from.x),
                move.from.y + f * (move.to.y - move.from.y),
                move.from.z + f * (move.to.z - move.from.z)
            )
        }

        for(second in 300..1800 step 7) {
            val time = SimTime.fromEpochMilliseconds(second * 1000L + 300)
            val positions = parcels.mapNotNull { p -> positionAt(p, time)?.let { p.id to it } }

            positions.forEachIndexed { i, (a, pa) ->
                positions.drop(i + 1).filter { (_, pb) -> pa.z == pb.z }.forEach { (b, pb) ->
                    withClue("$a and $b after $second s") {
                        // the distance shrinks temporarily when parcels take a corner one after another
                        hypot(pa.x - pb.x, pa.y - pb.y) shouldBeGreaterThanOrEqual 0.7
                    }
                }
            }
        }
    }

    @Test
    fun `it should stop the main line during a breakdown`() {
        val (plant, events) = simulate(PlantConfig(), 3.hours)

        val downtimes = events.filterIsInstance<StatusEvent>().filter { it.id == plant.mainLine.name }
        val down = downtimes.first { it.status == "down" }.time
        val up = downtimes.first { it.status == "up" }.time

        events.filterIsInstance<MoveEvent>()
            .filter { it.time > down && it.time < up }
            .filter { it.from.y == 10.0 && it.from.x in 10.0..18.0 }
            .shouldBeEmpty()
    }

    @Test
    fun `it should be reproducible`() {
        fun run() = simulate(PlantConfig(randomSeed = 7), 1.hours).first.kpis

        run() shouldBe run()
    }

    @Test
    fun `it should reject a sorter without free zones`() {
        shouldThrow<IllegalArgumentException> { createPlant(PlantConfig(sorterCapacity = 72)) }
    }

    @Test
    fun `it should write gapless movements`() {
        val recorder = Recorder()
        val plant = createPlant(PlantConfig(), recorder)
        plant.env.run(20.minutes)
        val file = File.createTempFile("conveyor", ".jsonl").apply { deleteOnExit() }
        recorder.write(file, plant)

        val records = file.readLines().map { JSONObject(it) }
        records.filter { it["type"] == "layout" } shouldHaveSize 1
        records.count { it["type"] == "kpi" } shouldBeGreaterThan 200

        records.filter { it["type"] == "move" }.groupBy { it["id"] }.forEach { (id, moves) ->
            moves.zipWithNext { a, b ->
                withClue("$id: $a -> $b") {
                    b.getJSONArray("from").toList() shouldBe a.getJSONArray("to").toList()
                    b.getDouble("t") shouldBeGreaterThanOrEqual a.getDouble("t1") - 0.0011
                }
            }
        }
    }
}
