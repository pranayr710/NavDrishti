package com.navdrishti.app.inference

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.navdrishti.app.core.DetectedObject
import com.navdrishti.app.core.DetectionSummary
import com.navdrishti.app.core.Proximity
import com.navdrishti.app.core.Zone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tier-1, fast (~tens of ms) on-device object detector. Runs EfficientDet-Lite0
 * via MediaPipe and turns raw boxes into compact, spoken-friendly signals:
 * what is ahead/left/right and how close it appears.
 *
 * This is intentionally degradable: if the .tflite asset is missing, the
 * detector simply stays disabled and the app runs VLM-only. The bundled model
 * detects general obstacles (people, vehicles, bikes, animals, etc.) — it does
 * NOT detect potholes or read signs; that is what the VLM (Tier 2) adds.
 *
 * Put `efficientdet_lite0.tflite` in app/src/main/assets/ (see README).
 */
class ObstacleDetector(private val appContext: Context) {

    @Volatile private var detector: ObjectDetector? = null
    val isEnabled: Boolean get() = detector != null

    /** Loads the model from assets. Returns false (disabled) if unavailable. */
    suspend fun load(): Boolean = withContext(Dispatchers.IO) {
        if (detector != null) return@withContext true
        runCatching {
            val base = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET)
                .build()
            val options = ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setScoreThreshold(SCORE_THRESHOLD)
                .setMaxResults(MAX_RESULTS)
                .build()
            ObjectDetector.createFromOptions(appContext, options)
        }.onSuccess { detector = it }
            .onFailure { Log.w(TAG, "Object detector disabled (asset '$MODEL_ASSET' missing?): ${it.message}") }
            .isSuccess
    }

    /** Detects obstacles in [bitmap] and summarises them. Never throws. */
    suspend fun detect(bitmap: Bitmap): DetectionSummary = withContext(Dispatchers.IO) {
        val d = detector ?: return@withContext DetectionSummary.DISABLED
        val result = runCatching {
            d.detect(BitmapImageBuilder(bitmap).build())
        }.getOrNull() ?: return@withContext DetectionSummary.DISABLED

        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)

        val objects = result.detections().mapNotNull { det ->
            val cat = det.categories().maxByOrNull { it.score() } ?: return@mapNotNull null
            val box = det.boundingBox()
            DetectedObject(
                label = cat.categoryName().ifBlank { "object" },
                zone = zoneOf(box, w),
                proximity = proximityOf(box, w, h),
                score = cat.score()
            )
        }.sortedWith(compareByDescending<DetectedObject> { it.proximity.ordinal }.thenByDescending { it.score })

        if (objects.isEmpty()) return@withContext DetectionSummary.CLEAR

        summarise(objects)
    }

    private fun summarise(objects: List<DetectedObject>): DetectionSummary {
        val top = objects.take(MAX_SPOKEN)

        val hints = top.joinToString("; ") { o ->
            val prox = when (o.proximity) {
                Proximity.VERY_CLOSE -> "very close"
                Proximity.CLOSE -> "close"
                Proximity.FAR -> "far"
            }
            "${o.label} ${o.zone.spoken}, $prox"
        }

        // Immediate warning only for a genuinely close obstacle.
        val critical = top.firstOrNull { it.proximity == Proximity.VERY_CLOSE }
        val quickAlert = critical?.let {
            if (it.zone == Zone.AHEAD) "Stop. ${it.label} right ahead."
            else "Caution, ${it.label} ${it.zone.spoken}."
        }

        val fingerprint = top.joinToString("|") { "${it.label}:${it.zone}:${it.proximity}" }

        return DetectionSummary(
            objects = objects,
            fingerprint = fingerprint,
            hints = hints,
            quickAlert = quickAlert,
            enabled = true
        )
    }

    private fun zoneOf(box: RectF, width: Float): Zone {
        val cx = (box.left + box.right) / 2f / width
        return when {
            cx < 0.40f -> Zone.LEFT
            cx > 0.60f -> Zone.RIGHT
            else -> Zone.AHEAD
        }
    }

    private fun proximityOf(box: RectF, width: Float, height: Float): Proximity {
        val heightRatio = (box.height() / height).coerceIn(0f, 1f)
        val areaRatio = ((box.width() * box.height()) / (width * height)).coerceIn(0f, 1f)
        val score = maxOf(heightRatio, areaRatio)
        return when {
            score >= 0.55f -> Proximity.VERY_CLOSE
            score >= 0.25f -> Proximity.CLOSE
            else -> Proximity.FAR
        }
    }

    fun close() {
        runCatching { detector?.close() }
        detector = null
    }

    private companion object {
        const val TAG = "ObstacleDetector"
        const val MODEL_ASSET = "efficientdet_lite0.tflite"
        const val SCORE_THRESHOLD = 0.40f
        const val MAX_RESULTS = 5
        const val MAX_SPOKEN = 3
    }
}
