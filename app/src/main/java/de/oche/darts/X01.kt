package de.oche.darts

import kotlin.math.max

data class GameConfig(val names: List<String>, val start: Int, val doubleOut: Boolean, val legs: Int)

sealed class Action {
    data class Throw(val dart: Dart, val bx: Double?, val by: Double?) : Action()
    object Next : Action()
}

class PlayerState(val name: String, var remaining: Int) {
    var legs = 0
    var points = 0
    var darts = 0
    var high = 0
    var n180 = 0
    var n140 = 0
    var n100 = 0
    var coHits = 0
    var coAtt = 0
    var highFinish = 0
    var last = ""
    val average: Double get() = if (darts == 0) 0.0 else points * 3.0 / darts
}

/**
 * X01 match state. It is rebuilt from scratch by replaying the action list, which makes
 * undo and correcting any dart of the current turn trivial.
 */
class X01(val cfg: GameConfig) {
    val players = cfg.names.map { PlayerState(it, cfg.start) }
    var current = 0
        private set
    var starter = 0
        private set
    var leg = 1
        private set
    val turn = mutableListOf<Dart>()
    val turnHits = mutableListOf<Pt?>()
    val turnActionIdx = mutableListOf<Int>()
    var turnStart = cfg.start
        private set
    var turnDone = false
        private set
    var bust = false
        private set
    private var legWon = false
    var winner: Int? = null
        private set
    var announcement: String? = null
        private set

    fun cur() = players[current]
    fun turnScore() = if (bust) 0 else turnStart - cur().remaining

    fun apply(a: Action, idx: Int) {
        announcement = null
        when (a) {
            is Action.Throw -> throwDart(a, idx)
            Action.Next -> next()
        }
    }

    private fun throwDart(a: Action.Throw, idx: Int) {
        if (winner != null || turnDone) return
        val p = cur()
        val d = a.dart
        turn.add(d)
        turnHits.add(if (a.bx != null && a.by != null) Pt(a.bx, a.by) else null)
        turnActionIdx.add(idx)
        val before = p.remaining
        if (cfg.doubleOut && (before == 50 || (before in 2..40 && before % 2 == 0))) p.coAtt++
        val after = before - d.value
        if (after < 0 || (cfg.doubleOut && after == 1) || (after == 0 && cfg.doubleOut && !d.isDouble)) {
            p.remaining = turnStart
            bust = true
            close(0, turn.size)
            p.last = "Bust"
            announcement = "Überworfen"
            return
        }
        p.remaining = after
        if (after == 0) {
            p.legs++
            p.coHits++
            p.highFinish = max(p.highFinish, turnStart)
            legWon = true
            close(turnStart, turn.size)
            announcement = if (p.legs >= cfg.legs) {
                winner = current
                "Game Shot und das Match! ${p.name}"
            } else {
                "Game Shot und das Leg! ${p.name}"
            }
            return
        }
        if (turn.size == 3) {
            val sc = turnStart - after
            close(sc, 3)
            announcement = if (sc == 0) "Kein Treffer" else sc.toString()
        }
    }

    private fun close(sc: Int, darts: Int) {
        val p = cur()
        p.darts += darts
        p.points += sc
        p.high = max(p.high, sc)
        when {
            sc == 180 -> p.n180++
            sc >= 140 -> p.n140++
            sc >= 100 -> p.n100++
        }
        if (!bust) p.last = sc.toString()
        turnDone = true
    }

    private fun next() {
        if (winner != null) return
        if (!turnDone) close(turnStart - cur().remaining, 3)
        if (legWon) {
            players.forEach { it.remaining = cfg.start }
            starter = (starter + 1) % players.size
            current = starter
            leg++
        } else {
            current = (current + 1) % players.size
        }
        turn.clear(); turnHits.clear(); turnActionIdx.clear()
        turnDone = false; bust = false; legWon = false
        turnStart = cur().remaining
        val r = cur().remaining
        announcement = if (cfg.doubleOut && Board.checkout(r, 3) != null) "${cur().name}, du brauchst $r" else cur().name
    }
}
