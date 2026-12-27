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

enum class Screen { HOME, SETUP, CALIBRATE, GAME, HISTORY, SETTINGS }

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

    // calibration: normalised image coordinates of all CAL_POINTS
    var calib by mutableStateOf(loadCalib())
        private set
    var calExtra by mutableStateOf(prefs.getBoolean("calExtra", false))
        private set
    var calibrated by mutableStateOf(prefs.getBoolean("calibrated", false))
        private set

    // players and game setup
    var names by mutableStateOf(prefs.getString("names", "Spieler 1|Spieler 2")!!.split("|"))
        private set
    var gameType by mutableStateOf(runCatching { GameType.valueOf(prefs.getString("type", "X01")!!) }.getOrDefault(GameType.X01))
        private set
    var settings by mutableStateOf(GameSettings.fromJson(prefs.getString("settings", null)))
        private set

    // detection settings
    var threshold by mutableFloatStateOf(prefs.getFloat("thr", 28f))
    var minArea by mutableFloatStateOf(prefs.getFloat("area", 30f))
    var tipLength by mutableFloatStateOf(prefs.getFloat("tip", 5f))
    var voice by mutableStateOf(prefs.getBoolean("voice", true))

    // game
    var autoDetect by mutableStateOf(true)
    var showMask by mutableStateOf(false)
        private set
    var detStatus by mutableStateOf("Kamera startet …")
        private set
    var game by mutableStateOf<DartGame?>(null)
        private set
    /** Last detected dart in image pixels (tip, tail) – drawn as a line so you can see what the camera found. */
    var lastDetection by mutableStateOf<Pair<Pt, Pt>?>(null)
        private set
    private val actions = mutableListOf<Action>()
    private var seed = 0L

    var history by mutableStateOf(History.parse(prefs.getString("history", null)))
        private set

    /** Set by the activity: locks auto exposure / white balance so lighting does not drift during a game. */
    var lockExposure: ((Boolean) -> Unit)? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    val detector = DartDetector { ev -> main.post { onDetector(ev) } }
    val analyzer = FrameAnalyzer { f -> onFrame(f) }

    init {
        applyDetectorSettings()
        detector.calibration = if (calibrated) activeCalib() else null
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
                if (screen != Screen.GAME || !autoDetect || g.finished) return
                // Any change after a finished turn means the darts are being pulled.
                if (g.turnDone) { next(auto = true); return }
                lastDetection = ev.tip to ev.tail
                perform(Action.Throw(ev.dart, ev.board.x, ev.board.y))
            }
            DetectorEvent.Takeout -> {
                val g = game ?: return
                if (screen == Screen.GAME && autoDetect && g.turnDone && !g.finished) next(auto = true)
            }
        }
    }

    // ---------- navigation ----------
    fun selectGame(t: GameType) {
        gameType = t
        prefs.edit().putString("type", t.name).apply()
        screen = Screen.SETUP
    }

    fun openHistory() { screen = Screen.HISTORY }
    fun openSettings() { screen = Screen.SETTINGS }

    fun goHome() {
        if (screen == Screen.CALIBRATE) {
            calib = loadCalib()
            calExtra = prefs.getBoolean("calExtra", false)
        }
        saveFinishedGame()
        detector.enabled = false
        lockExposure?.invoke(false)
        game = null
        actions.clear()
        lastDetection = null
        screen = Screen.HOME
    }

    // ---------- game ----------
    fun canStart() = names.size >= gameType.minPlayers

    fun startGame() {
        if (!canStart()) return
        val ns = names.mapIndexed { i, n -> n.trim().ifEmpty { "Spieler ${i + 1}" } }
        seed = System.currentTimeMillis()
        actions.clear()
        lastDetection = null
        val g = createGame(gameType, ns, settings, seed)
        game = g
        screen = Screen.GAME
        detector.enabled = true
        detector.requestReference(500)
        lockExposure?.invoke(true)
        val t = g.target()
        say("${g.title}. ${ns[0]}" + (if (t != null) ". $t" else "") + ". Game on!")
    }

    fun rematch() {
        saveFinishedGame()
        if (names.size > 1) names = names.drop(1) + names.first()
        saveNames()
        startGame()
    }

    private fun saveFinishedGame() {
        val g = game ?: return
        if (!g.finished) return
        history = listOf(History.fromGame(g)) + history
        prefs.edit().putString("history", History.serialise(history)).apply()
        game = null
    }

    private fun perform(a: Action) {
        actions.add(a)
        rebuild(announce = true)
    }

    private fun rebuild(announce: Boolean) {
        val old = game ?: return
        val g = createGame(gameType, old.names, settings, seed)
        actions.forEachIndexed { i, a -> g.apply(a, i) }
        game = g
        if (announce) g.announcement?.let { say(it) }
    }

    fun next(auto: Boolean = false) {
        val g = game ?: return
        if (g.finished) return
        lastDetection = null
        perform(Action.Next)
        detector.requestReference(if (auto) 1500 else 700)
    }

    fun undo() {
        if (actions.isEmpty()) return
        actions.removeAt(actions.size - 1)
        lastDetection = null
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

    fun clearHistory() {
        history = emptyList()
        prefs.edit().remove("history").apply()
    }

    // ---------- calibration ----------
    fun activeCalib(): List<Pt> = if (calExtra) calib else calib.take(CAL_BASIC)

    fun openCalibration() {
        detector.enabled = false
        lockExposure?.invoke(false)
        screen = Screen.CALIBRATE
    }

    fun moveCalib(i: Int, p: Pt) {
        calib = calib.toMutableList().also { it[i] = Pt(p.x.coerceIn(0.0, 1.0), p.y.coerceIn(0.0, 1.0)) }
    }

    fun setExtraPoints(on: Boolean) {
        if (on && !prefs.getBoolean("extraSet", false)) predictExtraPoints()
        calExtra = on
    }

    /** Places the extra points where the four main points say they should be. */
    fun predictExtraPoints() {
        val hm = Homography.fromPoints(CAL_POINTS.take(CAL_BASIC).map { it.board }, calib.take(CAL_BASIC)) ?: return
        calib = calib.mapIndexed { i, p ->
            if (i < CAL_BASIC) p else hm.map(CAL_POINTS[i].board.x, CAL_POINTS[i].board.y).let { Pt(it.x.coerceIn(0.0, 1.0), it.y.coerceIn(0.0, 1.0)) }
        }
    }

    fun resetCalibration() {
        calib = DEFAULT_CALIB + List(CAL_POINTS.size - CAL_BASIC) { Pt(0.5, 0.5) }
        predictExtraPoints()
    }

    fun saveCalibration() {
        val e = prefs.edit()
        calib.forEachIndexed { i, p -> e.putFloat("c${i}x", p.x.toFloat()).putFloat("c${i}y", p.y.toFloat()) }
        e.putBoolean("calibrated", true).putBoolean("calExtra", calExtra)
        if (calExtra) e.putBoolean("extraSet", true)
        e.apply()
        calibrated = true
        detector.calibration = activeCalib()
        screen = Screen.HOME
    }

    private fun loadCalib(): List<Pt> {
        if (!prefs.contains("c0x")) {
            val hm = Homography.fromPoints(CAL_POINTS.take(CAL_BASIC).map { it.board }, DEFAULT_CALIB)
            return CAL_POINTS.indices.map { i ->
                if (i < CAL_BASIC) DEFAULT_CALIB[i]
                else hm?.map(CAL_POINTS[i].board.x, CAL_POINTS[i].board.y) ?: Pt(0.5, 0.5)
            }
        }
        val base = (0 until CAL_BASIC).map { i ->
            Pt(prefs.getFloat("c${i}x", 0.5f).toDouble(), prefs.getFloat("c${i}y", 0.5f).toDouble())
        }
        val hm = Homography.fromPoints(CAL_POINTS.take(CAL_BASIC).map { it.board }, base)
        return CAL_POINTS.indices.map { i ->
            when {
                i < CAL_BASIC -> base[i]
                prefs.contains("c${i}x") -> Pt(prefs.getFloat("c${i}x", 0.5f).toDouble(), prefs.getFloat("c${i}y", 0.5f).toDouble())
                else -> hm?.map(CAL_POINTS[i].board.x, CAL_POINTS[i].board.y) ?: Pt(0.5, 0.5)
            }
        }
    }

    // ---------- players & settings ----------
    fun setName(i: Int, v: String) {
        names = names.toMutableList().also { it[i] = v.replace("|", "") }
        saveNames()
    }

    fun addPlayer() {
        if (names.size < 8) names = names + "Spieler ${names.size + 1}"
        saveNames()
    }

    fun removePlayer(i: Int) {
        if (names.size > 1) names = names.toMutableList().also { it.removeAt(i) }
        saveNames()
    }

    private fun saveNames() {
        prefs.edit().putString("names", names.joinToString("|")).apply()
    }

    fun updateSettings(s: GameSettings) {
        settings = s
        prefs.edit().putString("settings", s.toJson()).apply()
    }

    fun setMaskVisible(v: Boolean) {
        showMask = v
        detector.wantMask = v
        if (!v) mask = null
    }

    fun applyDetectorSettings() {
        detector.threshold = threshold.toInt()
        detector.minArea = minArea.toInt()
        detector.tipLengthMm = tipLength.toDouble()
    }

    fun saveDetectorSettings() {
        prefs.edit()
            .putFloat("thr", threshold)
            .putFloat("area", minArea)
            .putFloat("tip", tipLength)
            .putBoolean("voice", voice)
            .apply()
    }

    private fun say(t: String) {
        if (t.isNotBlank() && voice && ttsReady) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "oche")
    }

    override fun onCleared() {
        tts?.shutdown()
        super.onCleared()
    }

    companion object {
        val DEFAULT_CALIB = listOf(Pt(0.5, 0.15), Pt(0.70, 0.5), Pt(0.5, 0.85), Pt(0.30, 0.5))
    }
}
