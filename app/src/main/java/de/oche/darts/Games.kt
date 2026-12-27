package de.oche.darts

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private fun segName(n: Int) = if (n == 25) "Bull" else n.toString()

// ============================================================== Cricket

class CricketGame(names: List<String>, val cutThroat: Boolean, private val maxRounds: Int = 20) : DartGame(names) {
    override val title = if (cutThroat) "Cricket · Cut Throat" else "Cricket"

    private val nums = intArrayOf(20, 19, 18, 17, 16, 15, 25)
    private val marks = Array(n) { IntArray(nums.size) }
    private val points = IntArray(n)
    private val markCount = IntArray(n)
    private var turnMarks = 0

    private fun closed(p: Int, idx: Int) = marks[p][idx] >= 3
    private fun allClosed(p: Int) = nums.indices.all { closed(p, it) }
    private fun mpr(i: Int) = if (darts[i] == 0) 0.0 else markCount[i] * 3.0 / darts[i]

    override fun onDart(d: Dart) {
        val idx = nums.indexOf(d.segment)
        if (idx < 0) return
        val p = current
        repeat(d.mult) {
            if (!closed(p, idx)) {
                marks[p][idx]++
                markCount[p]++
                turnMarks++
            } else {
                val open = (0 until n).filter { it != p && !closed(it, idx) }
                if (open.isNotEmpty()) {
                    if (cutThroat) open.forEach { points[it] += nums[idx] } else points[p] += nums[idx]
                    markCount[p]++
                    turnMarks++
                }
            }
        }
        if (allClosed(p)) {
            val others = (0 until n).filter { it != p }
            val wins = others.isEmpty() ||
                if (cutThroat) others.all { points[p] <= points[it] } else others.all { points[p] >= points[it] }
            if (wins) {
                endTurn()
                finish(p)
                announcement = "Game Shot! ${names[p]}"
            }
        }
    }

    override fun onTurnEnd() {
        if (finished) return
        if (turnMarks > 0) announcement = "$turnMarks Marks"
        if (round >= maxRounds && lastInRound()) finish(best({ points[it] }, lowWins = cutThroat))
    }

    override fun onNewTurn() { turnMarks = 0 }

    override fun main(i: Int) = points[i].toString()
    override fun sub(i: Int) = "MPR ${f1(mpr(i))}"
    override fun info() = "Runde $round / $maxRounds"
    override fun turnScore() = "$turnMarks M"
    override fun table(): GameTable {
        fun sym(m: Int) = when (m) { 0 -> ""; 1 -> "/"; 2 -> "X"; else -> "Ⓧ" }
        val rows = nums.indices.map { idx -> listOf(segName(nums[idx])) + (0 until n).map { sym(marks[it][idx]) } }
        return GameTable(listOf("") + names, rows + listOf(listOf("Punkte") + (0 until n).map { points[it].toString() }))
    }
    override fun summary(i: Int) = "Punkte ${points[i]} · MPR ${f1(mpr(i))} · Marks ${markCount[i]}"
}

// ============================================================== Shanghai

class ShanghaiGame(names: List<String>, private val rounds: Int) : DartGame(names) {
    override val title = "Shanghai (1–$rounds)"
    private val score = IntArray(n)

    override fun onDart(d: Dart) {
        if (d.segment != round) return
        score[current] += d.value
        val m = turn.filter { it.segment == round }.map { it.mult }.toSet()
        if (m.containsAll(listOf(1, 2, 3))) {
            endTurn()
            finish(current)
            announcement = "Shanghai! ${names[current]}"
        }
    }

    override fun onTurnEnd() {
        if (finished) return
        if (round >= rounds && lastInRound()) finish(best({ score[it] }))
    }

    override fun target() = "Ziel: $round"
    override fun main(i: Int) = score[i].toString()
    override fun info() = "Runde $round / $rounds"
    override fun summary(i: Int) = "Punkte ${score[i]}"
}

