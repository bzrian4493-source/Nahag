# נהג (Nahag) – עוזר קולי לנהיגה

אפליקציית Android: לוחצים על כפתור גדול → מדברים בעברית → Gemini (חינם, ברירת מחדל) או Claude (בתשלום) עונה בקול.
המשתמש עובד **מהטלפון בלבד**, רוצה תשובות **בעברית**, קצרות, צעד אחר צעד.

## בנייה
- Kotlin 1.9.22 + Jetpack Compose (BOM 2024.02.00, compiler 1.5.10), AGP 8.2.2, Gradle 8.4, JDK 17.
- minSdk 26, targetSdk 34. אין Android SDK בסשן – הבנייה רק ב-GitHub Actions (`.github/workflows/build.yml`).
- כל push ל-main → Release `build-N` עם `Nahag.apk`. גרסה `0.1.N` אוטומטית. **לא לשנות את שם התג/הקובץ** – העדכון באפליקציה תלוי בהם.
- **לא ליצור מחדש** את `app/nahag-debug.keystore` – אחרת אי אפשר להתקין מעל הגרסה הקיימת.
- לפני כל push לכתוב מחדש את `RELEASE_NOTES.md` (2–5 שורות בעברית).
- שינוי גרסת Kotlin מחייב שינוי תואם של `kotlinCompilerExtensionVersion`.

## מבנה (`app/src/main/java/com/nahag/app/`)
- `MainActivity.kt` – מצבים (IDLE/LISTENING/THINKING/SPEAKING), סבב שיחה, אישור קולי `confirmByVoice`.
- `Screens.kt` – Compose: מסך ראשי (כפתור עגול) + מסך הגדרות. RTL מאולץ.
- `SpeechInput.kt` – SpeechRecognizer, `he-IL`, Main thread בלבד.
- `Speaker.kt` – TextToSpeech עברית, `speak()` מחכה לסוף, מנמיך מוזיקה (audio focus duck).
- `ChatEngine.kt` – בסיס משותף: system prompt, הרצת כלים + אישור קולי (`executeTool`).
- `GeminiEngine.kt` – Gemini `generateContent` + function calling. שומר את תוכן המודל כמו שהוא (thoughtSignature).
  כלי בלי פרמטרים נשלח בלי `parameters`.
- `ClaudeEngine.kt` + `ClaudeClient.kt` – Claude `/v1/messages` + tool use.
- כל הרשת: HttpURLConnection + org.json (בלי ספריות). היסטוריה בזיכרון, 24 הודעות.
- `Tools.kt` – ממשק `AssistantTool` + רשימת `Tools.ALL`.
- `Updater.kt` – עדכון מתוך האפליקציה: GitHub API `releases/latest` (תג `build-N` מול versionCode),
  הורדה ל-`cache/updates/`, התקנה דרך FileProvider (`${applicationId}.files`) + `REQUEST_INSTALL_PACKAGES`.
  בדיקה שקטה בכל פתיחה → פס ירוק במסך הראשי; גם כפתור במסך ההגדרות.
- `Prefs.kt` – SharedPreferences `nahag`: `provider` (gemini/claude), `gemini_key`, `gemini_model`,
  `api_key`+`model` (Claude), `speech_rate`.

## כללים קבועים
- **המשתמש לא רוצה לשלם.** ברירת המחדל Gemini עם מפתח AI Studio בלי Billing = חינם (מכסה יומית). לא להוסיף שום דבר שדורש תשלום בלי לשאול.
- **כל פעולה שיוצאת החוצה (SMS, חיוג, הודעה) = `needsConfirmation = true`** + `confirmationPrompt`.
  ברירת מחדל באישור היא "לא". אסור לעקוף.
- תשובות קצרות וטקסט נקי להקראה (ה-system prompt + `Speaker.cleanForSpeech`).
- כלי חדש: מחלקה שמממשת `AssistantTool` → להוסיף ל-`Tools.ALL` → הרשאות במניפסט + בקשה בזמן ריצה.

## מפת דרכים
1. ✅ שלד: כפתור → דיבור → Gemini/Claude + tools → הקראה.
2. שיחות / SMS / ניווט Waze (`waze://?q=...`) + שיחות נכנסות בקול (מי מתקשר → "ענה"/"דחה")
   + מענה אוטומטי "אני נוהג, אחזור אליך" (ניתן לכיבוי).
3. תזכורות ויומן.
4. מילת הפעלה + הפעלה אוטומטית בחיבור לבלוטוס של הרכב (Foreground Service),
   כיבוי אוטומטי בניתוק, הפעלה מכפתור הקול בהגה (MediaSession).
5. הקראת הודעות נכנסות ומענה (NotificationListenerService):
   סיכום הודעות שהצטברו, תשובה עם זמן הגעה ("אני בדרך" + ETA),
   בחירת אפליקציות להקראה, מצב פרטיות (רק שם השולח), שעות שקטות.

## רעיונות להמשך
- יעדים קבועים (בית/עבודה) בהגדרה ראשונה → "סע הביתה".
- שליטה במוזיקה ("תעביר שיר", "תנמיך").
- שיחה רציפה: אחרי תשובה להקשיב שוב כמה שניות.
- "איפה חניתי?" – שמירת מיקום בניתוק הבלוטוס.
- שאלות על הדרך לפי מיקום ("מה מעניין בעיר הזאת?").
