package de.oche.darts

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class Pt(val x: Double, val y: Double)

/** Small helpers for row-major 3x3 matrices stored in a DoubleArray(9). */
object Mat3 {
    fun mul(a: DoubleArray, b: DoubleArray): DoubleArray {
        val r = DoubleArray(9)
        for (i in 0 until 3) for (j in 0 until 3) {
            var s = 0.0
            for (k in 0 until 3) s += a[i * 3 + k] * b[k * 3 + j]
            r[i * 3 + j] = s
        }
        return r
    }

    fun inv(m: DoubleArray): DoubleArray? {
        val a = m[0]; val b = m[1]; val c = m[2]
        val d = m[3]; val e = m[4]; val f = m[5]
        val g = m[6]; val h = m[7]; val i = m[8]
        val A = e * i - f * h
        val B = -(d * i - f * g)
        val C = d * h - e * g
        val det = a * A + b * B + c * C
        if (abs(det) < 1e-15) return null
        val s = 1.0 / det
        return doubleArrayOf(
            A * s, -(b * i - c * h) * s, (b * f - c * e) * s,
            B * s, (a * i - c * g) * s, -(a * f - c * d) * s,
            C * s, -(a * h - b * g) * s, (a * e - b * d) * s,
        )
    }
}

/** 3x3 projective transform, row-major. */
class Homography(val h: DoubleArray) {

    fun map(x: Double, y: Double): Pt {
        val w = h[6] * x + h[7] * y + h[8]
        return Pt((h[0] * x + h[1] * y + h[2]) / w, (h[3] * x + h[4] * y + h[5]) / w)
    }

    fun inverse(): Homography? = Mat3.inv(h)?.let { Homography(it) }

    companion object {
        /**
         * Homography mapping [src] onto [dst]. Exact for 4 points, least squares for more
         * (more points average out small placement errors). Coordinates are normalised first
         * for numerical stability.
         */
        fun fromPoints(src: List<Pt>, dst: List<Pt>): Homography? {
            val n = min(src.size, dst.size)
            if (n < 4) return null
            val (ts, s) = normalise(src.take(n)) ?: return null
            val (td, d) = normalise(dst.take(n)) ?: return null
            val ata = Array(8) { DoubleArray(9) } // augmented normal equations
            fun add(row: DoubleArray, rhs: Double) {
                for (i in 0 until 8) {
                    if (row[i] == 0.0) continue
                    for (j in 0 until 8) ata[i][j] += row[i] * row[j]
                    ata[i][8] += row[i] * rhs
                }
            }
            for (k in 0 until n) {
                val x = s[k].x; val y = s[k].y; val u = d[k].x; val v = d[k].y
                add(doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y), u)
                add(doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y), v)
            }
            val sol = solve(ata) ?: return null
            val hn = DoubleArray(9) { if (it < 8) sol[it] else 1.0 }
            val tdi = Mat3.inv(td) ?: return null
            val hm = Mat3.mul(Mat3.mul(tdi, hn), ts)
            if (abs(hm[8]) > 1e-12) for (i in 0 until 9) hm[i] /= hm[8]
            return Homography(hm)
        }

        private fun normalise(p: List<Pt>): Pair<DoubleArray, List<Pt>>? {
            val mx = p.sumOf { it.x } / p.size
            val my = p.sumOf { it.y } / p.size
            val md = p.sumOf { hypot(it.x - mx, it.y - my) } / p.size
            if (md < 1e-9) return null
            val sc = sqrt(2.0) / md
            val t = doubleArrayOf(sc, 0.0, -sc * mx, 0.0, sc, -sc * my, 0.0, 0.0, 1.0)
            return t to p.map { Pt((it.x - mx) * sc, (it.y - my) * sc) }
        }

        /** Gauss-Jordan on an 8x9 augmented matrix. */
        private fun solve(a: Array<DoubleArray>): DoubleArray? {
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
            return DoubleArray(8) { a[it][8] / a[it][it] }
        }
    }
}

/**
 * Pinhole camera pose recovered from the board->image homography. It knows where points
 * *in front of* the board (height z in mm, towards the camera) appear in the image, which
 * is what a dart sticking out of the board is. Needed for a camera mounted far to the side.
 */
