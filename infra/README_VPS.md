# دليل النشر على VPS

1. ثبّت Docker و Docker Compose على خادم Ubuntu VPS.
2. افتح المنافذ التالية في جدار الحماية (`ufw`):
   - `8080/tcp` (خادم الإشارات والـ API — أو ضع Nginx/Caddy بـ SSL على `443`)
   - `3478/tcp` و `3478/udp` (STUN/TURN)
   - `5349/tcp` (TURNS)
   - `49152:65535/udp` (وسائط WebRTC)
3. عدّل `static-auth-secret` و `realm` داخل `infra/coturn/turnserver.conf`.
4. ضع مفتاح Firebase Admin (`firebase-service-account.json`) داخل `backend/`.
5. شغّل: `docker compose up -d --build`.
