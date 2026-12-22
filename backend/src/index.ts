import "dotenv/config";
import http from "http";
import crypto from "crypto";
import express from "express";
import cors from "cors";
import { WebSocketServer, WebSocket } from "ws";
import { verifyPostgres } from "./db/postgres";
import { connectRedis } from "./db/redis";
import { safeQuery, mem, membersKeysByUser } from "./db/db";
import { initFirebaseAdmin, fcmReady, sendIncomingCallPush, sendMessagePush, sendTestPush } from "./services/fcm";

const PORT = Number(process.env.PORT || 8080);
const TURN_SECRET = process.env.TURN_SECRET || "REPLACE_WITH_STRONG_TURN_SECRET";
const TURN_URL = process.env.TURN_URL || "turn:turn.yourdomain.com:3478";

const app = express();
app.use(cors());
app.use(express.json());

// ---------- Health ----------
app.get("/health", (_req, res) => {
  res.json({ ok: true, service: "wasel-signaling", fcm: fcmReady(), time: new Date().toISOString() });
});

// ---------- TURN / STUN ephemeral credentials (coturn HMAC-SHA1) ----------
app.get("/api/turn-credentials/:userId", (req, res) => {
  const ttl = 3600;
  const unixExpiry = Math.floor(Date.now() / 1000) + ttl;
  const username = `${unixExpiry}:${req.params.userId}`;
  const hmac = crypto.createHmac("sha1", TURN_SECRET);
  hmac.update(username);
  res.json({
    urls: [TURN_URL, "stun:stun.l.google.com:19302"],
    username,
    credential: hmac.digest("base64"),
    ttl,
  });
});

// ---------- Users ----------
app.post("/api/users", async (req, res) => {
  const { displayName, handle, bio, fcmToken } = req.body;
  if (!displayName || !handle) return res.status(400).json({ error: "displayName and handle required" });
  const q = await safeQuery(
    `INSERT INTO users (display_name, handle, bio, fcm_token)
     VALUES ($1, $2, $3, $4)
     ON CONFLICT (handle) DO UPDATE SET display_name = EXCLUDED.display_name, bio = EXCLUDED.bio,
       fcm_token = COALESCE(EXCLUDED.fcm_token, users.fcm_token)
     RETURNING id, display_name, handle, bio, fcm_token, created_at`,
    [displayName, handle, bio || "", fcmToken || null]
  );
  if (q.length) return res.json(q[0]);

  // in-memory fallback (Postgres down)
  const existing = mem.usersByHandle.get(handle);
  if (existing) {
    existing.display_name = displayName;
    existing.bio = bio || "";
    if (fcmToken) existing.fcm_token = fcmToken;
    return res.json(existing);
  }
  const user = {
    id: crypto.randomUUID(),
    display_name: displayName,
    handle,
    bio: bio || "",
    fcm_token: fcmToken || null,
    created_at: new Date().toISOString(),
  };
  mem.users.set(user.id, user);
  mem.usersByHandle.set(handle, user);
  res.status(201).json(user);
});

app.post("/api/users/:userId/fcm-token", async (req, res) => {
  const { fcmToken } = req.body;
  await safeQuery("UPDATE users SET fcm_token = $1 WHERE id = $2", [fcmToken, req.params.userId]);
  const u = mem.users.get(req.params.userId);
  if (u) u.fcm_token = fcmToken;
  res.json({ ok: true });
});

app.get("/api/users/:userId", async (req, res) => {
  const q = await safeQuery("SELECT id, display_name, handle, bio, fcm_token, created_at FROM users WHERE id = $1", [req.params.userId]);
  if (q.length) return res.json(q[0]);
  const u = mem.users.get(req.params.userId);
  if (u) return res.json(u);
  res.status(404).json({ error: "not found" });
});

app.get("/api/users", async (req, res) => {
  const q = await safeQuery(
    "SELECT id, display_name, handle, bio FROM users WHERE ($1 = '' OR handle ILIKE '%' || $1 || '%' OR display_name ILIKE '%' || $1 || '%') ORDER BY display_name LIMIT 50",
    [String(req.query.q || "")]
  );
  if (q.length) return res.json(q);
  const needle = String(req.query.q || "").toLowerCase();
  res.json(
    [...mem.users.values()]
      .filter((u) => !needle || u.handle.includes(needle) || u.display_name.toLowerCase().includes(needle))
      .map(({ id, display_name, handle, bio }) => ({ id, display_name, handle, bio }))
  );
});

