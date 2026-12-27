package de.oche.darts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val Red = Color(0xFFFF4D61)
internal val Green = Color(0xFF35C47F)
internal val Bg = Color(0xFF0D1210)
internal val Panel = Color(0xFF161D1A)
internal val Line = Color(0xFF28332E)
internal val Fg = Color(0xFFECF2EE)
internal val Muted = Color(0xFF8F9B95)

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
                Screen.SETUP -> SetupScreen(vm)
                Screen.CALIBRATE -> CalibrateScreen(vm)
                Screen.GAME -> GameScreen(vm)
                Screen.HISTORY -> HistoryScreen(vm)
                Screen.SETTINGS -> SettingsScreen(vm)
            }
        }
    }
}

// ---------------------------------------------------------------- small pieces

@Composable
internal fun Label(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun <T> Toggles(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            if (o == selected) {
                Button(onClick = { onSelect(o) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(label(o)) }
            } else {
                OutlinedButton(onClick = { onSelect(o) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(label(o)) }
            }
        }
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("← Zurück") }
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(vm: DartsViewModel) {
    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Oche Darts", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Label("Spiele")
            GameGrid(GameType.entries.filter { !it.training }) { vm.selectGame(it) }
            Label("Training")
            GameGrid(GameType.entries.filter { it.training }) { vm.selectGame(it) }
        }
        Column(
            Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Kamera")
                    Text(
                        if (vm.calibrated) "Kalibriert" + (if (vm.calExtra) " (mit Zusatzpunkten)." else ".") + " Neu kalibrieren, wenn das Handy bewegt wurde."
                        else "Noch nicht kalibriert. Ohne Kalibrierung kannst du nur von Hand zählen.",
                        fontSize = 14.sp,
                    )
                    Button(onClick = { vm.openCalibration() }, modifier = Modifier.fillMaxWidth()) { Text("Kalibrieren") }
                }
            }
            OutlinedButton(onClick = { vm.openSettings() }, modifier = Modifier.fillMaxWidth()) { Text("Erkennung & Ansager") }
            OutlinedButton(onClick = { vm.openHistory() }, modifier = Modifier.fillMaxWidth()) { Text("Verlauf & Statistik") }
        }
    }
}

