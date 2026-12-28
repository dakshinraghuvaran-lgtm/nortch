#!/bin/bash
# Opens the finished APK on an Android emulator (on GitHub) and looks whether it's really there.
set -e
api=$1; apk=$2
# (Its two tools don't agree by themselves on where the emulator's phone is kept.)
export ANDROID_AVD_HOME=$HOME/avd; mkdir -p "$ANDROID_AVD_HOME"
bin=$ANDROID_HOME/cmdline-tools/latest/bin
yes | "$bin/sdkmanager" --licenses > /dev/null 2>&1 || true
"$bin/sdkmanager" "system-images;android-$api;default;x86_64" emulator platform-tools > /dev/null
echo no | "$bin/avdmanager" create avd -n t -k "system-images;android-$api;default;x86_64" --force > /dev/null
"$ANDROID_HOME/emulator/emulator" -avd t -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 > emulator.log 2>&1 &
adb=$ANDROID_HOME/platform-tools/adb
phone=$!
trap 'code=$?; [ $code = 0 ] || tail -40 emulator.log; kill $phone 2>/dev/null' EXIT
sleep 8; kill -0 $phone
timeout 300 "$adb" wait-for-device
timeout 300 bash -c "until [ \"\$($adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')\" = 1 ]; do sleep 2; done"
sleep 10
"$adb" install "$apk"
"$adb" logcat -c || true
"$adb" shell am start -W -n com.nortch.two/.MainActivity
see() { "$adb" shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; "$adb" shell cat /sdcard/ui.xml 2>/dev/null; }
ok=
for i in $(seq 20); do sleep 3; if see | grep -q "A place for two"; then ok=1; break; fi; done
"$adb" logcat -d | grep -A25 -E "FATAL EXCEPTION|ANR in com.nortch" || true
"$adb" logcat -d -s OnlyUs:V | tail -20
[ -n "$ok" ] || { echo "The first screen never showed on Android $api"; see | head -c 3000; exit 1; }
# A wrong sign-in: Firebase itself has to answer in this build.
"$adb" shell pidof com.nortch.two
echo "Opens on Android $api"
