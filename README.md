# واصل (Wasel) — تطبيق مكالمات ورسائل فوري Native + خلفية Realtime

تطبيق Android **أصلي حقيقي** (Kotlin + Jetpack Compose + WebRTC + Firebase Cloud Messaging) مع خلفية Node.js/TypeScript (REST + WebSocket signaling + PostgreSQL + Redis + Firebase Admin).
لا توجد بيانات أو صور وهمية في الواجهات؛ كل شاشة موصولة بالخادم الحقيقي، والإشعارات تعمل عبر FCM فعلي بعد إضافة ملفّي Firebase (انظر `FIREBASE_SETUP.md`).

## المزايا

- **حساب وتسجيل**: اسم/معرّف/نبذة، حفظ محلي DataStore، ربط تلقائي برمز FCM.
- **محادثات**: قائمة محادثات، رسائل نصية لحظية عبر WebSocket، سجل من الخادم REST، إشعار Push عند غياب المستلم.
- **مكالمات**: سجل مكالمات (صوت/فيديو/جماعي)، بدء اتصال، إشعار مكالمة واردة عالي الأولوية بملء الشاشة، تكامل مع خدمة Telecom (`ConnectionService`).
- **غرفة جماعية**: اشتراك/مغادرة غرفة WebRTC signaling مع قائمة الأعضاء.
- **WebRTC**: PeerConnectionFactory عبر `stream-webrtc-android`، إدارة ICE/STUN/TURN، أوراق اعتماد coturn مؤقتة HMAC.
- **إشعارات Firebase**: قناتان (مكالمات/رسائل)، رمز FCM يُرفق بالخادم، اختبار إشعار من الشاشة أو سطر الأوامر.

## البنية والتقنيات

| الطبقة | التقنية |
|---|---|
| تطبيق Android | Kotlin، Jetpack Compose Material3， Coroutines/Flow， DataStore， Retrofit/OkHttp WebSocket， `io.getstream:stream-webrtc-android`， Firebase Messaging， Telecom ConnectionService |
| الخلفية | Node.js 20 + TypeScript، Express، `ws` (WebSocket signaling)， `pg` (PostgreSQL)， `redis` (Presence)， `firebase-admin` |
| البنية التحتية | Docker Compose (PostgreSQL 16، Redis 7، coturn 4.6، backend) |

## بنية المجلدات

```
wasel/
├─ android/                     # تطبيق Android الأصلي
│  └─ app/src/main/java/com/wasel/app/
│     ├─ MainActivity.kt / WaselApplication.kt
│     ├─ data/                 # Repository + DataStore prefs
│     ├─ network/              # Retrofit API + WebSocket signaling
│     ├─ fcm/                  # خدمة FCM + القنوات
│     ├─ model/                # DTOs
│     ├─ ui/                   # شاشات Compose (دردشات/مكالمات/غرفة/إعدادات/تسجيل)
│     ├─ call/                 # شاشة المكالمة الواردة Full-screen
│     ├─ telecom/             # Telecom ConnectionService + PhoneAccount
│     └─ webrtc/               # WebRtcManager + CallManager
├─ backend/                     # خلفية Node/TS
│  └─ src/
│     ├─ index.ts              # REST + WS bootstrap
│     ├─ db/                   # Postgres / Redis / safeQuery fallback
│     └─ services/fcm.ts       # Firebase Admin (مكالمات + رسائل + اختبار)
├─ infra/                      # docker-compose + coturn + دليل VPS
├─ .github/workflows/android.yml# بناء APK تلقائي ورفعه artifact
├─ FIREBASE_SETUP.md           # دليل Firebase خطوة بخطوة
└─ README.md
```

## التشغيل السريع — الخلفية

### بدون PostgreSQL/Redis (وضع التطوير المحلي)
```bash
cd backend
npm install
npm run dev          # أو npm run build && npm start
# الخادم على :8080؛ في غياب قاعدة البيانات يستخدم تخزيناً مؤقتاً ويعمل بالكامل للاختبار
```
فحص: `curl http://localhost:8080/health` → `{"ok":true,"fcm":false,...}`.

### بـ Docker (إنتاج محلي)
```bash
cd infra
cp ../backend/.env.example ../backend/.env
docker compose up -d --build
```

## تشغيل تطبيق Android

1. افتح مجلد `android/` في Android Studio (JDK 17، SDK 35).
2. أضف `google-services.json` حسب `FIREBASE_SETUP.md` (القالب الحالي يسمح بالبناء قبل الاستبدال).
3. اضغط **Sync Gradle** ثم **Run**.
4. على المحاكي استخدم `http://10.0.2.2:8080`؛ على جهاز حقيقي أدخل عنوان الخادم من شاشة الإعدادات.

### بناء APK آلياً
عبر GitHub Actions (`.github/workflows/android.yml`): عند push يُبنى `app-debug.apk` ويُرفع ك artifact؛ أو محلياً:
```bash
cd android && ./gradlew assembleDebug
# الناتج: app/build/outputs/apk/debug/app-debug.apk
```

## واجهة الخادم (REST)

| Method | المسار | الوظيفة |
|---|---|---|
| GET | `/health` | فحص الحالة ومعرفة `fcm` |
| POST | `/api/users` | تسجيل/تحديث مستخدم (مع fcmToken) |
| POST | `/api/users/:userId/fcm-token` | تحديث رمز FCM |
| GET | `/api/users?q=` | بحث مستخدمين |
| GET/POST | `/api/conversations` | قائمة/إنشاء محادثة |
| GET/POST | `/api/conversations/:id/messages` | رسائل المحادثة + إشعار Push للمستلم |
| GET | `/api/calls/:userId` | سجل المكالمات |
| POST | `/api/calls` | إنشاء سجل اتصال |
| PATCH | `/api/calls/:id` | تحديث حالة/مدة الاتصال |
| GET | `/api/turn-credentials/:userId` | أوراق coturn المؤقتة |
| POST | `/api/test-push` | إرسال إشعار اختبار لرمز جهاز |

## أحداث WebSocket (`/ws`)

`register، offer، answer، ice، call_invite، call_end، chat، join_room، leave_room، peer_joined، peer_left`
عند غياب المقبس في `call_invite` أو `chat` يتحول الإرسال تلقائياً إلى FCM Push عبر Admin SDK.

## Firebase

راجع **[FIREBASE_SETUP.md](./FIREBASE_SETUP.md)**: إنشاء المشروع، `google-services.json`، مفتاح Admin، اختبار الإشعارات، وحل المشكلات الشائعة.

## النشر على VPS

راجع `infra/README_VPS.md`: المنافذ المطلوبة، TURN secret، وضع مفتاح Firebase، وأمر Docker Compose.
