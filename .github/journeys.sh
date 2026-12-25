#!/bin/bash
# Runs the journey tests on the connected emulator and collects screenshots.
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global hide_error_dialogs 1 # a crash of the emulator's home screen must not cover the app
adb logcat -c
mkdir -p screens
adb shell am instrument -w -r ${1:+-e class com.reachalarm.JourneyTest#$1} com.reachalarm.test/androidx.test.runner.AndroidJUnitRunner > screens/result.txt
adb pull /sdcard/Pictures/reach/. screens/
adb logcat -d > screens/log.txt
grep -E "^INSTRUMENTATION_STATUS: (test|stack)=|AssertionError|^OK|FAILURES|Process crashed" screens/result.txt | sort -u
grep -q "^OK" screens/result.txt
