#!/bin/bash
# בדיקת עדכון על אמולטור: גרסה ישנה (מפתח ישן) → הגרסה החדשה (מפתח חדש + שרשרת) מותקנת מעל בלי הסרה,
# הנתונים נשמרים, וגרסה במפתח הישן לבד כבר לא נכנסת מעליה. בלי הסוד (מפתחות בדיקה) – רק התקנה נקייה והפעלה.
P=com.nahag.app; FAIL=0
ok() { echo "QA PASS: $1"; }
bad() { echo "QA FAIL: $1"; FAIL=1; }
adb uninstall $P >/dev/null 2>&1
if [ "${REAL_KEY:-}" = 1 ]; then
  gh release download baseline-0.1.46 -R "$GITHUB_REPOSITORY" -p Nahag.apk -O /tmp/old.apk --clobber || { bad "download old release"; exit 1; }
  adb install /tmp/old.apk >/dev/null && ok "old version (old key) installed" || bad "old version install"
  adb shell "run-as $P sh -c 'mkdir -p files && echo keep > files/upgrade_marker'" && ok "marker written in old version"
  adb install -r Nahag.apk 2>&1 | tail -1 | grep -q Success && ok "new key installs OVER the old version (no uninstall)" || bad "upgrade over old key failed"
  adb shell dumpsys package $P | grep -E "versionName|signatures|pastSigningCertificates" | head -6 | sed 's/^/QA INFO: /'
  # הגרסה החדשה לא debuggable – בודקים את הקובץ דרך root של האמולטור
  adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
  adb shell ls /data/data/$P/files/upgrade_marker >/dev/null 2>&1 && ok "data kept after upgrade" || bad "data lost after upgrade"
  adb install -r -d /tmp/old.apk 2>&1 | tail -1 | grep -q Success && bad "old-key APK installed over the new one" || ok "old key alone can no longer replace the app"
else
  echo "QA INFO: no SIGNING_KEY – test keys, upgrade path not checked"
  adb install Nahag.apk 2>&1 | tail -1 | grep -q Success && ok "signed release installs" || bad "signed release install"
fi
adb shell am start -W -n $P/.MainActivity | grep -q "Status: ok" && ok "release build launches" || bad "release build launch"
sleep 5
adb shell pidof $P >/dev/null && ok "still running after 5s" || bad "crashed after launch"
adb logcat -d -t 3000 | grep -A8 "FATAL EXCEPTION" | grep -q "$P" && bad "crash in release build" || ok "no crash (release)"
exit $FAIL
