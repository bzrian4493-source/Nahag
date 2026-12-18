#!/bin/bash
# בדיקות עוזר דיגיטלי על אמולטור: בחירת עוזי, חזרה לעוזר הקודם, מסך כבוי/נעול, הדלקה מחדש, מעבד.
# רץ מ-qa.yml אחרי בדיקות העשן. המיקרופון באמולטור מחזיר שקט – זיהוי הקול עצמו נבדק ב-VoiceWakeTest.
P=com.nahag.app; ROLE=android.app.role.ASSISTANT; FAIL=0
ok() { echo "QA PASS: $1"; }
bad() { echo "QA FAIL: $1"; FAIL=1; }
check() { local n="$1"; shift; for i in $(seq 1 "${T:-20}"); do if eval "$@" >/dev/null 2>&1; then ok "$n"; return 0; fi; sleep 1; done; bad "$n"; adb shell dumpsys activity activities | grep -E "ResumedActivity" | head -3; return 1; }
sec() { adb shell settings get secure "$1" | tr -d '\r'; }
svc() { adb shell dumpsys activity services $P/.VoiceWakeService | grep -q "isForeground=true"; }
rec() { adb shell dumpsys audio | sed -n '/RecordActivityMonitor/,/^$/p' | grep "pack:$P" | tail -1; }
mic_on() { adb shell appops get $P RECORD_AUDIO | grep -q "running"; }
mic_off() { ! mic_on; }

adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
python3 - <<'PY'
import random, struct
random.seed(1)
for i in range(5):
    x = open(f'app/src/androidTest/assets/ok{i % 2}.pcm', 'rb').read()
    n = lambda k: b''.join(struct.pack('<h', int(random.gauss(0, 8))) for _ in range(k))
    open(f'/tmp/vw{i}.pcm', 'wb').write(n(10000) + x + n(10000))
open('/tmp/nahag.xml', 'w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><boolean name=\"voice_wake\" value=\"true\" /></map>\n")
PY
adb shell run-as $P mkdir -p files/voice_wake shared_prefs
for i in 0 1 2 3 4; do adb push /tmp/vw$i.pcm /data/local/tmp/ >/dev/null; adb shell "cat /data/local/tmp/vw$i.pcm | run-as $P sh -c 'cat > files/voice_wake/$i.pcm'"; done
adb push /tmp/nahag.xml /data/local/tmp/ >/dev/null; adb shell "cat /data/local/tmp/nahag.xml | run-as $P sh -c 'cat > shared_prefs/nahag.xml'"

PREV=$(adb shell cmd role get-role-holders $ROLE | tr -d '\r[] '); REC=$(sec voice_recognition_service)
echo "QA INFO: previous assistant='$PREV' recognizer='$REC'"

echo "--- 1. select Uzi (app never opened)"
adb shell cmd role add-role-holder $ROLE $P
check "Uzi is the bound assistant" '[[ "$(sec voice_interaction_service)" == *UziInteractionService* ]]'
check "system bound the service" 'adb shell dumpsys activity services $P/.UziInteractionService | grep -q "ServiceRecord"'
[ "$(sec voice_recognition_service)" = "$REC" ] && ok "phone speech recognizer unchanged" || bad "speech recognizer changed to $(sec voice_recognition_service)"
check "wake listening started by the system, without opening the app" svc
check "microphone really recording" mic_on
echo "QA INFO: $(rec)"; rec | grep -q "silenced:true" && bad "mic silenced" || ok "mic not silenced"

echo "--- 2. assist button"
adb shell input keyevent 3; sleep 1; adb shell input keyevent 219 # KEYCODE_ASSIST – אותו מסלול כמו לחיצה ארוכה על הכפתור
check "assistant window opens" 'adb shell dumpsys activity activities | grep -q "ResumedActivity.*AssistActivity"'
adb shell input keyevent 4; sleep 2

echo "--- 3. screen off / charging policy"
adb shell dumpsys battery unplug; adb shell input keyevent 223
T=30 check "screen off, unplugged: microphone released" mic_off
adb shell dumpsys battery reset; adb shell dumpsys battery set ac 1; adb shell dumpsys battery set status 2
T=40 check "screen off, charging: microphone open" mic_on
adb shell input keyevent 224; adb shell dumpsys battery unplug
T=30 check "screen on again: microphone open" mic_on

echo "--- 4. locked with PIN"
adb shell locksettings set-pin 1234; adb shell input keyevent 223; sleep 2; adb shell input keyevent 224; sleep 2
adb shell dumpsys window | grep -E "isKeyguardShowing|mKeyguardShowing|KeyguardShowing" | head -3
adb shell input keyevent 219
check "assistant window opens above the lock screen" 'adb shell dumpsys activity activities | grep -q "ResumedActivity.*AssistActivity"'
adb shell dumpsys trust | grep -q "deviceLocked=1" && ok "device stayed locked" || bad "device not locked"
adb shell input keyevent 4; adb shell locksettings clear --old 1234; sleep 1; adb shell input keyevent 82

echo "--- 5. CPU while waiting in a quiet room"
PID=$(adb shell pidof $P | tr -d '\r'); cpu() { adb shell cat /proc/$PID/stat | awk '{print $14+$15}'; }
A=$(cpu); sleep 60; B=$(cpu); echo "QA INFO: CPU in 60s: $(( (B-A) )) ticks (100 ticks = 1s of one core; emulator, indicative only)"

echo "--- 6. reboot"
adb reboot; sleep 5; adb wait-for-device; for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 10; adb shell input keyevent 82
T=60 check "after reboot: Uzi still the assistant" '[[ "$(sec voice_interaction_service)" == *UziInteractionService* ]]'
T=90 check "after reboot: listening is back without opening the app" svc
T=20 check "after reboot: microphone really recording" mic_on
echo "QA INFO: $(rec)"; rec | grep -q "silenced:true" && bad "mic silenced after reboot" || ok "mic not silenced after reboot"
[ "$(sec voice_recognition_service)" = "$REC" ] && ok "recognizer unchanged after reboot" || bad "recognizer is $(sec voice_recognition_service)"

echo "--- 7. back to the previous assistant"
if [ -n "$PREV" ]; then adb shell cmd role add-role-holder $ROLE $PREV; else adb shell cmd role remove-role-holder $ROLE $P; fi
check "Uzi no longer the assistant" '[[ "$(sec voice_interaction_service)" != *UziInteractionService* ]]'
echo "QA INFO: assistant now='$(adb shell cmd role get-role-holders $ROLE | tr -d '\r')' vis='$(sec voice_interaction_service)'"
adb shell am start -n $P/.MainActivity >/dev/null
check "wake listening still works when another assistant is selected" svc
check "microphone open" mic_on
adb shell am start -a com.nahag.app.WIDGET_LISTEN -n $P/.MainActivity >/dev/null && ok "shortcut action opens"
adb shell dumpsys shortcut $P | grep -q "id=talk" && ok "launcher shortcuts registered" || bad "shortcuts missing"

adb logcat -d -t 8000 | grep -A12 "FATAL EXCEPTION" | grep -B2 -A10 "$P" && bad "crash found" || ok "no crash"
adb shell run-as $P cat files/diag.log | tail -25 | sed 's/^/QA LOG: /'
exit $FAIL
