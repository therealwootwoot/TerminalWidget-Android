#!/usr/bin/env bash
set -euo pipefail
apk=$1
version=$2
code=$3
tools="$ANDROID_HOME/build-tools/35.0.0"
package=$("$tools/aapt" dump badging "$apk" | sed -n '1p')
[[ "$package" == "package: name='com.terminalwidget.app' versionCode='$code' versionName='$version' "* ]]
# Certificate from the previous published APK. Changing this requires a migration.
cert=$("$tools/apksigner" verify --print-certs "$apk" | awk '/certificate SHA-256 digest:/ {print $NF}')
[[ "$cert" == 752758cd021c25ecb3fa56e9055c6a5802a9a76c90cbbafc48d9b46fa9b27b9e ]]
sha256sum "$apk"
