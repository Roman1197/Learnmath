#!/usr/bin/env bash
# Запускает сквозной тест и забирает снимки экрана, даже если тест упал.
set -u
PKG=io.github.roman1197.learnmath
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee result.txt
adb pull "/sdcard/Android/data/$PKG/files/shots" . || mkdir -p shots
adb logcat -d > shots/logcat.txt
cp result.txt shots/
grep -E ' (Sync|LiveService|Store|AndroidRuntime|WM-[A-Za-z]+) *:' shots/logcat.txt | tail -60
grep -q '^OK (' result.txt
