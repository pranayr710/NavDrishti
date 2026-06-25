package com.navdrishti.app.inference

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.genai.llminference.GraphOptions
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Wraps the MediaPipe LLM Inference API for multimodal (image + text) inference
 * with Gemma 3n. The heavy [LlmInference] engine is created once at warm-up and
 * reused; each scan gets a fresh single-shot [LlmInferenceSession].
 *
 * Verify `tasks-genai` version and the exact model file at the hackathon —
 * vision modality requires a recent runtime + an `-it` multimodal Gemma 3n build.
 */
class GemmaVlm(private val appContext: Context) {

    @Volatile private var engine: LlmInference? = null

    val isLoaded: Boolean get() = engine != null

    /**
     * Loads the model into memory. Tries the GPU delegate first (fast on
     * mid-range SoCs with a usable GPU) and falls back to CPU on failure.
     * Call once at app start to "warm" the model so taps feel instant.
     */
    suspend fun warmUp(modelFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        if (engine != null) return@withContext Result.success(Unit)
        runCatching { createEngine(modelFile, LlmInference.Backend.GPU) }
            .recoverCatching {
                Log.w(TAG, "GPU backend failed, retrying on CPU", it)
                createEngine(modelFile, LlmInference.Backend.CPU)
            }
            .map { engine = it }
    }

    private fun createEngine(modelFile: File, backend: LlmInference.Backend): LlmInference {
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelFile.absolutePath)
            .setMaxTokens(MAX_TOKENS)
            .setMaxNumImages(1)
            .setPreferredBackend(backend)
            .build()
        return LlmInference.createFromOptions(appContext, options)
    }

    /**
     * Runs one scan: feeds [prompt] + [bitmap] to the model and returns the raw
     * generated text. [onPartial] streams accumulated tokens for live UI/status.
     */
    suspend fun describe(
        bitmap: Bitmap,
        prompt: String,
        onPartial: (String) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val llm = engine ?: error("Model not loaded. Call warmUp() first.")

        // setTopK + setTemperature are present in every tasks-genai release;
        // setGraphOptions(enableVisionModality) is what turns on image input.
        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
            .setTopK(TOP_K)
            .setTemperature(TEMPERATURE)
            .setGraphOptions(
                GraphOptions.builder().setEnableVisionModality(true).build()
            )
            .build()

        LlmInferenceSession.createFromOptions(llm, sessionOptions).use { session ->
            session.addQueryChunk(prompt)
            session.addImage(BitmapImageBuilder(bitmap).build())
            generate(session, onPartial)
        }
    }

    /** Bridges MediaPipe's async listener API into a cancellable coroutine. */
    private suspend fun generate(
        session: LlmInferenceSession,
        onPartial: (String) -> Unit
    ): String = suspendCancellableCoroutine { cont ->
        val builder = StringBuilder()
        try {
            session.generateResponseAsync { partial, done ->
                builder.append(partial)
                onPartial(builder.toString())
                if (done && cont.isActive) {
                    cont.resume(builder.toString())
                }
            }
        } catch (t: Throwable) {
            if (cont.isActive) cont.resumeWithException(t)
        }
    }

    /** Releases native resources. Call from ViewModel.onCleared(). */
    fun close() {
        runCatching { engine?.close() }
        engine = null
    }

    companion object {
        private const val TAG = "GemmaVlm"
        // Kept small on purpose: one image (~256 tokens) + the prompt (~250) +
        // a one-sentence reply (~40) fit comfortably under this, and a smaller
        // KV-cache means a smaller memory footprint on RAM-tight devices.
        private const val MAX_TOKENS = 700
        private const val TOP_K = 40
        private const val TEMPERATURE = 0.6f
    }
}