// ---------- Conversations ----------
app.get("/api/conversations", async (req, res) => {
  const userId = String(req.query.userId || "");
  const q = await safeQuery(
    `SELECT c.id, c.title, c.is_group, c.created_at,
            (SELECT body FROM messages m WHERE m.conversation_id = c.id ORDER BY created_at DESC LIMIT 1) AS last_message
     FROM conversations c
     JOIN conversation_members cm ON cm.conversation_id = c.id
     WHERE cm.user_id = $1 ORDER BY c.created_at DESC`,
    [userId]
  );
  if (q.length) return res.json(q);
  res.json(membersKeysByUser(userId).map((id) => mem.conversations.get(id)).filter(Boolean));
});

app.post("/api/conversations", async (req, res) => {
  const { title, memberIds, isGroup } = req.body as { title?: string; memberIds: string[]; isGroup?: boolean };
  const q = await safeQuery(
    `INSERT INTO conversations (title, is_group) VALUES ($1, $2) RETURNING id, title, is_group, created_at`,
    [title || null, Boolean(isGroup)]
  );
  let conv = q[0];
  if (!conv) {
    conv = {
      id: crypto.randomUUID(),
      title: title || null,
      is_group: Boolean(isGroup),
      created_at: new Date().toISOString(),
    };
    mem.conversations.set(conv.id, conv);
  }
  for (const uid of memberIds || []) {
    await safeQuery("INSERT INTO conversation_members (conversation_id, user_id) VALUES ($1, $2) ON CONFLICT DO NOTHING", [conv.id, uid]);
    if (!mem.members.has(conv.id)) mem.members.set(conv.id, []);
    mem.members.get(conv.id)!.push(uid);
  }
  res.status(201).json(conv);
});

app.get("/api/conversations/:id/messages", async (req, res) => {
  const q = await safeQuery(
    "SELECT id, conversation_id, sender_id, msg_type, body, media_url, created_at FROM messages WHERE conversation_id = $1 ORDER BY created_at ASC LIMIT 200",
    [req.params.id]
  );
  if (q.length) return res.json(q);
  res.json(mem.messages.filter((m) => m.conversation_id === req.params.id));
});

app.post("/api/conversations/:id/messages", async (req, res) => {
  const { senderId, senderName, msgType, body, mediaUrl, recipientToken, recipientId } = req.body;
  const q = await safeQuery(
    "INSERT INTO messages (conversation_id, sender_id, msg_type, body, media_url) VALUES ($1,$2,$3,$4,$5) RETURNING *",
    [req.params.id, senderId, msgType || "text", body, mediaUrl || null]
  );
  let row = q[0];
  if (!row) {
    row = {
      id: crypto.randomUUID(),
      conversation_id: req.params.id,
      sender_id: senderId,
      msg_type: msgType || "text",
      body,
      media_url: mediaUrl || null,
      created_at: new Date().toISOString(),
    };
    mem.messages.push(row);
  }
  // Resolve recipient FCM token: explicit token, or lookup by recipientId.
  let token: string | null = recipientToken || null;
  if (!token && recipientId) {
    const u = await safeQuery("SELECT fcm_token FROM users WHERE id = $1", [recipientId]);
    token = u[0]?.fcm_token || mem.users.get(recipientId)?.fcm_token || null;
  }
  if (token) {
    sendMessagePush(token, senderName || "واصل", String(body || "")).catch((e) => console.error("[FCM] message push failed", e));
  }
  res.status(201).json(row);
});

// Test push: POST /api/test-push { fcmToken, title?, body? }
app.post("/api/test-push", async (req, res) => {
  const { fcmToken, title, body } = req.body;
  if (!fcmToken) return res.status(400).json({ error: "fcmToken required" });
  if (!fcmReady()) return res.status(503).json({ error: "FCM not configured (missing firebase-service-account.json)" });
  try {
    const messageId = await sendTestPush(fcmToken, title || "اختبار واصل", body || "الإشعارات تعمل ✓");
    res.json({ ok: true, messageId });
  } catch (e) {
    res.status(502).json({ ok: false, error: "FCM rejected the token", detail: (e as Error).message });
  }
});

// ---------- Call logs ----------
app.get("/api/calls/:userId", async (req, res) => {
  const q = await safeQuery(
    "SELECT * FROM call_logs WHERE caller_id = $1 OR callee_id = $1 ORDER BY started_at DESC LIMIT 100",
    [req.params.userId]
  );
  if (q.length) return res.json(q);
  res.json(
    mem.calls.filter((c) => c.caller_id === req.params.userId || c.callee_id === req.params.userId)
  );
});

app.post("/api/calls", async (req, res) => {
  const { callerId, calleeId, roomId, mode, status } = req.body;
  const q = await safeQuery(
    "INSERT INTO call_logs (caller_id, callee_id, room_id, mode, status) VALUES ($1,$2,$3,$4,$5) RETURNING *",
    [callerId, calleeId || null, roomId || null, mode || "voice", status || "ringing"]
  );
  if (q.length) return res.status(201).json(q[0]);
  const row = {
    id: crypto.randomUUID(),
    caller_id: callerId,
    callee_id: calleeId || null,
    room_id: roomId || null,
    mode: mode || "voice",
    status: status || "ringing",
    duration_seconds: 0,
    started_at: new Date().toISOString(),
    ended_at: null,
  };
  mem.calls.push(row);
  res.status(201).json(row);
});

