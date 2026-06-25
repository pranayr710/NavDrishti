Tier-1 fast obstacle detector model.

Place the file `efficientdet_lite0.tflite` in THIS assets folder
(app/src/main/assets/efficientdet_lite0.tflite). It is small (~4.5 MB) so it
CAN be bundled in the APK (unlike the ~3 GB Gemma model).

Download (any of):
  - https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/latest/efficientdet_lite0.tflite
  - MediaPipe Object Detector model card: https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector#models

If this file is absent, the app still runs — it just falls back to VLM-only
(no fast obstacle pre-warnings and no scene-change skipping). See
ObstacleDetector.kt for the graceful-degradation behaviour.

This model detects general objects (person, car, motorcycle, bicycle, bus,
dog, etc.). It does NOT detect potholes or read signs — that is the Gemma VLM's
job. The two are fused in MainViewModel.runGuidanceCycle().
