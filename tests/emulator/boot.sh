#!/usr/bin/env bash
# Start the Android TV 10 emulator inside the container and wait for Home. Used by run.sh.
set -euo pipefail
mkdir -p "$HOME/.android/avd"
export ANDROID_AVD_HOME="$HOME/.android/avd"
[ -d "$ANDROID_AVD_HOME/tv.avd" ] || echo no | avdmanager create avd -n tv \
  -k "system-images;android-29;android-tv;x86" -d tv_1080p >/dev/null 2>&1
adb start-server >/dev/null 2>&1
nohup "$ANDROID_HOME/emulator/emulator" -avd tv -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics \
  -gpu swiftshader_indirect -memory 2048 -cores 4 -skip-adb-auth > "$HOME/emulator.log" 2>&1 &
for _ in $(seq 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && exit 0
  sleep 2
done
echo "the emulator did not finish booting:" >&2; tail -20 "$HOME/emulator.log" >&2; exit 1
