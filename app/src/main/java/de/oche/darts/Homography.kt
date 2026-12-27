package de.oche.darts

import kotlin.math.abs

data class Pt(val x: Double, val y: Double)

/** 3x3 projective transform, row-major, h[8] = 1. */
class Homography(private val h: DoubleArray) {

    fun map(x: Double, y: Double): Pt {
        val w = h[6] * x + h[7] * y + h[8]
        return Pt((h[0] * x + h[1] * y + h[2]) / w, (h[3] * x + h[4] * y + h[5]) / w)
    }

    companion object {
        /** Solves the homography that maps 4 source points onto 4 destination points. */
        fun fromPoints(src: List<Pt>, dst: List<Pt>): Homography? {
            if (src.size != 4 || dst.size != 4) return null
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val x = src[i].x
                val y = src[i].y
                val u = dst[i].x
                val v = dst[i].y
                a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            for (c in 0 until 8) {
                var p = c
                for (r in c + 1 until 8) if (abs(a[r][c]) > abs(a[p][c])) p = r
                if (abs(a[p][c]) < 1e-12) return null
                val tmp = a[c]; a[c] = a[p]; a[p] = tmp
                for (r in 0 until 8) {
                    if (r == c) continue
                    val f = a[r][c] / a[c][c]
                    if (f == 0.0) continue
                    for (k in c..8) a[r][k] -= f * a[c][k]
                }
            }
            val out = DoubleArray(9)
            for (i in 0 until 8) out[i] = a[i][8] / a[i][i]
            out[8] = 1.0
            return Homography(out)
        }
    }
}