class CameraPose private constructor(
    private val f: Double,
    private val cx: Double,
    private val cy: Double,
    private val r1: DoubleArray,
    private val r2: DoubleArray,
    private val r3: DoubleArray,
    private val t: DoubleArray,
) {
    private fun k(v: DoubleArray) = doubleArrayOf(f * v[0] + cx * v[2], f * v[1] + cy * v[2], v[2])

    /** Board-plane coordinates (mm) at height [z] -> image pixels. */
    fun planeToImage(z: Double): Homography {
        val c1 = k(r1)
        val c2 = k(r2)
        val c3 = k(doubleArrayOf(z * r3[0] + t[0], z * r3[1] + t[1], z * r3[2] + t[2]))
        return Homography(doubleArrayOf(c1[0], c2[0], c3[0], c1[1], c2[1], c3[1], c1[2], c2[2], c3[2]))
    }

    /** Image pixels -> board-plane coordinates (mm) on the plane at height [z]. */
    fun imageToPlane(z: Double): Homography? = planeToImage(z).inverse()

    fun project(x: Double, y: Double, z: Double): Pt = planeToImage(z).map(x, y)

    companion object {
        /**
         * [focalRatio] = focal length / long side of the sensor (from the camera characteristics).
         * If unknown, the focal length is estimated from the homography itself.
         */
        fun from(board2img: Homography, w: Int, h: Int, focalRatio: Double?): CameraPose? {
            val cx = w / 2.0
            val cy = h / 2.0
            val long = max(w, h).toDouble()
            val hc = Mat3.mul(doubleArrayOf(1.0, 0.0, -cx, 0.0, 1.0, -cy, 0.0, 0.0, 1.0), board2img.h)
            val f = if (focalRatio != null && focalRatio > 0.1 && focalRatio < 5.0) focalRatio * long
            else estimateFocal(hc, long) ?: (0.75 * long)

            // M = K^-1 H  (principal point already removed)
            val m1 = doubleArrayOf(hc[0] / f, hc[3] / f, hc[6])
            val m2 = doubleArrayOf(hc[1] / f, hc[4] / f, hc[7])
            val m3 = doubleArrayOf(hc[2] / f, hc[5] / f, hc[8])
            val n1 = norm(m1)
            val n2 = norm(m2)
            if (n1 < 1e-12 || n2 < 1e-12) return null
            var lam = 2.0 / (n1 + n2)
            if (m3[2] * lam < 0) lam = -lam // board must be in front of the camera
            val r1 = scale(m1, lam)
            val r2 = scale(m2, lam)
            val t = scale(m3, lam)
            var r3 = cross(r1, r2)
            val n3 = norm(r3)
            if (n3 < 1e-12) return null
            r3 = scale(r3, 1.0 / n3)
            // Camera centre in board coordinates: C = -R^T t. Make +z point towards the camera.
            val cz = -(r3[0] * t[0] + r3[1] * t[1] + r3[2] * t[2])
            if (cz < 0) r3 = scale(r3, -1.0)
            return CameraPose(f, cx, cy, r1, r2, r3, t)
        }

        private fun estimateFocal(hc: DoubleArray, long: Double): Double? {
            val a1 = hc[0]; val b1 = hc[3]; val c1 = hc[6]
            val a2 = hc[1]; val b2 = hc[4]; val c2 = hc[7]
            val cands = mutableListOf<Double>()
            val d1 = c1 * c2
            if (abs(d1) > 1e-18) cands += -(a1 * a2 + b1 * b2) / d1
            val d2 = c2 * c2 - c1 * c1
            if (abs(d2) > 1e-18) cands += (a1 * a1 + b1 * b1 - a2 * a2 - b2 * b2) / d2
            val ok = cands.filter { it > 0 }.map { sqrt(it) }.filter { it > 0.3 * long && it < 4.0 * long }
            return if (ok.isEmpty()) null else ok.average()
        }

        private fun norm(v: DoubleArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        private fun scale(v: DoubleArray, s: Double) = doubleArrayOf(v[0] * s, v[1] * s, v[2] * s)
        private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
            a[1] * b[2] - a[2] * b[1],
            a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0],
        )
    }
}
