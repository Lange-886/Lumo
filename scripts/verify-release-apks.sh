#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="${1:-$ROOT_DIR/dist/release}"
VER_FILE="$ROOT_DIR/version.properties"

EXPECTED_CERT="${LUMO_RELEASE_CERT_SHA256:-}"
if [[ -z "$EXPECTED_CERT" && -f "$VER_FILE" ]]; then
  EXPECTED_CERT="$(grep '^RELEASE_CERT_SHA256=' "$VER_FILE" | cut -d= -f2 | tr -d '[:space:]' | tr '[:upper:]' '[:lower:]')"
fi

# Locate apksigner
APKSIGNER=""
if command -v apksigner >/dev/null 2>&1; then
  APKSIGNER="$(command -v apksigner)"
else
  SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [[ -z "$SDK_DIR" && -f "$ROOT_DIR/local.properties" ]]; then
    SDK_DIR="$(grep '^sdk.dir=' "$ROOT_DIR/local.properties" | cut -d= -f2 | tr -d '[:space:]')"
  fi
  if [[ -n "$SDK_DIR" && -d "$SDK_DIR/build-tools" ]]; then
    APKSIGNER="$(find "$SDK_DIR/build-tools" -maxdepth 2 -name apksigner | sort -V | tail -n 1 || true)"
  fi
fi

if [[ -z "$APKSIGNER" || ! -x "$APKSIGNER" ]]; then
  echo "Error: apksigner not found. Set ANDROID_HOME or install Android SDK build-tools." >&2
  exit 1
fi

echo "Using apksigner: $APKSIGNER"

shopt -s nullglob
APKS=("$DIST_DIR"/*.apk)
if [[ ${#APKS[@]} -eq 0 ]]; then
  echo "Error: No APK files found in $DIST_DIR" >&2
  exit 1
fi

for apk in "${APKS[@]}"; do
  echo "Verifying $(basename "$apk")..."
  OUT="$("$APKSIGNER" verify --verbose --print-certs "$apk" 2>&1)"
  echo "$OUT" | grep -q "^Verifies$" || {
    echo "FAIL: apksigner did not report Verifies on $apk" >&2
    echo "$OUT" >&2
    exit 1
  }
  if ! echo "$OUT" | grep -qE "Verified using v[23] scheme \(APK Signature Scheme v[23]\): true"; then
    echo "FAIL: Neither v2 nor v3 APK Signature Scheme verified on $apk" >&2
    echo "$OUT" >&2
    exit 1
  fi
  CERT_HEX="$(printf '%s\n' "$OUT" | python3 -c '
import re, sys
txt = sys.stdin.read()
for pat in [
    r"certificate\s+sha-?256[^\n:]*:\s*([0-9a-fA-F:]{64,95})",
    r"sha-?256\s+digest[^\n:]*:\s*([0-9a-fA-F:]{64,95})",
]:
    m = re.search(pat, txt, re.I)
    if m:
        cleaned = re.sub(r"[^0-9a-fA-F]", "", m.group(1)).lower()
        if len(cleaned) == 64:
            print(cleaned)
            raise SystemExit(0)
')"
  if [[ -z "$CERT_HEX" ]]; then
    echo "FAIL: Unable to read Signer #1 SHA-256 digest on $apk" >&2
    echo "--- apksigner output ---" >&2
    echo "$OUT" >&2
    exit 1
  fi
  if [[ -n "$EXPECTED_CERT" && "$CERT_HEX" != "$EXPECTED_CERT" ]]; then
    echo "FAIL: Certificate mismatch on $apk!" >&2
    echo "  Expected: $EXPECTED_CERT" >&2
    echo "  Actual:   $CERT_HEX" >&2
    exit 1
  fi
  SCHEMES="$(echo "$OUT" | awk -F': ' '/Verified using v[0-9.]+ scheme/ && $2 == "true" {print $1}' | sed 's/Verified using //' | paste -sd ',' -)"
  echo "  OK: ${SCHEMES}, cert SHA-256=${CERT_HEX:0:16}..."
done

if [[ -f "$DIST_DIR/SHA256SUMS.txt" ]]; then
  echo "Verifying SHA256SUMS.txt..."
  (
    cd "$DIST_DIR"
    if command -v sha256sum >/dev/null 2>&1; then
      sha256sum -c SHA256SUMS.txt
    else
      shasum -a 256 -c SHA256SUMS.txt
    fi
  )
fi

echo "All ${#APKS[@]} APK(s) passed cryptographic signature and SHA-256 verification."