@Composable
private fun GameGrid(types: List<GameType>, onClick: (GameType) -> Unit) {
    types.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { t ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    modifier = Modifier.weight(1f).clickable { onClick(t) },
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(t.title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(t.desc, fontSize = 12.sp, color = Muted, maxLines = 2)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------- game setup

private fun rules(t: GameType): String = when (t) {
    GameType.X01 -> "Von der Startzahl auf genau 0 spielen. Bei Double Out muss der letzte Dart ein Doppel sein, bei Master Out Doppel oder Triple."
    GameType.CRICKET -> "Jede Zahl von 15 bis 20 und Bull dreimal treffen, um sie zu schließen. Weitere Treffer zählen Punkte, solange ein Gegner sie noch offen hat. Bei Cut Throat bekommen die Gegner die Punkte – wenig ist gut. Maximal 20 Runden."
    GameType.SHANGHAI -> "In Runde 1 zählt nur die 1, in Runde 2 nur die 2 usw. Single, Double und Triple derselben Zahl in einer Aufnahme (Shanghai) gewinnt sofort."
    GameType.KILLER -> "Jeder bekommt eine Zahl. Triff das Doppel deiner Zahl, um Killer zu werden. Als Killer nimmst du Gegnern mit dem Doppel ihrer Zahl ein Leben. Triffst du als Killer dein eigenes Doppel, verlierst du ein Leben."
    GameType.HALVE_IT -> "Start mit 40 Punkten. Ziele: 15, 16, Doppel, 17, 18, Triple, 19, 20, Bull. Wer das Ziel in einer Aufnahme nicht trifft, dessen Punkte werden halbiert."
    GameType.COUNT_UP -> "Alle Punkte werden addiert. Wer nach der letzten Runde vorn liegt, gewinnt."
    GameType.ATC -> "Die Zahlen 1 bis 20 (und Bull) der Reihe nach treffen. Mit „Springen“ bringt ein Doppel zwei und ein Triple drei Felder weiter."
    GameType.BOBS27 -> "Start mit 27 Punkten. Pro Runde ein Doppel von D1 bis Bull. Jeder Treffer zählt den Doppelwert, keiner abgezogen. Unter 0 ist man raus."
    GameType.CHECKOUT121 -> "Die Zielzahl in höchstens drei Aufnahmen mit Doppel auschecken. Geschafft: Ziel +1. Nicht geschafft: Ziel −1."
    GameType.CHECKOUT_RANDOM -> "Pro Aufgabe ein zufälliges Finish, das in drei Darts mit Doppel gecheckt werden muss."
    GameType.DOUBLES -> "Pro Runde ein Doppel, drei Darts. Gezählt werden die Treffer."
    GameType.TRIPLES -> "Pro Runde ein Triple, drei Darts. Gezählt werden die Treffer."
    GameType.SCORING -> "Alle Aufnahmen auf eine Zahl. Nur Treffer auf dieser Zahl zählen."
}

@Composable
fun SetupScreen(vm: DartsViewModel) {
    val t = vm.gameType
    val s = vm.settings
    fun set(n: GameSettings) = vm.updateSettings(n)

    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TopBar(t.title) { vm.goHome() }
            Text(rules(t), fontSize = 14.sp, color = Muted)
            when (t) {
                GameType.X01 -> {
                    Label("Startpunkte")
                    Toggles(listOf(101, 301, 501, 701, 901), s.x01Start, { "$it" }) { set(s.copy(x01Start = it)) }
                    Label("Check-out")
                    Toggles(OutMode.entries.toList(), s.outMode, { it.label }) { set(s.copy(outMode = it)) }
                    SwitchRow("Double In", s.doubleIn) { set(s.copy(doubleIn = it)) }
                    Label("Legs (First to)")
                    Toggles(listOf(1, 2, 3, 4, 5, 7), s.legs, { "$it" }) { set(s.copy(legs = it)) }
                }
                GameType.CRICKET -> SwitchRow("Cut Throat", s.cutThroat) { set(s.copy(cutThroat = it)) }
                GameType.SHANGHAI -> {
                    Label("Runden")
                    Toggles(listOf(7, 10, 20), s.shanghaiRounds, { "1–$it" }) { set(s.copy(shanghaiRounds = it)) }
                }
                GameType.KILLER -> {
                    Label("Leben")
                    Toggles(listOf(1, 3, 5), s.killerLives, { "$it" }) { set(s.copy(killerLives = it)) }
                }
                GameType.COUNT_UP -> {
                    Label("Runden")
                    Toggles(listOf(5, 8, 10, 15, 20), s.countUpRounds, { "$it" }) { set(s.copy(countUpRounds = it)) }
                }
                GameType.ATC -> {
                    Label("Felder")
                    Toggles(AtcMode.entries.toList(), s.atcMode, { it.label.removePrefix("Nur ") }) { set(s.copy(atcMode = it)) }
                    SwitchRow("Bull am Ende", s.atcBull) { set(s.copy(atcBull = it)) }
                    if (s.atcMode == AtcMode.ANY) SwitchRow("Springen (Doppel = 2, Triple = 3 weiter)", s.atcJump) { set(s.copy(atcJump = it)) }
                }
                GameType.CHECKOUT121 -> {
                    Label("Start")
                    Toggles(listOf(61, 81, 101, 121), s.c121Start, { "$it" }) { set(s.copy(c121Start = it)) }
                    Label("Versuche")
                    Toggles(listOf(5, 10, 20), s.c121Attempts, { "$it" }) { set(s.copy(c121Attempts = it)) }
                }
                GameType.CHECKOUT_RANDOM -> {
                    Label("Bereich")
                    Toggles(GameSettings.CHECKOUT_RANGES.indices.toList(), s.checkoutRange, {
                        val (lo, hi) = GameSettings.CHECKOUT_RANGES[it]
                        if (lo == 2 && hi == 170) "Alle" else "$lo–$hi"
                    }) { set(s.copy(checkoutRange = it)) }
                    Label("Aufgaben")
                    Toggles(listOf(10, 20, 30, 50), s.checkoutAttempts, { "$it" }) { set(s.copy(checkoutAttempts = it)) }
                }
                GameType.DOUBLES, GameType.TRIPLES -> SwitchRow("Zufällige Reihenfolge", s.randomOrder) { set(s.copy(randomOrder = it)) }
                GameType.SCORING -> {
                    Label("Ziel")
                    Toggles(listOf(20, 19, 18, 17, 25), s.scoringTarget, { if (it == 25) "Bull" else "T$it" }) { set(s.copy(scoringTarget = it)) }
                    Label("Aufnahmen")
                    Toggles(listOf(10, 20, 30), s.scoringRounds, { "$it" }) { set(s.copy(scoringRounds = it)) }
                }
                GameType.HALVE_IT, GameType.BOBS27 -> {}
            }
        }
        Column(
            Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
            if (vm.names.size < 8) OutlinedButton(onClick = { vm.addPlayer() }) { Text("+ Spieler") }
            if (!vm.canStart()) Text("${t.title} braucht mindestens ${t.minPlayers} Spieler.", color = Red, fontSize = 13.sp)
            if (!vm.calibrated) Text("Kamera noch nicht kalibriert – du kannst trotzdem von Hand zählen.", color = Muted, fontSize = 13.sp)
            Button(onClick = { vm.startGame() }, enabled = vm.canStart(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Start", fontSize = 18.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsScreen(vm: DartsViewModel) {
    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TopBar("Erkennung & Ansager") { vm.saveDetectorSettings(); vm.goHome() }
        Text("Schwelle: ${vm.threshold.toInt()}  (kleiner = empfindlicher)", fontSize = 14.sp)
        Slider(
            value = vm.threshold, valueRange = 10f..60f,
            onValueChange = { vm.threshold = it; vm.applyDetectorSettings() },
            onValueChangeFinished = { vm.saveDetectorSettings() },
        )
        Text("Mindestgröße Dart: ${vm.minArea.toInt()} Pixel", fontSize = 14.sp)
        Slider(
            value = vm.minArea, valueRange = 10f..300f,
            onValueChange = { vm.minArea = it; vm.applyDetectorSettings() },
            onValueChangeFinished = { vm.saveDetectorSettings() },
        )
        Text("Spitzen-Ausgleich: ${vm.tipLength.toInt()} mm", fontSize = 14.sp)
        Text(
            "Die dünne Stahlspitze sieht die Kamera oft nicht. Liegen erkannte Treffer immer ein Stück zu weit " +
                "zur Kamera hin bzw. vom Board weg, diesen Wert erhöhen. Typisch 0–15 mm.",
            fontSize = 12.sp, color = Muted,
        )
        Slider(
            value = vm.tipLength, valueRange = 0f..30f,
            onValueChange = { vm.tipLength = it; vm.applyDetectorSettings() },
            onValueChangeFinished = { vm.saveDetectorSettings() },
        )
        SwitchRow("Ansager (Sprachausgabe)", vm.voice) { vm.voice = it; vm.saveDetectorSettings() }
        Text(
            "Tipp: Im Spiel zeigt eine türkise Linie, welchen Dart die Kamera gefunden hat. Der rote Punkt ist die erkannte Spitze. " +
                "Mit dem Schalter „Maske“ siehst du, was die Kamera als Veränderung wahrnimmt.",
            fontSize = 12.sp, color = Muted,
        )
    }
}

// ---------------------------------------------------------------- history

@Composable
fun HistoryScreen(vm: DartsViewModel) {
    var confirm by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { TopBar("Verlauf & Statistik") { vm.goHome() } }
            if (vm.history.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Verlauf löschen", color = Red) }
        }
        val h = vm.history
        if (h.isEmpty()) {
            Text("Noch keine beendeten Spiele.", color = Muted)
        } else {
            val perPlayer = h.flatMap { e -> e.players.map { it.name } }.groupingBy { it }.eachCount()
            val wins = h.flatMap { e -> e.players.filter { it.winner && e.players.size > 1 }.map { it.name } }.groupingBy { it }.eachCount()
            Text(
                perPlayer.entries.sortedByDescending { it.value }.joinToString("   ") { "${it.key}: ${it.value} Spiele, ${wins[it.key] ?: 0} Siege" },
                fontSize = 13.sp, color = Muted,
            )
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                h.forEach { e ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${e.title}  ·  ${fmt.format(Date(e.time))}", fontWeight = FontWeight.Bold)
                            e.players.forEach { p ->
                                Text((if (p.winner && e.players.size > 1) "🏆 " else "") + "${p.name}: ${p.main}", fontSize = 14.sp)
                                Text(p.summary, fontSize = 12.sp, color = Muted)
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Verlauf löschen?") },
            text = { Text("Alle gespeicherten Ergebnisse werden entfernt.") },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); confirm = false }) { Text("Löschen", color = Red) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } },
        )
    }
}
