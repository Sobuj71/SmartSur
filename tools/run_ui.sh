#!/bin/bash
for d in Music Download Recordings; do adb shell mkdir -p /sdcard/$d; adb push songs/$d/. /sdcard/$d/ >/dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null
adb shell settings put global hide_error_dialogs 1
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant com.sobuj.smartsur android.permission.READ_MEDIA_AUDIO
adb shell pm grant com.sobuj.smartsur android.permission.POST_NOTIFICATIONS
sleep 25
python3 tools/ui_test.py
