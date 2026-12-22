#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Marcin Zalewski
# SPDX-License-Identifier: GPL-3.0-or-later


# Run on an empty AVD only. Never install on the default adb device.
set -euo pipefail
umask 077
export PATH="$ANDROID_HOME/build-tools/36.0.0:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
previous=$1
current=$2
code=$3
signer=5cd65d2cf28c348f6f93db51fd3ef43122cdf383fb38e75630c3d424bdd9bfe1
work=$(mktemp -d "$RUNNER_TEMP/upgrade.XXXXXXXX")
export ANDROID_AVD_HOME="$work/avds"
mkdir -p "$ANDROID_AVD_HOME"

function verify_public_apk() {
    local cert
    cert=$(apksigner verify --print-certs "$1" | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p')
    test "$cert" = "$signer"
    test "$(apkanalyzer manifest application-id "$1")" = io.github.marcinz.timetogo
}

verify_public_apk "$previous"
previous_code=$(apkanalyzer manifest version-code "$previous")
if [[ "$GITHUB_EVENT_NAME" == workflow_dispatch ]]; then
    test "$previous_code" -le "$code"
    # A manual rehearsal uses one disposable identity for both emulator installs.
    keytool -genkeypair -alias rehearsal -keystore "$work/test.p12" -storetype PKCS12 \
        -storepass android -keyalg RSA -keysize 2048 -validity 2 -dname "CN=Disposable rehearsal"
    for file in "$previous" "$current"; do
        apksigner sign --ks "$work/test.p12" --ks-pass pass:android --v4-signing-enabled false \
            --out "$work/$(basename "$file")" "$file"
    done
    previous="$work/$(basename "$previous")"
    current="$work/$(basename "$current")"
    rm -f -- "$work/test.p12"
else
    test "$previous_code" -lt "$code"
    verify_public_apk "$current"
fi

image='system-images;android-36;default;x86_64'
# Use the SDK's default profile. upgrade.py sets an explicit screen size and density.
echo no | avdmanager create avd --name TimeToGoCI --package "$image"
if adb devices | grep -q '^emulator-5588[[:space:]]'; then
    echo "Emulator port already in use" >&2
    exit 1
fi
emulator -avd TimeToGoCI -port 5588 -memory 2048 -cores 2 -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader -no-metrics > "$work/emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for _ in {1..120}; do
    if ! kill -0 "$pid" 2>/dev/null; then
        tail -40 "$work/emulator.log"
        exit 1
    fi
    if [[ "$(adb -s emulator-5588 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then
        python3 -B .github/release/upgrade.py "$previous" "$current" "$code"
        exit 0
    fi
    sleep 2
done
tail -40 "$work/emulator.log"
exit 1
