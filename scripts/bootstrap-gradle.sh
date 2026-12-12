#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f gradle/wrapper/gradle-wrapper.jar && -f gradlew ]]; then echo "Wrapper already exists"; exit 0; fi
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
# Generate in a minimal temporary project so SDK/AGP do not block wrapper creation.
printf 'rootProject.name = "wrapper-bootstrap"
' > "$work/settings.gradle"
if command -v gradle >/dev/null && gradle --version | grep -q '^Gradle 8\.9$'; then
  gradle -p "$work" wrapper --gradle-version 8.9 --distribution-type bin
else
  curl -fL https://services.gradle.org/distributions/gradle-8.9-bin.zip -o "$work/gradle.zip"
  curl -fL https://services.gradle.org/distributions/gradle-8.9-bin.zip.sha256 -o "$work/gradle.sha256"
  expected=$(tr -d '[:space:]' < "$work/gradle.sha256")
  if command -v sha256sum >/dev/null; then
    actual=$(sha256sum "$work/gradle.zip" | awk '{print $1}')
  else
    actual=$(shasum -a 256 "$work/gradle.zip" | awk '{print $1}')
  fi
  [[ "$actual" == "$expected" ]] || { echo 'Gradle checksum mismatch' >&2; exit 1; }
  unzip -q "$work/gradle.zip" -d "$work"
  "$work/gradle-8.9/bin/gradle" -p "$work" wrapper --gradle-version 8.9 --distribution-type bin
fi
mkdir -p gradle/wrapper
cp "$work/gradlew" "$work/gradlew.bat" .
cp "$work/gradle/wrapper/"* gradle/wrapper/
chmod +x gradlew
echo 'Wrapper generated. Run ./gradlew assembleDebug testDebugUnitTest'
