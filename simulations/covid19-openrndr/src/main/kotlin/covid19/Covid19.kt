package covid19

import org.kalasim.*
import org.kalasim.monitors.IntTimeline
import kotlin.time.Duration.Companion.days
import kotlin.time.DurationUnit


var CONTACT_INFECTION_PROBABILITY = 0.9
val MIN_CONTACT_DISTANCE = 5

data class Position(val x: Double, val y: Double) {

    fun distance(other: Position): Double {
        val deltaX: Double = x - other.x
        val deltaY: Double = y - other.y

        return Math.sqrt(deltaX * deltaX + deltaY * deltaY)
    }
}


class Infection(val person: Person) : Component() {
    val convalescenceTime = normal(12.days, 2.days, rectify = true)

    init {
        person.sick = true
        get<IntTimeline>().inc()
    }

    override fun process() = sequence {
        // wait for symptoms
//        hold(normal(4.days, 2.days)())
//
//        sequence<Component>{
//            person.let{
//                passivate()
//            }
//        }.toList()

        hold(convalescenceTime())
        person.sick = false
        person.immune = true
        get<IntTimeline>().dec()

        // undo quarantaine
//        person.activate()
    }
}

class Person(var position: Position, var sick: Boolean = false, var immune : Boolean = false): Component(){

    val personTracker = get<PersonTracker>()

    // 100 actions per day
    val timeBetweenActions = uniform(0.days, 0.08.days)

    override fun process() = sequence {
        while (true) {
            //move around
            position = personTracker.increment(position)

            // if in contact check for risk for infection
            if(!immune && personTracker.hasSickContact(this@Person)){
                if(CONTACT_INFECTION_PROBABILITY > random.nextDouble()) {
                    Infection(this@Person)


                    // go into quarantine until cured?
//                    passivate()
                }
            }

            log(PersonStatusEvent(now, this@Person))

            hold(timeBetweenActions())
        }
    }
}

class PersonStatusEvent(now: SimTime, person: Person):Event(now) {
    val person = person.name
    val position = person.position.copy()
    val sick = person.sick
    val immune = person.immune
}

class PersonTracker(environment: Environment) {
    val startLocDist = environment.uniform(0.0, 100.0)
    val incrementDist = environment.normal(0.3, 0.1)
    val direction = environment.enumerated(mapOf(-1.0 to 0.5, 1.0 to 0.5))


    val population = mutableListOf<Person>()

    fun startPosition(): Position = Position(startLocDist.sample(), startLocDist.sample())

    fun createPerson() = Person(startPosition()).also { population.add(it) }

    fun increment(p: Position): Position =
        Position(p.x + incrementDist()* direction.sample(), p.y + incrementDist()*direction.sample()).withinCityLimits()

    fun Position.withinCityLimits() = Position(x.coerceIn(0.0, 100.0), y.coerceIn(0.0, 100.0))


    fun hasSickContact(person: Person): Boolean = population
        .filter { it.sick }
        .filter { it != person }
        .any {
            person.position.distance(it.position) < MIN_CONTACT_DISTANCE
        }
}

class Covid19 : Environment(tickDurationUnit = DurationUnit.DAYS) {
    init {
        dependency { PersonTracker(this) }
        dependency { IntTimeline("sick_monitor") }

        enableEventLog()

        val populationManager = get<PersonTracker>()

        // use a fixed population
        repeat(100) { populationManager.createPerson() }
        // add a few sick ones
        repeat(5) { populationManager.createPerson().also { Infection(it) } }

//        run(100.days)

        // mutate virus
        CONTACT_INFECTION_PROBABILITY = 0.8
    }
}


