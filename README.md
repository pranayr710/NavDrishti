# NavDrishti — Offline On-Device Navigation Aid for Blind Pedestrians

Tap **START GUIDANCE** once → the phone continuously captures frames, an
on-device vision-language model (Gemma 3n) analyses each one, and text-to-speech
speaks the single most useful safety sentence as the surroundings change —
hands-free until you tap STOP. **Fully offline. No network calls. No wearables.**

```
[Tap START] ─┐
             │  CameraX frame (+ auto-torch in low light) → resize/orient
             │  ── TIER 1: ObjectDetector (~tens of ms) ──▶ obstacles ahead/left/right + closeness
             │        ├─ instant spoken alert for a close obstacle
             │        └─ scene unchanged & recent?  ── yes ──▶ SKIP the slow model (save 2–6 s)
   continuous│                                          no  ▼
   loop      │  ── TIER 2: Gemma 3n VLM (grounded with Tier-1 hints) ──▶ one cautious sentence
             │        (reads signs, spots potholes/drains/steps) → trim to 1 line
             │  → speak via offline TTS (English / Hindi / Kannada) + haptics
             └─ repeat until STOP
```

**Two-tier, time-optimised:** a fast detector runs every frame and (a) warns
instantly about a close obstacle and (b) lets the app skip the expensive VLM
when nothing has changed — so the slow model only runs when it adds value. The
VLM still runs at least every ~6 s to catch signs/potholes the detector can't
see. The loop waits for each sentence to finish (no talking over itself) and
won't repeat identical guidance. A single tap-to-scan path remains for the demo.

---

## 1. What is already built (the software)

A complete, buildable Android (Kotlin + Jetpack Compose) app:

| Area | File |
|------|------|
| App entry / permissions | [`MainActivity.kt`](app/src/main/java/com/navdrishti/app/MainActivity.kt) |
| Pipeline orchestration | [`MainViewModel.kt`](app/src/main/java/com/navdrishti/app/MainViewModel.kt) |
| Camera (single-frame capture) | [`vision/CameraController.kt`](app/src/main/java/com/navdrishti/app/vision/CameraController.kt) |
| On-device VLM (Gemma 3n), Tier 2 | [`inference/GemmaVlm.kt`](app/src/main/java/com/navdrishti/app/inference/GemmaVlm.kt) |
| Fast obstacle detector, Tier 1 | [`inference/ObstacleDetector.kt`](app/src/main/java/com/navdrishti/app/inference/ObstacleDetector.kt) |
| Detection → spoken signals model | [`core/DetectionSummary.kt`](app/src/main/java/com/navdrishti/app/core/DetectionSummary.kt) |
| Low-light luminance (torch) | [`util/ImageStats.kt`](app/src/main/java/com/navdrishti/app/util/ImageStats.kt) |
| Model file discovery | [`inference/ModelLocator.kt`](app/src/main/java/com/navdrishti/app/inference/ModelLocator.kt) |
| Offline TTS | [`speech/SpeechManager.kt`](app/src/main/java/com/navdrishti/app/speech/SpeechManager.kt) |
| Haptics | [`util/Haptics.kt`](app/src/main/java/com/navdrishti/app/util/Haptics.kt) |
| Safety prompt | [`util/Prompts.kt`](app/src/main/java/com/navdrishti/app/util/Prompts.kt) |
| Output trimming | [`util/Postprocess.kt`](app/src/main/java/com/navdrishti/app/util/Postprocess.kt) |
| Voice-first UI | [`ui/NavDrishtiScreen.kt`](app/src/main/java/com/navdrishti/app/ui/NavDrishtiScreen.kt) |

The code compiles and runs **as soon as you drop in the model file** — that is
the only piece that can't live in git (it is ~3 GB).

---

## 2. Hardware connectivity — already wired, just connect

Everything that talks to hardware is in place and will work the moment a phone
is connected:

- **Camera** — CameraX bound to the rear camera, single-frame capture, auto
  rotation correction, downscale to 896px for speed. Permission is requested at
  launch.
- **GPU/NPU acceleration** — `GemmaVlm` requests the **GPU delegate first**, then
  falls back to CPU automatically.
- **Speaker** — Android offline `TextToSpeech`, language auto-selected, English
  fallback if a voice pack is missing.
- **Vibration motor** — single buzz on capture, double buzz when speech starts,
  long buzz on error.

### Device requirements (mid-range Android)
- 8 GB RAM (6 GB is risky), SoC with usable GPU (Snapdragon 7-series+/Dimensity 7000+)
- ~3–4 GB free storage for the quantized model
- Android 8.0 (API 26) or newer

---

## 3. One-time setup

### a) Open & build
1. Open the project root in **Android Studio (Hedgehog or newer)**.
2. Let Gradle sync. (CLI alternative below.)
3. Connect the phone via USB with **USB debugging** on, then Run ▶.

