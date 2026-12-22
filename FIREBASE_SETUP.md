# ربط Firebase للإشعارات الحقيقية (FCM) — دليل خطوة بخطوة

هذا المشروع يرسل ويستقبل إشعارات Firebase Cloud Messaging حقيقية على جزأين:

1. **تطبيق Android**: يستقبل رمز التسجيل (Registration Token) ويرفقه بالخادم، ويعرض إشعارات الرسائل، ومكالمات واردة عالية الأولوية بملء الشاشة.
2. **الخلفية (Node.js)**: يستخدم Firebase Admin SDK لإرسال:
   - `incoming_call` عند اتصال مستخدم غير متصل (إشعار مكالمة عالي الأولوية).
   - `message` عند وصول رسالة لمستخدم غير متصل.
   - اختبار يدوي عبر `POST /api/test-push`.

> الملفان اللذان يجب أن تأخذهما من لوحة Firebase هما:
> - `android/app/google-services.json` (إعداد تطبيق العميل)
> - `backend/firebase-service-account.json` (مفتاح الخادم)

القالبان الموجودان في المستودع يسمحان ببناء المشروع قبل إدخال البيانات الحقيقية؛ استبدلهما بالملفات الحقيقية لتفعيل الإشعارات فعلياً.

---

## 1) إنشاء مشروع Firebase وربط تطبيق Android

1. افتح <https://console.firebase.google.com> واضغط **Add project / إنشاء مشروع**، سمّه `wasel` وأكمل المعالج (يمكن تعطيل Google Analytics).
2. من صفحة المشروع اضغط أيقونة **Android** (إضافة تطبيق):
   - **Android package name**: `com.wasel.app` (يجب أن يطابق تماماً).
   - اسم العرض: `واصل`، معرف SHA-1 اختياري (غير مطلوب لـ FCM).
3. اضغط **Download google-services.json** وضع الملف في:
   ```
   android/app/google-services.json
   ```
   (استبدل القالب الحالي؛ الملف تجاهله Git عبر `.gitignore` حتى لا تُرفع مفاتيحك).
4. اضغط **Next** وأكمل المعالج؛ لا حاجة لتفعيل المصادقة أو Firestore — الإشعارات تعمل بدونها.
5. في تطبيقك: افتح شاشة **الإعدادات**؛ بعد اتصال الإنترنت يظهر **معرّف الجهاز (Registration Token)** ويمكن نسخه.

### قناة الإشعارات داخل التطبيق
أنشئ التطبيق قناتين تلقائياً عند الإقلاع:
- `wasel_calls` (مكالمات، أولوية عالية، اهتزاز وصوت)
- `wasel_messages` (رسائل، أولوية افتراضية)

على Android 13+ اطلب إذن الإشعارات (التطبيق يطلبه عند التشغيل).

---

## 2) مفتاح Firebase Admin للخلفية

1. في لوحة Firebase: **Project settings → Service accounts → Generate new private key**.
2. حمّل ملف JSON وضعيه في:
   ```
   backend/firebase-service-account.json
   ```
3. البدائل المدعومة:
   - متغير البيئة `FIREBASE_CREDENTIALS_JSON` = محتوى JSON كاملاً (مناسب لأسرار Docker/VPS).
   - أو `FIREBASE_SERVICE_ACCOUNT_PATH` لتغيير المسار.
4. أعد تشغيل الخلفية؛ عند الإقلاع يجب أن يظهر:
   ```
   [FCM] Firebase Admin initialized for project <project-id>
   ```
   وفحص الصحة `GET /health` يُرجع `"fcm": true`.

> إذا غاب الملف تكتمل الخلفية وتعمل بدون إشعارات مع التحذير `push notifications disabled` — أي أن الخادم لا يتوقف بسبب نقص الإعداد.

---

## 3) إرسال إشعار تجريبي حقيقي

### الطريقة أ) من زر داخل التطبيق
شغّل الخلفية وافتح التطبيق وسجّل الدخول، ثم شاشة **الإعدادات → إرسال إشعار تجريبي**.
الزر يستدعي `POST /api/test-push` بمعرّف الجهاز الظاهر في الشاشة.

### الطريقة ب) من سطر الأوامر
```bash
cd backend
npm install
npm run test:fcm "<REGISTRATION_TOKEN>"
```
الناتج: `✓ Push sent: projects/.../messages/...`، ويظهر إشعار على الجهاز فوراً.

### سيناريو المكالمة الواردة الحقيقي
- المستخدم A يتصل بالمستخدم B وهو مغلق/غير متصل.
- الخادم (WS `call_invite` مع غياب المقبس) يرسل عبر Admin SDK رسالة `data.type=incoming_call` مع `notification` ومستوى `android.priority=high`.
- التطبيق يستقبلها في `WaselMessagingService` ويعرض إشعار مكالمة عالي الأولوية يفتح `IncomingCallActivity` بملء الشاشة (رد / رفض).

---

## 4) بناء تطبيق Android

### محلياً (Android Studio)
1. افتح مجلد `android/` في Android Studio (المطلوب JDK 17 و Android SDK 35).
2. ضع `google-services.json` كما في القسم 1.
3. **Sync Gradle** ثم **Run** على جهاز أو محاكي.
4. عنوان الخادم الافتراضي للمحاكي: `http://10.0.2.2:8080`؛ على جهاز حقيقي استخدم عنوان الشبكة المحلية أو عنوان VPS مع HTTPS.

### تلقائياً (GitHub Actions)
المستودع يحتوي `.github/workflows/android.yml`: عند كل push يُبنى `app-debug.apk` ويُرفع كـ artifact جاهز للتثبيت على أي جهاز.

---

## 5) نشر الخلفية على VPS

1. ثبّت Docker و Docker Compose، ثم:
   ```bash
   cd infra
   cp ../backend/.env.example ../backend/.env
   # عدّل TURN_SECRET strong و TURN_URL و ضع firebase-service-account.json في backend/
   docker compose up -d --build
   ```
2. افتح المنافذ: `8080/tcp` (خلفية خلف Nginx/Caddy بـ HTTPS)، `3478/tcp+udp` و `5349/tcp` (coturn)، ونطاق وسائط WebRTC UDP.
3. في التطبيق: شاشة الإعدادات → أدخل عنوان HTTPS للخادم واحفظه؛ يتم اشتقاق عنوان WS (`wss://.../ws`) تلقائياً.

## استكشاف الأخطاء الشائعة

| العَرَض | السبب/الحل |
|---|---|
| المعرّف فارغ في الإعدادات | `google-services.json` قالب غير حقيقي؛ استبدله من لوحة Firebase وتأكد من اتصال الإنترنت وأعد فتح التطبيق. |
| `/health` يعرض `fcm:false` | مفتاح Admin غير موجود في `backend/firebase-service-account.json`؛ أعد التشغيل بعده. |
| لا تصل إشعارات على Android 13+ | منح إذن الإشعارات من إعدادات النظام، أو أعد تشغيل التطبيق بعد الطلب. |
| `test:fcm` يفشل `InvalidRegistration` | المعرّف قديم أو ينتمي لمشروع Firebase مختلف؛ انسخه من شاشة الإعدادات الحالية. |
| إشعارات الرسائل تصل لكن بدون نافذة مكالمة | تأكد أن الحقل `type=incoming_call` و`android.priority=high`؛ والقناة `wasel_calls` موجودة. |
