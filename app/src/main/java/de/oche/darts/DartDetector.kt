package de.oche.darts

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class CalPoint(val label: String, val board: Pt)

private fun onRing(deg: Double, r: Double = Board.R_DOUT) =
    Pt(r * cos(Math.toRadians(deg)), r * sin(Math.toRadians(deg)))

/**
 * Calibration points in board millimetres. The first four (outer edge of the double ring,
 * centred on 20 / 6 / 3 / 11) are required. The other five are optional extra points that
 * make the calibration more precise, especially for a camera mounted far to the side:
 * the bull and four spots where a segment wire meets the outer edge of the double ring.
 */
val CAL_POINTS = listOf(
    CalPoint("20", Pt(0.0, Board.R_DOUT)),
    CalPoint("6", Pt(Board.R_DOUT, 0.0)),
    CalPoint("3", Pt(0.0, -Board.R_DOUT)),
    CalPoint("11", Pt(-Board.R_DOUT, 0.0)),
    CalPoint("Bull", Pt(0.0, 0.0)),
    CalPoint("18|4", onRing(45.0)),
    CalPoint("9|12", onRing(135.0)),
    CalPoint("7|16", onRing(225.0)),
    CalPoint("15|2", onRing(315.0)),
)
const val CAL_BASIC = 4

sealed class DetectorEvent {
    data class Status(val text: String) : DetectorEvent()
    data class Hit(val tip: Pt, val tail: Pt, val board: Pt, val dart: Dart) : DetectorEvent()
    object Takeout : DetectorEvent()
    class Mask(val w: Int, val h: Int, val argb: IntArray) : DetectorEvent()
}

/**
 * Classic computer-vision dart detection for a fixed camera:
 *  1. keep a reference image of the board,
 *  2. wait until the picture is still again after something moved,
 *  3. difference image vs. reference -> largest blob = new dart,
 *  4. principal axis of the blob; the end that lies *towards the board* is the tip
 *     (decided from the camera pose, so it works for a camera far to the side),
 *  5. tip -> board millimetres (on the plane where the visible tip ends) -> score.
 * Runs on the camera analysis thread.
 */
class DartDetector(private val emit: (DetectorEvent) -> Unit) {

    /** Normalised image coordinates of the calibration points (first N of [CAL_POINTS]). */
    @Volatile var calibration: List<Pt>? = null
    /** Focal length / long sensor side, from the camera characteristics (null = estimate). */
    @Volatile var focalRatio: Double? = null
    /** How far (mm) in front of the board the visible end of the dart is, i.e. the part of the steel point the camera misses. */
    @Volatile var tipLengthMm = 5.0
    @Volatile var enabled = false
    @Volatile var threshold = 28
    @Volatile var minArea = 30
    @Volatile var wantMask = false

    @Volatile private var needRef = true
    @Volatile private var refNotBefore = 0L

    private var w = 0
    private var h = 0
    private var calUsed: List<Pt>? = null
    private var focalUsed: Double? = null
    private var tipUsed = Double.NaN
    private var toBoard: Homography? = null
    private var tipToBoard: Homography? = null
    private var pose: CameraPose? = null
    private var roi: BooleanArray? = null
    private var roiCount = 0
    private var prev: ByteArray? = null
    private var ref: ByteArray? = null
    private var stable = 0
    private var dirty = true
    private var lastStatus = ""

    /** Learn a fresh reference image at the next still moment (after [delayMs]). */
    fun requestReference(delayMs: Long = 0) {
        refNotBefore = System.currentTimeMillis() + delayMs
        needRef = true
    }

    private fun status(t: String) {
        if (t != lastStatus) {
            lastStatus = t
            emit(DetectorEvent.Status(t))
        }
    }

