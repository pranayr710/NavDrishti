#!/usr/bin/env bash
# Pushes the Gemma 3n .task model onto a connected Android device into the
# app-private external dir that NavDrishti searches first. No root required.
#
# Usage: ./scripts/setup-model.sh /path/to/gemma-3n-E2B-it-int4.task
set -euo pipefail

MODEL_PATH="${1:-}"
PACKAGE="${2:-com.navdrishti.app}"

if [[ -z "$MODEL_PATH" || ! -f "$MODEL_PATH" ]]; then
  echo "Usage: $0 /path/to/model.task" >&2
  echo "Model file not found." >&2
  exit 1
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "adb not found on PATH. Install Android platform-tools first." >&2
  exit 1
fi

if ! adb devices | grep -qw "device"; then
  echo "No device connected. Enable USB debugging and reconnect." >&2
  exit 1
fi

DEST="/sdcard/Android/data/${PACKAGE}/files/models"
NAME="$(basename "$MODEL_PATH")"

echo "Creating ${DEST} on device..."
adb shell mkdir -p "$DEST"

echo "Pushing ${NAME} (large file, please wait)..."
adb push "$MODEL_PATH" "${DEST}/${NAME}"

echo "Done. Model is at ${DEST}/${NAME}"
echo "Launch NavDrishti — it will find the model automatically."