// ============================================================== Halve It

class HalveItGame(names: List<String>) : DartGame(names) {
    override val title = "Halve It"
    private val targets = listOf("15", "16", "Doppel", "17", "18", "Triple", "19", "20", "Bull")
    private val score = IntArray(n) { 40 }
    private var hit = false

    private fun matches(d: Dart): Boolean = when (val t = targets[round - 1]) {
        "Doppel" -> d.isDouble
        "Triple" -> d.mult == 3
        "Bull" -> d.segment == 25
        else -> d.segment == t.toInt()
    }

    override fun onDart(d: Dart) {
        if (matches(d)) { score[current] += d.value; hit = true }
    }

    override fun onTurnEnd() {
        if (!hit) {
            score[current] /= 2
            announcement = "Halbiert"
        }
        if (round >= targets.size && lastInRound()) finish(best({ score[it] }))
    }

    override fun onNewTurn() { hit = false }
    override fun target() = "Ziel: ${targets[round - 1]}"
    override fun main(i: Int) = score[i].toString()
    override fun info() = "Runde $round / ${targets.size}"
    override fun summary(i: Int) = "Punkte ${score[i]}"
}

// ============================================================== Count Up

class CountUpGame(names: List<String>, private val rounds: Int) : DartGame(names) {
    override val title = "Count Up ($rounds Runden)"
    private val score = IntArray(n)
    private fun avg(i: Int) = if (darts[i] == 0) 0.0 else score[i] * 3.0 / darts[i]

    override fun onDart(d: Dart) { score[current] += d.value }
    override fun onTurnEnd() {
        announcement = turn.sumOf { it.value }.toString()
        if (round >= rounds && lastInRound()) finish(best({ score[it] }))
    }
    override fun main(i: Int) = score[i].toString()
    override fun sub(i: Int) = "Ø ${f1(avg(i))}"
    override fun info() = "Runde $round / $rounds"
    override fun summary(i: Int) = "Punkte ${score[i]} · Ø ${f1(avg(i))}"
}

// ============================================================== Around the Clock

enum class AtcMode(val label: String) { ANY("Alle Felder"), SINGLE("Nur Single"), DOUBLE("Nur Doppel"), TRIPLE("Nur Triple") }

class AroundClockGame(names: List<String>, val mode: AtcMode, withBull: Boolean, private val jump: Boolean) : DartGame(names) {
    override val title = "Around the Clock · ${mode.label}"
    override val isTraining = true
    private val targets = (1..20).toList() + if (withBull) listOf(25) else emptyList()
    private val pos = IntArray(n)
    private val hits = IntArray(n)

    private fun label(t: Int): String = when {
        t == 25 -> when (mode) { AtcMode.SINGLE -> "25"; AtcMode.DOUBLE -> "Bull"; else -> "Bull/25" }
        else -> when (mode) { AtcMode.ANY -> "$t"; AtcMode.SINGLE -> "S$t"; AtcMode.DOUBLE -> "D$t"; AtcMode.TRIPLE -> "T$t" }
    }

    override fun onDart(d: Dart) {
        val p = current
        if (pos[p] >= targets.size) return
        val t = targets[pos[p]]
        if (d.segment != t) return
        val ok = when (mode) {
            AtcMode.ANY -> true
            AtcMode.SINGLE -> d.mult == 1
            AtcMode.DOUBLE -> d.mult == 2
            AtcMode.TRIPLE -> d.mult == 3 || t == 25
        }
        if (!ok) return
        hits[p]++
        pos[p] += if (jump && mode == AtcMode.ANY && t != 25) d.mult else 1
        if (pos[p] >= targets.size) {
            pos[p] = targets.size
            endTurn()
            finish(p)
            announcement = if (n > 1) "${names[p]} gewinnt" else "Geschafft in ${darts[p]} Darts"
        }
    }

