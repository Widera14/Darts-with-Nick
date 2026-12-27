package de.oche.darts

import kotlin.math.max

sealed class Action {
    data class Throw(val dart: Dart, val bx: Double?, val by: Double?) : Action()
    object Next : Action()
}

class GameTable(val header: List<String>, val rows: List<List<String>>)

internal fun f1(v: Double) = "%.1f".format(v)
internal fun pct(a: Int, b: Int) = if (b == 0) "0 %" else "${a * 100 / b} %"

/**
 * Base class of every game. The state is rebuilt from scratch by replaying the action
 * list, which makes undo and correcting any dart of the current turn trivial.
 * Each turn has up to three darts; [Action.Next] moves on to the next player.
 */
abstract class DartGame(val names: List<String>) {
    val n: Int get() = names.size
    abstract val title: String
    open val isTraining: Boolean = false

    var current = 0
        private set
    var round = 1
        private set
    val turn = mutableListOf<Dart>()
    val turnHits = mutableListOf<Pt?>()
    val turnActionIdx = mutableListOf<Int>()
    var turnDone = false
        private set
    var finished = false
        private set
    var winner: Int? = null
        private set
    var announcement: String? = null
        protected set
    /** Darts thrown per player (a turn ended early with "Weiter" counts as three darts). */
    val darts = IntArray(names.size)

    fun apply(a: Action, idx: Int) {
        announcement = null
        when (a) {
            is Action.Throw -> {
                if (finished || turnDone) return
                turn.add(a.dart)
                turnHits.add(if (a.bx != null && a.by != null) Pt(a.bx, a.by) else null)
                turnActionIdx.add(idx)
                darts[current]++
                onDart(a.dart)
                if (!finished && !turnDone && turn.size >= 3) endTurn()
            }
            Action.Next -> {
                if (finished) return
                if (!turnDone) {
                    darts[current] += 3 - turn.size
                    endTurn()
                }
                if (!finished) advance()
            }
        }
    }

    protected abstract fun onDart(d: Dart)
    protected open fun onTurnEnd() {}
    protected open fun nextPlayer(): Int = (current + 1) % n
    protected open fun onNewTurn() {}

    protected fun endTurn() {
        if (turnDone) return
        turnDone = true
        onTurnEnd()
    }

    protected fun finish(w: Int?) {
        turnDone = true
        finished = true
        winner = w
    }

    /** True if the current player is the last one of this round. */
    protected fun lastInRound() = nextPlayer() <= current

    protected fun best(score: (Int) -> Int, lowWins: Boolean = false): Int {
        var b = 0
        for (i in 1 until n) {
            val better = if (lowWins) score(i) < score(b) else score(i) > score(b)
            if (better) b = i
        }
        return b
    }

    private fun advance() {
        val nx = nextPlayer()
        if (nx <= current) round++
        current = nx
        turn.clear(); turnHits.clear(); turnActionIdx.clear()
        turnDone = false
        onNewTurn()
        if (announcement == null) announcement = newTurnAnnouncement()
    }

    protected open fun newTurnAnnouncement(): String? {
        val t = target()
        return if (n > 1) names[current] + (if (t != null) ". $t" else "") else t
    }

    // ---- what the screen shows ----
    /** Big number / text for player [i]. */
    abstract fun main(i: Int): String
    /** Small stats line for player [i]. */
    open fun sub(i: Int): String = ""
    /** What the current player has to aim at. */
    open fun target(): String? = null
    /** Suggested darts (e.g. checkout route). */
    open fun chips(): List<String>? = null
    /** Optional table (Cricket) shown instead of the plain player list. */
    open fun table(): GameTable? = null
    open fun info(): String = "Runde $round"
    open fun status(): String? = null
    open fun turnScore(): String = turn.sumOf { it.value }.toString()
    /** Final stats line for player [i] (result dialog and history). */
    abstract fun summary(i: Int): String
}

enum class OutMode(val label: String) { SINGLE("Single Out"), DOUBLE("Double Out"), MASTER("Master Out") }

