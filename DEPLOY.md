# دليل نشر خادم «واصل» (إشعارات + مكالمات WebRTC)

هذا الخادم هو الواجهة الخلفية الوحيدة التي يحتاجها التطبيق: REST API + WebSocket للإشارات + FCM pushes.
الكود في مجلد `backend/` (Node 20 + TypeScript + Express + `ws`).

## 1) ماذا يجب أن يُنشر؟

| المكوّن | إلزامي؟ | ملاحظة |
|---|---|---|
| خدمة `backend` (Express + WS على منفذ واحد) | إلزامي | يجب أن يكون عامًّا عبر **HTTPS** (التطبيق يرفض HTTP للإنتاج، ويعمل `wss` تلقائياً مع `https`) |
| Firebase Admin Service Account | إلزامي للإشعارات | متغير بيئة `FIREBASE_CREDENTIALS_JSON` أو ملف `firebase-service-account.json` |
| PostgreSQL | اختياري | عند غيابه يعمل الخادم بوضع ذاكرة مؤقتة (البيانات تُمسح عند إعادة التشغيل) |
| Redis | اختياري | presence فقط؛ غيابه لا يوقف الإقلاع |
| coturn (TURN) | اختياري | مكالمات Wi-Fi نفسها تكفيها STUN العام؛ المكالمات عبر شبكات خلوية/NAT صارمة تحتاجه |

> قاعدة بيانات الاختبار على جهازك تعمل بدون Postgres/Redis؛ لا توقف هذا النشر بسبب غيابهما.

---

## 2) الخيار الأول — منصة سحابية (الأسرع للتجربة وتشغيل الإشعارات)

منصات مقترحة: **Render** · **Railway** · **Fly.io**. كلها تنشر حاوية Docker أو تطبيق Node مباشرة.

### Render (خطوات فعلية)
1. سجّل في `render.com` ثم **New → Web Service**.
2. اربط مستودع GitHub الذي يحتوي المشروع، أو ارفع الكود عبر Git.
3. **Root Directory**: `backend`.
4. طريقة البناء:
   - الأسهل: **Runtime = Docker** و Dockerfile path = `backend/Dockerfile` (الجاهز في المشروع).
   - بديل Node: Build Command `npm run build`، Start Command `npm start`.
5. **Environment Variables**:
   - `FIREBASE_CREDENTIALS_JSON` = النص الكامل لملف `wasel-ab1e2-firebase-adminsdk-....json` (الأفضل من رفع ملف داخل الحاوية).
   - `TURN_SECRET` = قيمة عشوائية طويلة.
   - اختياري: `DATABASE_URL` (أضف Render Postgres) و `REDIS_URL` (Upstash Redis).
6. Health Check Path: `/health`.
7. بعد اكتمال النشر احصل على رابط مثل `https://wasel-xxxx.onrender.com`.
8. افتح `https://wasel-xxxx.onrender.com/health` يجب أن ترى:
   ```json
   {"ok":true,"service":"wasel-signaling","fcm":true,...}
   ```

### Railway / Fly.io (نفس المنطق)
- Railway: New Project → Deploy from GitHub → مجلد `backend`، اضبط المتغيرات من لوحة Variables.
- Fly.io: من داخل مجلد المشروع `fly launch` (يكتشف `backend/Dockerfile`)، ثم:
  ```bash
  fly secrets set FIREBASE_CREDENTIALS_JSON="$(cat backend/firebase-service-account.json)"
  fly deploy
  ```

> ملاحظة: الطبقات المجانية/التجريبية قد تدخل وضع السكون بعد الخمول؛ للإنتاج المستمر استخدم خطة مدفوعة أو خيار VPS أدناه.

### الربط بالتطبيق بعد النشر
1. افتح التطبيق → شاشة الإعداد → الصق رابط الخادم `https://...` (ليس `http://`).
2. سجّل حساباً (اسم + معرّف).
3. شاشة الإعدادات تعرض **FCM token**؛ اضغط **إرسال إشعار تجريبي** — يصل إشعار «الإشعارات تعمل ✓» عند وصول التوكن للخادم فعلياً.

---

## 3) الخيار الثاني — VPS حقيقي (إنتاج مستقر للمكالمات)

خوادم مقترحة: Hetzner · DigitalOcean · Vultr · Linode (Ubuntu 24.04، 1–2 vCPU / 2GB تكفي).

### 3.1 DNS
- سجل A: `api.example.com → IP الخادم` (للـ API وWebSocket عبر Caddy/Nginx على 443).
- سجل A: `turn.example.com → IP الخادم` (لـ TURN إن وُجد).

### 3.2 تثبيت Docker
```bash
curl -fsSL https://get.docker.com | sh
```

