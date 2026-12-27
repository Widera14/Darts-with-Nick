package de.oche.darts

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import java.util.Locale

enum class Screen { HOME, CALIBRATE, GAME }

class DartsViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("oche", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    var screen by mutableStateOf(Screen.HOME)
        private set

    // camera frame for display
    var frame by mutableStateOf<ImageBitmap?>(null)
        private set
    var frameW by mutableIntStateOf(0)
        private set
    var frameH by mutableIntStateOf(0)
        private set
    var mask by mutableStateOf<ImageBitmap?>(null)
        private set

    // calibration (normalised image coordinates of the 20 / 6 / 3 / 11 points)
    var calib by mutableStateOf(loadCalib())
        private set
    var calibrated by mutableStateOf(prefs.getBoolean("calibrated", false))
        private set

    // setup
    var names by mutableStateOf(prefs.getString("names", "Spieler 1|Spieler 2")!!.split("|"))
        private set
    var startScore by mutableIntStateOf(prefs.getInt("start", 501))
    var doubleOut by mutableStateOf(prefs.getBoolean("dout", true))
    var legs by mutableIntStateOf(prefs.getInt("legs", 1))
    var threshold by mutableFloatStateOf(prefs.getFloat("thr", 28f))
    var minArea by mutableFloatStateOf(prefs.getFloat("area", 30f))
    var voice by mutableStateOf(prefs.getBoolean("voice", true))

    // game
    var autoDetect by mutableStateOf(true)
    var showMask by mutableStateOf(false)
        private set
    var detStatus by mutableStateOf("Kamera startet …")
        private set
    var game by mutableStateOf<X01?>(null)
        private set
    private val actions = mutableListOf<Action>()

    /** Set by the activity: locks auto exposure / white balance so lighting does not drift during a game. */
    var lockExposure: ((Boolean) -> Unit)? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    val detector = DartDetector { ev -> main.post { onDetector(ev) } }
    val analyzer = FrameAnalyzer { f -> onFrame(f) }

    init {
        applyDetectorSettings()
        detector.calibration = if (calibrated) calib else null
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.setLanguage(Locale.GERMAN)
                ttsReady = true
            }
        }
    }

    // ---------- camera ----------
    private fun onFrame(f: Frame) {
        detector.process(f.gray, f.w, f.h)
        val a = f.argb ?: return
        val bmp = Bitmap.createBitmap(a, f.w, f.h, Bitmap.Config.ARGB_8888).asImageBitmap()
        main.post {
            frame = bmp
            frameW = f.w
            frameH = f.h
        }
    }

    private fun onDetector(ev: DetectorEvent) {
        when (ev) {
            is DetectorEvent.Status -> detStatus = ev.text
            is DetectorEvent.Mask -> mask = Bitmap.createBitmap(ev.argb, ev.w, ev.h, Bitmap.Config.ARGB_8888).asImageBitmap()
            is DetectorEvent.Hit -> {
                val g = game ?: return
                if (screen != Screen.GAME || !autoDetect || g.winner != null) return
                // Any change after a finished turn means the darts are being pulled.
                if (g.turnDone) { next(auto = true); return }
                perform(Action.Throw(ev.dart, ev.boardX, ev.boardY))
            }
            DetectorEvent.Takeout -> {
                val g = game ?: return
                if (screen == Screen.GAME && autoDetect && g.turnDone && g.winner == null) next(auto = true)
            }
        }
    }

    // ---------- game ----------
    fun startGame() {
        val cfg = GameConfig(
            names.mapIndexed { i, n -> n.trim().ifEmpty { "Spieler ${i + 1}" } },
            startScore, doubleOut, legs,
        )
        actions.clear()
        game = X01(cfg)
        screen = Screen.GAME
        detector.enabled = true
        detector.requestReference(500)
        lockExposure?.invoke(true)
        say("$startScore. ${cfg.names[0]}, Game on!")
    }

    fun rematch() {
        if (names.size > 1) names = names.drop(1) + names.first()
        saveSettings()
        startGame()
    }

    private fun perform(a: Action) {
        actions.add(a)
        rebuild(announce = true)
    }

    private fun rebuild(announce: Boolean) {
        val cfg = game?.cfg ?: return
        val g = X01(cfg)
        actions.forEachIndexed { i, a -> g.apply(a, i) }
        game = g
        if (announce) g.announcement?.let { say(it) }
    }

    fun next(auto: Boolean = false) {
        val g = game ?: return
        if (g.winner != null) return
        perform(Action.Next)
        detector.requestReference(if (auto) 1500 else 700)
    }

    fun undo() {
        if (actions.isEmpty()) return
        actions.removeAt(actions.size - 1)
        rebuild(announce = false)
    }

    fun addManual(d: Dart) = perform(Action.Throw(d, null, null))

    fun correct(idx: Int, d: Dart) {
        val a = actions.getOrNull(idx) as? Action.Throw ?: return
        actions[idx] = a.copy(dart = d)
        rebuild(announce = false)
    }

    fun removeThrow(idx: Int) {
        if (idx !in actions.indices) return
        actions.removeAt(idx)
        rebuild(announce = false)
    }

    fun goHome() {
        if (screen == Screen.CALIBRATE) calib = loadCalib()
        detector.enabled = false
        lockExposure?.invoke(false)
        game = null
        actions.clear()
        screen = Screen.HOME
    }

    // ---------- calibration ----------
    fun openCalibration() {
        detector.enabled = false
        lockExposure?.invoke(false)
        screen = Screen.CALIBRATE
    }

    fun moveCalib(i: Int, p: Pt) {
        calib = calib.toMutableList().also { it[i] = p }
    }

    fun resetCalibration() {
        calib = DEFAULT_CALIB
    }

    fun saveCalibration() {
        val e = prefs.edit()
        calib.forEachIndexed { i, p -> e.putFloat("c${i}x", p.x.toFloat()).putFloat("c${i}y", p.y.toFloat()) }
        e.putBoolean("calibrated", true).apply()
        calibrated = true
        detector.calibration = calib
        screen = Screen.HOME
    }

    private fun loadCalib(): List<Pt> {
        if (!prefs.contains("c0x")) return DEFAULT_CALIB
        return (0 until 4).map { i ->
            Pt(prefs.getFloat("c${i}x", 0.5f).toDouble(), prefs.getFloat("c${i}y", 0.5f).toDouble())
        }
    }

    // ---------- settings ----------
    fun setName(i: Int, v: String) {
        names = names.toMutableList().also { it[i] = v.replace("|", "") }
        saveSettings()
    }

    fun addPlayer() {
        if (names.size < 4) names = names + "Spieler ${names.size + 1}"
        saveSettings()
    }

    fun removePlayer(i: Int) {
        if (names.size > 1) names = names.toMutableList().also { it.removeAt(i) }
        saveSettings()
    }

    fun setMaskVisible(v: Boolean) {
        showMask = v
        detector.wantMask = v
        if (!v) mask = null
    }

    fun applyDetectorSettings() {
        detector.threshold = threshold.toInt()
        detector.minArea = minArea.toInt()
    }

    fun saveSettings() {
        prefs.edit()
            .putString("names", names.joinToString("|"))
            .putInt("start", startScore)
            .putBoolean("dout", doubleOut)
            .putInt("legs", legs)
            .putFloat("thr", threshold)
            .putFloat("area", minArea)
            .putBoolean("voice", voice)
            .apply()
    }

    private fun say(t: String) {
        if (voice && ttsReady) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "oche")
    }

    override fun onCleared() {
        tts?.shutdown()
        super.onCleared()
    }

    companion object {
        val DEFAULT_CALIB = listOf(Pt(0.5, 0.15), Pt(0.70, 0.5), Pt(0.5, 0.85), Pt(0.30, 0.5))
    }
}