CLI:
```powershell
# from the project root (Android SDK must be installed; set sdk.dir in local.properties)
.\gradlew.bat assembleDebug
.\gradlew.bat installDebug
```

> **First build, read this:** the Gradle **wrapper jar** and `local.properties`
> (your SDK path) are intentionally not committed. The easy path is to **open
> the project in Android Studio once** — it generates both automatically and
> uses its bundled **JDK 17**. If you prefer the CLI, first run
> `gradle wrapper --gradle-version 8.7` (needs Gradle installed) and create
> `local.properties` with `sdk.dir=...`. Note: AGP 8.5.2 needs **JDK 17–21**;
> a system `java` of 25 will be rejected, so build via Android Studio or point
> `JAVA_HOME` at a JDK 17.

### b) Push the Gemma 3n model to the phone
The model is **not** bundled (too large). Download a multimodal Gemma 3n
`.task` build (e.g. `gemma-3n-E2B-it-int4.task`) from Hugging Face / Kaggle /
LiteRT Community, then push it:

```powershell
# Windows / PowerShell
.\scripts\setup-model.ps1 -ModelPath "C:\path\to\gemma-3n-E2B-it-int4.task"
```
```bash
# macOS / Linux
./scripts/setup-model.sh /path/to/gemma-3n-E2B-it-int4.task
```

This pushes to `/sdcard/Android/data/com.navdrishti.app/files/models/`, which
the app searches automatically — no root needed. Accepted names:
`gemma-3n-E2B-it-int4.task`, `gemma-3n-E4B-it-int4.task`, `model.task`.

### c) Add the fast obstacle detector (Tier 1)
Small enough to bundle (~4.5 MB). Download `efficientdet_lite0.tflite` and drop
it in [`app/src/main/assets/`](app/src/main/assets/efficientdet_lite0_README.txt):
```
https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/latest/efficientdet_lite0.tflite
```
**Optional:** if missing, the app runs VLM-only (no instant obstacle alerts, no
scene-change skipping) — it still works, just slower and less proactive.

### d) Install offline TTS voices (for Hindi / Kannada)
On the phone: **Settings → Accessibility → Text-to-speech → Google TTS →
Install voice data** → add English, Hindi, Kannada. English works out of the box.

---

## 4. Using it

1. Launch NavDrishti → it warms up the model (status announced via TalkBack)
   and says "Ready" when done.
2. Hold the phone forward at chest height and tap the big **START GUIDANCE**
   button (it fills the screen — easy to hit without looking).
3. It now guides continuously: a double buzz precedes each spoken instruction.
   Tap the button again (**STOP**) to end guidance.
4. Tap the language chip (top-right) to cycle **English → हिंदी → ಕನ್ನಡ**.

> **Battery / heat:** continuous on-device VLM inference is demanding. Expect a
> ~1–2 s gap between spoken instructions on mid-range phones and noticeable
> warmth over long sessions. Tune the gap via `CYCLE_GAP_MS` in
> [`MainViewModel.kt`](app/src/main/java/com/navdrishti/app/MainViewModel.kt).

**Stage-safe fallback:** the **Demo 1/2/3** buttons run inference on bundled
images instead of the live camera. Drop `scenario1.jpg`–`scenario3.jpg` into
[`app/src/main/assets/demo/`](app/src/main/assets/demo/README.txt) before the demo.

To *prove* it is offline: enable airplane mode — it still works.

---

## 5. Accessibility

- The whole center is one huge tap target ("Scan"), labelled for TalkBack.
- Status/result is an **assertive live region** — TalkBack reads every change.
- High-contrast amber-on-dark palette for low-vision users.
- Haptic confirmation for every step so the pause never feels like a freeze.

---

## 6. Honest risks (read before the demo)

- **Latency** 2–6 s on mid-range hardware — the haptic "working" cue makes the
  pause feel intentional. Test on the *real* device early.
- **Hallucination** — the prompt is deliberately cautious and **never** says
  "safe to cross". Keep it that way.
- **Model availability** — confirm the exact Gemma 3n `.task` build and that
  `tasks-genai` `0.10.27` supports its vision modality at the venue. Bump the
  version in [`app/build.gradle.kts`](app/build.gradle.kts) if newer.
- **Always keep the Demo fallback ready** in case the live camera fails on stage.

---

## Sources

- [LLM Inference guide for Android — Google AI Edge](https://ai.google.dev/edge/mediapipe/solutions/genai/llm_inference/android)
- [google-ai-edge/mediapipe releases](https://github.com/google-ai-edge/mediapipe/releases)
- [On-Device AI with Gemma 3n on Android (Commencis)](https://medium.com/commencis/on-device-ai-with-gemma-3n-on-android-offline-inference-prototype-2a17a44d1c90)
