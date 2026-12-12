#!/usr/bin/env bash
# One-time setup of the RideBokking TESTING build tools inside WSL Ubuntu (24.04).
# Why WSL: Windows Smart App Control on the dev PC blocks unsigned Windows programs
# (Flutter's dart.exe, PostgreSQL). Smart App Control stays ON; Linux tools run inside WSL.
#
# Tools go to ~/devtools (Linux home, fast disk). The project itself stays on D:
# and is used through /mnt/d/Claude_Projects/RideBokking - nothing is copied.
#
# Usage (inside Ubuntu):  bash /mnt/d/Claude_Projects/RideBokking/scripts/wsl/setup-ubuntu.sh
set -euo pipefail

DT="$HOME/devtools"
FLUTTER_VERSION="3.50.3"
FLUTTER_SHA256="2e33e549e2dc61593bad95296ca55da2bae072c2d84e9c010d80a982037364ce"
CMDLINE_ZIP="commandlinetools-linux-17093898_latest.zip"
NDK_VERSION="28.2.13676358"
mkdir -p "$DT"

echo "== apt packages (Java 21, Maven, build tools)"
sudo apt-get update -y
sudo apt-get install -y openjdk-21-jdk-headless maven unzip xz-utils zip curl git ca-certificates libglu1-mesa

echo "== Flutter $FLUTTER_VERSION"
if [ ! -x "$DT/flutter/bin/flutter" ]; then
  f="flutter_linux_${FLUTTER_VERSION}-stable.tar.xz"
  curl -fSL -o "$DT/$f" "https://storage.googleapis.com/flutter_infra_release/releases/stable/linux/$f"
  echo "$FLUTTER_SHA256  $DT/$f" | sha256sum -c -
  tar -xf "$DT/$f" -C "$DT"
  rm -f "$DT/$f"
fi
git config --global --add safe.directory "$DT/flutter" || true

echo "== Android SDK (cmdline-tools, platform 36, build-tools 36.1.0, NDK $NDK_VERSION)"
SDK="$DT/android-sdk"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  mkdir -p "$SDK/cmdline-tools"
  curl -fSL -o "$DT/$CMDLINE_ZIP" "https://dl.google.com/android/repository/$CMDLINE_ZIP"
  unzip -q "$DT/$CMDLINE_ZIP" -d "$SDK/cmdline-tools/tmp"
  mv "$SDK/cmdline-tools/tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
  rmdir "$SDK/cmdline-tools/tmp"; rm -f "$DT/$CMDLINE_ZIP"
fi
# Licences already accepted for this user's Android SDK on Windows are reused (same licence files).
mkdir -p "$SDK/licenses"
if [ -d /mnt/d/DevTools/android-sdk/licenses ]; then cp -n /mnt/d/DevTools/android-sdk/licenses/* "$SDK/licenses/" || true; fi
"$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" \
  "platform-tools" "platforms;android-36" "build-tools;36.1.0" "ndk;$NDK_VERSION"

ENVF="$HOME/.ridebokking-env"
cat > "$ENVF" <<EOF
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=$SDK
export ANDROID_SDK_ROOT=$SDK
export PATH=$DT/flutter/bin:$SDK/platform-tools:\$JAVA_HOME/bin:\$PATH
export FLUTTER_SUPPRESS_ANALYTICS=true
export RB_PROJECT=/mnt/d/Claude_Projects/RideBokking
EOF
grep -q ridebokking-env "$HOME/.bashrc" || echo "[ -f $ENVF ] && . $ENVF" >> "$HOME/.bashrc"
. "$ENVF"
flutter --disable-analytics >/dev/null 2>&1 || true
flutter config --android-sdk "$SDK" >/dev/null
flutter --version
java -version
mvn -version | head -1
echo "== done. Next: scripts/wsl/backend-test.sh and scripts/wsl/build-apk.sh"
