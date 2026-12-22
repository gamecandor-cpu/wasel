import { pool } from "./postgres";

export type Row = Record<string, any>;

/**
 * Routes through a real PostgreSQL connection when it is reachable;
 * when the database is down the query returns an empty result and the
 * route layer keeps an in-memory fallback so the server still boots
 * (useful for local development and CI health checks).
 */
export async function safeQuery(text: string, params: any[] = []): Promise<Row[]> {
  try {
    const r = await pool.query(text, params);
    return r.rows;
  } catch (e) {
    console.warn("[DB] query failed:", (e as Error).message);
    return [];
  }
}

/** In-memory fallback stores (only used when Postgres is unavailable). */
export const mem = {
  users: new Map<string, Row>(),
  usersByHandle: new Map<string, Row>(),
  conversations: new Map<string, Row>(),
  members: new Map<string, string[]>(),
  messages: [] as Row[],
  calls: [] as Row[],
};

export function membersKeysByUser(userId: string): string[] {
  const out: string[] = [];
  for (const [convId, members] of mem.members.entries()) {
    if (members.includes(userId)) out.push(convId);
  }
  return out;
}
