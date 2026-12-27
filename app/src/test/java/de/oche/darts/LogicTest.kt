package de.oche.darts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class LogicTest {

    /** Synthetic camera 1.4 m away, turned 65° to the side (like a phone on the wall next to the board). */
    private class Cam(val f: Double, val cx: Double, val cy: Double, angleDeg: Double) {
        val a = Math.toRadians(angleDeg)
        // board axes in camera coordinates (rotation about the vertical axis), image y points down
        val r1 = doubleArrayOf(cos(a), 0.0, sin(a))
        val r2 = doubleArrayOf(0.0, -1.0, 0.0)
        val r3 = doubleArrayOf(sin(a), 0.0, -cos(a)) // board normal, towards the camera
        val t = doubleArrayOf(0.0, 0.0, 1400.0)
        fun project(x: Double, y: Double, z: Double): Pt {
            val X = x * r1[0] + y * r2[0] + z * r3[0] + t[0]
            val Y = x * r1[1] + y * r2[1] + z * r3[1] + t[1]
            val Z = x * r1[2] + y * r2[2] + z * r3[2] + t[2]
            return Pt(f * X / Z + cx, f * Y / Z + cy)
        }
    }

    private fun close(a: Pt, b: Pt, tol: Double) {
        assertTrue("expected $b got $a", hypot(a.x - b.x, a.y - b.y) < tol)
    }

    @Test
    fun poseFromHomographyMatchesCamera() {
        for (angle in listOf(0.0, 30.0, 55.0, 70.0)) {
            val cam = Cam(700.0, 480.0, 270.0, angle)
            val board = CAL_POINTS.map { it.board }
            val img = board.map { cam.project(it.x, it.y, 0.0) }
            val h = Homography.fromPoints(board, img)!!
            for (focal in listOf<Double?>(700.0 / 960.0, null)) {
                val pose = CameraPose.from(h, 960, 540, focal)!!
                for (z in listOf(0.0, 10.0, 60.0)) {
                    val truth = cam.project(40.0, -70.0, z)
                    close(pose.project(40.0, -70.0, z), truth, if (focal == null) 3.0 else 0.5)
                    // and back: image point at height z -> board position
                    val back = pose.imageToPlane(z)!!.map(truth.x, truth.y)
                    assertTrue("angle $angle z $z back $back", hypot(back.x - 40.0, back.y + 70.0) < if (focal == null) 3.0 else 0.5)
                }
            }
        }
    }

    @Test
    fun leastSquaresWithNinePoints() {
        val cam = Cam(800.0, 480.0, 270.0, 50.0)
        val board = CAL_POINTS.map { it.board }
        val img = board.mapIndexed { i, p -> cam.project(p.x, p.y, 0.0).let { Pt(it.x + (if (i % 2 == 0) 0.4 else -0.4), it.y) } }
        val h = Homography.fromPoints(board, img)!!
        close(h.map(100.0, 50.0), cam.project(100.0, 50.0, 0.0), 1.0)
    }

    @Test
    fun boardScores() {
        assertEquals("T20", Board.score(0.0, 103.0).label)
        assertEquals("D6", Board.score(166.0, 0.0).label)
        assertEquals("Bull", Board.score(1.0, 1.0).label)
        assertEquals("25", Board.score(10.0, 0.0).label)
        assertEquals("Miss", Board.score(0.0, 180.0).label)
        assertEquals("3", Board.score(0.0, -60.0).label)
    }

    private fun play(g: DartGame, vararg turns: List<Dart>) {
        var i = 0
        for (t in turns) {
            for (d in t) g.apply(Action.Throw(d, null, null), i++)
            if (!g.finished) g.apply(Action.Next, i++)
        }
    }

    private fun t(n: Int) = Dart(n, 3)
    private fun d(n: Int) = Dart(n, 2)
    private fun s(n: Int) = Dart(n, 1)

    @Test
    fun x01DoubleOutAndBust() {
        val g = X01Game(listOf("A"), 101, false, OutMode.DOUBLE, 1)
        play(g, listOf(t(20), s(1), s(20))) // 101-81 = 20
        assertEquals("20", g.main(0))
        play(g, listOf(s(19), s(1))) // 20-19=1 -> bust
        assertEquals("20", g.main(0))
        play(g, listOf(d(10)))
        assertTrue(g.finished)
        assertEquals(0, g.winner)
    }

    @Test
    fun x01DoubleIn() {
        val g = X01Game(listOf("A"), 301, true, OutMode.DOUBLE, 1)
        play(g, listOf(t(20), d(10), t(20)))
        assertEquals((301 - 20 - 60).toString(), g.main(0))
    }

    @Test
    fun cricketWin() {
        val g = CricketGame(listOf("A", "B"), false)
        val closeAll = listOf(20, 19, 18, 17, 16, 15).map { listOf(t(it)) }
        for (turn in closeAll) {
            play(g, turn, listOf(Dart.MISS))
        }
        play(g, listOf(d(25), s(25)))
        assertTrue(g.finished)
        assertEquals(0, g.winner)
    }

    @Test
    fun allGamesRunWithoutCrash() {
        val names = listOf("A", "B", "C")
        val r = java.util.Random(1)
        for (type in GameType.entries) {
            val g = createGame(type, names, GameSettings(), 42L)
            var idx = 0
            var guard = 0
            while (!g.finished && guard++ < 5000) {
                val seg = listOf(0, 25, r.nextInt(20) + 1).random()
                val dart = when (seg) { 0 -> Dart.MISS; 25 -> Dart(25, 1 + r.nextInt(2)); else -> Dart(seg, 1 + r.nextInt(3)) }
                g.apply(Action.Throw(dart, null, null), idx++)
                if (g.turnDone && !g.finished) g.apply(Action.Next, idx++)
                g.main(0); g.sub(1); g.target(); g.chips(); g.table(); g.info(); g.turnScore()
            }
            assertTrue("$type did not finish", g.finished || type == GameType.X01 || type == GameType.KILLER || type == GameType.ATC)
            for (i in names.indices) g.summary(i)
        }
    }
}
