package de.oche.darts

import org.json.JSONArray
import org.json.JSONObject

enum class GameType(val title: String, val desc: String, val training: Boolean, val minPlayers: Int = 1) {
    X01("X01", "301 / 501 / 701 · Double Out · Legs", false),
    CRICKET("Cricket", "20 bis 15 und Bull schließen", false),
    SHANGHAI("Shanghai", "Runde 1, 2, 3 … – Shanghai gewinnt sofort", false),
    KILLER("Killer", "Werde Killer und nimm Leben", false, 2),
    HALVE_IT("Halve It", "Ziel verfehlt = Punkte halbiert", false),
    COUNT_UP("Count Up", "Möglichst viele Punkte", false),
    ATC("Around the Clock", "1 bis 20 und Bull der Reihe nach", true),
    BOBS27("Bob's 27", "Doppel D1 bis Bull, Start mit 27", true),
    CHECKOUT121("121 Checkout", "In 3 Aufnahmen checken, das Ziel steigt", true),
    CHECKOUT_RANDOM("Checkout-Training", "Zufällige Finishes mit 3 Darts", true),
    DOUBLES("Doppel-Training", "Jedes Doppel eine Aufnahme", true),
    TRIPLES("Triple-Training", "Jedes Triple eine Aufnahme", true),
    SCORING("Scoring-Training", "Aufnahmen auf eine Zahl, z. B. T20", true),
}

data class GameSettings(
    val x01Start: Int = 501,
    val doubleIn: Boolean = false,
    val outMode: OutMode = OutMode.DOUBLE,
    val legs: Int = 1,
    val cutThroat: Boolean = false,
    val shanghaiRounds: Int = 7,
    val countUpRounds: Int = 8,
    val atcMode: AtcMode = AtcMode.ANY,
    val atcBull: Boolean = true,
    val atcJump: Boolean = false,
    val killerLives: Int = 3,
    val c121Start: Int = 121,
    val c121Attempts: Int = 10,
    val checkoutRange: Int = 1,
    val checkoutAttempts: Int = 20,
    val randomOrder: Boolean = false,
    val scoringTarget: Int = 20,
    val scoringRounds: Int = 10,
) {
    fun toJson(): String = JSONObject()
        .put("x01Start", x01Start).put("doubleIn", doubleIn).put("outMode", outMode.name).put("legs", legs)
        .put("cutThroat", cutThroat).put("shanghaiRounds", shanghaiRounds).put("countUpRounds", countUpRounds)
        .put("atcMode", atcMode.name).put("atcBull", atcBull).put("atcJump", atcJump).put("killerLives", killerLives)
        .put("c121Start", c121Start).put("c121Attempts", c121Attempts).put("checkoutRange", checkoutRange)
        .put("checkoutAttempts", checkoutAttempts).put("randomOrder", randomOrder)
        .put("scoringTarget", scoringTarget).put("scoringRounds", scoringRounds)
        .toString()

    companion object {
        val CHECKOUT_RANGES = listOf(2 to 40, 41 to 80, 81 to 120, 121 to 170, 2 to 170)

        fun fromJson(s: String?): GameSettings {
            if (s.isNullOrBlank()) return GameSettings()
            return try {
                val o = JSONObject(s)
                val d = GameSettings()
                GameSettings(
                    x01Start = o.optInt("x01Start", d.x01Start),
                    doubleIn = o.optBoolean("doubleIn", d.doubleIn),
                    outMode = runCatching { OutMode.valueOf(o.optString("outMode")) }.getOrDefault(d.outMode),
                    legs = o.optInt("legs", d.legs),
                    cutThroat = o.optBoolean("cutThroat", d.cutThroat),
                    shanghaiRounds = o.optInt("shanghaiRounds", d.shanghaiRounds),
                    countUpRounds = o.optInt("countUpRounds", d.countUpRounds),
                    atcMode = runCatching { AtcMode.valueOf(o.optString("atcMode")) }.getOrDefault(d.atcMode),
                    atcBull = o.optBoolean("atcBull", d.atcBull),
                    atcJump = o.optBoolean("atcJump", d.atcJump),
                    killerLives = o.optInt("killerLives", d.killerLives),
                    c121Start = o.optInt("c121Start", d.c121Start),
                    c121Attempts = o.optInt("c121Attempts", d.c121Attempts),
                    checkoutRange = o.optInt("checkoutRange", d.checkoutRange).coerceIn(0, CHECKOUT_RANGES.size - 1),
                    checkoutAttempts = o.optInt("checkoutAttempts", d.checkoutAttempts),
                    randomOrder = o.optBoolean("randomOrder", d.randomOrder),
                    scoringTarget = o.optInt("scoringTarget", d.scoringTarget),
                    scoringRounds = o.optInt("scoringRounds", d.scoringRounds),
                )
            } catch (e: Exception) {
                GameSettings()
            }
        }
    }
}

fun createGame(type: GameType, names: List<String>, s: GameSettings, seed: Long): DartGame = when (type) {
    GameType.X01 -> X01Game(names, s.x01Start, s.doubleIn, s.outMode, s.legs)
    GameType.CRICKET -> CricketGame(names, s.cutThroat)
    GameType.SHANGHAI -> ShanghaiGame(names, s.shanghaiRounds)
    GameType.KILLER -> KillerGame(names, s.killerLives, seed)
    GameType.HALVE_IT -> HalveItGame(names)
    GameType.COUNT_UP -> CountUpGame(names, s.countUpRounds)
    GameType.ATC -> AroundClockGame(names, s.atcMode, s.atcBull, s.atcJump)
    GameType.BOBS27 -> Bobs27Game(names)
    GameType.CHECKOUT121 -> Checkout121Game(names, s.c121Start, s.c121Attempts)
    GameType.CHECKOUT_RANDOM -> {
        val (lo, hi) = GameSettings.CHECKOUT_RANGES[s.checkoutRange]
        CheckoutTrainingGame(names, lo, hi, s.checkoutAttempts, seed)
    }
    GameType.DOUBLES -> SectorTrainingGame(names, 2, s.randomOrder, seed)
    GameType.TRIPLES -> SectorTrainingGame(names, 3, s.randomOrder, seed)
    GameType.SCORING -> ScoringTrainingGame(names, s.scoringTarget, s.scoringRounds)
}

// ============================================================== history

class HistoryPlayer(val name: String, val main: String, val summary: String, val winner: Boolean)
class HistoryEntry(val time: Long, val title: String, val players: List<HistoryPlayer>)

object History {
    private const val MAX = 200

    fun parse(s: String?): List<HistoryEntry> {
        if (s.isNullOrBlank()) return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val ps = o.getJSONArray("p")
                HistoryEntry(
                    o.getLong("t"), o.getString("g"),
                    (0 until ps.length()).map { k ->
                        val p = ps.getJSONObject(k)
                        HistoryPlayer(p.getString("n"), p.optString("m"), p.optString("s"), p.optBoolean("w"))
                    },
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun serialise(list: List<HistoryEntry>): String {
        val a = JSONArray()
        list.take(MAX).forEach { e ->
            val ps = JSONArray()
            e.players.forEach { p -> ps.put(JSONObject().put("n", p.name).put("m", p.main).put("s", p.summary).put("w", p.winner)) }
            a.put(JSONObject().put("t", e.time).put("g", e.title).put("p", ps))
        }
        return a.toString()
    }

    fun fromGame(g: DartGame): HistoryEntry = HistoryEntry(
        System.currentTimeMillis(), g.title,
        g.names.indices.map { HistoryPlayer(g.names[it], g.main(it), g.summary(it), g.winner == it) },
    )
}
