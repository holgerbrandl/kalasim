package jukebox

import org.kalasim.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

fun main() {
    createSimulation(enableComponentLogger = true) {
        val jukeBox = JukeBox()

        class Visitor : Component() {
            override fun process() = sequence {
                // go to the jukebox and ask for a song
                if(jukeBox.insertCoin()) {
                    hold(1.minutes, "studying song list")
                    jukeBox.selectSong()
                    hold(SONG_DURATION, "listening")
                } else {
                    hold(1.minutes, "leaving")
                }
            }
        }

        ComponentGenerator(exponential(5.minutes)) { Visitor() }

        // run sim
        run(10.hours)
    }
}
