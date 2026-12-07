#!/usr/bin/env bash
# Pulls the prebuilt sherpa-onnx Android native libs (arm64-v8a) and its Kotlin TTS API (Tts.kt)
# for a pinned release. Run from the repo root. Needs curl + tar (and gh as a fallback).
set -euo pipefail

VER="${SHERPA_VERSION:-1.12.40}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
KT_DIR="$ROOT/app/src/main/java/com/k2fsa/sherpa/onnx"
WORK="$(mktemp -d)"
mkdir -p "$JNI" "$KT_DIR"

echo "==> sherpa-onnx v$VER"
ARCHIVE="$WORK/android.tar.bz2"
URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v$VER/sherpa-onnx-v$VER-android.tar.bz2"
if ! curl -fsSL --retry 3 -o "$ARCHIVE" "$URL"; then
  echo "Direct URL failed, listing release assets via gh:"
  gh release view "v$VER" -R k2-fsa/sherpa-onnx --json assets --jq '.assets[].name' | grep -i android || true
  gh release download "v$VER" -R k2-fsa/sherpa-onnx -p "sherpa-onnx-v$VER-android.tar.bz2" -O "$ARCHIVE"
fi

mkdir -p "$WORK/x"
tar -xjf "$ARCHIVE" -C "$WORK/x"
found=0
while IFS= read -r so; do
  cp -f "$so" "$JNI/"
  found=1
done < <(find "$WORK/x" -path '*arm64-v8a*' -name '*.so')
if [ "$found" = 0 ]; then echo "No arm64-v8a .so files in archive"; find "$WORK/x" | head -50; exit 1; fi
echo "Native libs:"; ls -la "$JNI"

curl -fsSL --retry 3 -o "$KT_DIR/Tts.kt" \
  "https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v$VER/sherpa-onnx/kotlin-api/Tts.kt"
echo "Tts.kt: $(wc -l < "$KT_DIR/Tts.kt") lines"
grep -nE '^(data )?class |fun (generate|numSpeakers|sampleRate|release)\b' "$KT_DIR/Tts.kt" || true
echo "--- Pocket + GenerationConfig fields"
sed -n '/class OfflineTtsPocketModelConfig/,/^)/p;/class GenerationConfig/,/^)/p' "$KT_DIR/Tts.kt" || true

rm -rf "$WORK"
