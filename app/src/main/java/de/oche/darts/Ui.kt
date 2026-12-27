package de.oche.darts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.sin

private val Red = Color(0xFFFF4D61)
private val Green = Color(0xFF35C47F)
private val Bg = Color(0xFF0D1210)
private val Panel = Color(0xFF161D1A)
private val Line = Color(0xFF28332E)
private val Fg = Color(0xFFECF2EE)
private val Muted = Color(0xFF8F9B95)

@Composable
fun OcheTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Red, onPrimary = Color.White, secondary = Green,
            background = Bg, surface = Panel, onBackground = Fg, onSurface = Fg,
        ),
        content = content,
    )
}

@Composable
fun App(vm: DartsViewModel, onCameraPermission: () -> Unit) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(granted) {
        if (granted) onCameraPermission() else launcher.launch(Manifest.permission.CAMERA)
    }
    BackHandler(enabled = vm.screen != Screen.HOME) { vm.goHome() }

    Surface(Modifier.fillMaxSize(), color = Bg) {
        if (!granted) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Oche braucht die Kamera, um Darts zu erkennen.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Kamera erlauben") }
                }
            }
        } else {
            when (vm.screen) {
                Screen.HOME -> HomeScreen(vm)
                Screen.CALIBRATE -> CalibrateScreen(vm)
                Screen.GAME -> GameScreen(vm)
            }
        }
    }
}

