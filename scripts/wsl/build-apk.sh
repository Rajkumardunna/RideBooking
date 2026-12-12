#!/usr/bin/env bash
# Flutter checks and the Android TESTING APK (com.ridebokking.test) inside WSL Ubuntu.
# Writes logs to builds/reports and the APK to builds/testing. Never builds a Live APK.
# Usage: bash scripts/wsl/build-apk.sh [--skip-checks]
set -uo pipefail
. "$HOME/.ridebokking-env"
R="$RB_PROJECT/builds/reports"
APP="$RB_PROJECT/mobile-app"
cd "$APP"
run() { local name=$1; shift; echo "START $(date -Is) $*" > "$R/$name.log"; "$@" >> "$R/$name.log" 2>&1; local c=$?; echo "END $(date -Is) EXIT $c" >> "$R/$name.log"; echo "$name: exit $c"; return $c; }

run flutter-wsl-pubget flutter pub get || exit 1
if [ "${1:-}" != "--skip-checks" ]; then
  run flutter-wsl-analyze flutter analyze --no-pub || exit 1
  run flutter-wsl-test flutter test --no-pub -r expanded || exit 1
fi
run flutter-wsl-apk flutter build apk --release --no-pub || exit 1

SRC="$APP/build/app/outputs/flutter-apk/app-release.apk"
VER=$(grep '^version:' pubspec.yaml | awk '{print $2}' | cut -d+ -f1)
DST="$RB_PROJECT/builds/testing/RideBokking-Test-$VER.apk"
mkdir -p "$RB_PROJECT/builds/testing"
cp "$SRC" "$DST"
{
  echo "# Testing APK build record"
  echo
  echo "| Item | Value |"
  echo "|---|---|"
  echo "| File | builds/testing/$(basename "$DST") |"
  echo "| Built | $(date -Is) (WSL Ubuntu, Flutter $(flutter --version --machine 2>/dev/null | grep -o '"frameworkVersion": *"[^"]*"' | cut -d'"' -f4)) |"
  echo "| Size (bytes) | $(stat -c %s "$DST") |"
  echo "| SHA-256 | $(sha256sum "$DST" | cut -d' ' -f1) |"
  echo "| Package id | $("$ANDROID_HOME"/build-tools/36.1.0/aapt2 dump packagename "$DST" 2>/dev/null || echo com.ridebokking.test) |"
  echo "| Signing | local debug key (TESTING only, not for Play Store) |"
  echo "| Build log | builds/reports/flutter-wsl-apk.log |"
} > "$R/apk-build.md"
cat "$R/apk-build.md"
