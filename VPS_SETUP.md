# دليل نشر VPS دائم + TURN (مكالمات بين بلدان وشبكات مختلفة)

هذا الدليل ينشر الخادم كاملاً: REST + WebSocket + PostgreSQL + Redis + **coturn (TURN)** + Caddy (HTTPS تلقائي).
الفرق عن Render: الخدمة لا تنام، وقناة TURN خاصة تمرر الصوت/الفيديو عندما يفشل الاتصال المباشر (بيانات جوال، NAT صارم، دولتان مختلفتان).

## 1) المنافذ المطلوبة في الخادم وجدار السحابة

| المنفذ | البروتوكول | الغرض |
|---|---|---|
| 22 | TCP | SSH |
| 80 | TCP | إعادة توجيه إلى 443 عبر Caddy |
| 443 | TCP | HTTPS (REST + WSS) |
| 3478 | TCP/UDP | coturn توقيع الجلسات |
| 5349 | TCP | coturn TLS (اختياري) |
| 49152–65535 | UDP | ترحيل وسائط TURN |

افتحها في لوحة مقدم الخدمة (Cloud Firewall / Security List) وفي `ufw` (السكربت يضبط الثاني تلقائياً).

## 2) الخيار أ: Oracle Cloud Always Free (مجاني للأبد، يتطلب بطاقة تحقق غير مخصومة)

1. سجّل في `oracle.com/cloud/free` → Start for Free، أكّد البريد.
2. أدخل البطاقة للتحقق فقط (لا تُخصم على موارد Always Free).
3. compartments: اختر الافتراضي، ثم **Compute → Instances → Create instance**.
4. الاسم `wasel-vps`؛ الصورة: **Ubuntu 24.04** (aarch64)؛ الشكل:
   - **VM.Standard.A1.Flex** → 1 OCPU و 1 GB RAM (علامة Always Free Eligible).
5. المفتاح: الصق محتوى المفتاح العام الجاهز:
   ```
   ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAINME7qf5aVVc1Y/2kd64Pxz55WuNm5eEukZbs6mSsQBE wasel-deploy
   ```
6. Networking: شبكة عامة (public subnet) مع عنوان عام إما Ephemeral أو Reserved (المفضّل Reserved حتى لا يتغير).
7. بعد التشغيل افتح **Networking → Virtual Cloud Networks → Security List → Add Ingress Rules** بالمنافذ في الجدول أعلاه (بروتوكول UDP للنطاق 49152–65535 ولـ3478).
8. لا تحتاج نطاقاً مدفوعاً: استخدم `nip.io`، مثلاً لعنوان `203.0.113.10`:
   `203-0-113-10.nip.io` (Caddy يصدر شهادة Let's Encrypt تلقائياً).

## 3) الخيار ب: مقدم مدفوع رخيص (Hetzner CX11 / DigitalOcean Basic droplet)

1. أنشئ droplet Ubuntu 24.04 بمواصفات صغيرة (1 vCPU / 1–2GB).
2. أضف نفس المفتاح العام أعلاه عند الإنشاء (أو الصقه لاحقاً في `~/.ssh/authorized_keys`).
3. افتح المنافذ من جدار الحماية في اللوحة.
4. النطاق: إما نطاقك الخاص `api.yourdomain.com` يشير إلى IP عبر A record، أو nip.io كما أعلاه.

## 4) التثبيت — طريقتان

### الطريقة 1: أُنفّذ أنا عبر SSH (الأسرع)
أرسل في المحادثة:
- IP الخادم
- اسم المستخدم (عادة `ubuntu` على Oracle/DO، أو `root`)
- وأكد أنك أضفت المفتاح العام أعلاه

سأثبت Docker، أنسخ المستودع، أضبط الأسرار، أشغّل Compose، وأتحقق من `/health`.

### الطريقة 2: نفّذ أنت بأمر واحد على الخادم
أولاً ارفع ملف Firebase إلى الخادم من جهازك:
```bash
scp backend/firebase-service-account.json ubuntu@الخادم:~/firebase-service-account.json
```
ثم على الخادم:
```bash
curl -fsSL https://raw.githubusercontent.com/gamecandor-cpu/wasel/main/scripts/vps-bootstrap.sh -o vps-bootstrap.sh
sudo bash vps-bootstrap.sh 203-0-113-10.nip.io ~/firebase-service-account.json
```
السكربت يثبت Docker، ينسخ الكود، يولّد كلمات سر Postgres/TURN، يشغّل الحاويات الخمس، ويعرض رابط النتيجة.

## 5) بعد الإقلاع — التحقق

```bash
curl https://النطاق/health
# يجب: {"ok":true,"service":"wasel-signaling","fcm":true,"db":true,...}
```
1. الصق `https://النطاق` في شاشة الإعداد بالتطبيق.
2. سجّل حسابين على جهازين مختلفين (أحدهما على بيانات الجوال والآخر على Wi-Fi لاختبار TURN).
3. ابدأ مكالمة؛ الخادم يعطي كل جهاز اعتماد TURN مؤقتاً من `GET /api/turn-credentials/:userId`، فتُمرر الوسائط عبر coturn عند فشل الاتصال المباشر.
4. سجلات coturn: `docker logs infra-coturn-1`، ورسائل الترحيل تظهر عند استخدام المرحّل.

## 6) الصيانة

```bash
cd /opt/wasel
git pull
docker compose -f infra/docker-compose.yml up -d --build
docker compose -f infra/docker-compose.yml logs -f backend
```
النسخ الاحتياطي: حجم التخزين `pgdata`؛ احتفظ به خارج الحاوية أو أضف لقطة يومية من مقدم الخدمة.

## 7) ملاحظة النطاق المجاني nip.io
- مناسب للتجربة والإنتاج المبدئي؛ الشهادة من Let's Encrypt صالحة للمتصفح والتطبيق.
- للعلامة التجارية لاحقاً اشترِ نطاقاً صغيراً وأشره بنفس الـ IP؛ غيّر `SITE_DOMAIN` وأعد التشغيل فقط.
