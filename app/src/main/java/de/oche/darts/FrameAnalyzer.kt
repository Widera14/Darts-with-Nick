package de.oche.darts

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

/** One upright camera frame at half resolution. [argb] is only filled on every n-th frame (for display). */
class Frame(val w: Int, val h: Int, val gray: ByteArray, val argb: IntArray?)

/**
 * Converts CameraX YUV frames into an upright, half-resolution grayscale buffer
 * (2x2 averaged, which also reduces sensor noise) plus an occasional colour bitmap.
 */
class FrameAnalyzer(
    private val colorEvery: Int = 3,
    private val onFrame: (Frame) -> Unit,
) : ImageAnalysis.Analyzer {

    private var count = 0
    private var yBuf = ByteArray(0)
    private var uBuf = ByteArray(0)
    private var vBuf = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        try {
            val s = 2
            val sw = image.width / s
            val sh = image.height / s
            val yp = image.planes[0]
            yBuf = read(yp.buffer, yBuf)
            val yrs = yp.rowStride
            val yps = yp.pixelStride

            val gray = ByteArray(sw * sh)
            for (y in 0 until sh) {
                val r0 = (y * s) * yrs
                val r1 = r0 + yrs
                for (x in 0 until sw) {
                    val c = (x * s) * yps
                    val v = (yBuf[r0 + c].toInt() and 0xFF) + (yBuf[r0 + c + yps].toInt() and 0xFF) +
                        (yBuf[r1 + c].toInt() and 0xFF) + (yBuf[r1 + c + yps].toInt() and 0xFF)
                    gray[y * sw + x] = (v shr 2).toByte()
                }
            }

            var argb: IntArray? = null
            if (count++ % colorEvery == 0) {
                val up = image.planes[1]
                val vp = image.planes[2]
                uBuf = read(up.buffer, uBuf)
                vBuf = read(vp.buffer, vBuf)
                val urs = up.rowStride
                val ups = up.pixelStride
                val vrs = vp.rowStride
                val vps = vp.pixelStride
                val a = IntArray(sw * sh)
                for (y in 0 until sh) {
                    val cy = (y * s) / 2
                    for (x in 0 until sw) {
                        val cx = (x * s) / 2
                        val u = (uBuf[cy * urs + cx * ups].toInt() and 0xFF) - 128
                        val v = (vBuf[cy * vrs + cx * vps].toInt() and 0xFF) - 128
                        val yy = gray[y * sw + x].toInt() and 0xFF
                        val r = clamp(yy + (1.402f * v).toInt())
                        val g = clamp(yy - (0.344f * u + 0.714f * v).toInt())
                        val b = clamp(yy + (1.772f * u).toInt())
                        a[y * sw + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                argb = a
            }

            val rot = image.imageInfo.rotationDegrees
            if (rot == 0) {
                onFrame(Frame(sw, sh, gray, argb))
            } else {
                val rw = if (rot == 90 || rot == 270) sh else sw
                val rh = if (rot == 90 || rot == 270) sw else sh
                onFrame(Frame(rw, rh, rotateBytes(gray, sw, sh, rot), argb?.let { rotateInts(it, sw, sh, rot) }))
            }
        } finally {
            image.close()
        }
    }

    private fun clamp(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v

    private fun read(b: ByteBuffer, old: ByteArray): ByteArray {
        val d = b.duplicate()
        d.rewind()
        val n = d.remaining()
        val arr = if (old.size == n) old else ByteArray(n)
        d.get(arr)
        return arr
    }

    /** Index into the source (w x h) for destination pixel (nx, ny) after clockwise rotation by [rot]. */
    private fun srcIndex(nx: Int, ny: Int, w: Int, h: Int, rot: Int): Int = when (rot) {
        90 -> (h - 1 - nx) * w + ny
        180 -> (h - 1 - ny) * w + (w - 1 - nx)
        else -> nx * w + (w - 1 - ny) // 270
    }

    private fun rotateBytes(src: ByteArray, w: Int, h: Int, rot: Int): ByteArray {
        val rw = if (rot == 180) w else h
        val rh = if (rot == 180) h else w
        val out = ByteArray(src.size)
        for (ny in 0 until rh) for (nx in 0 until rw) out[ny * rw + nx] = src[srcIndex(nx, ny, w, h, rot)]
        return out
    }

    private fun rotateInts(src: IntArray, w: Int, h: Int, rot: Int): IntArray {
        val rw = if (rot == 180) w else h
        val rh = if (rot == 180) h else w
        val out = IntArray(src.size)
        for (ny in 0 until rh) for (nx in 0 until rw) out[ny * rw + nx] = src[srcIndex(nx, ny, w, h, rot)]
        return out
    }
}
