#!/usr/bin/env bash
# وابل: تثبيت الإنتاج على خادم Ubuntu 22/24 (VPS) بضغطة واحدة.
# الاستخدام على الخادم كجذر:
#   sudo bash scripts/vps-bootstrap.sh <domain> <path-to-firebase-service-account.json> [turn-secret]
# مثال بدون نطاق رسمي (يعمل عبر nip.io مع شهادة Let's Encrypt):
#   sudo bash scripts/vps-bootstrap.sh 203-0-113-10.nip.io /root/firebase-service-account.json
set -euo pipefail

DOMAIN="${1:?"أدخل النطاق أو اسم nip.io كوسيط أول"}"
SA="${2:?"أدخل مسل ملف firebase-service-account.json"}"
TURN_SECRET="${3:-$(openssl rand -hex 32)}"
APP_DIR=/opt/wasel
REPO_URL="https://github.com/gamecandor-cpu/wasel.git"

if [ ! -f "$SA" ]; then echo "ملف خدمة Firebase غير موجود: $SA" >&2; exit 1; fi

export DEBIAN_FRONTEND=noninteractive

# 1) Docker إن لم يكن مثبتاً
if ! command -v docker >/dev/null 2>&1; then
  curl -fsSL https://get.docker.com | sh
fi
if ! docker compose version >/dev/null 2>&1; then
  apt-get update -y && apt-get install -y docker-compose-plugin
fi

# 2) الكود
if [ -d "$APP_DIR/.git" ]; then
  git -C "$APP_DIR" pull --ff-only
else
  git clone "$REPO_URL" "$APP_DIR"
fi
cd "$APP_DIR"

# 3) أسرار وبيئة
POSTGRES_PASSWORD=$(openssl rand -hex 16)
mkdir -p backend
cat > backend/.env <<EOF
PORT=8080
NODE_ENV=production
TURN_SECRET=$TURN_SECRET
TURN_REALM=$DOMAIN
TURN_URL=turn:$DOMAIN:3478
DATABASE_URL=postgres://wasel:$POSTGRES_PASSWORD@postgres:5432/wasel
REDIS_URL=redis://redis:6379
EOF

cp "$SA" backend/firebase-service-account.json
chmod 600 backend/firebase-service-account.json

FIREBASE_JSON_ESCAPED=$(python3 -c 'import json,sys; print(json.dumps(open(sys.argv[1]).read()))' "$SA")
cat > infra/.env <<EOF
SITE_DOMAIN=$DOMAIN
TURN_SECRET=$TURN_SECRET
TURN_REALM=$DOMAIN
POSTGRES_PASSWORD=$POSTGRES_PASSWORD
FIREBASE_CREDENTIALS_JSON=$FIREBASE_JSON_ESCAPED
EOF

# 4) جدار الحماية (لاحظ: قائمة أمان السحابة في لوحة مقدم الخدمة يجب أن تفتح نفس المنافذ)
if command -v ufw >/dev/null 2>&1; then
  ufw allow 22/tcp || true
  ufw allow 80/tcp || true
  ufw allow 443/tcp || true
  ufw allow 3478/tcp || true
  ufw allow 3478/udp || true
  ufw allow 5349/tcp || true
  ufw allow 49152:65535/udp || true
  ufw --force enable || true
fi

# 5) التشغيل
docker compose -f infra/docker-compose.yml up -d --build

echo "في انتظار الفحص الصحي…"
for _ in $(seq 1 40); do
  if curl -fs http://127.0.0.1:8080/health >/dev/null 2>&1; then break; fi
  sleep 5
done

echo "================ النتيجة ================"
curl -sS http://127.0.0.1:8080/health || true
echo
echo "رابط التطبيق:        https://$DOMAIN"
echo "رابط TURN:           turn:$DOMAIN:3478"
echo "ملف الإشارات:        backend/.env"
echo "إعادة التشغيل لاحقاً: cd $APP_DIR && docker compose -f infra/docker-compose.yml up -d"
