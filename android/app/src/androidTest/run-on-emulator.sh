#!/bin/bash
# Installs the app and its tests, runs them and copies the pictures out.
# Not through Gradle, which removes the app, and the pictures with it, right after the tests.
set -u
app=in.saajhakhata.app
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell cmd locale set-app-locales $app --locales hi-IN || true # Android 13 and later

adb logcat -c
adb shell am instrument -w $app.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt
adb pull /sdcard/Android/data/$app/files/screens screens || true
# TEMPORARY: small copies in the log, removed before merging
pip install -q pillow >/dev/null 2>&1
python3 - <<'PY'
import glob,base64,io
from PIL import Image
for f in sorted(glob.glob('screens/*.png')):
    im=Image.open(f).convert('RGB'); im.thumbnail((420,900)); b=io.BytesIO(); im.save(b,'JPEG',quality=60)
    print('SHOT',f.split('/')[-1],base64.b64encode(b.getvalue()).decode())
PY
grep -q '^OK (' result.txt || { adb logcat -d -s AndroidRuntime:E TestRunner:E | tail -80; exit 1; }