class X01Game(
    names: List<String>,
    val start: Int,
    val doubleIn: Boolean,
    val out: OutMode,
    val legsToWin: Int,
) : DartGame(names) {
    override val title = "$start · ${out.label}" + (if (doubleIn) " · Double In" else "")

    val remaining = IntArray(n) { start }
    val legs = IntArray(n)
    private val opened = BooleanArray(n) { !doubleIn }
    private var openedAtStart = !doubleIn
    private val points = IntArray(n)
    private val high = IntArray(n)
    private val n180 = IntArray(n)
    private val n140 = IntArray(n)
    private val n100 = IntArray(n)
    private val coHits = IntArray(n)
    private val coAtt = IntArray(n)
    private val highFinish = IntArray(n)
    private var starter = 0
    var leg = 1
        private set
    private var turnStart = start
    private var bust = false
    private var legWon = false

    private fun average(i: Int) = if (darts[i] == 0) 0.0 else points[i] * 3.0 / darts[i]

    private fun oneDartFinish(r: Int) = r == 50 || (r in 2..40 && r % 2 == 0)

    override fun onDart(d: Dart) {
        val p = current
        val before = remaining[p]
        if (out != OutMode.SINGLE && opened[p] && oneDartFinish(before)) coAtt[p]++
        var v = d.value
        if (!opened[p]) {
            if (d.isDouble) opened[p] = true else v = 0
        }
        val after = before - v
        val finishOk = when (out) {
            OutMode.SINGLE -> true
            OutMode.DOUBLE -> d.isDouble
            OutMode.MASTER -> d.isDouble || d.mult == 3
        }
        val tooLow = after < 0 || (out != OutMode.SINGLE && after == 1)
        if (tooLow || (after == 0 && !finishOk)) {
            remaining[p] = turnStart
            opened[p] = openedAtStart
            bust = true
            announcement = "Überworfen"
            endTurn()
            return
        }
        remaining[p] = after
        if (after == 0) {
            legs[p]++
            coHits[p]++
            highFinish[p] = max(highFinish[p], turnStart)
            legWon = true
            endTurn()
            if (legs[p] >= legsToWin) {
                finish(p)
                announcement = "Game Shot und das Match! ${names[p]}"
            } else {
                announcement = "Game Shot und das Leg! ${names[p]}"
            }
        }
    }

    override fun onTurnEnd() {
        val p = current
        val sc = if (bust) 0 else turnStart - remaining[p]
        points[p] += sc
        high[p] = max(high[p], sc)
        when {
            sc == 180 -> n180[p]++
            sc >= 140 -> n140[p]++
            sc >= 100 -> n100[p]++
        }
        if (!bust && !legWon) announcement = if (sc == 0) "Kein Score" else sc.toString()
    }

    override fun nextPlayer(): Int = if (legWon) (starter + 1) % n else (current + 1) % n

    override fun onNewTurn() {
        if (legWon) {
            starter = current
            for (i in 0 until n) { remaining[i] = start; opened[i] = !doubleIn }
            leg++
            legWon = false
        }
        bust = false
        turnStart = remaining[current]
        openedAtStart = opened[current]
    }

    override fun newTurnAnnouncement(): String? {
        val r = remaining[current]
        val name = names[current]
        return when {
            out != OutMode.SINGLE && Board.checkout(r, 3) != null -> "$name, du brauchst $r"
            n > 1 -> name
            else -> null
        }
    }

    override fun main(i: Int) = remaining[i].toString()
    override fun sub(i: Int) = "Ø ${f1(average(i))}" + if (legsToWin > 1) " · Legs ${legs[i]}" else ""
    override fun chips(): List<String>? {
        if (turnDone || out == OutMode.SINGLE || !opened[current]) return null
        return Board.checkout(remaining[current], 3 - turn.size)
    }
    override fun target(): String? = if (!opened[current]) "Erst ein Doppel treffen (Double In)" else null
    override fun info() = "Leg $leg" + if (legsToWin > 1) " · First to $legsToWin" else ""
    override fun status() = if (bust) "Überworfen" else null
    override fun turnScore() = if (bust) "0" else (turnStart - remaining[current]).toString()
    override fun summary(i: Int) =
        "Ø ${f1(average(i))} · Legs ${legs[i]} · Höchste ${high[i]} · 100+ ${n100[i]} · 140+ ${n140[i]} · 180 ${n180[i]} · " +
            "Finish ${highFinish[i]} · Checkout ${pct(coHits[i], coAtt[i])} (${coHits[i]}/${coAtt[i]})"
}