    override fun target() = if (pos[current] < targets.size) "Ziel: ${label(targets[pos[current]])}" else null
    override fun main(i: Int) = if (pos[i] >= targets.size) "✓" else label(targets[pos[i]])
    override fun sub(i: Int) = "Treffer ${hits[i]} · Darts ${darts[i]} · ${pct(hits[i], darts[i])}"
    override fun turnScore() = turn.count { it.segment != 0 }.toString()
    override fun summary(i: Int) = "Fortschritt ${pos[i]}/${targets.size} · Darts ${darts[i]} · Quote ${pct(hits[i], darts[i])}"
}

// ============================================================== Killer

class KillerGame(names: List<String>, private val lives: Int, seed: Long) : DartGame(names) {
    override val title = "Killer ($lives Leben)"
    private val num: IntArray = (1..20).shuffled(Random(seed)).take(n).toIntArray()
    private val life = IntArray(n) { lives }
    private val killer = BooleanArray(n)

    private fun alive(i: Int) = life[i] > 0

    override fun onDart(d: Dart) {
        if (d.mult != 2 || d.segment == 25) return
        val p = current
        if (d.segment == num[p]) {
            if (!killer[p]) {
                killer[p] = true
                announcement = "${names[p]} ist Killer"
            } else {
                life[p]--
                announcement = "Eigentor"
            }
        } else {
            val o = (0 until n).firstOrNull { it != p && num[it] == d.segment && alive(it) } ?: return
            if (!killer[p]) return
            life[o]--
            announcement = if (alive(o)) "${names[o]} verliert ein Leben" else "${names[o]} ist raus"
        }
        val left = (0 until n).filter { alive(it) }
        if (left.size <= 1) {
            endTurn()
            finish(left.firstOrNull())
            announcement = left.firstOrNull()?.let { "${names[it]} gewinnt" } ?: "Unentschieden"
        } else if (!alive(p)) {
            endTurn()
        }
    }

    override fun nextPlayer(): Int {
        for (k in 1..n) {
            val i = (current + k) % n
            if (alive(i)) return i
        }
        return current
    }

    override fun target() = if (killer[current]) "Triff die Doppel der Gegner" else "Ziel: D${num[current]}"
    override fun main(i: Int) = if (alive(i)) "♥".repeat(life[i]) else "raus"
    override fun sub(i: Int) = "Zahl ${num[i]}" + if (killer[i]) " · Killer" else ""
    override fun turnScore() = turn.count { it.isDouble }.toString()
    override fun summary(i: Int) = "Zahl ${num[i]} · Leben ${life[i]}"
}

// ============================================================== Bob's 27

class Bobs27Game(names: List<String>) : DartGame(names) {
    override val title = "Bob's 27"
    override val isTraining = true
    private val targets = (1..20).toList() + 25
    private val score = IntArray(n) { 27 }
    private val out = BooleanArray(n)
    private val hits = IntArray(n)
    private var turnHitCount = 0

    private fun tgt() = targets[round - 1]

    override fun onDart(d: Dart) {
        if (d.mult == 2 && d.segment == tgt()) { turnHitCount++; hits[current]++ }
    }

    override fun onTurnEnd() {
        val p = current
        val v = if (tgt() == 25) 50 else tgt() * 2
        if (turnHitCount > 0) score[p] += v * turnHitCount else score[p] -= v
        if (score[p] < 0) { out[p] = true; announcement = "${names[p]} ist raus" }
        else announcement = score[p].toString()
        val active = (0 until n).filter { !out[it] }
        if (active.isEmpty() || (round >= targets.size && lastInRound())) finish(best({ if (out[it]) -1000 + score[it] else score[it] }))
    }

    override fun nextPlayer(): Int {
        for (k in 1..n) {
            val i = (current + k) % n
            if (!out[i]) return i
        }
        return current
    }