    private fun setup(cal: List<Pt>) {
        val img = cal.map { Pt(it.x * w, it.y * h) }
        val board = CAL_POINTS.take(cal.size).map { it.board }
        val b2i = Homography.fromPoints(board, img)
        val i2b = b2i?.inverse()
        toBoard = i2b
        pose = if (b2i != null) CameraPose.from(b2i, w, h, focalRatio) else null
        updateTip()

        // Region of interest: everything where a dart can appear. With a side camera the
        // shaft and flight stick out of the board towards the camera, so include the
        // space up to 16 cm in front of the board, not just the board face.
        val planes = ArrayList<Pair<Double, Homography>>()
        val ps = pose
        if (ps != null) {
            for (z in doubleArrayOf(0.0, 40.0, 80.0, 120.0, 160.0)) ps.imageToPlane(z)?.let { planes.add(z to it) }
        } else if (i2b != null) {
            planes.add(0.0 to i2b)
        }
        val r = BooleanArray(w * h)
        var c = 0
        for (y in 0 until h) for (x in 0 until w) {
            for ((z, hm) in planes) {
                val p = hm.map(x + 0.5, y + 0.5)
                val lim = if (z == 0.0) 215.0 else 185.0
                if (hypot(p.x, p.y) <= lim) {
                    r[y * w + x] = true
                    c++
                    break
                }
            }
        }
        roi = r
        roiCount = c
        calUsed = cal
        focalUsed = focalRatio
        ref = null
        needRef = true
        dirty = true
    }

    private fun updateTip() {
        val t = tipLengthMm
        tipToBoard = if (t > 0.0) pose?.imageToPlane(t) ?: toBoard else toBoard
        tipUsed = t
    }

    fun process(g: ByteArray, fw: Int, fh: Int) {
        val cal = calibration
        if (fw != w || fh != h) {
            w = fw; h = fh
            prev = null; ref = null; calUsed = null
        }
        if (cal == null) { prev = g; status("Kalibrierung fehlt"); return }
        if (cal !== calUsed || focalRatio != focalUsed) setup(cal)
        else if (tipLengthMm != tipUsed) updateTip()
        val i2b = toBoard
        val r = roi
        if (i2b == null || r == null || roiCount == 0) { prev = g; status("Kalibrierung ungültig"); return }
        if (!enabled) { prev = g; return }

        val p = prev
        prev = g
        if (p == null) return

        val t = threshold
        var motion = 0
        for (i in 0 until w * h) {
            if (!r[i]) continue
            val d = (g[i].toInt() and 0xFF) - (p[i].toInt() and 0xFF)
            if (d > t || d < -t) motion++
        }
        val noise = max(12, roiCount / 2000)
        if (motion > noise) {
            stable = 0
            dirty = true
            if (motion > roiCount / 50) status("Bewegung …")
            return
        }
        stable++
        if (needRef) dirty = true
        if (stable < STABLE_FRAMES || !dirty) return
        dirty = false

        if (needRef || ref == null) {
            if (System.currentTimeMillis() < refNotBefore) { dirty = true; return }
            ref = g
            needRef = false
            status("Bereit – wirf!")
            return
        }
        evaluate(g, ref!!, r)
    }

    private fun evaluate(g: ByteArray, rf: ByteArray, r: BooleanArray) {
        val n = w * h
        val t = threshold
        val diff = BooleanArray(n)
        var count = 0
        for (i in 0 until n) {
            if (!r[i]) continue
            val d = (g[i].toInt() and 0xFF) - (rf[i].toInt() and 0xFF)
            if (d > t || d < -t) { diff[i] = true; count++ }
        }
        if (wantMask) emitMask(diff)

        if (count > roiCount / 8) {
            ref = g
            emit(DetectorEvent.Takeout)
            status("Große Änderung – Scheibe neu gelernt")
            return
        }
        if (count < minArea) { ref = g; return } // small drift (light), absorb it

        // Dilate once so a thin shaft and its flight become one blob.
        val dil = BooleanArray(n)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (diff[i]) for (dy in -1..1) for (dx in -1..1) dil[i + dy * w + dx] = true
        }

