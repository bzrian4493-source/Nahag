# עוזי (לשעבר "נהג", Nahag) – עוזר קולי אישי

**שם האפליקציה למשתמש: עוזי** ("היי עוזי"; "היי נהג" עדיין מעיר). שם הקוד, הריפו, החבילה `com.nahag.app`, התג `build-N`
והקובץ `Nahag.apk` נשארים – **אסור לשנות** (עדכון באפליקציה + החיבור לפניות סניף תלויים בהם).

אפליקציית Android: לוחצים על כפתור גדול → מדברים בעברית → נהג עונה בקול.
**שני מצבים שעובדים יחד:** פקודות מובנות (בלי אינטרנט, תמיד נבדקות ראשונות) ← ואם לא זוהתה פקודה –
בינה מלאכותית (Gemini חינם כברירת מחדל, או Claude בתשלום), רק אם מופעלת בהגדרות ויש אינטרנט.
המשתמש עובד **מהטלפון בלבד**, רוצה תשובות **בעברית**, קצרות, צעד אחר צעד.

## בנייה
- Kotlin 1.9.22 + Jetpack Compose (BOM 2024.02.00, compiler 1.5.10), AGP 8.2.2, Gradle 8.4, JDK 17.
- minSdk 26, targetSdk 34. אין Android SDK בסשן – הבנייה רק ב-GitHub Actions (`.github/workflows/build.yml`).
- כל push ל-main → Release `build-N` עם `Nahag.apk`. גרסה `0.1.N` אוטומטית. **לא לשנות את שם התג/הקובץ** – העדכון באפליקציה תלוי בהם.
- **גרסאות בסיס שמורות:** ענף `baseline-*` (push של הענף; פוש של תגים חסום בסשן) → Release קבוע עם Nahag.apk, לא latest ולא נמחק בניקוי (שומר רק 10 `build-*`).
  בסיס נוכחי: `baseline-0.1.46` (משימות בקול, מודלי גיבוי Gemini). חזרה אליו = להתקין מה-Release (גרסה נמוכה יותר → צריך להסיר קודם).
- **QA (בדיקות):** `app/src/test` – `LogicTest` (מספרים, ספירה, זמנים, משימות, מילת הפעלה) + `CommandsTest` (Robolectric: ניתוב
  `LocalCommands.handle` – מה מקומי ומה ל-AI). רצים ב-`build.yml` לפני הבנייה: נכשלו = אין Release. `qa.yml` (כל push): בדיקות יחידה +
  Lint + `SmokeTest` על אמולטור API 34 (`app/src/androidTest`: פתיחה, כל כרטיסי ההגדרות, חזרה לבית, `HudScreen`, `GlassesHud`).
  בבדיקות Compose: `mainClock.autoAdvance = false` (אנימציות אינסופיות) ולחיצות ב-`performSemanticsAction(OnClick)`. בהפעלה ראשונה
  (בלי מפתח AI) נפתחות ההגדרות לבד. **כל באג שמשתמש מדווח → משפט חדש ב-`CommandsTest`.** תוצאות: לוג ה-job (ארטיפקטים חסומים בסשן).
  push עם `[skip ci]` + `gh workflow run qa.yml` = הרצת QA בלי Release חדש.
- **חתימה (מ-0.1.100):** המפתח הישן (`nahag-debug.keystore`, סיסמה android) היה ציבורי → הוחלף **בלי הסרה** ב-APK Signature Scheme v3 rotation
  (`scripts/sign_release.sh`: `apksigner rotate` ישן→חדש, `--set-rollback false`, `--rotation-min-sdk-version 28`). שני המפתחות ב-`app/signing/keys.tar.enc`
  (AES-256, נפתח עם הסוד `SIGNING_KEY` ב-GitHub; למשתמש יש עותק של הסיסמה). Release = `assembleRelease` + החתימה; debug = מפתח זמני (בדיקות בלבד).
  תעודה חדשה SHA-256 `A2E128D8…F44D` (`ApkCheck.CERT`) – אותה טביעה ב-BranchInbox `NahagBridge.NAHAG_CERT` וב-family-budget `UziBridge.UZI_CERT`
  (`hasSigningCertificate` מכיר שרשרת). **לא ליצור מפתח חדש ולא לשנות את keys.tar.enc** – אחרת אין עדכון בלי הסרה. אסור keystore/סיסמאות בריפו (`.gitignore`).
- **פרסום:** build.yml יוצר `build-N` כ-prerelease; `qa.yml` → job `promote` מסמן latest רק אחרי בדיקות יחידה + אמולטור (כולל `qa_upgrade.sh`:
  baseline-0.1.46 במפתח ישן → החדשה מעל, הנתונים נשארים, הישנה לא נכנסת מעליה). אמולטור נכשל = אין עדכון למשתמש (Re-run).
- לפני כל push לכתוב מחדש את `RELEASE_NOTES.md` (2–5 שורות בעברית).
- שינוי גרסת Kotlin מחייב שינוי תואם של `kotlinCompilerExtensionVersion`.

