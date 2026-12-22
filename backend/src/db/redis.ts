import { createClient } from "redis";

export const redis = createClient({
  url: process.env.REDIS_URL || "redis://localhost:6379",
  socket: {
    // Give a few retries on boot, then stop hammering when Redis is absent (local dev / CI).
    reconnectStrategy: (retries) => (retries >= 5 ? false : Math.min(retries * 500, 5000)),
  },
});

redis.on("error", (err) => console.warn("[Redis] error:", err.message));

export async function connectRedis(): Promise<void> {
  if (redis.isOpen) return;
  try {
    await Promise.race([
      redis.connect(),
      new Promise<void>((resolve) => setTimeout(resolve, 3000)),
    ]);
  } catch (e) {
    console.warn("[Redis] Unavailable; presence tracking disabled.", (e as Error).message);
  }
}

export async function setUserOnline(userId: string, nodeId: string): Promise<void> {
  try {
    if (redis.isOpen) await redis.set(`presence:${userId}`, nodeId, { EX: 120 });
  } catch {
    /* presence is best-effort */
  }
}

export async function setUserOffline(userId: string): Promise<void> {
  try {
    if (redis.isOpen) await redis.del(`presence:${userId}`);
  } catch {
    /* presence is best-effort */
  }
}
