package jukebox

import io.jumpco.open.kfsm.stateMachine
import org.kalasim.Component
import kotlin.time.Duration.Companion.minutes

enum class JBState { Playing, Menu, Idle }
enum class JBEvent { InsertCoin, SelectSong, SongFinished }

val SONG_DURATION = 10.minutes

/** A jukebox whose logic is defined by a state-machine, whereas its process keeps track of the playing time. */
class JukeBox : Component() {

    private val fsm = definition.create(this)

    val state: JBState
        get() = fsm.currentState

    /** Returns `true` if the coin was accepted. The coin is returned if the jukebox is already in use. */
    fun insertCoin(): Boolean {
        val accepted = state == JBState.Idle
        fsm.sendEvent(JBEvent.InsertCoin)
        return accepted
    }

    fun selectSong() {
        fsm.sendEvent(JBEvent.SelectSong)
    }

    // sleep until a song is selected, and stop it when it's over
    override fun process() = sequence {
        while(true) {
            passivate()
            hold(SONG_DURATION, "playing song")
            fsm.sendEvent(JBEvent.SongFinished)
        }
    }

    companion object {
        private val definition = stateMachine(JBState.entries.toSet(), JBEvent.entries.toSet(), JukeBox::class) {
            initialState { JBState.Idle }

            whenState(JBState.Idle) {
                onEvent(JBEvent.InsertCoin to JBState.Menu) {
                    log("showing menu")
                }
            }

            whenState(JBState.Menu) {
                onEvent(JBEvent.SelectSong to JBState.Playing) {
                    log("playing song")
                    activate()
                }
                onEvent(JBEvent.InsertCoin) {
                    log("returning coin")
                }
            }

            whenState(JBState.Playing) {
                onEvent(JBEvent.SongFinished to JBState.Idle) {
                    log("song finished")
                }
                onEvent(JBEvent.InsertCoin) {
                    log("returning coin")
                }
            }
        }.build()
    }
}
