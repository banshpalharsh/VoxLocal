#!/usr/bin/env bash
# Prints HTTP status + size for every voice-pack URL in ModelCatalog.kt (informational).
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
grep -oE 'BASE \+ "[^"]+"' "$ROOT/app/src/main/java/com/banshpallabs/voxlocal/ModelCatalog.kt" \
  | sed -E 's/BASE \+ "([^"]+)"/\1/' | while read -r f; do
  url="https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$f"
  code=$(curl -sIL -o /dev/null -w '%{http_code}' "$url" 2>/dev/null || echo ERR)
  len=$(curl -sIL "$url" | grep -i '^content-length' | tail -1 | tr -dc '0-9')
  mb=$(( ${len:-0} / 1048576 ))
  echo "$code  ${mb}MB  $f"
done