## מבנה (`app/src/main/java/com/nahag/app/`)
- `Assistant.kt` – **המוח, סינגלטון לכל האפליקציה** (`Assistant.get(ctx)`, לא תלוי במסך): מצבים
  (IDLE/LISTENING/THINKING/SPEAKING), סבב שיחה + שיחה רציפה (`followUpSeconds`), אישור קולי `confirmByVoice`,
  ניתוב `respond()` (מובנה → AI), לולאת מילת הפעלה במצב נהיגה (`wakeLoop`, זיהוי על המכשיר ב-Android 12+ ואז
  `EXTRA_PREFER_OFFLINE`; מושהית בשיחת טלפון). `launchTurn` – סבב אחד בכל פעם, בסוף מחזיר את מילת ההפעלה.
  **מצב רציף (Android 13+):** `speech.listenSegmented` – סשן Segmented אחד עד 5 דק' (`EXTRA_SEGMENTED_SESSION` =
  MINIMUM_LENGTH), כל קטע → `WakeWord.match`; בלי "רענון" אחרי כל משפט. `segmentedOk` נכבה לבד ל-5 דק' (3 סגירות מהירות / 3 שגיאות; סגירה אחרי דקה = סוף סשן רגיל של Google) → הלולאה הרגילה.
  **הזיהוי של Google עוצר את המוזיקה בכל פתיחה** (הוכח ביומן: "מוזיקה נעצרה" בכפולות של 12 ש' = `maxMs` של הלולאה הרגילה): כשמתנגנת מוזיקה הלולאה הרגילה מושהית,
  והרציפה מושהית אחרי 2 עצירות (`onMusicStopped` מ-Hub, `musicHits`, מתאפס בכל נסיעה); אם VoiceWake רץ – עובר אליו. ביומן: "מצב רציף פעיל/לא נתמך".
  בלולאת ההמתנה `muteBeep` (`quiet_wake`, ברירת מחדל כן) משתיק STREAM_SYSTEM/NOTIFICATION, ו-MUSIC רק אם לא התנגנה
  מוזיקה ב-3 הדק' האחרונות (`musicLikely`: isMusicActive או `Live.track.playing`; בין שירים isMusicActive נהיה false לרגע – גרם ל"מוזיקה נכבית" בנהיגה),
  `guardMusic` (כל 2ש' ב-shouldStop) מחזיר קול אם התחילה מוזיקה; ומחזיר ב-finally של כל הקשבה. ביומן: "🎵 מוזיקה נעצרה" בנהיגה; `quickEmpty` – השהיה הולכת וגדלה כשההקשבה נגמרת מהר בלי דיבור.
- `WakeWord.kt` – זיהוי "היי עוזי" בטקסט + הבקשה שאחריו. "עוזי" לבד מעיר רק כמילה ראשונה (`SOLO`); "נהג" חייב פנייה (היי/הי).
  הקשבה רגילה: מפסיקה אחרי 6ש' בלי דיבור; `SpeechInput` מבקש סוף אחרי 1.2ש' שקט.
- `DriveService.kt` – מצב נהיגה: Foreground Service (microphone; specialUse רק כגיבוי כשאנדרואיד חוסם),
  MediaSession לכפתור Play/Pause (רבע שנייה שקט כדי לקבל את הכפתורים), התראה "לחץ להפעלה" כשאי אפשר לבד.
  `CarBluetoothReceiver` – ACL_CONNECTED/DISCONNECTED של הרכב שנבחר → `carConnected()` (פותח את המסך אם יש
  SYSTEM_ALERT_WINDOW, אחרת מנסה שירות / התראה) / עצירה.
- `MainActivity.kt` – מסך בלבד: הרשאות, הגדרות, עדכון, intent של כפתור הקול בהגה (`VOICE_COMMAND`,
  `VOICE_SEARCH_HANDS_FREE`) ו-`ACTION_AUTO_DRIVE`. singleTask, נפתח גם מעל מסך נעילה בהפעלה אוטומטית.
- **שני מצבים** (MainActivity בוחר לפי `assistant.driveMode`): 🚗 נהיגה = `MainScreen` (דשבורד, DriveService ברקע,
  נפתח לבד בחיבור לרכב) – "היי עוזי" כאן תמיד, ובמצב בית רק כשעוזי פתוח על המסך (`wake_daily`, ברירת מחדל כן; `setScreenVisible` מ-MainActivity onResume/onPause, `wakeAllowed`) / 🏠 עוזר יומי = `DailyScreen` (ברכה לפי שעה, `assistant.history` בבועות,
  הצעות, הקלדה → `DashActions.onAsk` → `startTurn(firstText)` בלי צורך במיקרופון, כפתור "עבור למצב נהיגה").
- `Screens.kt` – Compose: מצב נהיגה = **דשבורד נהיגה** (שחור-זהב, `GoldOrb`): `NavCard` (35%, זהב; בניווט – בסגנון Android Auto: חץ, מרחק, הוראה, רחוב + פס הגעה/נותר, מ-`NavText.parse` ב-Messages.kt) / `ChatCard` (33%, שמפניה) /
  `MusicCard` (מג'נטה, פקדים תמיד LTR) + `VoiceBar` למטה (מיקרופון קטן, מצב נהיגה, הגדרות). לרוחב: ניווט משמאל,
  וואטסאפ+מוזיקה מימין. `VoiceSheet` עולה מלמטה כשמדברים עם נהג (נשאר 7 שניות אחרי תשובה), `IncomingSheet` –
  הודעה חדשה: השמע/השב/התעלם (נעלם אחרי 25 שניות). כל הפעולות דרך `DashActions` (MainActivity).
  "כפתור ענק" = כל המסך לוחץ, בלי כרטיסים. מסך הגדרות (כולל כתובות בית/עבודה, "ידיים חופשיות"). RTL מאולץ.
- `Hub.kt` – `NahagNotificationListener` (גישה להתראות, המשתמש מאשר פעם אחת; Android 13+ באפליקציה מקובץ צריך
  "אפשר הגדרות מוגבלות"): וואטסאפ (MessagingStyle → `Live.messages`/`unread`/`incoming`, תשובה דרך RemoteInput של
  ההתראה – **רק אחרי אישור קולי** ב-`Assistant.replyByVoice`), ניווט מהתראת Google Maps/Waze (כותרת/טקסט/חץ =
  largeIcon), מוזיקה (MediaSessionManager → `Live.track`, שליטה ב-transportControls; בלי סשן – `Music.run`).
  `Live` = מצב Compose גלובלי לדשבורד.
- `Agenda.kt` – תזכורות (`Reminders`: JSON ב-SharedPreferences `reminders`, AlarmManager exact → `ReminderReceiver`
  → התראה + בקול במצב נהיגה; `BootReceiver` מתזמן מחדש), יומן (`Agenda`: CalendarContract Instances / הוספה ליומן
  הראשי, READ/WRITE_CALENDAR – "חבר יומן" ב-`TodayCard`), `HebrewTime.parse` ("מחר בשמונה", "בעוד חצי שעה",
  "ביום חמישי בשלוש וחצי", 1–6 בלי "בבוקר" = אחה"צ), כלים: set_reminder / list_reminders / cancel_reminder (אישור) /
  get_agenda / add_calendar_event (אישור). ה-system prompt כולל את התאריך והשעה עכשיו.
- `Notes.kt` – פתקים ורשימת קניות (`Lists`: JSON ב-SharedPreferences `lists_v1`, `ListKind` SHOPPING/NOTES,
  פריט שסומן = done, `splitItems` מפצל "חלב ולחם וביצים"), כלים: add_to_list / get_list / remove_from_list /
  clear_list (אישור). פקודות מובנות ב-`LocalCommands.listCommand` (לפני היומן): "תוסיף X לרשימת הקניות", "צריך לקנות X",
  "קניתי X", "מה ברשימה", "תרשום פתק…", "תמחק את הרשימה". מסך `ListsScreen` (קניות/פתקים) נפתח מ-`ListsRow` בעוזר היומי.
- `Tasks.kt` – **משימות וסדר יום** (המשתמש רוצה עוזר אישי מקצועי לניהול היום): `Task` (text, day yyyyMMdd/"" , minute, important,
  done, reminderId) ב-`tasks_v1`; פתוחות מימים קודמים נחשבות להיום ("מאתמול"); עם שעה → גם `Reminders.add`. `Tasks.parse` (היום/מחר/
  מחרתיים/ביום X/בלי תאריך, שעה דרך `HebrewTime`, "חשוב/דחוף"). `dayPlan` = יומן+תזכורות+משימות לפי שעה. `briefLine` נכנס ל-`Agenda.summary`
  (בוקר / "מה יש לי היום"), `eveningLine` לסיכום הערב. כלים: add_task / list_tasks / complete_task / move_task / delete_task (אישור) / day_plan.
  פקודות: `LocalCommands.taskCommand` (לפני תזכורות; הוספה על הטקסט עם פסיקים – כמה משימות). מסך `TasksScreen` (שורת "משימות היום"
  ב-`GlanceCard` → `DashActions.onOpenTasks`), ווידג'ט מציג משימות בשורת "היום".
- `PhotoTask.kt` – **משימת תמונה מ"תמונות עבודה"** (`com.shlomi.workphotos`, Issue #6): `PhotoTaskActivity` מיוצאת מקבלת
  `com.nahag.app.action.CREATE_PHOTO_TASK` (רק לפי בחירת שלומי; אימות מקור/סוג/מועד ב-`PhotoTasks.validate`), מעתיקה את התמונה
  ל-`filesDir/photo_tasks`, ויוצרת משימה רגילה ב-`Tasks` (שדות `photo`/`photoType`/`photoNote`, תזכורת ב-due). כרטיס במסך הבית +
  תמונה ממוזערת ב-`TasksScreen`; מחיקת משימה מוחקת את הקובץ, "בוצע" שומר עד ניקוי 14 הימים. אפס טוקנים, שום שליחה ללקוח.
- `Persona.kt` – **אישיות עוזר-על** (בהשראת ג'ארוויס, בלי שם/לוגו של מארוול): `persona_on` (ברירת מחדל כן), `user_title` ("אדוני";
  `addr` = ", אדוני"), `driveReady`/`thanks`/`intro`, `promptAddon` נכנס ל-SYSTEM_PROMPT. `statusReport` ("דוח מצב"/"סטטוס": הודעות, שיחות,
  סניף, פגישה הבאה, משימות, ספירה פתוחה, מזג אוויר עד 5ש', סוללה) + כלי status_report. הגדרות: `PersonaSettings`.
- `CashCount.kt` – **ספירת מזומן בקול**: `HebNum.parse` (מספרים בעברית), `parseItems` ("שלוש של מאתיים, חמש של מאה", "ועוד 350"),
  `command` (נבדק ראשון ב-`LocalCommands.handle`, על הטקסט הגולמי): "ספירת מזומן" → הוספות → "כמה יצא" / "טעות" / "סיים ספירה"
  (שומר ב-`cash_history`, מסמן משימת "ספירת מזומן" כבוצעה). `Action.CONTINUE` → עוזי ממשיך להקשיב (12ש') גם בלי שיחה רציפה.
- **מסך הבית (build מ-19.12.2026, Issue #1):** מסך אחד בלי גלילה (גלילה רק כגיבוי לפונט ענק): כותרת קומפקטית → `HomeStatusStrip` (שעה, סוללה, הודעות,
  פניות **דחופות בלבד**, משימות; FlowRow) → `NextBlockCard` (הבא/עכשיו מ-`DayPlan`, הודעה אחת כשאין; שורת `LeaveAlert.homeLine`: בלוק עבודה → כתובת/מקום עבודה,
  בלוק ילדים/איסוף → מקום שמור "איסוף"/"גן"/"ילדים", או פגישה עם מיקום; OSRM בלי פקקים, גשם +10 דק', מטמון 10 דק') → `HomeGrid` 2x2 (`MiniCard`) →
  `BridgeCards` (Muse: תשובה מחכה/משימה בעבודה → "מה מיוז ענה"; תקציב: `budgetShort` מתשובת `summary`, לחיצה → "תרשום הוצאה" → "כמה ועל מה?") →
  `QuickChips` (LazyRow שיוצא מהשוליים). בשיחה – הגריד מתחלף ב-3 ההחלפות האחרונות + "חזרה למסך הבית". **"הוצאת היום" עוד לא קיים בגשר התקציב.**
- עוזר יומי עתידני: `HudBackdrop` (רשת + טבעות מסתובבות ברקע), כותרת עם `Persona.addr` + `SystemsLine` ("כל המערכות פועלות"),
  `HudStatusPanel` (שעה גדולה, סוללה/הודעות/משימות/פניות, קו סריקה), `Modifier.hudCorners` (פינות זוהרות), כדור 96dp.
- `GoldOrb` = כדור HUD: טבעת מקטעים + טבעת שנתות מסתובבות, קשת `HoloCyan`, מגיב ל-`Live.micLevel` (מ-`onRmsChanged`) ולדיבור.
- **מסך הגדרות** (`SettingsScreen`): רקע כהה + `HudGridStatic`, קבוצות (`SettingsGroupLabel`: עוזי / בדרכים / היום שלי / מערכת) של
  `SettingsSection` מתקפלים (אחד פתוח בכל פעם), כל אחד עוטף את ה-*Settings הקיים (בלי כותרת פנימית משלו). כפתור "סיום" זהוב.
- `HudScreen.kt` – **מצב HUD לשמשה**: `Hud.on` (פקודות "מצב שמשה"/"מצב HUD", כפתור 🪟 ב-`VoiceBar`, יציאה ✕/חזור/"צא ממצב שמשה"),
  `MainScreen` מציג `HudScreen` במקום הדשבורד: שחור, ניווט ענק (`NavText.parse`, חץ צבוע זהב) או שעון, הפוך אנכית (`hud_mirror`) כדי
  שההשתקפות בשמשה תהיה ישרה (טלפון על הדשבורד, החלק העליון לשמשה), בהירות מלאה + מסך דלוק. הכפתורים (🎤/מראה/יציאה) לא הפוכים,
  נעלמים אחרי 5ש' וחוזרים בנגיעה.
- דשבורד נהיגה בסגנון HUD רגוע: `HudGridStatic` (רשת בלי תנועה), `DashCard` עם `hudCorners`, "כל המערכות פועלות" ב-`ClockHeader`.
- `PlaceMemory.kt` – `PlaceAlerts`: תזכורות לפי מקום ("תזכיר לי כשאגיע לסניף…", `place_alerts_v1`), מקומות שמורים ("תשמור את המקום
  הזה בתור סניף", "זה הסניף", `places_v1`), בית/עבודה מהכתובות (`Morning.geocode`). `onArrive` – בניתוק מהרכב (תמיד, thread מ-
  `CarBluetoothReceiver`), מיקום אחרון ≤15 דק', רדיוס 350 מ' → התראה + בקול; בעבודה/סניף גם משימות היום (פעם ביום).
  `Memory`: זיכרון אישי ("תזכור ש…", "מה אתה זוכר על…", "תשכח…" באישור, `memory_v1`, 40 אחרונים נכנסים ל-SYSTEM_PROMPT).
  כלים: remember_fact, place_reminder. פקודות: ב-`LocalCommands.handle` אחרי ספירת מזומן (לפני "מה אתה יודע" = עזרה).
- `Glasses.kt` – **משקפי מסך** (VITURE Luma): `Glasses.start` (MainActivity.onCreate) מאזין ל-DisplayManager; מסך PRESENTATION
  מחובר + `glasses_hud` → `HudPresentation` (ComposeView עם ViewTree owners של ה-Activity) מציג `GlassesHud`: שעה/מצב/סוללה, במרכז
  ספירת מזומן חיה (`CashCount.version`/`current`) או השאלה+התשובה האחרונה, משימות היום בצד, הודעות/סניף/פגישה למטה. שחור = שקוף.
  **בנהיגה – רק הודעת "מושבת לבטיחות".** אם המשקפיים רק משכפלים: "מצב משקפיים" → `Glasses.screenMode` → `DailyScreen` מציג את ה-HUD.
- `Routines.kt` – `LeaveAlert` ("מתי לצאת": הפגישה הבאה עם EVENT_LOCATION ב-8 שעות → OSRM + 10 דק' מרווח; `plan` ב-onResume קובע
  `Reminders.add` 5 דק' לפני, פעם לפגישה, `leave|title|begin`) + כלי when_to_leave. `Routines`: "יוצא לעבודה" (משימות+ניווט+מוזיקה),
  "יוצא הביתה"/"סיימתי לעבוד" (סיכום היום+ניווט הביתה+מוזיקה), "לילה טוב" (`Evening.build`). `Action.MUSIC_AFTER` → מוזיקה אחרי ההקראה.
- `CallAnswer.kt` – **מענה לשיחות בקול** (טלפון + וואטסאפ, בלי הרשאות טלפון): `detect` בהתראת CATEGORY_CALL (`android.answerIntent`/
  `declineIntent` או כפתורים "ענה"/"דחה"; בלי "ענה" = שיחה פעילה) → `Live.ringing` → `Assistant.onIncomingCall`: `lowerRinger` (מנמיך, לא משתיק),
  "שיחה נכנסת מX. לענות?" (עד 3, `call_repeat`) והקשבה עד סוף הצלצול → `reply` (ANSWER/DECLINE/SILENCE, מילים שלמות; "ענה" גם מתוצאה חלקית, "כן"/"לא" רק אחרי השאלה) → `press` על כפתור ההתראה. "תשתיק" = `muteRinger`. גם "ענה"/"דחה" ב-`LocalCommands` כשמצלצל. `call_voice` (נהיגה, כן) /
  `call_voice_daily` (כבוי). הגדרות: `CallVoiceSettings` בכרטיס "הודעות ושיחות". **לא נבדק על מכשיר – מיקרופון בזמן צלצול לא מובטח.**
- `Branch.kt` – חיבור לאפליקציית **פניות סניף** (`com.branch.inbox`, ריפו BranchInbox, הצד שלה: `NahagBridge.java`).
  `contentResolver.call("content://com.branch.inbox.nahag", summary/list/find/case/close/remind)` – רק אחרי
  בדיקת חתימת BranchInbox (`CERT`); הצד שלה בודק את חתימת נהג. `BranchReceiver` – שידור `com.nahag.app.BRANCH_EVENT`
  (רק id) → שואלים את הפנייה → בנהיגה `Assistant.announce` ("פנייה חדשה בסניף: תלונה מכהן"; ברירת מחדל רק
  תלונה/תקלה/VIP, `branch_announce`/`branch_announce_all`). הקראה = שם + סוג בלבד; תוכן הודעה רק ב-"מה כתב X".
  כלים: branch_cases / branch_case_message / branch_close_case (אישור) / branch_remind_case (אישור).
  פקודות מובנות: `LocalCommands.branchCommand` + "תזכיר לי … לחזור לX" → תזכורת בפניות סניף כשיש פנייה אחת כזו.
  `BranchCard` בעוזר היומי (מקובץ לפי שם לקוח). העוזר היומי (עיצוב שחור-זהב, `Gold`/`LuxInk`/`Hairline`): כותרת, אמצע נגלל = `GlanceCard` (שורות: הודעות/היום/סניף/רשימות/מוזיקה) + `FavoritesStrip` (עיגולים) + `QuietSuggestions` או שיחה; למטה `GoldOrb` (כדור זהב מצויר ב-Canvas) + כותרת, שדה הקלדה עם כפתור שליחה זהוב (trailingIcon), ומצב נהיגה = עיגול זהב 🚗 בכותרת ליד ההגדרות. שורות `GlanceRow` עם אייקוני Outlined בזהב. (`TodayCard`/`ListsRow`/`DailyMessagesCard`/`BranchCard` לא בשימוש כרגע.) `Agenda.events` מסיר כפילויות. **אם מחליפים מפתח חתימה באחת האפליקציות – לעדכן את טביעת האצבע בשתיהן.**
- `FamilyBudget.kt` – חיבור לאפליקציית **התקציב המשפחתי** (`com.family.budget`, ריפו family-budget, הצד שלה: `UziBridge.java`),
  `contentResolver.call("content://com.family.budget.uzi", add/summary)` רק אחרי בדיקת חתימה (`CERT`); הצד שלה בודק את חתימת עוזי.
  **הקישור לשיטס לא נכנס לכאן – הריפו ציבורי.** `parseSpoken` (ספרות או `HebNum`), כלים: add_expense (אישור) / budget_summary.
  פקודות: `LocalCommands.budgetCommand` (לפני משימות): "הוצאתי/שילמתי X על Y", "תרשום הוצאה…", "כמה נשאר להוציא/בתקציב", "כמה נשאר בסופר", "כמה הוצאתי על דלק".
- `DayPlan.kt` – **יומן חכם (Time Blocking)** על יומן Google נפרד בשם **"עוזי"** (`DayPlan.CAL_NAME`; לא היומן הראשי – עמוס באירועי משפחה).
  `CalStore` (`AndroidCalStore` = CalendarContract רק על היומן הזה; אופליין = ספק היומן מסנכרן לבד; מוחלף בבדיקות). בלוקים קבועים ביומן (Muse יצר):
  א'–ה' עבודה 9–15:30, ילדים 15:30–17, עבודה 17–21; ו' 9–14:30. "עבודה"/"משמרת" = רקע (`isBackground`, אפשר לשבץ בתוכו), כל השאר תופס זמן.
  `parseWhen` (יום, בבוקר 9–12/בצהריים/אחה"צ 17–19/בערב 17–21, שעה מדויקת דרך `HebrewTime`, משך), `freeSlot` (רבע שעה, מרווח `BUFFER_MIN`=10),
  `conflict` → מזהיר, מציע זמן פנוי, לא דורס; `crowded` = "היום צפוף". `DayPlanCommands` (לפני משימות): "תשבץ לי X מחר בבוקר", "מה הבלוק הבא",
  "תזיז/תקדים את הפגישה בשעה / לשלוש / למחר", "תבטל את הפגישה עם X" – הכל באישור "כן"; בלוק חוזר לא זז/נמחק.
  **שאלה ≠ יצירה (Issue #3):** `DayPlanCommands.isInfoQuestion`/`info` (נקרא ב-`LocalCommands.handle` לפני שער השלילה): מילת שאלה + נושא יומן, או "רק תגיד…" → מידע בלבד (עכשיו/הבא/אחר כך, מחר: רשימת הבלוקים, "מתי אני פנוי"). שיבוץ "ביומן" רק עם פועל יצירה (`CREATE_VERB`) או "משימה/פגישה/בלוק" בתחילת המשפט. בדיקה: `calendarQuestionNeverCreates`. `DayPlanScreen` (שורת "היום שלי" ב-`GlanceCard`):
  עכשיו / הבא / מה נשאר, היום/מחר. `Agenda.summary` מסנן את הבלוקים הקבועים. Muse: `kindOf` → calendar. **שלב 2 (עוד לא):** "מה כדאי לעשות עכשיו",
  סקירה שבועית, תזכורת לפני בלוק עם זמן נסיעה, משמרת ערב (12–21) כחריג ליום.
- `Muse.kt` – **גשר Muse** (שרת תור של המשתמש ב-Cloudflare, `Muse.DEFAULT_URL`; `muse_url` + `muse_token` מוצפן ב-SecretBox – **הטוקן לא בקוד/ריפו/יומן**).
  POST /tasks {text, kind whatsapp|email|general|approval, client_id, ref} / GET /tasks/{id} (queued|done|needs_approval, result) / GET /health.
  תור מקומי `muse_tasks` (unsent → queued → done/needs_approval; `serverId` נשמר → אין שליחה כפולה), `MuseReceiver` כל 2 דק' (AlarmManager) רק כשיש פתוחות →
  התראה + בנהיגה `announce`. `MuseCommands` (ב-`LocalCommands.handle` מיד אחרי שער השלילה): "שאל את מיוז…"/"תעביר למיוז…", "מה מיוז ענה";
  needs_approval → `confirm` (ברירת מחדל לא) → משימה חדשה kind=approval + ref. תשובת Muse = נתונים מבחוץ, מוקראת בלבד. `Muse.http` מוחלף בבדיקות (`CommandsTest`).
- `Messages.kt` – הודעות (שלב 5): `Messages.KNOWN` (וואטסאפ/עסקי/SMS/טלגרם/סיגנל/מסנג'ר), הנבחרות ב-`chat_apps`
  (`Hub.chatApps`, ברירת מחדל וואטסאפ). `onIncoming` (מה-listener): בשעות שקטות (`quiet_on`/`quiet_from`/`quiet_to`)
  – בלי חלון ובלי קול; בנהיגה + `msg_announce` → `Assistant.announce` (פעם בדקה לצ'אט), `msg_privacy` = רק שם השולח.
  `Assistant.announce` לא מדבר בשעות שקטות (גם פניות סניף). `missedSummary` ("מה פספסתי" – מ-`driveStart`),
  `find(name)`, `eta()` – זמן הגעה מהתראת הניווט (שעה HH:mm או "X דק'"). כלים: missed_messages / read_message /
  reply_message (אישור) / reply_on_my_way (אישור). פקודות: `LocalCommands.messageCommand` (אחרי פניות סניף).
  תשובה דרך התראה עם "השב" (RemoteInput). `ChatMsg.pkg` = האפליקציה, `ChatMsg.group` = קבוצה (MessagingStyle group/conversationTitle/
  "android.isGroupConversation"). **`hide_groups` (ברירת מחדל כן) – המשתמש רוצה רק אנשים פרטיים:** קבוצות מסוננות כבר ב-`rescan`
  וב-`onNotificationPosted` (חוץ ממועדף). `cleanName` מסיר אימוג'י ו"(N הודעות)"; `Speaker.cleanForSpeech` מסיר אימוג'י.
- `WhatsApp.kt` – הודעה **חדשה** בוואטסאפ לאיש קשר: `findContact` (READ_CONTACTS, מדויק→מתחיל→מכיל, נייד קודם),
  **וואטסאפ עסקי במרכז** (המשתמש עובד בעיקר עליו): `installedPkg` מעדיף w4b (`wa_app`: ""/w4b = עסקי, "wa" = רגיל),
  `ensureBusinessShown` מוסיף w4b ל-`chat_apps` פעם אחת, "מה פספסתי" ממיין מועדפים ואז עסקי. "בוואטסאפ עסקי" מזוהה בפקודות.
  `normalize` (05x → 9725x), `send` פותח `api.whatsapp.com/send?phone=&text=` בחבילת וואטסאפ. אם `WaSendService`
  (AccessibilityService, `res/xml/wa_send_service.xml`, רק com.whatsapp/w4b) מופעל – לוחץ "שלח" **רק** כש-`pending`
  (נקבע אחרי "כן", 15 שניות) ורק אם תיבת `id/entry` **נמצאה** ומכילה בדיוק את הטקסט שאושר (לא נמצאה = לא שולחים); אחר כך מחזיר את MainActivity בנהיגה.
  אחרת המשתמש לוחץ. כלי send_whatsapp (אישור). פקודות: "שלח הודעה/וואטסאפ לX ש…", ו"תגיד/תשלח לX ש…" כשאין
  מ-X התראה (`sendToName`, `dropConnector`). `App.ctx` – context ל-confirmationPrompt. הגדרות: `WhatsAppSendSettings`.
  **מועדפים** (`Favorites`, JSON ב-`favorites`: name/phone/nick, `label` = כינוי או שם): `findContact` בודק אותם
  קודם (עובד גם בלי READ_CONTACTS), `isFavorite(sender)`; `HebName.norm` (בלי ו/י באמצע/סוף מילה, אותיות סופיות) – התאמה כשהזיהוי
  הקולי כותב אחרת ("אישתי"="אשתי"), גם `fuzzyContacts` באנשי הקשר כשאין התאמת LIKE; `fav_only` = בנהיגה להקריא רק ממועדפים, `fav_quiet` =
  עוקפים שעות שקטות (`announce(force)`). הכתבה: "שלח הודעה לאמא" (בלי תוכן) → `LocalCommands.dictateTarget` →
  `Action.DICTATE` → `Assistant.dictateMessage` ("מה לכתוב?" → הקשבה → אישור → send_whatsapp). כפתורי ⭐ ב-`ChatCard`
  כשאין הודעות → `DashActions.onMessageFavorite` → `messageByVoice`. הגדרות: `FavoritesSettings`.
  **שיחות**: `WhatsApp.call` – קודם שורת אנשי הקשר של וואטסאפ (`vnd.com.whatsapp.voip.call` / `video.call`, DATA1 = `מספר@…`)
  → ACTION_VIEW ישיר; אחרת פתיחת הצ'אט + `WaSendService` לוחץ "שיחה קולית"/"שיחת וידאו" (Kind VOICE/VIDEO) ואז
  "התקשר" בחלון האישור (`callConfirmUntil`, 5 שניות). `PhoneCallTool` – ACTION_CALL עם CALL_PHONE, אחרת ACTION_DIAL.
  כלים: whatsapp_call / phone_call (אישור). פקודות: `LocalCommands.callCommand` ("תתקשר לX [בוואטסאפ]", "שיחת וידאו עם X").
- `Daily.kt` – עוזר יומי: `CallsLog` (READ_CALL_LOG, שיחות שלא נענו 24ש', גם ב"מה פספסתי"), כלים missed_calls /
  call_back (אישור) / set_alarm / set_timer (AlarmClock, SKIP_UI; פקודה "תעיר אותי…" → שעה 13–23 בלי "ערב" = בוקר) /
  where_parked / navigate_to_car (Google Maps ברגל) / save_parking / send_location (אישור, קישור maps בוואטסאפ) /
  contact_number / evening_summary (`Evening.build`; "סיכום" אחרי 17:00 וכפתור הסיכום = ערב). `Places`: מיקום אחרון
  (ACCESS_FINE_LOCATION, בלי GPS ברקע), `track` כל 30 שניות בנהיגה (`Assistant.trackJob`), `onCarDisconnected` מ-
  `CarBluetoothReceiver` → `parked`; כתובת מ-Nominatim (`Morning.get`). `DriveDnd` (`drive_dnd`): בנהיגה
  `requestInterruptionFilter(PRIORITY)` דרך ה-listener, ביציאה מחזיר (רק אם היה ALL). `MicWidget` (layout `widget_mic`, 4×3, שחור-זהב,
  `xml/widget_info`): כותרת + שורות הודעות/היום/סניף/שיחות שלא נענו (לחיצה = `ACTION_ASK` עם שאלה) + 🎤 → `ACTION_LISTEN`,
  💬 → `ACTION_ASK`, כפתור שלישי = המועדף הראשון ("שלח הודעה לX" → הכתבה). חניה לא חשובה למשתמש – לא בווידג'ט/הצעות.
  **מ-Issue #4:** פרטיות – רק מספרים (בלי שמות/תוכן), "דחוף בעבודה" = `urgent`/תקלות בלבד ("אין דחופות ✓"), שורה רביעית רק כשיש שיחות שלא נענו / טיוטת Muse לאישור.
  גובה (`WidgetKit.heightDp`, `onAppWidgetOptionsChanged`): <160dp = 2 שורות, <230 = 3, אחרת 4. `ACTION_OPEN` + `section` (day/tasks) → MainActivity פותח את המסך. `WidgetKit.scheduleBlockTick` – התראה לא-מעירה אחת למעבר הבלוק הבא (`ACTION_TICK`).
  `DayWidget` (`Widgets.kt`, `widget_day`, 4×2): עכשיו/הבא מיומן עוזי, `LeaveAlert.homeLine`, תאריך עברי מ-ICU, רצועת שבוע, "📆 חודש" → אפליקציית היומן. `MicWidget.refresh` (פעם ב-20 שניות, thread) – מה-listener כשמספר ההודעות משתנה, `Branch.refresh`,
  חניה, `MainActivity.onResume`; `onUpdate` (כל 30 דק') גם מרענן את פניות הסניף. פקודות: `LocalCommands.dailyCommand`.
  `Power`: `charging`, `level`, דקות הקשבה של "היי עוזי" ביום (`listen_yyyyMMdd`), `openAppBattery`. חיסכון: `track_parking`
  (ברירת מחדל כבוי – בלי מעקב מיקום ושמירת חניה), `wake_charging` ("היי עוזי" רק בטעינה). הגדרות: `DailyHelperSettings`.
- `Morning.kt` – סיכום בוקר (`Morning.build`: ברכה+תאריך, מזג אוויר, `Agenda.summary`, זמן נסיעה לעבודה, פניות סניף,
  קניות). הכל חינם בלי מפתח: Open-Meteo (מזג אוויר), Nominatim (כתובת→קואורדינטות, נשמר ב-`geo|כתובת`), OSRM
  (זמן נסיעה **בלי פקקים**). מיקום = `getLastKnownLocation` (ACCESS_COARSE_LOCATION, בלי GPS ברקע), אחרת כתובת הבית.
  אוטומטי: בחיבור לרכב 5:00–11:00 פעם ביום (`morning_on_car`, `brief_day`) במקום "מוכן לנסיעה", ואז מוזיקה.
  התראה יומית `morning_time` ("HH:mm") → `MorningReceiver` → התראה → `ACTION_MORNING` מקריא. כלים: get_weather, morning_briefing.
  "סע הביתה" / "נווט לעבודה" → הכתובות השמורות (`LocalCommands`).
  `commuteTo(home)` + `CommuteTool` (commute_time): "זמן נסיעה לעבודה" / "כמה זמן הביתה" – פקודה מובנית ב-`dailyCommand`.
- `SpeechInput.kt` – SpeechRecognizer, `he-IL`, Main thread בלבד. מעדיף את שירות Google; בשגיאת שפה (12/13) מנסה את ברירת המחדל.
- `HebrewSpeech.kt` – בחירת שירות הזיהוי של Google (`GOOGLE_PACKAGES`: אפליקציית Google, com.google.android.tts, ASI), הורדת עברית (`triggerModelDownload`, Android 13+, אוטומטית פעם אחת), הגדרות קול, Play.
- **מוזיקה בזמן דיבור עם עוזי:** `launchTurn(listen)` → `holdMusic(listen)`: רק בסבב שמקשיב; ברירת מחדל **מנמיך** (MAY_DUCK),
  ועוצר (TRANSIENT_EXCLUSIVE) רק אם `pause_music_v2` דלוק (ברירת מחדל כבוי – המשתמש התלונן שהמוזיקה נעצרת). `say`/סיכומי בוקר-ערב =
  `listen = false` → לא נוגעים, `Speaker` מנמיך. ב-finally `releaseMusic`. מתג בכרטיס "מוזיקה". כשמתנגן שמע – `WakeWord.match(strict)`
  (רק "היי עוזי" בתחילת משפט); `wake_pause_audio` (כבוי) = לא להקשיב בכלל כשמתנגן.
- `Speaker.kt` – TextToSpeech עברית, `speak()` מחכה לסוף, מנמיך מוזיקה (audio focus duck). מנוע Google (`com.google.android.tts`) אם מותקן,
  קול: `tts_voice` ("" = אוטומטי: עברי מותקן, בלי אינטרנט, איכות גבוהה קודם), `VoicePicker` בהגדרות ← אישיות וקול. `forEar` – דק'/ק"מ/%/₪ למילים מלאות.
- `ChatEngine.kt` – בסיס משותף: system prompt, הרצת כלים + אישור קולי (`executeTool`).
- `GeminiEngine.kt` – Gemini `generateContent` + function calling. `thinkingConfig.thinkingBudget=0` (מהיר; אם 400 על thinking –
  שולח שוב בלי וזוכר את המודל ב-`noBudget`). timeout: חיבור 10ש', קריאה 12ש' (גיבוי 15ש'); timeout → ישר למודל הבא. עומס במודל הראשי → ישר למודלי גיבוי
  חינמיים `FALLBACK_MODELS` (3.5-flash-lite, 3.6-flash, 3.1-flash-lite, flash-lite-latest; 2.5/2.0 כבר לא זמינים למשתמשים חדשים),
  `contentsFor`: כל הודעת מודל מסומנת ב-`_model`; הודעה של אותו מודל נשלחת כמו שהיא, ושל מודל אחר בלי החתימה שלו ועם `skip_thought_signature_validator` על קריאת הכלי הראשונה (בלי חתימה = 400); גיבוי שהצליח נשאר ראשון 5 דק' (`sticky`); 400 → ניסיון אחד בלי thinkingConfig; 400/403/404 בגיבוי → המודל הבא. כל ניסיון ב-`DiagLog`. שומר את תוכן המודל כמו שהוא (thoughtSignature).
  כלי בלי פרמטרים נשלח בלי `parameters`.
- `ClaudeEngine.kt` + `ClaudeClient.kt` – Claude `/v1/messages` + tool use.
- כל הרשת: HttpURLConnection + org.json (בלי ספריות). היסטוריה בזיכרון, 24 הודעות.
- `Tools.kt` – ממשק `AssistantTool` + רשימת `Tools.ALL` (שעה, סוללה, ניווט, מוזיקה). `NavigateTool` – **אישור קולי** (`needsConfirmation`),
  פרמטר `app` אופציונלי (waze/google_maps); בחירה מפורשת נשמרת רק אחרי אישור.
- `NavigationManager.kt` – `NavigationProvider` (WAZE ברירת מחדל / GOOGLE_MAPS), `Prefs.navProvider` (`nav_provider`), `open` (Deep Link
  לאפליקציה עם setPackage → ActivityNotFound = קישור HTTPS → נכשל = FAILED, בלי קריסה, בלי `<queries>`), `extractProvider` ("בוויז"/"בגוגל מפות"
  בכל מקום במשפט), `choiceCommand` ("תשתמש בגוגל מפות"), `selected` (מצב Compose → הכפתור הקטן ב-`NavCard` מציג `shortLabel`; גם `openNavApp`). בדיקות: `NavigationTest`.
- `NavOverlay.kt` – **חלונית ניווט צפה** (Android Auto): `start`/`stop` מ-`DriveService`, Handler כל שנייה: `shouldShow` = `nav_overlay` (ברירת מחדל כן)
  + `canDrawOverlays` + `Live.nav` + עוזי לא על המסך (`appVisible` מ-MainActivity onResume/onPause) + לא נסגרה ב-✕ (עד סוף הניווט).
  Views רגילים ב-WindowManager (TYPE_APPLICATION_OVERLAY, לא Compose): חץ (largeIcon צבוע זהב), מרחק, הוראה, הגעה/נותר (`NavText.parse`), 🎤 → `onMainButton`.
  גרירה (המיקום נזכר עד סגירה). פקודות: "תכבה/תפעיל חלונית ניווט" (`command`, ב-`LocalCommands` לפני הניווט).
  **עדיין בלי אישור קולי:** שגרות "יוצא לעבודה/הביתה" (`Routines`) וכפתורי בית/עבודה במסך (לחיצה) – קוראים ל-`NavigateTool.run` ישירות.
- `Music.kt` – **ניגון ברקע (Issue #2, `music_bg` ברירת מחדל כן):** `controller` = `MediaBrowser` (framework) ל-MediaBrowserService של האפליקציה (YMusic V4 חושף אותו דרך media3, מקבל כל controller; `playFromSearch` → `onAddMediaItems` עם searchQuery) → `MediaController.transportControls.play/playFromSearch`, `started` מחכה ל-STATE_PLAYING/isMusicActive. נכשל → פותחים את האפליקציה ("לא הצלחתי ברקע, פתחתי…") ובנהיגה `backToUzi`. ביומן "🎵 מוזיקה". **לא נבדק על מכשיר.**
  שליטה באפליקציית המוזיקה שנבחרה (`music_app`), בלי חשבון: PLAY = MEDIA_BUTTON ישירות לחבילה
  (ואם לא מתנגן – פותח את האפליקציה ושולח שוב), next/prev/pause = `dispatchMediaKeyEvent` כשמשהו מתנגן,
  "נגן X" = `MEDIA_PLAY_FROM_SEARCH` (אם הנבחרת לא תומכת – אפליקציה אחרת מ-`KNOWN`, ואז `ACTION_SEARCH`), ווליום = `adjustStreamVolume`. `MusicTool` – אותו דבר ל-AI. `KNOWN` – חבילות מוכרות, YMusic V4 (`io.ymusic.android`, ריפו ציבורי ymusic-io/YMusicV4; מקבל MEDIA_PLAY_FROM_SEARCH ב-`VoiceSearchActivity` ומנגן בלי מסך) ראשונה, אחריה YMusic הישן (`com.kapp.youtube.final`). `autoSelect` בוחר לבד, ומעביר מהישן/מאפליקציה שהוסרה ל-V4 – המועדפת על המשתמש.
  לא לשלוח כפתור מדיה דרך AudioManager כשלא מתנגן כלום – הוא יגיע ל-MediaSession של נהג עצמו.
- `CarVolume.kt` – **העיקר:** `startWatching` מ-`DriveService` = `AudioDeviceCallback` – כשרמקול A2DP של הרכב (כתובת ב-`car_devices`) נוסף
  → `applySoon`: `setStreamVolume` אחרי 2.5ש' ושוב אחרי 8ש' (רכבים מחזירים עוצמה משלהם), פעם לחיבור. ACL מגיע הרבה לפני A2DP – 9ש' לא הספיקו.
  גם `CarBluetoothReceiver` (goAsync+thread) מחכה עד 9ש' ל-A2DP. רמה `car_volume`
  (אחוזים, ברירת מחדל 60, `car_volume_on` כן). פקודות (לפני `musicControl`): "עוצמה 70", "ווליום 7", "תגביר ל-80 אחוז", "תשמור את העוצמה לרכב". הגדרות: כרטיס מוזיקה.
- `BugMark.kt` – "עוזי, תקלה [מה קרה]" (ב-`LocalCommands.handle` מיד אחרי "עצור") → `DiagLog` "🚩 תקלה" + תמונת מצב (נהיגה/בית, state,
  wakeStatus, מוזיקה/מושתק/עוצמה, A2DP, ניווט, audio mode). המשתמש שולח את היומן אחרי הנסיעה.
- כפתורי מדיה ב-`DriveService`: MEDIA_PLAY (רכב שולח לבד בחיבור) → `Music.run(PLAY)`, MEDIA_PAUSE → מתעלמים, PLAY_PAUSE/HOOK/VOICE_ASSIST → עוזי.
  `muteBeep` לא משתיק MUSIC כשיש `Live.nav` (ההוראות הקוליות של Waze).
- `AssistPanel.kt` – **עוזי כמו עוזר קולי של טלפון:** `AssistPanel` (Views, לא Compose; מתעדכן כל 100ms מ-`Assistant`) בשני מקומות:
  `AssistActivity` = `ACTION_ASSIST` (לחיצה ארוכה על כפתור ההפעלה כשעוזי הוא העוזר הדיגיטלי; Activity שקוף, לא מעל מסך נעילה, נסגר לבד),
  `AssistOverlay` = אותו חלון מעל אפליקציה אחרת בתחילת סבב עם הקשבה (`launchTurn(listen)`; `assist_overlay`, צריך הצגה מעל אפליקציות).
  מוצג גם מעל מסך נעילה (`setShowWhenLocked`); `open(attach = true)` = סבב מ-VoiceWake כבר רץ, רק להציג.
- `Security.kt` – `IntentToken` (פעולות פנימיות ל-MainActivity המיוצא: ASK/AUTO_DRIVE/MORNING/TILE_DRIVE רק עם טוקן; קיצור "מצב נהיגה" רק כשפתוח),
  `SecretBox` (מפתחות API ב-AndroidKeyStore AES-GCM, `enc1:`; בלי כספת – טקסט רגיל), `ApkCheck` (Updater: שם `Nahag.apk` בלבד, `digest` של GitHub,
  ≤80MB, חבילה + חתימה). `WhatsApp.lock/locked` – הנמען נקבע באישור; `ambiguous` → 4 ספרות אחרונות; `WaSendService` לוחץ רק אם כותרת הצ'אט
  (`conversation_contact_name`) תואמת `Pending.expect`. מסך נעול: `LockGuard` על כל סבב (לא בנהיגה), הגדרות → `LockedNotice`, `setShowWhenLocked(false)` ב-onStop מחוץ לנהיגה.
- **אמינות (שלב 2):** `SafeJson` – כל הרשימות (תזכורות/משימות/רשימות/מקומות/זיכרון) נקראות פר־פריט; פגום → `<key>_bak` לפני דריסה.
  `Reminders.rescheduleAll` (פתיחה, הדלקה, TIME_SET/TIMEZONE_CHANGED): כמה שעברו → התראה אחת "פספסת N". `Tasks.moveTo` מזיז גם תזכורת.
  `VoiceWakeService`: `generation` + `startLoop` (join לקודמת) + `watchdog` (דקה בלי פעימה → לולאה חדשה), Throwable → stopSelf. `Speaker.speak` – timeout לפי אורך.
  `Assistant.resumeWake` מחכה ל-join של הלולאה הקודמת; `verifyWake` מעיר רק אם הוא עדיין `wakeJob` הנוכחי.
  `ChatEngine`: `UNTRUSTED_TOOLS` → `UNTRUSTED_MARK` לפני התוצאה; אחר כך `STATE_TOOLS` דורשים "כן"; `remember_fact` תמיד (`ALWAYS_CONFIRM`) מה-AI.
  `guarded`: 25ש' המתנה לרשת (זמן אישור/כלים לא נספר), ניתוק `active` בביטול, `AiTimeout`; בלי היסטוריה לא מאוזנת (max_tokens / נגמרו סבבים).
  תשובות: `Messages.lockReply` באישור / `takeLocked` בביצוע – רק אותו מפתח התראה, שם ריק = אין נמען, נעלמה = לא שולחים (לא `find` מחדש).
  `ListenGate`: LISTEN/VOICE_COMMAND/HANDS_FREE בלי טוקן – רק כשפתוח או בנהיגה. `isNegated` מדלג על מילות פתיחה (`FILLERS`: בבקשה/עוזי/רגע…).
  סיסמת `SIGNING_KEY`: 28 תווים אקראיים (Python `secrets`, a–z A–Z 0–9, ~166 ביט), PBKDF2 200k – לכן `keys.tar.enc` בריפו הציבורי בטוח.
  `LocalCommands.isNegated` לפני כל כלל (אחרי "ענה/דחה" כשמצלצל). `Lists.removeMatching`: קניות = זהה בלבד, עותק אחד.
  `Hub.dedupeKey` = מפתח התראה + זמן ההודעה; `mine` לא נחשב נכנס; ניתוק ה-listener מנקה את `Live`.
- `AssistService.kt` – **עוזר דיגיטלי מלא:** `UziInteractionService` (VoiceInteractionService) / `UziSessionService` (רק פותח את `AssistActivity`) /
  `UziRecognitionService` (חובה לפי Android; לא מזהה כלום, `selectableAsDefault=false`). קוד המקור של Android 14/15 (`onRoleHoldersChanged`): בחירת עוזר
  **לא** משנה את `voice_recognition_service` – ההנחה הקודמת כאן הייתה שגויה. נבחר ומחובר → `onReady` → `VoiceWake.sync` (מיקרופון מהרקע מותר, גם אחרי הדלקה).
  `isActive` ≠ `AssistActivity.isDefault`: אחרי עדכון מגרסה בלי השירות צריך הדלקה או בחירה מחדש. `LockGuard.isPublic` – במסך נעול, בסבב מ-VoiceWake או מחלון
  העוזר, רק פקודות ברשימה (התאמה מלאה) אלא אם `locked_full`; לא חל בנהיגה ובכפתור האוזניות (כמו קודם). AlwaysOnHotwordDetector/DSP חסום לאפליקציה רגילה (הרשאות preinstalled).
- `VoiceWake.kt` + `KwsCore.kt` + `VoiceWakeUi.kt` – **"זיהוי הקול שלי"** (`voice_wake`, כבוי כברירת מחדל; Android 10+): "היי עוזי" במצב בית גם כשעוזי סגור.
  `KwsCore` = Kotlin טהור: mel (Slaney 60–3800, זהה ל-openWakeWord) → `assets/speech_embedding.tflite` (Google, Apache-2.0; TensorFlow Lite 2.14) → DTW מול
  5 הקלטות המשתמש (`filesDir/voice_wake/*.pcm`, לא יוצאות מהטלפון). **החסרת `MEAN` קריטית לדיוק – לא להסיר.** בשקט המודל ישן (`gate`).
  חשד → `Assistant.verifyWake`: אותו שמע בצינור (`AudioPipe`) לזיהוי הדיבור (`EXTRA_AUDIO_SOURCE`, 13+) → `WakeWord.match`; `voice_wake_verify` =
  google/device/"" נקבע ב-`testVerify` בסוף ההקלטה ("" = אין אימות, סף מחמיר). מחקר: בלי אימות "היי רוני"/"היי עומרי" מעירים.
  `VoiceWakeService` (FGS microphone, NOT_STICKY) עולה מ-`sync`: כשעוזי על המסך או מ-`UziInteractionService.onReady`; אחרת אחרי הדלקה – התראה.
  `voice_wake_mode` → `WakePolicy` (0 פתוח בלבד / 1 מאוזן: מסך דלוק או טעינה / 2 תמיד). `pausedBy`: סבב/נהיגה/שיחה/מדיניות/סוללה ≤15%/אפליקציה אחרת מקליטה;
  `Mic.silenced` (Android השתיק) → סטטוס ומנסים שוב. אימות שנכשל (null) + דמיון מעל הסף המחמיר → מתעוררים בכל זאת. כשרץ – `wakeLoop` במצב בית כבוי. `awaitReleased` לפני כל סבב. בנהיגה – רק אם `voice_wake_drive` או `loopGaveUp` (6 שגיאות רצופות בלולאה), `driveByVoice` (רעש: זיהוי יורד ל-70–85% ב-SNR 5–10). מקור הקשבה אחד בכל רגע (`wakeAllowed`).
  ביומן "🗣️ הקול שלי" – דמיון בלבד, בלי טקסט (דיבור של אחרים). בדיקות: `KwsCoreTest`, `VoiceWakeTest` (אמולטור, מנוע אמיתי + מיקרופון מדומה `testMic`), `scripts/qa_assistant.sh` (אמולטור: בחירת עוזר וחזרה, מסך כבוי/נעול, הדלקה מחדש; "QA PASS/FAIL" בלוג). **לא נבדק על מכשיר.**
- `BargeIn.kt` – קטיעה באמצע תשובה (`Assistant.speakReply`, `barge_in`): מקשיב בזמן ההקראה ומסנן את ההד של עוזי לפי מילות התשובה.
  "עוזי"/"עצור"/"רגע" או 3 מילים חדשות ברצף; בנהיגה/מוזיקה (`strict`) רק מילות קטיעה. 3 שגיאות זיהוי → נכבה עד הפעלה מחדש. לא פעיל באישורי "כן או לא?".
  **לא נבדק על מכשיר** – תלוי בעוצמת ההד; ביומן "✋ קטיעה".
- `VoiceExtras.kt` – תוספות קטנות (רעיונות מ-Drive Reader / Dicio, קוד שלנו): `SpokenMessage` (כל הקראת הודעה עוברת ב-`line`: קוד אימות לא מוקרא
  בנהיגה – `hide_codes`; קישור → "קישור"; "הקוד לשער 4521" כן מוקרא), `Mute` ("שקט לרבע שעה", `mute_until`; עוצר `announce`, לא תזכורות/שיחות),
  `Repeat` ("תחזור על זה"), `OpenAppTool`/`FlashlightTool` (גם פקודות; פתיחת אפליקציה נבדקת אחרונה ולא נמצאה → AI), `ThinkSound` (`think_sound`,
  `Assistant.respondWithSound`), `DriveTileService` (כפתור בווילון → `MainActivity.ACTION_TILE_DRIVE`, כי מיקרופון מהרקע חסום).
- `AutoReply.kt` – **מענה אוטומטי בנהיגה** ("אני נוהג, אחזור אליך", `auto_reply_on` כבוי כברירת מחדל, `auto_reply_text`): מ-`Messages.onIncoming`, דרך "השב" של ההתראה.
  רק מועדף בשם **זהה** (`isExact`, לא `isFavorite`), לא קבוצה/הודעה שלי (`ChatMsg.mine`), פעם בנסיעה (30 דק' לפחות בין תשובות), לא אחרי תשובה שלי
  (`Hub.sendReply` → `mark`). פקודות: "תפעיל מענה אוטומטי" (באישור) / "תכבה…" / "למי ענית". הגדרות: `AutoReplySettings` בתוך המועדפים.
- `SpeechPick.kt` – `YesNo.isYes` (כל אישורי "כן או לא?"): מילים שלמות, ספק = לא. `Hypotheses`: `SpeechInput.listen` מבקש 5 השערות (`alternatives`) + `hints`
  (EXTRA_BIASING_STRINGS, Android 13+). `Assistant.localCommand` – השערה דומה רק אם הראשונה לא פקודה; `refine` – שם מועדף בשליחה/חיוג. ביומן "👂 השערה".
  אישורים והכתבת הודעה = תמיד ההשערה הראשונה. לא להשוות פקודות עם `contains` על מילה קצרה ("אל תענה" ענה לשיחה).
- `SpeechRank.kt` (שלב 3): `HebNorm.routing` (ניקוד/גרשיים/מקף; ב-`LocalCommands.normalize`, לא בהכתבה), `Ranker.pick` (ביטחון `CONFIDENCE_SCORES` +
  פקודה מוכרת `ACTIONS` + מועדף/מקום − מרחק עריכה; `ambiguous` → `Assistant.chooseHypothesis` שואל "התכוונת X או Y"), `Listen` (שקט: פקודה 1.2ש', הכתבה 2.3ש',
  אישור 0.8ש', התעוררות 1.5ש'; גם hints לכל הקשר), `SpeechLog` (`filesDir/speech.jsonl`, 400 אחרונות + סימון תיקון; 20 בשיתוף יומן, מספרים מוסתרים).
  `YesNo.decide` – "לא" בכל השערה = לא, לא ברור → שאלה חוזרת אחת. `HebrewTime`: "פחות רבע/עשרה/חמישה/עשרים", 12 בלילה/בערב = חצות.
- `LocalCommands.kt` – פקודות מובנות בעברית (שעה/תאריך/סוללה/נווט ל.../שיחה חדשה/עצור/עזרה).
  משתמשות באותם כלים של ה-AI. כל כלי חדש → להוסיף גם ביטוי מובנה כאן.
- `Assistant.respond()` – הניתוב: מובנה → AI. `respondInner` מסיר קודם "היי עוזי" (`WakeWord.match`) – גם בהקלדה; "היי עוזי" לבד → "כן, אדוני?" + ממשיך להקשיב. `isOnline()` → זיהוי דיבור אופליין (`EXTRA_PREFER_OFFLINE`).
- `Updater.kt` – עדכון מתוך האפליקציה: GitHub API `releases/latest` (תג `build-N` מול versionCode),
  הורדה ל-`cache/updates/`, התקנה דרך FileProvider (`${applicationId}.files`) + `REQUEST_INSTALL_PACKAGES`.
  בדיקה שקטה בכל פתיחה → פס ירוק במסך הראשי; גם כפתור במסך ההגדרות.
- **מצב בטוח:** קריסה → `last_crash`/`last_crash_text` (commit ב-UncaughtExceptionHandler). 10 דק' אחרי קריסה `DiagLog.safeMode` →
  בלי `Glasses.start`/`HudBackdrop`/`HudStatusPanel`, ובמקומם `CrashBanner` (שלח יומן / סגור). `glasses_hud` ברירת מחדל כבוי.
- `DiagLog.kt` – יומן תקלות (`filesDir/diag.log`, ~400 שורות): `Assistant.respond` רושם כל שאלה → מובנה/AI + שניות
  (🐢 מעל 8ש', סטטוס כלים של ה-AI ב-"↳"), שגיאות סבב, שגיאות "היי עוזי", מצב נהיגה, ווידג'ט, קריסות (UncaughtExceptionHandler).
  `report()` – גרסה, מכשיר, הרשאות, GPS/מיקום אחרון (בלי קואורדינטות). **פרטיות:** `redact` מסתיר מספרים של 7+ ספרות (טלפונים), שאלה/תשובה עד 40 תווים, הגעה = רק שם המקום. הגדרות ← `DiagSettings`: שתף / העתק / נקה. המשתמש שולח את זה במקום צילומי מסך.
- `Prefs.kt` – SharedPreferences `nahag`: `provider` (gemini/claude), `gemini_key`, `gemini_model`,
  `api_key`+`model` (Claude), `ai_enabled`, `speech_rate`, `car_devices` (כתובות בלוטוס), `wake_word`,
  `follow_up_v3` (שיחה רציפה, ברירת מחדל 7 שניות; לא כשמתנגנת מוזיקה) + `follow_up_drive` (בנהיגה, ברירת מחדל כבוי), `barge_in`, `assist_overlay`, `home_address`, `work_address`, `media_button`, `giant_button`, `music_app`, `music_autoplay`, `nav_provider`, `nav_overlay`.

## כללים קבועים
- **`mutableStateOf` בתוך `object` → להוסיף ל-`UziApp.touchStates`** (אחרת thread רקע יוצר אותו באמצע ציור המסך → קריסה "created after the snapshot was taken").
- **Compose: אין `return` מוקדם בפונקציות @Composable גדולות** (גרם ל-VerifyError שקרס בפתיחה, build-52). במקום זה: עטיפה קטנה
  עם if/else שקוראת לגוף נפרד (`DailyScreen`→`DailyScreenBody`, `MainScreen`→`MainScreenBody`).
- **המשתמש לא רוצה לשלם.** ברירת המחדל Gemini עם מפתח AI Studio בלי Billing = חינם (מכסה יומית). לא להוסיף שום דבר שדורש תשלום בלי לשאול.
- **כל פעולה שיוצאת החוצה (SMS, חיוג, הודעה) = `needsConfirmation = true`** + `confirmationPrompt`.
  ברירת מחדל באישור היא "לא". אסור לעקוף. **יוצא מן הכלל יחיד: `AutoReply`** – המשתמש אישר במפורש (17.12.2026) בתנאים שכתובים שם; לא להרחיב בלי לשאול.
- תשובות קצרות וטקסט נקי להקראה (ה-system prompt + `Speaker.cleanForSpeech`).
- כלי חדש: מחלקה שמממשת `AssistantTool` → להוסיף ל-`Tools.ALL` → הרשאות במניפסט + בקשה בזמן ריצה.

## מפת דרכים
1. ✅ שלד: כפתור → דיבור → Gemini/Claude + tools → הקראה.
2. ✅ ניווט Waze + גוגל מפות (זוכר את האחרון). ⏭️ הבא: מפה פנימית OpenStreetMap. שיחות יוצאות. ✅ שיחות נכנסות בקול (מי מתקשר → "ענה"/"דחה", `CallAnswer.kt`).
   ✅ מענה אוטומטי להודעות ממועדפים "אני נוהג, אחזור אליך" (`AutoReply.kt`). ❌ עדיין לא: תשובה כזו לשיחה שלא נענתה.
3. ✅ תזכורות ויומן: "תזכיר לי מחר בשמונה…", "מה יש לי היום?", "תקבע פגישה ביום חמישי בעשר".
4. ✅ מילת הפעלה "היי עוזי" + הפעלה אוטומטית בחיבור לבלוטוס של הרכב (Foreground Service),
   כיבוי אוטומטי בניתוק, כפתור הקול בהגה (VOICE_COMMAND) + Play/Pause (MediaSession), שיחה רציפה, כפתור ענק.
5. ✅ הקראת הודעות נכנסות ומענה: דשבורד, "מה פספסתי?", "תגיד לדני שאני בדרך" + זמן הגעה,
   בחירת אפליקציות, מצב פרטיות (רק שם השולח), שעות שקטות.
6. ✅ (בסיס) עוזר אישי גם ביומיום – שני מצבים: **מצב נהיגה** (מסך רכב, כפתורים גדולים) ו**מצב בית** (מסך רגיל,
   יותר מידע על המסך). מעבר אוטומטי לפי בלוטוס הרכב.
7. ✅ סיכום בוקר בקול: מה ביומן היום, מזג אוויר, זמן נסיעה לעבודה (פקקים) – בלחיצה או בשעה קבועה.
8. ✅ פתקים ורשימת קניות בקול: "תרשום…", "תוסיף חלב לרשימת הקניות", "מה ברשימה?" – נשמר בטלפון, מסך רשימות.

## רעיונות להמשך
- המשך "עוזר-על": סיכום וואטסאפ עסקי ב-AI, שגרות מותאמות אישית ("כשאני אומר X תעשה Y"), התראת יציאה עם פקקים.
- "איפה חניתי?" – שמירת מיקום בניתוק הבלוטוס.
- שאלות על הדרך לפי מיקום ("מה מעניין בעיר הזאת?").
