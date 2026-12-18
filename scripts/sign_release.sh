#!/bin/bash
# חתימת גרסה: המפתח החדש של עוזי + שרשרת החלפה מהמפתח הישן (APK Signature Scheme v3, Android 9+).
# כך הגרסה מותקנת מעל הגרסאות הישנות בלי הסרה, וגרסה שחתומה רק במפתח הישן (שהיה ציבורי) לא תותקן מעליה.
# שימוש: sign_release.sh <unsigned.apk> <out.apk>. המפתחות: app/signing/keys.tar.enc, נפתח עם הסוד SIGNING_KEY.
set -euo pipefail
IN="$1"; OUT="$2"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
if [ -n "${SIGNING_KEY:-}" ]; then
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -in app/signing/keys.tar.enc -pass env:SIGNING_KEY | tar x -C "$W"
  REAL=1
else
  [ "${ALLOW_TEST_KEY:-}" = 1 ] || { echo "::error::SIGNING_KEY חסר – אין גרסה"; exit 1; }
  echo "::warning::בלי SIGNING_KEY – חותם במפתחות בדיקה"
  keytool -genkeypair -keystore "$W/old.jks" -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 1000 -dname CN=test-old >/dev/null
  keytool -genkeypair -keystore "$W/new.jks" -storetype PKCS12 -storepass testpass -keypass testpass -alias uzi -keyalg RSA -keysize 3072 -validity 1000 -dname CN=test-new >/dev/null
  printf testpass > "$W/new.pass"
  REAL=0
fi
export NP; NP=$(cat "$W/new.pass")
"$BT/apksigner" rotate --out "$W/lineage" \
  --old-signer --ks "$W/old.jks" --ks-key-alias androiddebugkey --ks-pass pass:android --set-rollback false \
  --new-signer --ks "$W/new.jks" --ks-key-alias uzi --ks-pass env:NP
"$BT/zipalign" -f -p 4 "$IN" "$W/aligned.apk"
"$BT/apksigner" sign \
  --ks "$W/old.jks" --ks-key-alias androiddebugkey --ks-pass pass:android \
  --next-signer --ks "$W/new.jks" --ks-key-alias uzi --ks-pass env:NP \
  --lineage "$W/lineage" --rotation-min-sdk-version 28 --out "$OUT" "$W/aligned.apk"
"$BT/apksigner" verify -v --print-certs "$OUT" | grep -E "Verified using|Signer #1 certificate (DN|SHA-256)|Number of signers" | head -12
if [ "$REAL" = 1 ]; then
  # Android 9+ רואה את המפתח החדש. חייב להתאים ל-ApkCheck.CERT ולטביעה בפניות סניף ובתקציב
  "$BT/apksigner" verify -v --print-certs --min-sdk-version 28 "$OUT" | grep -qi "SHA-256 digest: a2e128d817b076f611f47c6dedb23bde94dedc23b2fdd80061b604a1d920f44d" \
    || { echo "::error::המפתח החדש לא נמצא בחתימה"; exit 1; }
  echo "signed with the real rotated key"
fi
