package com.navdrishti.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.navdrishti.app.core.AppLanguage
import com.navdrishti.app.core.Config
import com.navdrishti.app.core.DetectionSummary
import com.navdrishti.app.core.ScanState
import com.navdrishti.app.inference.GemmaVlm
import com.navdrishti.app.inference.ModelLocator
import com.navdrishti.app.inference.ObstacleDetector
import com.navdrishti.app.speech.SpeechManager
import com.navdrishti.app.util.Haptics
import com.navdrishti.app.util.ImageStats
import com.navdrishti.app.util.Postprocess
import com.navdrishti.app.util.Prompts
import com.navdrishti.app.vision.CameraController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Orchestrates a TWO-TIER, time-optimised guidance pipeline (all on-device):
 *
 *  Tier 1 — [ObstacleDetector] (~tens of ms, every frame): hard signals about
 *           obstacles ahead/left/right + closeness. Drives an instant spoken
 *           alert AND lets us skip Tier 2 when the scene hasn't changed.
 *  Tier 2 — [GemmaVlm] (slow, ~2–6 s): the rich one-sentence guidance, grounded
 *           with Tier-1 hints, run only when the scene changes or periodically.
 *
 * Plus auto-torch in low light. No network calls anywhere.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val vlm = GemmaVlm(app)
    private val detector = ObstacleDetector(app)
    private val speech = SpeechManager(app)
    private val haptics = Haptics(app)
    private var camera: CameraController? = null

    private val _state = MutableStateFlow<ScanState>(ScanState.Warming("Starting…"))
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.ENGLISH)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _guiding = MutableStateFlow(false)
    val guiding: StateFlow<Boolean> = _guiding.asStateFlow()

    private var cameraReady = false
    private var loopJob: Job? = null

    // Tier-1 / pacing state.
    private var lastSpoken: String? = null
    private var lastFingerprint: String = ""
    private var lastVlmAt: Long = 0L
    private var torchLatched = false

    init {
        speech.onSpeechStart = { haptics.doubleTick() }
        warmUp()
    }

    private fun warmUp() = viewModelScope.launch {
        _state.value = ScanState.Warming("Loading voice…")
        speech.init(getApplication())
        speech.setLanguage(_language.value)

        // Fast, small detector — the only model in LITE mode.
        _state.value = ScanState.Warming("Loading obstacle detector…")
        detector.load()

        if (Config.LITE_MODE) {
            // Detector-only: no 3 GB VLM, so no OOM on RAM-tight devices.
            if (!detector.isEnabled) {
                _state.value = ScanState.ModelError(
                    "Obstacle detector model missing.\nBundle 'efficientdet_lite0.tflite' in app assets and rebuild."
                )
                return@launch
            }
            _state.value = ScanState.Ready
            speech.speak("Ready. Tap to start guidance.")
            return@launch
        }

        _state.value = ScanState.Warming("Loading vision model…")
        val modelFile = ModelLocator.resolve(getApplication())
        if (modelFile == null) {
            _state.value = ScanState.ModelError(
                "Model file not found. Place the Gemma model at:\n" +
                    ModelLocator.expectedPathHint(getApplication())
            )
            return@launch
        }

        vlm.warmUp(modelFile)
            .onSuccess {
                _state.value = ScanState.Ready
                speech.speak("Ready. Tap to start guidance.")
            }
            .onFailure {
                _state.value = ScanState.ModelError(
                    "Failed to load model: ${it.message ?: "unknown error"}"
                )
            }
    }

    /** Whether the active engine for the current mode is ready to scan. */
    private fun engineReady(): Boolean =
        if (Config.LITE_MODE) detector.isEnabled else vlm.isLoaded

    fun attachCamera(owner: LifecycleOwner, previewView: PreviewView?) {
        if (camera != null) return
        val controller = CameraController(getApplication(), owner)
        camera = controller
        viewModelScope.launch {
            runCatching { controller.bind(previewView) }
                .onSuccess { cameraReady = true }
                .onFailure { cameraReady = false }
        }
    }

    fun toggleLanguage() {
        val next = _language.value.next()
        _language.value = next
        speech.setLanguage(next)
        speech.speak(next.displayName)
        lastSpoken = null
    }

    // ---------------------------------------------------------------------
    // Continuous, hands-free guidance (two-tier)
    // ---------------------------------------------------------------------

    fun toggleGuidance() {
        if (_guiding.value) stopGuidance() else startGuidance()
    }

    private fun startGuidance() {
        if (!engineReady() || !cameraReady) return
        if (loopJob?.isActive == true) return
        _guiding.value = true
        lastSpoken = null
        lastFingerprint = ""
        lastVlmAt = 0L
        speech.speak("Guidance started.")
        loopJob = viewModelScope.launch {
            while (isActive && _guiding.value) {
                runGuidanceCycle()
                if (isActive && _guiding.value) delay(CYCLE_GAP_MS)
            }
        }
    }

    private fun stopGuidance() {
        _guiding.value = false
        loopJob?.cancel()
        loopJob = null
        speech.stop()
        camera?.setTorch(false)
        torchLatched = false
        haptics.tick()
        speech.speak("Guidance stopped.")
        if (engineReady()) _state.value = ScanState.Ready
    }

    private suspend fun runGuidanceCycle() {
        _state.value = ScanState.Working("Scanning…")
        val bitmap = captureFrame()
        if (bitmap == null) {
            _state.value = ScanState.ScanError("Camera frame unavailable.")
            return
        }

        manageTorch(bitmap)

        // Tier 1: fast detection.
        val summary = detector.detect(bitmap)

        // LITE mode: speak detector-only guidance and stop here (no VLM).
        if (Config.LITE_MODE) {
            val line = liteGuidance(summary)
            _state.value = ScanState.Result(line)
            if (line != lastSpoken) {
                lastSpoken = line
                speech.speakAndWait(line)
            }
            return
        }

        // Instant warning for a NEW close obstacle — fires long before the VLM.
        summary.quickAlert?.let { alert ->
            if (summary.fingerprint != lastFingerprint) speech.speak(alert)
        }

        // Time optimisation: skip the slow VLM if the scene is unchanged and the
        // last description is still fresh. Detector-disabled => never skip.
        val now = SystemClock.elapsedRealtime()
        val unchanged = summary.enabled && summary.fingerprint == lastFingerprint
        val fresh = (now - lastVlmAt) < SCENE_STALE_MS
        if (unchanged && fresh) return

        // Tier 2: rich, grounded guidance.
        _state.value = ScanState.Working("Reading the scene…")
        val sentence = describe(bitmap, summary.hints) ?: return
        lastVlmAt = SystemClock.elapsedRealtime()
        lastFingerprint = summary.fingerprint
        _state.value = ScanState.Result(sentence)

        if (sentence != lastSpoken) {
            lastSpoken = sentence
            speech.speakAndWait(sentence)
        }
    }

    private fun manageTorch(bitmap: Bitmap) {
        if (torchLatched) return
        if (ImageStats.averageLuminance(bitmap) < LOW_LIGHT_LUMA) {
            camera?.setTorch(true)
            torchLatched = true
        }
    }

    // ---------------------------------------------------------------------
    // Single tap-to-scan (Demo fallback also uses this path)
    // ---------------------------------------------------------------------

    fun scan() {
        if (_guiding.value) return
        val current = _state.value
        if (current is ScanState.Working || current is ScanState.Warming) return
        if (!engineReady()) return

        viewModelScope.launch {
            haptics.tick()
            _state.value = ScanState.Working("Capturing…")
            speech.stop()
            val bitmap = captureFrame()
            if (bitmap == null) { fail("Camera unavailable. Please try again."); return@launch }
            _state.value = ScanState.Working("Reading the scene…")
            val sentence = guidanceFor(bitmap) ?: run {
                fail("Could not analyse the scene. Please try again."); return@launch
            }
            _state.value = ScanState.Result(sentence)
            speech.speak(sentence)
        }
    }

    fun scanDemoAsset(assetPath: String) = viewModelScope.launch {
        if (_guiding.value || !engineReady()) return@launch
        haptics.tick()
        _state.value = ScanState.Working("Loading demo image…")
        val bitmap = runCatching {
            getApplication<Application>().assets.open(assetPath).use {
                BitmapFactory.decodeStream(it)
            }
        }.getOrNull() ?: run { fail("Demo image not found: $assetPath"); return@launch }

        _state.value = ScanState.Working("Reading the scene…")
        val sentence = guidanceFor(bitmap) ?: run {
            fail("Could not analyse the scene."); return@launch
        }
        _state.value = ScanState.Result(sentence)
        speech.speak(sentence)
    }

    // ---------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------

    private suspend fun captureFrame(): Bitmap? {
        val controller = camera
        if (controller == null || !cameraReady) return null
        return runCatching { controller.capture() }.getOrNull()
    }

    /** Mode-aware single-shot guidance for [scan] / demo. */
    private suspend fun guidanceFor(bitmap: Bitmap): String? {
        val summary = detector.detect(bitmap)
        return if (Config.LITE_MODE) liteGuidance(summary)
        else describe(bitmap, summary.hints)
    }

    private suspend fun describe(bitmap: Bitmap, hints: String): String? {
        val raw = runCatching {
            vlm.describe(bitmap, Prompts.forScan(_language.value, hints))
        }.getOrNull() ?: return null
        return Postprocess.toSpokenLine(raw)
    }

    /** Detector-only spoken guidance (LITE mode). Labels are English (COCO). */
    private fun liteGuidance(summary: DetectionSummary): String = when {
        !summary.enabled -> "Obstacle detector unavailable."
        summary.quickAlert != null -> summary.quickAlert
        summary.objects.isNotEmpty() -> summary.hints.replaceFirstChar { it.uppercase() } + "."
        else -> "Path looks clear ahead."
    }

    private fun fail(message: String) {
        haptics.error()
        _state.value = ScanState.ScanError(message)
        speech.speak(message)
    }

    override fun onCleared() {
        loopJob?.cancel()
        camera?.release()
        speech.shutdown()
        vlm.close()
        detector.close()
        super.onCleared()
    }

    private companion object {
        const val CYCLE_GAP_MS = 1200L
        // Re-run the VLM at least this often even if the detector sees no change,
        // so signs / potholes the detector can't recognise are still caught.
        const val SCENE_STALE_MS = 6000L
        // Average luma (0..255) below which we latch the torch on.
        const val LOW_LIGHT_LUMA = 45.0
    }
}
