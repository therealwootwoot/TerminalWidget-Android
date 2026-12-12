#!/usr/bin/env bash
set -euo pipefail
pkg=com.terminalwidget.app
test_step() {
  adb shell am instrument -w -e class "$pkg.UpgradeTest#$1" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee /tmp/instrument.log
  grep -Fq 'OK (1 test)' /tmp/instrument.log
}
launch() {
  echo "Launch and process survival check (API $(adb shell getprop ro.build.version.sdk))"
  adb logcat -c
  adb shell am start -W -n "$pkg/.MainActivity" | grep 'Status: ok'
  sleep 4
  if ! adb shell pidof "$pkg"; then
    echo "Application process missing after launch"
    adb logcat -d -t 1500 > /tmp/rc22-launch-log.txt
    cat /tmp/rc22-launch-log.txt
    adb shell dumpsys activity exit-info "$pkg" || true
    return 1
  fi
}
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
adb install rc21/app/build/outputs/apk/release/app-release.apk
adb install app/build/outputs/apk/androidTest/release/*.apk
test_step seedRc21
launch
adb shell am force-stop "$pkg"
adb install -r app/build/outputs/apk/release/app-release.apk
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if (( api >= 33 )); then
  adb shell pm revoke "$pkg" android.permission.POST_NOTIFICATIONS
  test_step notificationPermission
  adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
fi
launch
test_step verifyUpgrade
test_step notificationPermission
launch
