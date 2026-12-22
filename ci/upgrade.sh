#!/usr/bin/env bash
# Installs the released version OLD_APK (OLD_VERSION) on the emulator, fills it, installs NEW_APK over it and checks that
# nothing is lost. Then compares start time and memory of both versions.
set -euo pipefail
pkg=com.terminalwidget.app
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1

test_step() {
  adb shell am instrument -w -e version "$OLD_VERSION" -e class "$pkg.UpgradeTest#$1" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee /tmp/instrument.log
  grep -Fq 'OK (1 test)' /tmp/instrument.log
}

launch() {
  adb shell am start -W -n "$pkg/.MainActivity" | tee /tmp/start.log
  grep -q 'Status: ok' /tmp/start.log
  sleep 4
  if ! adb shell pidof "$pkg" >/dev/null; then
    echo "The app is not running after the start (API $api)"
    adb logcat -d -t 1500
    return 1
  fi
}

# median of five cold starts in ms and memory in MB: "TIME MEMORY"
measure() {
  local times=()
  for _ in 1 2 3 4 5; do
    adb shell am force-stop "$pkg"
    sleep 2
    launch >/dev/null
    times+=("$(sed -n 's/^TotalTime: *\([0-9]*\).*/\1/p' /tmp/start.log)")
  done
  local kb
  kb=$(adb shell dumpsys meminfo "$pkg" | tr -d '\r' | awk '/^ *TOTAL/ {for (i = 1; i <= NF; i++) if ($i ~ /^[0-9]+$/) {print $i; exit}}')
  echo "$(printf '%s\n' "${times[@]}" | sort -n | sed -n 3p) $((kb / 1024))"
}

adb install "$OLD_APK"
adb install "$TEST_APK"
if (( api >= 33 )); then adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS; fi
test_step seed
launch
old=$(measure)
adb shell am force-stop "$pkg"

adb install -r "$NEW_APK"
if (( api >= 33 )); then
  adb shell pm revoke "$pkg" android.permission.POST_NOTIFICATIONS
  test_step notificationPermission
  adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
fi
launch
test_step verifyUpgrade
test_step notificationPermission
new=$(measure)

read -r old_ms old_mb <<< "$old"
read -r new_ms new_mb <<< "$new"
{
  echo "### Update von $OLD_VERSION auf Android API $api"
  echo "Daten vollständig übernommen."
  echo
  echo "| | $OLD_VERSION | neu |"
  echo "|---|---|---|"
  echo "| Kaltstart (Mitte aus 5) | $old_ms ms | $new_ms ms |"
  echo "| Speicher | $old_mb MB | $new_mb MB |"
} | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
# emulators vary a lot, so only a clear step backwards fails
(( new_ms <= old_ms * 2 + 1000 )) || { echo "The app starts much slower than $OLD_VERSION"; exit 1; }
(( new_mb <= old_mb * 2 + 50 )) || { echo "The app needs much more memory than $OLD_VERSION"; exit 1; }
