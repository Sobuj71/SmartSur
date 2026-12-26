#!/bin/bash
# পুরোনো ও নতুন সংস্করণ পালা করে একই emulator-এ খুলে সময় মাপা
P=com.sobuj.smartsur
sleep 25
for round in 1 2 3; do
  for v in old new; do
    adb install -r -d /tmp/$v.apk >/dev/null
    adb shell pm grant $P android.permission.READ_MEDIA_AUDIO
    adb shell pm grant $P android.permission.POST_NOTIFICATIONS
    adb shell cmd package compile -m speed-profile -f $P >/dev/null
    for i in 1 2 3 4 5 6; do
      adb shell am force-stop $P; sleep 1.5
      T=$(adb shell am start -W -n $P/.MainActivity | sed -n 's/TotalTime: //p' | tr -d '\r')
      [ $i -gt 1 ] && echo "LAUNCH $v $T"
      sleep 4
    done
  done
done