    override fun onNewTurn() { turnHitCount = 0 }
    override fun target() = "Ziel: " + if (tgt() == 25) "Bull" else "D${tgt()}"
    override fun main(i: Int) = if (out[i]) "raus" else score[i].toString()
    override fun sub(i: Int) = "Doppel ${hits[i]} · ${pct(hits[i], darts[i])}"
    override fun info() = "Runde $round / ${targets.size}"
    override fun turnScore() = "$turnHitCount ✓"
    override fun summary(i: Int) = "Punkte ${score[i]}" + (if (out[i]) " (raus)" else "") + " · Doppelquote ${pct(hits[i], darts[i])}"
}

// ============================================================== 121 Checkout

class Checkout121Game(names: List<String>, private val start: Int, private val attempts: Int, private val visits: Int = 3) : DartGame(names) {
    override val title = "$start Checkout"
    override val isTraining = true
    private val target = IntArray(n) { start }
    private val rem = IntArray(n) { start }
    private val visit = IntArray(n)
    private val attempt = IntArray(n) { 1 }
    private val success = IntArray(n)
    private val bestFinish = IntArray(n)
    private var visitStart = start
    private var checked = false
    private var bust = false

    private fun done(i: Int) = attempt[i] > attempts

    override fun onDart(d: Dart) {
        val p = current
        val after = rem[p] - d.value
        if (after < 0 || after == 1 || (after == 0 && !d.isDouble)) {
            rem[p] = visitStart
            bust = true
            announcement = "Überworfen"
            endTurn()
            return
        }
        rem[p] = after
        if (after == 0) { checked = true; endTurn() }
    }

    override fun onTurnEnd() {
        val p = current
        visit[p]++
        if (checked) {
            success[p]++
            bestFinish[p] = max(bestFinish[p], target[p])
            announcement = "Check! ${target[p]}"
            target[p] = min(170, target[p] + 1)
            newAttempt(p)
        } else if (visit[p] >= visits) {
            if (!bust) announcement = "Nicht geschafft"
            target[p] = max(start, target[p] - 1)
            newAttempt(p)
        }
        if ((0 until n).all { done(it) }) finish(best({ bestFinish[it] * 1000 + success[it] }))
    }

    private fun newAttempt(p: Int) {
        attempt[p]++
        visit[p] = 0
        rem[p] = target[p]
    }

    override fun nextPlayer(): Int {
        for (k in 1..n) {
            val i = (current + k) % n
            if (!done(i)) return i
        }
        return current
    }

    override fun onNewTurn() {
        visitStart = rem[current]
        checked = false
        bust = false
    }

    override fun target() = "Checke ${target[current]} · Aufnahme ${visit[current] + 1}/$visits"
    override fun chips() = if (turnDone) null else Board.checkout(rem[current], 3 - turn.size)
    override fun main(i: Int) = rem[i].toString()
    override fun sub(i: Int) = "Ziel ${target[i]} · Versuch ${min(attempt[i], attempts)}/$attempts · ✓ ${success[i]}"
    override fun info() = "Versuch ${min(attempt[current], attempts)} / $attempts"
    override fun status() = if (bust) "Überworfen" else null
    override fun summary(i: Int) = "Höchstes Finish ${bestFinish[i]} · Checks ${success[i]}/$attempts"
}

// ============================================================== Random checkout training

class CheckoutTrainingGame(names: List<String>, lo: Int, hi: Int, private val attempts: Int, seed: Long) : DartGame(names) {
    override val title = "Checkout-Training $lo–$hi"
    override val isTraining = true
    private val finishes: List<Int> = run {
        val pool = (lo..hi).filter { Board.checkout(it, 3) != null }.ifEmpty { listOf(40) }
        val r = Random(seed)
        List(attempts) { pool[r.nextInt(pool.size)] }
    }
    private val rem = IntArray(n) { finishes[0] }
    private val success = IntArray(n)
    private var bust = false

    private fun tgt() = finishes[min(round, attempts) - 1]

