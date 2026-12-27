package de.oche.darts

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun GameScreen(vm: DartsViewModel) {
    val g = vm.game ?: return
    var editIdx by remember { mutableStateOf<Int?>(null) } // -1 = manual entry
    val cur = g.current
    val view = remember { ViewState() }

    Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CameraView(vm, Modifier.weight(1f).fillMaxWidth(), calibrating = false, view = view)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(vm.detStatus, Modifier.weight(1f), color = Muted, maxLines = 1, fontSize = 14.sp)
                Text("Auto", fontSize = 14.sp)
                Switch(checked = vm.autoDetect, onCheckedChange = { vm.autoDetect = it })
                Text("Maske", fontSize = 14.sp)
                Switch(checked = vm.showMask, onCheckedChange = { vm.setMaskVisible(it) })
            }
        }
        Column(
            Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(g.title, color = Muted, fontSize = 12.sp, maxLines = 1)
                    Text(g.names[cur], fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                TextButton(onClick = { vm.goHome() }) { Text("Beenden") }
            }
            Text(g.main(cur), fontSize = if (g.main(cur).length > 5) 40.sp else 68.sp, fontWeight = FontWeight.Bold, lineHeight = 70.sp)
            g.target()?.let { Text(it, color = Green, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
            g.chips()?.let { co ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Weg", color = Muted, fontSize = 13.sp)
                    co.forEach {
                        Box(Modifier.background(Green, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                            Text(it, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
            Text(g.info() + " · " + g.sub(cur), color = Muted, fontSize = 13.sp, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until 3) {
                    val d = g.turn.getOrNull(i)
                    OutlinedButton(
                        onClick = { if (d != null) editIdx = g.turnActionIdx[i] },
                        enabled = d != null,
                        modifier = Modifier.weight(1f).height(50.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) { Text(d?.label ?: "–", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                }
                Text(g.turnScore(), Modifier.width(64.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
            val st = g.status()
            when {
                st != null -> Text(st, color = Red, fontWeight = FontWeight.Bold)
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
            Spacer(Modifier.height(2.dp))
            val table = g.table()
            if (table != null) TableView(table, cur + 1) else PlayerList(g)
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
    if (g.finished) ResultDialog(vm, g)
}

@Composable
private fun PlayerList(g: DartGame) {
    g.names.forEachIndexed { i, name ->
        Row(
            Modifier.fillMaxWidth()
                .background(if (i == g.current) Line else Color.Transparent, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, maxLines = 1)
                val sub = g.sub(i)
                if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 11.sp, maxLines = 1)
            }
            Text(g.main(i), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun TableView(t: GameTable, highlightCol: Int) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(6.dp)) {
        val all = listOf(t.header) + t.rows
        all.forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                row.forEachIndexed { c, cell ->
                    val hl = c == highlightCol
                    Text(
                        cell,
                        Modifier.weight(if (c == 0) 1.1f else 1f)
                            .background(if (hl) Line else Color.Transparent)
                            .padding(vertical = 2.dp),
                        textAlign = if (c == 0) TextAlign.Start else TextAlign.Center,
                        fontWeight = if (r == 0 || c == 0 || r == all.size - 1) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (r == 0) 12.sp else 16.sp,
                        maxLines = 1,
                        color = if (r == 0) Muted else Fg,
                    )
                }
            }
        }
    }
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
private fun ResultDialog(vm: DartsViewModel, g: DartGame) {
    val w = g.winner
    val title = when {
        g.n == 1 -> "Training beendet"
        w != null -> "${g.names[w]} gewinnt!"
        else -> "Spiel beendet"
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g.title, color = Muted, fontSize = 13.sp)
                g.names.forEachIndexed { i, name ->
                    Column {
                        Text((if (i == w && g.n > 1) "🏆 " else "") + name + ": " + g.main(i), fontWeight = FontWeight.Bold)
                        Text(g.summary(i), fontSize = 13.sp, color = Muted)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { vm.rematch() }) { Text(if (g.n == 1) "Nochmal" else "Revanche") } },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.undo() }) { Text("Rückgängig") }
                TextButton(onClick = { vm.goHome() }) { Text("Menü") }
            }
        },
    )
}