        // Largest connected component (counted in original diff pixels).
        val label = IntArray(n)
        val stack = IntArray(n)
        var cur = 0
        var best = 0
        var bestSize = 0
        for (i in 0 until n) {
            if (!dil[i] || label[i] != 0) continue
            cur++
            var sp = 0
            stack[sp++] = i
            label[i] = cur
            var size = 0
            while (sp > 0) {
                val j = stack[--sp]
                if (diff[j]) size++
                val x = j % w
                val y = j / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val k = ny * w + nx
                    if (dil[k] && label[k] == 0) { label[k] = cur; stack[sp++] = k }
                }
            }
            if (size > bestSize) { bestSize = size; best = cur }
        }
        if (bestSize < minArea) { ref = g; return }

        val px = IntArray(bestSize)
        var c = 0
        for (i in 0 until n) if (label[i] == best && diff[i] && c < bestSize) px[c++] = i
        if (c < 3) { ref = g; return }

        var sx = 0.0
        var sy = 0.0
        for (k in 0 until c) { sx += px[k] % w; sy += px[k] / w }
        val mx = sx / c
        val my = sy / c
        var cxx = 0.0
        var cyy = 0.0
        var cxy = 0.0
        for (k in 0 until c) {
            val dx = px[k] % w - mx
            val dy = px[k] / w - my
            cxx += dx * dx; cyy += dy * dy; cxy += dx * dy
        }
        val ang = 0.5 * atan2(2 * cxy, cxx - cyy)
        val vx = cos(ang)
        val vy = sin(ang)
        val proj = DoubleArray(c)
        var tmin = Double.MAX_VALUE
        var tmax = -Double.MAX_VALUE
        for (k in 0 until c) {
            val tt = (px[k] % w - mx) * vx + (px[k] / w - my) * vy
            proj[k] = tt
            if (tt < tmin) tmin = tt
            if (tt > tmax) tmax = tt
        }
        val len = tmax - tmin

        fun endPoint(atMin: Boolean): Pt {
            val edge = max(1.5, len * 0.03)
            var ax = 0.0
            var ay = 0.0
            var m = 0
            for (k in 0 until c) {
                val inEnd = if (atMin) proj[k] <= tmin + edge else proj[k] >= tmax - edge
                if (inEnd) { ax += px[k] % w; ay += px[k] / w; m++ }
            }
            return Pt(ax / m + 0.5, ay / m + 0.5)
        }

        val endMin = endPoint(true)
        val endMax = endPoint(false)

        // Which end is the tip? The dart sticks out of the board towards the camera, so the
        // flight lies in the image direction in which "in front of the board" points.
        var tipAtMin: Boolean? = null
        val ps = pose
        val i2b = toBoard
        if (ps != null && i2b != null) {
            val cb = i2b.map(mx + 0.5, my + 0.5)
            val p0 = ps.project(cb.x, cb.y, 0.0)
            val p1 = ps.project(cb.x, cb.y, 30.0)
            val ox = p1.x - p0.x
            val oy = p1.y - p0.y
            val ax = endMax.x - endMin.x
            val ay = endMax.y - endMin.y
            val ol = hypot(ox, oy)
            val al = hypot(ax, ay)
            if (ol > 1e-6 && al > 1e-6) {
                val cosv = (ax * ox + ay * oy) / (ol * al)
                if (abs(cosv) >= 0.3) tipAtMin = cosv > 0 // min->max points away from the board: min is the tip
            }
        }
        val confident = tipAtMin != null
        val minIsTip: Boolean = tipAtMin ?: run {
            // Fallback: the narrower end is the tip.
            val band = max(2.0, len * 0.15)
            var nMin = 0
            var nMax = 0
            for (k in 0 until c) {
                if (proj[k] <= tmin + band) nMin++
                if (proj[k] >= tmax - band) nMax++
            }
            nMin <= nMax
        }

        val hm = tipToBoard ?: i2b ?: return
        var tip = if (minIsTip) endMin else endMax
        var tail = if (minIsTip) endMax else endMin
        var b = hm.map(tip.x, tip.y)
        if (!confident && hypot(b.x, b.y) > 175.0) {
            val b2 = hm.map(tail.x, tail.y)
            if (hypot(b2.x, b2.y) < hypot(b.x, b.y)) { val tmp = tip; tip = tail; tail = tmp; b = b2 }
        }
        val dart = Board.score(b.x, b.y)
        ref = g
        emit(DetectorEvent.Hit(tip, tail, b, dart))
        status("Dart erkannt: ${dart.label}")
    }

    private fun emitMask(diff: BooleanArray) {
        val a = IntArray(diff.size)
        for (i in diff.indices) if (diff[i]) a[i] = 0xB0FF2040.toInt()
        emit(DetectorEvent.Mask(w, h, a))
    }

    companion object {
        const val STABLE_FRAMES = 4
    }
}