    override fun onDart(d: Dart) {
        val p = current
        val after = rem[p] - d.value
        if (after < 0 || after == 1 || (after == 0 && !d.isDouble)) {
            rem[p] = tgt()
            bust = true
            announcement = "Überworfen"
            endTurn()
            return
        }
        rem[p] = after
        if (after == 0) {
            success[p]++
            announcement = "Check!"
            endTurn()
        }
    }

    override fun onTurnEnd() {
        if (round >= attempts && lastInRound()) finish(best({ success[it] }))
    }

    override fun onNewTurn() {
        bust = false
        rem[current] = tgt()
    }

    override fun target() = "Checke ${tgt()}"
    override fun chips() = if (turnDone) null else Board.checkout(rem[current], 3 - turn.size)
    override fun main(i: Int) = if (i == current) rem[i].toString() else success[i].toString()
    override fun sub(i: Int) = "Checks ${success[i]} · ${pct(success[i], if (i <= current) round else round - 1)}"
    override fun info() = "Aufgabe $round / $attempts"
    override fun status() = if (bust) "Überworfen" else null
    override fun summary(i: Int) = "Checks ${success[i]}/$attempts · ${pct(success[i], attempts)}"
}

// ============================================================== Doubles / triples around the board

class SectorTrainingGame(names: List<String>, private val mult: Int, random: Boolean, seed: Long) : DartGame(names) {
    override val title = if (mult == 2) "Doppel-Training" else "Triple-Training"
    override val isTraining = true
    private val targets: List<Int> = run {
        val base = (1..20).toList() + if (mult == 2) listOf(25) else emptyList()
        if (random) base.shuffled(Random(seed)) else base
    }
    private val hits = IntArray(n)

    private fun tgt() = targets[round - 1]
    private fun label(t: Int) = if (t == 25) "Bull" else (if (mult == 2) "D$t" else "T$t")

    override fun onDart(d: Dart) {
        if (d.segment == tgt() && d.mult == mult) hits[current]++
    }

    override fun onTurnEnd() {
        if (round >= targets.size && lastInRound()) finish(best({ hits[it] }))
    }

    override fun target() = "Ziel: ${label(tgt())}"
    override fun main(i: Int) = hits[i].toString()
    override fun sub(i: Int) = "Quote ${pct(hits[i], darts[i])}"
    override fun info() = "Ziel $round / ${targets.size}"
    override fun turnScore() = turn.count { it.segment == tgt() && it.mult == mult }.toString()
    override fun summary(i: Int) = "Treffer ${hits[i]} von ${darts[i]} · ${pct(hits[i], darts[i])}"
}

// ============================================================== Scoring on one number

class ScoringTrainingGame(names: List<String>, private val number: Int, private val rounds: Int) : DartGame(names) {
    override val title = "Scoring-Training ${segName(number)}"
    override val isTraining = true
    private val score = IntArray(n)
    private val hits = IntArray(n)
    private val trebles = IntArray(n)

    override fun onDart(d: Dart) {
        if (d.segment != number) return
        score[current] += d.value
        hits[current]++
        if (d.mult == 3 || (number == 25 && d.mult == 2)) trebles[current]++
    }

    override fun onTurnEnd() {
        announcement = turn.filter { it.segment == number }.sumOf { it.value }.toString()
        if (round >= rounds && lastInRound()) finish(best({ score[it] }))
    }

    override fun target() = "Ziel: " + if (number == 25) "Bull" else "T$number"
    override fun main(i: Int) = score[i].toString()
    override fun sub(i: Int) = "Treffer ${pct(hits[i], darts[i])} · " + (if (number == 25) "Bull" else "Triple") + " ${pct(trebles[i], darts[i])}"
    override fun info() = "Aufnahme $round / $rounds"
    override fun turnScore() = turn.filter { it.segment == number }.sumOf { it.value }.toString()
    override fun summary(i: Int) = "Punkte ${score[i]} · Treffer ${pct(hits[i], darts[i])} · " +
        (if (number == 25) "Bull" else "Triple") + " ${pct(trebles[i], darts[i])}"
}