app.patch("/api/calls/:id", async (req, res) => {
  const { status, durationSeconds, endedAt } = req.body;
  await safeQuery(
    "UPDATE call_logs SET status = COALESCE($2, status), duration_seconds = COALESCE($3, duration_seconds), ended_at = COALESCE($4, ended_at) WHERE id = $1",
    [req.params.id, status || null, durationSeconds ?? null, endedAt || null]
  );
  res.json({ ok: true });
});

// ---------- WebSocket signaling ----------
const server = http.createServer(app);
const wss = new WebSocketServer({ server, path: "/ws" });

const clients = new Map<string, WebSocket>();
const rooms = new Map<string, Set<string>>();

interface SignalMessage {
  type: "register" | "offer" | "answer" | "ice" | "call_invite" | "call_end" | "join_room" | "leave_room" | "chat";
  userId?: string;
  to?: string;
  roomId?: string;
  payload?: any;
}

wss.on("connection", (ws) => {
  let currentUserId: string | null = null;

  ws.on("message", async (raw) => {
    try {
      const msg: SignalMessage = JSON.parse(raw.toString());

      if (msg.type === "register" && msg.userId) {
        currentUserId = msg.userId;
        clients.set(currentUserId, ws);
        ws.send(JSON.stringify({ type: "registered", userId: currentUserId }));
        return;
      }
      if (!currentUserId) return;

      if (msg.type === "join_room" && msg.roomId) {
        if (!rooms.has(msg.roomId)) rooms.set(msg.roomId, new Set());
        const set = rooms.get(msg.roomId)!;
        set.add(currentUserId);
        for (const peerId of set) {
          if (peerId !== currentUserId) {
            clients.get(peerId)?.send(JSON.stringify({ type: "peer_joined", roomId: msg.roomId, peerId: currentUserId }));
          }
        }
        return;
      }
      if (msg.type === "leave_room" && msg.roomId) {
        const set = rooms.get(msg.roomId);
        if (set) {
          set.delete(currentUserId);
          for (const peerId of set) {
            clients.get(peerId)?.send(JSON.stringify({ type: "peer_left", roomId: msg.roomId, peerId: currentUserId }));
          }
        }
        return;
      }

      // Relay direct signaling (offer / answer / ice / call_invite / call_end / chat)
      if (msg.to) {
        const targetWs = clients.get(msg.to);
        if (targetWs && targetWs.readyState === WebSocket.OPEN) {
          targetWs.send(JSON.stringify({ ...msg, from: currentUserId }));
          return;
        }
        // Offline fallback: push over FCM
        if (msg.type === "call_invite") {
          const u = await safeQuery("SELECT fcm_token FROM users WHERE id = $1", [msg.to]);
          const caller = await safeQuery("SELECT display_name FROM users WHERE id = $1", [currentUserId]);
          const fcmToken = u[0]?.fcm_token || mem.users.get(msg.to)?.fcm_token || null;
          if (fcmToken) {
            await sendIncomingCallPush(fcmToken, {
              callId: msg.payload?.callId || crypto.randomUUID(),
              callerId: currentUserId,
              callerName: caller[0]?.display_name || mem.users.get(currentUserId)?.display_name || "متصل",
              mode: msg.payload?.mode || "video",
            });
          }
        }
        if (msg.type === "chat") {
          const fcmToken = mem.users.get(msg.to)?.fcm_token || null;
          if (fcmToken) {
            sendMessagePush(fcmToken, msg.payload?.senderName || "واصل", String(msg.payload?.body || "")).catch(() => {});
          }
        }
      }
    } catch (err) {
      console.error("[WS] Invalid message:", err);
    }
  });

  ws.on("close", () => {
    if (currentUserId) {
      clients.delete(currentUserId);
      for (const [roomId, set] of rooms.entries()) {
        if (set.delete(currentUserId)) {
          for (const peerId of set) {
            clients.get(peerId)?.send(JSON.stringify({ type: "peer_left", roomId: roomId, peerId: currentUserId }));
          }
        }
      }
    }
  });
});

async function boot() {
  initFirebaseAdmin();
  try {
    await verifyPostgres();
  } catch (e) {
    console.warn("[PostgreSQL] Not reachable; using in-memory fallback.", (e as Error).message);
  }
  try {
    await connectRedis();
  } catch (e) {
    console.warn("[Redis] Not reachable; presence tracking disabled.", (e as Error).message);
  }
  server.listen(PORT, () => console.log(`[Wasel Backend] Listening on :${PORT} (REST + WS /ws)`));
}

boot();
