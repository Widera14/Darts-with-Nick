package de.oche.darts

import kotlin.math.atan2
import kotlin.math.hypot

data class Dart(val segment: Int, val mult: Int) {
    val value: Int
        get() = when {
            segment == 0 -> 0
            segment == 25 -> if (mult == 2) 50 else 25
            else -> segment * mult
        }
    val label: String
        get() = when {
            segment == 0 -> "Miss"
            segment == 25 -> if (mult == 2) "Bull" else "25"
            else -> (when (mult) { 3 -> "T"; 2 -> "D"; else -> "" }) + segment
        }
    val isDouble: Boolean get() = mult == 2 && segment != 0

    companion object {
        val MISS = Dart(0, 0)
    }
}

/** Standard steel-tip board geometry in millimetres. Board coordinates: x right, y up, origin = bull. */
object Board {
    val ORDER = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)
    const val R_BULL = 6.35
    const val R_OBULL = 15.9
    const val R_TIN = 99.0
    const val R_TOUT = 107.0
    const val R_DIN = 162.0
    const val R_DOUT = 170.0

    fun score(x: Double, y: Double): Dart {
        val r = hypot(x, y)
        if (r <= R_BULL) return Dart(25, 2)
        if (r <= R_OBULL) return Dart(25, 1)
        if (r > R_DOUT) return Dart.MISS
        val deg = Math.toDegrees(atan2(y, x))
        val fromTop = ((90.0 - deg) % 360.0 + 360.0) % 360.0
        val idx = ((fromTop + 9.0) / 18.0).toInt() % 20
        val n = ORDER[idx]
        val m = when {
            r >= R_TIN && r <= R_TOUT -> 3
            r >= R_DIN -> 2
            else -> 1
        }
        return Dart(n, m)
    }

    // ---- checkout routes ----
    private val DPREF = intArrayOf(40, 32, 36, 24, 20, 16, 12, 8, 4, 28, 30, 34, 38, 26, 22, 18, 14, 10, 6, 2)
    private val SPREF = intArrayOf(32, 40, 36, 24, 20, 16, 12, 8, 4, 28, 30, 34, 38, 26, 22, 18, 14, 10, 6, 2)
    private val FIRST = intArrayOf(60, 57, 54, 51, 48, 45, 42, 39, 36, 33, 30, 50, 25,
        20, 19, 18, 17, 16, 15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1)

    private fun dl(d: Int) = if (d == 50) "Bull" else "D${d / 2}"

    private fun dartFor(v: Int): String? = when {
        v <= 0 -> null
        v <= 20 -> "$v"
        v == 25 -> "25"
        v == 50 -> "Bull"
        v % 3 == 0 && v <= 60 -> "T${v / 3}"
        v % 2 == 0 && v <= 40 -> "D${v / 2}"
        else -> null
    }

    private fun co1(s: Int): List<String>? = when {
        s == 50 -> listOf("Bull")
        s in 2..40 && s % 2 == 0 -> listOf(dl(s))
        else -> null
    }

    private fun co2(s: Int): List<String>? {
        co1(s)?.let { return it }
        for (d in SPREF) { val x = s - d; if (x in 1..20) return listOf("$x", dl(d)) }
        for (d in DPREF) {
            val x = s - d
            if (x > 20) { val f = dartFor(x); if (f != null) return listOf(f, dl(d)) }
        }
        val f = dartFor(s - 50)
        if (f != null) return listOf(f, "Bull")
        return null
    }

    fun checkout(s: Int, darts: Int): List<String>? {
        if (s > 170 || s < 2 || darts < 1) return null
        co1(s)?.let { return it }
        if (darts >= 2) co2(s)?.let { return it }
        if (darts >= 3) for (f in FIRST) {
            val r = co2(s - f)
            if (r != null) return listOf(dartFor(f)!!) + r
        }
        return null
    }
}