### 3.3 الملفات والإعدادات
1. ارفع المستودع إلى الخادم (`git clone` أو `scp`).
2. ضع `backend/firebase-service-account.json` بجانب الكود.
3. عدّل `backend/.env`:
   ```env
   PORT=8080
   DATABASE_URL=postgres://wasel_user:كلمة-سر-قوية@postgres:5432/wasel
   REDIS_URL=redis://redis:6379
   TURN_URL=turn:turn.example.com:3478
   TURN_SECRET=كلمة-سر-قوية-جداً
   FIREBASE_SERVICE_ACCOUNT_PATH=./firebase-service-account.json
   ```
4. عدّل `infra/coturn/turnserver.conf`:
   - `static-auth-secret` = نفس قيمة `TURN_SECRET`.
   - `realm=turn.example.com`.

### 3.4 جدار الحماية
```bash
ufw allow 22/tcp
ufw allow 443/tcp
ufw allow 3478/tcp
ufw allow 3478/udp
ufw allow 49152:65535/udp
ufw enable
```

### 3.5 التشغيل
```bash
cd infra
docker compose up -d --build
```
الحاوية `backend` تعمل على `8080` داخلياً، مع Postgres وRedis وcoturn.

### 3.6 HTTPS عكسي (Caddy — الأسهل)
ثبّت Caddy ثم `/etc/caddy/Caddyfile`:
```caddy
api.example.com {
    reverse_proxy localhost:8080
}
```
Caddy يصدر شهادة Let's Encrypt تلقائياً ويمرّر WebSocket (`/ws`) دون إعداد إضافي. أعد التحميل:
```bash
systemctl reload caddy
```

### 3.7 التحقق
```bash
curl https://api.example.com/health
# {"ok":true,"service":"wasel-signaling","fcm":true,...}
```

---

## 4) مسار الإشعار والمكالمة بعد النشر

1. التطبيق يسجّل توكن FCM عند الإقلاع ويرسله عبر `POST /api/users/:id/fcm-token`.
2. **مكالمة واردة**: الخادم يستقبل `call_invite` عبر WebSocket؛ إذا كان المدعو غير متصل، يرسل `POST` دفعة FCM عالية الأولوية `type=incoming_call` فتفتح `IncomingCallActivity` بإشعار ملء الشاشة.
3. **رسالة**: دفعة `type=message` على قناة `wasel_messages`.
4. عند اتصال الطرفين، وسائط الصوت/الفيديو تتدفق مباشرة بينهما عبر WebRTC (ولا تمر عبر الخادم إلا في حال ترحيل TURN).

## 5) ملاحظات WebRTC (STUN/TURN)
- نفس الشبكة (Wi-Fi واحد): STUN العام `stun:stun.l.google.com:19302` كافٍ — لا حاجة لـ coturn.
- شبكات خلوية أو NAT صارم: دون TURN تفشل المكالمات؛ شغّل حاوية coturn الموجودة في `infra/` وافتح نطاق UDP `49152–65535`.
- الخادم يُصدر اعتماد TURN مؤقتاً عبر `GET /api/turn-credentials/:userId` (HMAC) حسب `TURN_SECRET`.

## 6) قبل الإطلاق — قائمة أمان
- [ ] كلمات سر Postgres/Redis/TURN قوية وغير منسوخة من `.env.example`.
- [ ] لا ترفع `firebase-service-account.json` أو `android/app/google-services.json` إلى Git (مستثناة في `.gitignore`).
- [ ] الإنتاج عبر HTTPS فقط (`wss` للتطبيق).
- [ ] فعّل قياس الرسائل في Firebase Console → Cloud Messaging إن لزم، وتأكد أن الحزمة المسجلة `com.wasel.app`.
- [ ] للإصدار النهائي من APK ابنِ توقيع **release** بدل debug.

## 7) النشر الفعلي الذي تم تنفيذه

| العنصر | القيمة |
|---|---|
| الخدمة | `wasel-signaling` (Render خطة free، منطقة oregon) |
| رابط API/WebSocket | `https://wasel-signaling-b4w8.onrender.com` |
| فحص الصحة | `GET /health` → `{"ok":true,"fcm":true,...}` |
| لوحة التحكم | https://dashboard.render.com/web/srv-dckshgifngtc7396s9sg |
| الأسرار المضبوطة | `FIREBASE_CREDENTIALS_JSON`، `TURN_SECRET` |

ملاحظات التشغيل:
- الخطة الحرة تنام بعد 15 دقيقة خمول (أول طلب يستغرق إقلاعاً بضع عشرات الثواني)؛ للمكالمات الدائمة استخدم خطة مدفوعة.
- المستودع عام مؤقتاً لأن Render ربطه بلا تفويض GitHub App؛ لا توجد فيه أي أسرار (الملفات الحقيقية مستبعدة بـ `.gitignore`). لاحقاً: فعّل GitHub App من لوحة Render ثم أعد المستودع خاصاً.
- بدون Postgres/Redis تعمل البيانات في الذاكرة (تُصفّر عند إعادة النشر)؛ اربط Render Postgres عند الحاجة للديمومة.
