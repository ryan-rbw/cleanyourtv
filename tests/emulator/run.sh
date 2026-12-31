#!/usr/bin/env bash
# Rehearse the whole job on a real Android TV 10 in Google's emulator: apply a list, install the launcher, restart,
# cut the connection at the worst moments, undo, and compare the TV with how it started.
#
# Usage: tests/emulator/run.sh [launcher apk]     (default: the APK tools/docker-build.sh built)
# Needs Docker and /dev/kvm. The container has no network, so it cannot reach a real TV. It has none of a
# vendor's own apps, HDMI, tuner or remote: those checks stay on the real set.
set -euo pipefail
cd "$(dirname "$0")/../.."
APK="${1:-launcher/app/build/outputs/apk/release/app-release.apk}"
IMAGE=cleanyourtv-emulator
NAME="cleanyourtv-emulator-$$"
[ -r "$APK" ] || { echo "no launcher APK at $APK: run tools/docker-build.sh first" >&2; exit 2; }
[ -w /dev/kvm ] || { echo "/dev/kvm is missing or not writable: the emulator needs it" >&2; exit 2; }
docker image inspect cleanyourtv-android-build >/dev/null 2>&1 \
  || { echo "no build image yet: run tools/docker-build.sh once" >&2; exit 2; }
CONTEXT="$(mktemp -d)"
cleanup() { docker rm -f "$NAME" >/dev/null 2>&1 || true; rm -rf "$CONTEXT"; }
trap cleanup EXIT
cp tests/emulator/Dockerfile tools/requirements.lock tools/requirements-build.lock "$CONTEXT/"
docker build -q -t "$IMAGE" "$CONTEXT" >/dev/null
OUT="${OUT:-work/emulator}"
mkdir -p "$OUT"
docker run -d --name "$NAME" --network none --device /dev/kvm --group-add "$(stat -c %g /dev/kvm)" \
  --user "$(id -u):$(id -g)" -e HOME=/tmp/h -e ANDROID_USER_HOME=/tmp/h/.android --cpus "${CPUS:-6}" --memory 6g \
  -v "$PWD:/src:ro" -v "$(realpath "$APK"):/launcher.apk:ro" -v "$(realpath "$OUT"):/out" \
  "$IMAGE" sleep 3600 >/dev/null
docker exec "$NAME" bash /src/tests/emulator/boot.sh
docker exec "$NAME" /opt/venv/bin/python -I /src/tests/emulator/rehearsal.py
