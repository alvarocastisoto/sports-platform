#!/usr/bin/env bash
# Solo para runners efímeros de Actions. El emulador y el backend se descartan al finalizar.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_OS" == Linux ]]
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
sudo setfacl -m "u:$(id -un):rw" /dev/kvm
export ANDROID_AVD_HOME="$RUNNER_TEMP/avd"
mkdir -p "$ANDROID_AVD_HOME"
image='system-images;android-35;google_apis_playstore;x86_64'
sdkmanager "emulator" "$image"
echo no | avdmanager create avd --name sports --package "$image" --device pixel_6
emulator -list-avds | grep -Fx sports
emulator -accel-check
emulator -avd sports -no-window -no-audio -no-boot-anim -no-snapshot -gpu software \
  -memory 2048 -cores 2 -partition-size 2048 > "$RUNNER_TEMP/emulator.log" 2>&1 &
emulator_pid=$!
# start-dev imprime credenciales efímeras. Mantener su salida fuera del registro de CI.
node scripts/start-dev.mjs --android --no-open > "$RUNNER_TEMP/backend.log" 2>&1 &
backend_pid=$!
trap 'kill "$backend_pid" "$emulator_pid" 2>/dev/null || true' EXIT

for attempt in {1..120}; do
  if ! kill -0 "$emulator_pid"; then
    tail -40 "$RUNNER_TEMP/emulator.log"
    exit 1
  fi
  kill -0 "$backend_pid"
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] &&
    curl -fs http://localhost:4200/ > /dev/null; then
    echo "Emulador y backend disponibles"
    break
  fi
  if (( attempt == 120 )); then
    adb devices
    tail -20 "$RUNNER_TEMP/emulator.log"
    exit 1
  fi
  sleep 3
done
curl -fsS http://localhost:8080/actuator/health
adb shell wm size 720x1600
adb shell wm density 320
adb shell input keyevent 82
# Chrome necesita aceptar los argumentos de Playwright en una imagen sin root.
adb shell am set-debug-app --persistent com.android.chrome
adb reverse tcp:8180 tcp:8180
adb reverse tcp:8080 tcp:8080
cd mobile-app
adb install android/app/build/outputs/apk/debug/app-debug.apk
timeout 4m node e2e/android.mjs