// ---------------------------------------------------------------- small pieces

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun <T> Toggles(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            if (o == selected) {
                Button(onClick = { onSelect(o) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(label(o)) }
            } else {
                OutlinedButton(onClick = { onSelect(o) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(label(o)) }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun f1(v: Double) = "%.1f".format(v)

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(vm: DartsViewModel) {
    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Oche Darts", fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("X01 mit Kamera-Erkennung", color = Muted)
            Label("Spieler")
            vm.names.forEachIndexed { i, n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = n, onValueChange = { vm.setName(i, it) }, singleLine = true,
                        label = { Text("Spieler ${i + 1}") }, modifier = Modifier.weight(1f),
                    )
                    if (vm.names.size > 1) TextButton(onClick = { vm.removePlayer(i) }) { Text("✕") }
                }
            }
            if (vm.names.size < 4) OutlinedButton(onClick = { vm.addPlayer() }) { Text("+ Spieler") }
            Label("Startpunkte")
            Toggles(listOf(301, 501, 701), vm.startScore, { "$it" }) { vm.startScore = it; vm.saveSettings() }
            Label("Legs (First to)")
            Toggles(listOf(1, 2, 3, 5), vm.legs, { "$it" }) { vm.legs = it; vm.saveSettings() }
            SwitchRow("Double Out", vm.doubleOut) { vm.doubleOut = it; vm.saveSettings() }
        }
        Column(
            Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Kamera")
                    Text(
                        if (vm.calibrated) "Kalibriert. Neu kalibrieren, wenn das Handy bewegt wurde."
                        else "Noch nicht kalibriert. Ohne Kalibrierung kannst du nur von Hand zählen.",
                        fontSize = 14.sp,
                    )
                    Button(onClick = { vm.openCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Kalibrieren") }
                }
            }
            Label("Erkennung")
            Text("Schwelle: ${vm.threshold.toInt()}  (kleiner = empfindlicher)", fontSize = 14.sp)
            Slider(
                value = vm.threshold, valueRange = 12f..60f,
                onValueChange = { vm.threshold = it; vm.applyDetectorSettings() },
                onValueChangeFinished = { vm.saveSettings() },
            )
            Text("Mindestgröße Dart: ${vm.minArea.toInt()} Pixel", fontSize = 14.sp)
            Slider(
                value = vm.minArea, valueRange = 10f..200f,
                onValueChange = { vm.minArea = it; vm.applyDetectorSettings() },
                onValueChangeFinished = { vm.saveSettings() },
            )
            SwitchRow("Ansager", vm.voice) { vm.voice = it; vm.saveSettings() }
            Button(onClick = { vm.startGame() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Spiel starten", fontSize = 18.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- camera view with overlay

@Composable
fun CameraView(vm: DartsViewModel, modifier: Modifier, calibrating: Boolean) {
    val bmp = vm.frame
    val fw = vm.frameW
    val fh = vm.frameH
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (bmp == null || fw == 0 || fh == 0) {
            Text("Kamera startet …", color = Muted)
        } else {
            val cal = vm.calib
            val toImg = remember(cal, fw, fh) { Homography.fromPoints(CAL_BOARD, cal.map { Pt(it.x * fw, it.y * fh) }) }
            var boxSize by remember { mutableStateOf(IntSize.Zero) }
            var drag by remember { mutableIntStateOf(-1) }
            val paint = remember {
                android.graphics.Paint().apply {
                    color = android.graphics.Color.WHITE
                    textSize = 36f
                    isAntiAlias = true
                    isFakeBoldText = true
                    setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
                }
            }
            val gesture = if (calibrating) {
                Modifier.pointerInput(fw, fh) {
                    detectDragGestures(
                        onDragStart = { o ->
                            val sc = boxSize.width.toFloat() / fw
                            var bi = -1
                            var bd = Float.MAX_VALUE
                            vm.calib.forEachIndexed { i, p ->
                                val dx = (p.x * fw * sc).toFloat() - o.x
                                val dy = (p.y * fh * sc).toFloat() - o.y
                                val d = dx * dx + dy * dy
                                if (d < bd) { bd = d; bi = i }
                            }
                            drag = if (bd < 120f * 120f) bi else -1
                        },
                        onDragEnd = { drag = -1 },
                        onDragCancel = { drag = -1 },
                        onDrag = { change, amount ->
                            if (drag >= 0 && boxSize.width > 0) {
                                change.consume()
                                val p = vm.calib[drag]
                                vm.moveCalib(
                                    drag,
                                    Pt(
                                        (p.x + amount.x / boxSize.width).coerceIn(0.0, 1.0),
                                        (p.y + amount.y / boxSize.height).coerceIn(0.0, 1.0),
                                    ),
                                )
                            }
                        },
                    )
                }
            } else Modifier

            Canvas(
                Modifier.aspectRatio(fw.toFloat() / fh)
                    .onSizeChanged { boxSize = it }
                    .then(gesture)
            ) {
                val dst = IntSize(size.width.toInt(), size.height.toInt())
                drawImage(bmp, dstSize = dst)
                if (vm.showMask && !calibrating) vm.mask?.let { drawImage(it, dstSize = dst) }
                val sc = size.width / fw
                val hm = toImg
                if (hm != null) {
                    val ring = if (calibrating) Green else Green.copy(alpha = 0.55f)
                    val stroke = Stroke(width = 1.5.dp.toPx())
                    for (r in doubleArrayOf(Board.R_BULL, Board.R_OBULL, Board.R_TIN, Board.R_TOUT, Board.R_DIN, Board.R_DOUT)) {
                        val path = Path()
                        for (k in 0..72) {
                            val a = Math.toRadians(k * 5.0)
                            val p = hm.map(r * cos(a), r * sin(a))
                            val x = (p.x * sc).toFloat()
                            val y = (p.y * sc).toFloat()
                            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, ring, style = stroke)
                    }
                    for (i in 0 until 20) {
                        val a = Math.toRadians(9.0 + 18.0 * i)
                        val p1 = hm.map(Board.R_OBULL * cos(a), Board.R_OBULL * sin(a))
                        val p2 = hm.map(Board.R_DOUT * cos(a), Board.R_DOUT * sin(a))
                        drawLine(
                            ring,
                            Offset((p1.x * sc).toFloat(), (p1.y * sc).toFloat()),
                            Offset((p2.x * sc).toFloat(), (p2.y * sc).toFloat()),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                    if (!calibrating) {
                        vm.game?.turnHits?.forEachIndexed { i, hit ->
                            if (hit != null) {
                                val p = hm.map(hit.x, hit.y)
                                val c = Offset((p.x * sc).toFloat(), (p.y * sc).toFloat())
                                drawCircle(Color.Yellow, radius = 6.dp.toPx(), center = c)
                                drawCircle(Color.Black, radius = 6.dp.toPx(), center = c, style = Stroke(2.dp.toPx()))
                                drawContext.canvas.nativeCanvas.drawText("${i + 1}", c.x + 10.dp.toPx(), c.y - 8.dp.toPx(), paint)
                            }
                        }
                    }
                }
                if (calibrating) {
                    vm.calib.forEachIndexed { i, p ->
                        val c = Offset((p.x * fw * sc).toFloat(), (p.y * fh * sc).toFloat())
                        drawCircle(Red, radius = 16.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
                        drawCircle(Red, radius = 3.dp.toPx(), center = c)
                        drawContext.canvas.nativeCanvas.drawText(CAL_LABELS[i], c.x + 20.dp.toPx(), c.y - 14.dp.toPx(), paint)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- calibration

@Composable
fun CalibrateScreen(vm: DartsViewModel) {
    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CameraView(vm, Modifier.weight(1f).fillMaxHeight(), calibrating = true)
        Column(
            Modifier.width(260.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Kalibrieren", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(
                "1. Handy fest aufstellen, z. B. auf einem Stativ. Die ganze Scheibe muss im Bild sein.\n\n" +
                    "2. Ziehe die vier roten Punkte auf die Außenkante des Doppelrings, jeweils mittig bei 20, 6, 3 und 11.\n\n" +
                    "3. Das grüne Netz muss genau auf den Drähten der Scheibe liegen.",
                fontSize = 14.sp,
            )
            Button(onClick = { vm.saveCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Speichern") }
            OutlinedButton(onClick = { vm.resetCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Punkte zurücksetzen") }
            TextButton(onClick = { vm.goHome() }) { Text("Abbrechen") }
        }
    }
}

// ---------------------------------------------------------------- game

@Composable
fun GameScreen(vm: DartsViewModel) {
    val g = vm.game ?: return
    var editIdx by remember { mutableStateOf<Int?>(null) } // -1 = manual entry
    val p = g.cur()

    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CameraView(vm, Modifier.weight(1f).fillMaxWidth(), calibrating = false)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(vm.detStatus, Modifier.weight(1f), color = Muted, maxLines = 1, fontSize = 14.sp)
                Text("Auto", fontSize = 14.sp)
                Switch(checked = vm.autoDetect, onCheckedChange = { vm.autoDetect = it })
                Text("Maske", fontSize = 14.sp)
                Switch(checked = vm.showMask, onCheckedChange = { vm.setMaskVisible(it) })
            }
        }
        Column(
            Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                TextButton(onClick = { vm.goHome() }) { Text("Beenden") }
            }
            Text("${p.remaining}", fontSize = 76.sp, fontWeight = FontWeight.Bold, lineHeight = 76.sp)
            val left = 3 - g.turn.size
            val co = if (g.cfg.doubleOut && !g.turnDone) Board.checkout(p.remaining, left) else null
            if (co != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Checkout", color = Muted, fontSize = 13.sp)
                    co.forEach {
                        Box(Modifier.background(Green, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                            Text(it, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
            Text(
                "Ø ${f1(p.average)} · Leg ${g.leg}" + if (g.cfg.legs > 1) " · First to ${g.cfg.legs}" else "",
                color = Muted, fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until 3) {
                    val d = g.turn.getOrNull(i)
                    OutlinedButton(
                        onClick = { if (d != null) editIdx = g.turnActionIdx[i] },
                        enabled = d != null,
                        modifier = Modifier.weight(1f).height(52.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) { Text(d?.label ?: "–", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                }
                Text("${g.turnScore()}", Modifier.width(56.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            when {
                g.bust -> Text("Überworfen", color = Red, fontWeight = FontWeight.Bold)
                g.turnDone -> Text("Darts ziehen – es geht automatisch weiter.", color = Muted, fontSize = 13.sp)
                else -> Text("Tippe einen Dart an, um ihn zu korrigieren.", color = Muted, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { vm.next() }, modifier = Modifier.weight(1f)) { Text("Weiter") }
                OutlinedButton(onClick = { vm.undo() }, modifier = Modifier.weight(1f)) { Text("Rückgängig") }
            }
            OutlinedButton(onClick = { editIdx = -1 }, enabled = !g.turnDone, modifier = Modifier.fillMaxWidth()) {
                Text("Dart von Hand eingeben")
            }
            Spacer(Modifier.height(4.dp))
            g.players.forEachIndexed { i, q ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (i == g.current) Line else Color.Transparent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(q.name, Modifier.weight(1f), maxLines = 1)
                    Text("Ø ${f1(q.average)}", color = Muted, fontSize = 13.sp)
                    if (g.cfg.legs > 1) Text("  L ${q.legs}", color = Muted, fontSize = 13.sp)
                    Text("${q.remaining}", Modifier.width(60.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    editIdx?.let { idx ->
        DartPicker(
            editing = idx >= 0,
            onPick = { d -> if (idx >= 0) vm.correct(idx, d) else vm.addManual(d); editIdx = null },
            onDelete = { vm.removeThrow(idx); editIdx = null },
            onDismiss = { editIdx = null },
        )
    }
    g.winner?.let { w -> WinnerDialog(vm, g, w) }
}

@Composable
private fun DartPicker(editing: Boolean, onPick: (Dart) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var mult by remember { mutableIntStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "Dart korrigieren" else "Dart eingeben") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Toggles(listOf(1, 2, 3), mult, { when (it) { 1 -> "Single"; 2 -> "Double"; else -> "Triple" } }) { mult = it }
                for (row in 0 until 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (c in 1..10) {
                            val n = row * 10 + c
                            OutlinedButton(
                                onClick = { onPick(Dart(n, mult)) },
                                modifier = Modifier.weight(1f).height(44.dp),
                                contentPadding = PaddingValues(0.dp),
                            ) { Text("$n") }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { onPick(Dart(25, 1)) }, modifier = Modifier.weight(1f)) { Text("25") }
                    OutlinedButton(onClick = { onPick(Dart(25, 2)) }, modifier = Modifier.weight(1f)) { Text("Bull") }
                    OutlinedButton(onClick = { onPick(Dart.MISS) }, modifier = Modifier.weight(1f)) { Text("Miss") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        dismissButton = { if (editing) TextButton(onClick = onDelete) { Text("Löschen", color = Red) } },
    )
}

@Composable
private fun WinnerDialog(vm: DartsViewModel, g: X01, w: Int) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("${g.players[w].name} gewinnt!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                g.players.forEach { p ->
                    Text(
                        "${p.name}: Ø ${f1(p.average)} · Legs ${p.legs} · Höchste ${p.high} · 180er ${p.n180} · " +
                            "Finish ${p.highFinish} · Checkout ${p.coHits}/${p.coAtt}",
                        fontSize = 14.sp,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { vm.rematch() }) { Text("Revanche") } },
        dismissButton = { TextButton(onClick = { vm.goHome() }) { Text("Menü") } },
    )
}
