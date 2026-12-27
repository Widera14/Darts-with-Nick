package de.oche.darts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Zoom / pan state of the camera view (screen pixels). */
@Stable
class ViewState {
    var zoom by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)

    fun clamp() {
        zoom = zoom.coerceIn(1f, 10f)
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        offset = Offset(offset.x.coerceIn(w - w * zoom, 0f), offset.y.coerceIn(h - h * zoom, 0f))
    }

    fun zoomBy(f: Float, center: Offset = Offset(size.width / 2f, size.height / 2f)) {
        val nz = (zoom * f).coerceIn(1f, 10f)
        val k = nz / zoom
        offset = center - (center - offset) * k
        zoom = nz
        clamp()
    }

    /** Zoom so that image point (px, py) given as fraction of the image is centred. */
    fun focus(fx: Double, fy: Double, z: Float) {
        zoom = z
        offset = Offset(size.width / 2f - (fx * size.width * z).toFloat(), size.height / 2f - (fy * size.height * z).toFloat())
        clamp()
    }

    fun reset() { zoom = 1f; offset = Offset.Zero }
}

@Composable
fun CameraView(
    vm: DartsViewModel,
    modifier: Modifier,
    calibrating: Boolean,
    view: ViewState = remember { ViewState() },
    selected: Int = -1,
    onSelect: (Int) -> Unit = {},
    fine: Boolean = false,
) {
    val bmp = vm.frame
    val fw = vm.frameW
    val fh = vm.frameH
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (bmp == null || fw == 0 || fh == 0) {
            Text("Kamera startet …", color = Muted)
            return@Box
        }
        val cal = vm.activeCalib()
        val fineNow by rememberUpdatedState(fine)
        val onSelectNow by rememberUpdatedState(onSelect)
        val toImg = remember(cal, fw, fh) {
            Homography.fromPoints(CAL_POINTS.take(cal.size).map { it.board }, cal.map { Pt(it.x * fw, it.y * fh) })
        }
        var dragging by remember { mutableIntStateOf(-1) }
        val paint = remember {
            android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                textSize = 34f
                isAntiAlias = true
                isFakeBoldText = true
                setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
            }
        }

        Canvas(
            Modifier
                .aspectRatio(fw.toFloat() / fh)
                .onSizeChanged { view.size = it; view.clamp() }
                .pointerInput(calibrating, fw, fh) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var drag = -1
                        if (calibrating && view.size.width > 0) {
                            val s = view.size.width.toFloat() / fw * view.zoom
                            val pts = vm.activeCalib()
                            var bd = Float.MAX_VALUE
                            pts.forEachIndexed { i, p ->
                                val sx = view.offset.x + (p.x * fw).toFloat() * s
                                val sy = view.offset.y + (p.y * fh).toFloat() * s
                                val d = (sx - down.position.x) * (sx - down.position.x) + (sy - down.position.y) * (sy - down.position.y)
                                if (d < bd) { bd = d; drag = i }
                            }
                            val grab = 48.dp.toPx()
                            if (bd > grab * grab) drag = -1
                            if (drag >= 0) onSelectNow(drag)
                        }
                        dragging = drag
                        do {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.count { it.pressed }
                            if (pressed >= 2) {
                                drag = -1
                                dragging = -1
                                val z = ev.calculateZoom()
                                val pan = ev.calculatePan()
                                val c = ev.calculateCentroid()
                                if (c != Offset.Unspecified) view.zoomBy(z, c)
                                view.offset = view.offset + pan
                                view.clamp()
                                ev.changes.forEach { it.consume() }
                            } else if (pressed == 1) {
                                val ch = ev.changes.first { it.pressed }
                                val d = ch.positionChange()
                                if (drag >= 0) {
                                    val s = view.size.width.toFloat() / fw * view.zoom
                                    val k = if (fineNow) 0.25f else 1f
                                    val p = vm.calib[drag]
                                    vm.moveCalib(drag, Pt(p.x + d.x * k / (s * fw), p.y + d.y * k / (s * fh)))
                                } else if (view.zoom > 1f) {
                                    view.offset = view.offset + d
                                    view.clamp()
                                }
                                ch.consume()
                            }
                        } while (ev.changes.any { it.pressed })
                        dragging = -1
                    }
                }
        ) {
            val base = size.width / fw
            val s = base * view.zoom
            clipRect {
                drawScene(bmp, fw, fh, view.offset.x, view.offset.y, s, toImg, vm, calibrating, selected, paint)
            }
            // Magnifier while dragging a calibration point.
            val di = dragging
            if (calibrating && di >= 0) {
                val p = vm.calib[di]
                val lz = 4f * s
                val box = minOf(size.width, size.height) * 0.42f
                val px = view.offset.x + (p.x * fw).toFloat() * s
                val left = if (px > size.width / 2) 8.dp.toPx() else size.width - box - 8.dp.toPx()
                val r = Rect(Offset(left, 8.dp.toPx()), Size(box, box))
                clipRect(r.left, r.top, r.right, r.bottom) {
                    drawRect(Color.Black, r.topLeft, r.size)
                    val ox = r.center.x - (p.x * fw).toFloat() * lz
                    val oy = r.center.y - (p.y * fh).toFloat() * lz
                    drawScene(bmp, fw, fh, ox, oy, lz, toImg, vm, true, di, paint, labels = false)
                    drawLine(Color.White, Offset(r.center.x - 14.dp.toPx(), r.center.y), Offset(r.center.x + 14.dp.toPx(), r.center.y), 1.dp.toPx())
                    drawLine(Color.White, Offset(r.center.x, r.center.y - 14.dp.toPx()), Offset(r.center.x, r.center.y + 14.dp.toPx()), 1.dp.toPx())
                }
                drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

private fun DrawScope.drawScene(
    bmp: ImageBitmap, fw: Int, fh: Int, ox: Float, oy: Float, s: Float,
    toImg: Homography?, vm: DartsViewModel, calibrating: Boolean, selected: Int,
    paint: android.graphics.Paint, labels: Boolean = true,
) {
    fun scr(x: Double, y: Double) = Offset(ox + x.toFloat() * s, oy + y.toFloat() * s)
    drawImage(bmp, dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()), dstSize = IntSize((fw * s).roundToInt(), (fh * s).roundToInt()))
    if (vm.showMask && !calibrating) vm.mask?.let {
        drawImage(it, dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()), dstSize = IntSize((fw * s).roundToInt(), (fh * s).roundToInt()))
    }
    val hm = toImg
    if (hm != null) {
        val ring = if (calibrating) Green else Green.copy(alpha = 0.55f)
        val sw = (if (calibrating) 1.5f else 1.2f) * density
        for (r in doubleArrayOf(Board.R_BULL, Board.R_OBULL, Board.R_TIN, Board.R_TOUT, Board.R_DIN, Board.R_DOUT)) {
            val path = Path()
            for (k in 0..120) {
                val a = Math.toRadians(k * 3.0)
                val p = hm.map(r * cos(a), r * sin(a))
                val o = scr(p.x, p.y)
                if (k == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            }
            drawPath(path, ring, style = Stroke(width = sw))
        }
        for (i in 0 until 20) {
            val a = Math.toRadians(9.0 + 18.0 * i)
            val p1 = hm.map(Board.R_OBULL * cos(a), Board.R_OBULL * sin(a))
            val p2 = hm.map(Board.R_DOUT * cos(a), Board.R_DOUT * sin(a))
            drawLine(ring, scr(p1.x, p1.y), scr(p2.x, p2.y), strokeWidth = sw)
        }
        if (calibrating && labels) {
            // segment numbers just outside the board, helps to check the orientation
            for (i in 0 until 20) {
                val deg = 90.0 - 18.0 * i
                val p = hm.map(190.0 * cos(Math.toRadians(deg)), 190.0 * sin(Math.toRadians(deg)))
                val o = scr(p.x, p.y)
                drawContext.canvas.nativeCanvas.drawText("${Board.ORDER[i]}", o.x - 12f, o.y + 12f, paint)
            }
        }
        if (!calibrating) {
            vm.game?.turnHits?.forEachIndexed { i, hit ->
                if (hit != null) {
                    val p = hm.map(hit.x, hit.y)
                    val c = scr(p.x, p.y)
                    drawCircle(Color.Yellow, radius = 6 * density, center = c)
                    drawCircle(Color.Black, radius = 6 * density, center = c, style = Stroke(2 * density))
                    drawContext.canvas.nativeCanvas.drawText("${i + 1}", c.x + 10 * density, c.y - 8 * density, paint)
                }
            }
        }
    }
    if (!calibrating) {
        vm.lastDetection?.let { (tip, tail) ->
            drawLine(Color.Cyan, scr(tail.x, tail.y), scr(tip.x, tip.y), strokeWidth = 2 * density)
            drawCircle(Red, radius = 5 * density, center = scr(tip.x, tip.y))
        }
    }
    if (calibrating) {
        vm.activeCalib().forEachIndexed { i, p ->
            val c = scr(p.x * fw, p.y * fh)
            val col = if (i == selected) Color.Yellow else if (i < CAL_BASIC) Red else Color(0xFF4DA3FF)
            drawCircle(col, radius = 14 * density, center = c, style = Stroke(2.5f * density))
            drawCircle(col, radius = 2 * density, center = c)
            if (labels) drawContext.canvas.nativeCanvas.drawText(CAL_POINTS[i].label, c.x + 17 * density, c.y - 12 * density, paint)
        }
    }
}

// ---------------------------------------------------------------- calibration screen

@Composable
fun CalibrateScreen(vm: DartsViewModel) {
    val view = remember { ViewState() }
    var selected by remember { mutableIntStateOf(0) }
    var fine by remember { mutableStateOf(false) }
    val fw = max(1, vm.frameW)
    val fh = max(1, vm.frameH)

    fun nudge(dx: Int, dy: Int) {
        if (selected !in vm.activeCalib().indices) return
        val p = vm.calib[selected]
        val step = 0.5 / (view.zoom.coerceAtLeast(1f)) // half a camera pixel, finer when zoomed
        vm.moveCalib(selected, Pt(p.x + dx * step / fw, p.y + dy * step / fh))
    }

    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CameraView(vm, Modifier.weight(1f).fillMaxHeight(), calibrating = true, view = view, selected = selected, onSelect = { selected = it }, fine = fine)
        Column(
            Modifier.width(280.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Kalibrieren", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(
                "Rote Punkte auf die Außenkante des Doppelrings, mittig bei 20, 6, 3 und 11 ziehen. " +
                    "Zwei Finger = zoomen und verschieben. Beim Ziehen zeigt eine Lupe die Stelle vergrößert.",
                fontSize = 13.sp, color = Muted,
            )
            SwitchRow("Zusatzpunkte (genauer bei seitlicher Kamera)", vm.calExtra) { vm.setExtraPoints(it) }
            if (vm.calExtra) {
                Text(
                    "Blau: Bull-Mitte und die Stellen, an denen die Drähte 18|4, 9|12, 7|16 und 15|2 die Außenkante des Doppelrings treffen.",
                    fontSize = 12.sp, color = Muted,
                )
                TextButton(onClick = { vm.predictExtraPoints() }) { Text("Blaue Punkte neu vorschlagen") }
            }
            Label("Punkt auswählen")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                vm.activeCalib().indices.chunked(5).let { chunks ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        chunks.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.forEach { i ->
                                    val lbl = CAL_POINTS[i].label
                                    if (i == selected) {
                                        Button(onClick = { selected = i }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.height(36.dp)) { Text(lbl, fontSize = 12.sp) }
                                    } else {
                                        OutlinedButton(onClick = { selected = i }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.height(36.dp)) { Text(lbl, fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PadButton("▲") { nudge(0, -1) }
                    Row {
                        PadButton("◀") { nudge(-1, 0) }
                        PadButton("▶") { nudge(1, 0) }
                    }
                    PadButton("▼") { nudge(0, 1) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = {
                        val p = vm.calib.getOrNull(selected) ?: return@OutlinedButton
                        view.focus(p.x, p.y, 4f)
                    }) { Text("Zum Punkt zoomen") }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = { view.zoomBy(1.5f) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text("+") }
                        OutlinedButton(onClick = { view.zoomBy(1 / 1.5f) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text("−") }
                        OutlinedButton(onClick = { view.reset() }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(44.dp)) { Text("1:1") }
                    }
                }
            }
            SwitchRow("Fein ziehen (Punkt bewegt sich langsamer)", fine) { fine = it }
            Button(onClick = { vm.saveCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Speichern") }
            OutlinedButton(onClick = { vm.resetCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Punkte zurücksetzen") }
            TextButton(onClick = { vm.goHome() }) { Text("Abbrechen") }
        }
    }
}

@Composable
private fun PadButton(t: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(44.dp)) { Text(t) }
}
