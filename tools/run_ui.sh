#!/bin/bash
adb shell settings put global hide_error_dialogs 1
adb install -r app/build/outputs/apk/debug/app-debug.apk
sleep 30
until adb shell ls /sdcard/Android >/dev/null 2>&1; do sleep 2; done
for d in Music Download Recordings; do adb shell mkdir -p /sdcard/$d; adb push songs/$d/. /sdcard/$d/; done
adb shell 'for f in /sdcard/Music/*.mp3 /sdcard/Download/*.mp3; do content call --uri content://media --method scan_file --arg "$f" >/dev/null; done'
adb shell content call --uri content://media --method scan_volume --arg external_primary
sleep 5
adb shell content query --uri content://media/external/audio/media --projection title:is_music:duration
adb shell pm grant com.sobuj.smartsur android.permission.READ_MEDIA_AUDIO
adb shell pm grant com.sobuj.smartsur android.permission.POST_NOTIFICATIONS
python3 tools/ui_test.py
