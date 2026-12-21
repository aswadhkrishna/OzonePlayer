/**
 * Ozone Player — Together Online Relay Server (Cloudflare Workers + Durable Objects)
 *
 * Uses SQLite-backed Durable Objects (Free-plan compatible) and the WebSocket
 * Hibernation API so active rooms stay globally consistent with zero cold-start
 * sleep and minimal compute usage.
 */

import { DurableObject } from "cloudflare:workers";

const ROOM_TTL_MS = 24 * 60 * 60 * 1000;
const INBOX_TTL_MS = 7 * 24 * 60 * 60 * 1000;
const MAX_INBOX_SEND_BODY_BYTES = 16 * 1024;
const MAX_INBOX_PENDING_MESSAGES = 200;
const INBOX_SENT_AT_PAST_WINDOW_MS = 7 * 24 * 60 * 60 * 1000;
const INBOX_SENT_AT_FUTURE_WINDOW_MS = 5 * 60 * 1000;
const RESOLVE_RATE_WINDOW_MS = 60 * 1000;
const RESOLVE_RATE_MAX_PER_MIN = 10;
const SEND_RATE_WINDOW_MS = 60 * 1000;
const SEND_RATE_MAX_PER_MIN = 30;

async function derivePeerKey(clientId) {
  const clean = (clientId || "").trim();
  if (!clean) return "";
  const data = new TextEncoder().encode("ozone-peer-v1|" + clean);
  const hash = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(hash))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("")
    .slice(0, 32);
}

function isValidPeerKey(peerKey) {
  return typeof peerKey === "string" && /^[a-zA-Z0-9_-]{8,64}$/.test(peerKey);
}

function isValidMessageId(id) {
  return typeof id === "string" && /^[A-Za-z0-9_-]{8,80}$/.test(id);
}

function isValidInboxToken(token) {
  return typeof token === "string" && token.length >= 16 && token.length <= 256;
}

function isValidClientId(clientId) {
  return typeof clientId === "string" && clientId.length >= 8 && clientId.length <= 64;
}

async function sha256Hex(value) {
  const data = new TextEncoder().encode(value);
  const hash = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(hash))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const encoder = new TextEncoder();
  const bufA = encoder.encode(a);
  const bufB = encoder.encode(b);
  if (bufA.length !== bufB.length) return false;
  let diff = 0;
  for (let i = 0; i < bufA.length; i++) {
    diff |= bufA[i] ^ bufB[i];
  }
  return diff === 0;
}

function getClientIp(request) {
  const cfIp = (request.headers.get("CF-Connecting-IP") || "").trim();
  if (cfIp) return cfIp.slice(0, 128);
  const xff = (request.headers.get("X-Forwarded-For") || "").split(",")[0].trim();
  if (xff) return xff.slice(0, 128);
  return "unknown";
}

function clampSentAtMs(rawSentAtMs, now) {
  const parsed = Number(rawSentAtMs);
  if (!Number.isFinite(parsed) || parsed <= 0) return now;
  const minTs = now - INBOX_SENT_AT_PAST_WINDOW_MS;
  const maxTs = now + INBOX_SENT_AT_FUTURE_WINDOW_MS;
  return Math.min(maxTs, Math.max(minTs, Math.trunc(parsed)));
}

function capOptionalString(value, maxLen) {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  if (!trimmed) return null;
  return trimmed.slice(0, maxLen);
}

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-Session-Id, X-Inbox-Token, X-Social-Token",
};

function jsonResponse(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json",
      ...CORS_HEADERS,
      ...extraHeaders,
    },
  });
}

function sendJson(ws, obj) {
  if (!ws) return;
  try {
    ws.send(JSON.stringify(obj));
  } catch {
    // Socket already closed or closing
  }
}

function defaultSettings(raw) {
  return {
    allowGuestsToAddTracks: raw?.allowGuestsToAddTracks ?? true,
    allowGuestsToControlPlayback: raw?.allowGuestsToControlPlayback ?? false,
    requireHostApprovalToJoin: raw?.requireHostApprovalToJoin ?? true,
  };
}

function buildWsUrl(request, url, sessionId) {
  const host = request.headers.get("Host") || url.host;
  const proto = url.protocol === "http:" ? "ws:" : "wss:";
  return `${proto}//${host}/v1/together/ws?sessionId=${encodeURIComponent(sessionId)}`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (url.pathname === "/" || url.pathname === "/health") {
      return jsonResponse({
        ok: true,
        service: "Ozone Together Online Relay Server (Cloudflare Workers + Durable Objects)",
        version: "2.0.0",
      });
    }

    const pathname = url.pathname.replace(/^\/v1/, "");

    if (request.method === "POST" && pathname === "/together/sessions") {
      return handleCreateSession(request, url, env);
    }

    if (request.method === "POST" && pathname === "/together/sessions/resolve") {
      return handleResolveSession(request, url, env);
    }

    if (pathname.startsWith("/chat/inbox")) {
      return handleUserInboxRequest(request, url, pathname, env);
    }

    if (pathname.startsWith("/social/")) {
      return handleSocialRequest(request, url, pathname, env);
    }

    if (
      request.headers.get("Upgrade")?.toLowerCase() === "websocket" ||
      pathname === "/together/ws" ||
      pathname === "/together"
    ) {
      return handleWebSocketUpgrade(request, url, env);
    }

    return jsonResponse({ ok: false, error: "Not Found" }, 404);
  },
};

async function handleCreateSession(request, url, env) {
  // Accept either existing Bearer auth (backward-compatible) or valid X-Social-Token
  if (env.DB) {
    const socialToken = (request.headers.get("X-Social-Token") || "").trim();
    if (socialToken) {
      const socialCaller = await authenticateSocialCaller(request, env);
      if (!socialCaller) {
        return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
      }
    }
  }
  try {
    const body = await request.json().catch(() => ({}));
    const hostDisplayName = (body.hostDisplayName || "Host").trim() || "Host";
    const settings = defaultSettings(body.settings);

    const sessionId = crypto.randomUUID();
    const hostKey = crypto.randomUUID().replace(/-/g, "");
    const guestKey = crypto.randomUUID().replace(/-/g, "");
    const createdAt = Date.now();
    const expiresAt = createdAt + ROOM_TTL_MS;

    const registry = env.CODE_REGISTRY.get(env.CODE_REGISTRY.idFromName("global"));
    const allocRes = await registry.fetch("https://do.internal/allocate", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ sessionId, expiresAt }),
    });

    if (!allocRes.ok) {
      return jsonResponse({ ok: false, error: "Failed to allocate room code" }, 500);
    }

    const { code } = await allocRes.json();

    const roomStub = env.TOGETHER_ROOM.get(env.TOGETHER_ROOM.idFromName(sessionId));
    const initRes = await roomStub.fetch("https://do.internal/init", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        sessionId,
        code,
        hostKey,
        guestKey,
        settings,
        hostDisplayName,
        createdAt,
        expiresAt,
      }),
    });

    if (!initRes.ok) {
      await registry.fetch("https://do.internal/release", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code }),
      });
      return jsonResponse({ ok: false, error: "Failed to initialize room" }, 500);
    }

    return jsonResponse({
      sessionId,
      code,
      hostKey,
      guestKey,
      wsUrl: buildWsUrl(request, url, sessionId),
      settings,
    });
  } catch (e) {
    return jsonResponse({ ok: false, error: e?.message || "Failed to create session" }, 500);
  }
}

async function handleResolveSession(request, url, env) {
  // Accept either existing Bearer auth (backward-compatible) or valid X-Social-Token
  if (env.DB) {
    const socialToken = (request.headers.get("X-Social-Token") || "").trim();
    if (socialToken) {
      const socialCaller = await authenticateSocialCaller(request, env);
      if (!socialCaller) {
        return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
      }
    }
  }
  try {
    const clientIp = getClientIp(request);
    const registry = env.CODE_REGISTRY.get(env.CODE_REGISTRY.idFromName("global"));

    const rateRes = await registry.fetch("https://do.internal/rate-limit/check", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ip: clientIp }),
    });
    if (!rateRes.ok) {
      const rateBody = await rateRes.json().catch(() => ({}));
      const retryAfterSec = Number(rateBody.retryAfterSec) || 60;
      return jsonResponse(
        { ok: false, error: "Too many attempts. Please try again later." },
        429,
        { "Retry-After": String(retryAfterSec) },
      );
    }

    const body = await request.json().catch(() => ({}));
    const code = (body.code || "").trim().toUpperCase();
    if (!code) {
      return jsonResponse({ ok: false, error: "Room code is required" }, 400);
    }

    const lookupRes = await registry.fetch(
      `https://do.internal/resolve?code=${encodeURIComponent(code)}`,
    );

    if (!lookupRes.ok) {
      await registry.fetch("https://do.internal/rate-limit/result", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ip: clientIp, success: false }),
      }).catch(() => {});
      return jsonResponse({ ok: false, error: "Session not found or expired" }, 404);
    }

    const { sessionId } = await lookupRes.json();
    const roomStub = env.TOGETHER_ROOM.get(env.TOGETHER_ROOM.idFromName(sessionId));
    const infoRes = await roomStub.fetch("https://do.internal/info");

    if (!infoRes.ok) {
      await registry.fetch("https://do.internal/release", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code }),
      });
      await registry.fetch("https://do.internal/rate-limit/result", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ip: clientIp, success: false }),
      }).catch(() => {});
      return jsonResponse({ ok: false, error: "Session not found or expired" }, 404);
    }

    await registry.fetch("https://do.internal/rate-limit/result", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ip: clientIp, success: true }),
    }).catch(() => {});

    const info = await infoRes.json();
    return jsonResponse({
      sessionId: info.sessionId,
      guestKey: info.guestKey,
      wsUrl: buildWsUrl(request, url, info.sessionId),
      settings: info.settings,
    });
  } catch (e) {
    return jsonResponse({ ok: false, error: e?.message || "Failed to resolve code" }, 500);
  }
}

async function handleWebSocketUpgrade(request, url, env) {
  if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
    return jsonResponse({ ok: false, error: "Expected WebSocket upgrade" }, 426);
  }

  const sessionId =
    url.searchParams.get("sessionId")?.trim() ||
    request.headers.get("X-Session-Id")?.trim() ||
    "";

  if (!sessionId) {
    return jsonResponse({ ok: false, error: "Missing sessionId" }, 400);
  }

  const roomStub = env.TOGETHER_ROOM.get(env.TOGETHER_ROOM.idFromName(sessionId));
  return roomStub.fetch(request);
}

async function handleUserInboxRequest(request, url, pathname, env) {
  if (!env.USER_INBOX) {
    return jsonResponse({ ok: false, error: "UserInbox binding not configured" }, 503);
  }

  const inboxToken = (request.headers.get("X-Inbox-Token") || "").trim();

  if (request.method === "POST" && pathname === "/chat/inbox/claim") {
    const rawText = await request.text().catch(() => "");
    if (new TextEncoder().encode(rawText).length > 4096) {
      return jsonResponse({ ok: false, error: "Payload too large" }, 413);
    }
    let body = null;
    try {
      body = JSON.parse(rawText);
    } catch {
      body = null;
    }
    const peerKey = (typeof body?.peerKey === "string" ? body.peerKey : "").trim();
    const clientId = typeof body?.clientId === "string" ? body.clientId.trim() : "";
    if (!isValidPeerKey(peerKey)) {
      return jsonResponse({ ok: false, error: "Invalid peerKey" }, 400);
    }
    if (!isValidClientId(clientId)) {
      return jsonResponse({ ok: false, error: "Invalid clientId" }, 400);
    }
    if (!isValidInboxToken(inboxToken)) {
      return jsonResponse({ ok: false, error: "Missing or invalid X-Inbox-Token" }, 400);
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(peerKey));
    return stub.fetch("https://do.internal/claim", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Inbox-Token": inboxToken,
      },
      body: JSON.stringify({ peerKey, clientId }),
    });
  }

  if (pathname === "/chat/inbox/ws" && request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
    const peerKey = (url.searchParams.get("peerKey") || "").trim();
    if (!isValidPeerKey(peerKey)) {
      return jsonResponse({ ok: false, error: "Invalid peerKey" }, 400);
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(peerKey));
    return stub.fetch(request);
  }

  if (request.method === "GET" && pathname === "/chat/inbox/poll") {
    const peerKey = (url.searchParams.get("peerKey") || "").trim();
    if (!isValidPeerKey(peerKey)) {
      return jsonResponse({ ok: false, error: "Invalid peerKey" }, 400);
    }
    const query = new URLSearchParams();
    if (url.searchParams.has("sinceSeq")) {
      query.set("sinceSeq", url.searchParams.get("sinceSeq") || "0");
    } else {
      query.set("since", url.searchParams.get("since") || "0");
    }
    const headers = {};
    if (inboxToken) {
      headers["X-Inbox-Token"] = inboxToken;
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(peerKey));
    return stub.fetch(`https://do.internal/poll?${query.toString()}`, { headers });
  }

  if (request.method === "POST" && pathname === "/chat/inbox/send") {
    if (env.CODE_REGISTRY) {
      const clientIp = getClientIp(request);
      const registry = env.CODE_REGISTRY.get(env.CODE_REGISTRY.idFromName("global"));
      const rateRes = await registry.fetch("https://do.internal/send-rate-limit/check", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ip: clientIp }),
      });
      if (!rateRes.ok) {
        const rateBody = await rateRes.json().catch(() => ({}));
        const retryAfterSec = Number(rateBody.retryAfterSec) || 60;
        return jsonResponse(
          { ok: false, error: "Too many messages. Please try again later." },
          429,
          { "Retry-After": String(retryAfterSec) },
        );
      }
    }

    const contentLength = Number(request.headers.get("Content-Length") || "0");
    if (Number.isFinite(contentLength) && contentLength > MAX_INBOX_SEND_BODY_BYTES) {
      return jsonResponse({ ok: false, error: "Payload too large" }, 413);
    }
    const rawText = await request.text().catch(() => "");
    if (!rawText || new TextEncoder().encode(rawText).length > MAX_INBOX_SEND_BODY_BYTES) {
      return jsonResponse({ ok: false, error: "Payload too large" }, 413);
    }
    let body = null;
    try {
      body = JSON.parse(rawText);
    } catch {
      body = null;
    }
    if (!body || typeof body !== "object" || Array.isArray(body)) {
      return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
    }
    const recipientPeerKey = (typeof body.recipientPeerKey === "string" ? body.recipientPeerKey : "").trim();
    if (!isValidPeerKey(recipientPeerKey)) {
      return jsonResponse({ ok: false, error: "Invalid recipientPeerKey" }, 400);
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(recipientPeerKey));
    return stub.fetch("https://do.internal/send", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: rawText,
    });
  }

  if (request.method === "POST" && pathname === "/chat/inbox/ack") {
    const rawText = await request.text().catch(() => "");
    if (new TextEncoder().encode(rawText).length > MAX_INBOX_SEND_BODY_BYTES) {
      return jsonResponse({ ok: false, error: "Payload too large" }, 413);
    }
    let body = null;
    try {
      body = JSON.parse(rawText);
    } catch {
      body = null;
    }
    const peerKey = (typeof body?.peerKey === "string" ? body.peerKey : "").trim();
    if (!isValidPeerKey(peerKey)) {
      return jsonResponse({ ok: false, error: "Invalid peerKey" }, 400);
    }
    const headers = { "Content-Type": "application/json" };
    if (inboxToken) {
      headers["X-Inbox-Token"] = inboxToken;
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(peerKey));
    return stub.fetch("https://do.internal/ack", {
      method: "POST",
      headers,
      body: JSON.stringify(body),
    });
  }

  return jsonResponse({ ok: false, error: "Not Found" }, 404);
}

/**
 * Global SQLite Durable Object mapping 6-digit room codes to sessionIds.
 */
export class CodeRegistry extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS codes (
        code TEXT PRIMARY KEY,
        session_id TEXT NOT NULL,
        expires_at INTEGER NOT NULL
      )
    `);
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS resolve_rate_limits (
        ip TEXT PRIMARY KEY,
        window_start INTEGER NOT NULL,
        request_count INTEGER NOT NULL,
        fail_streak INTEGER NOT NULL DEFAULT 0,
        blocked_until INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL
      )
    `);
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS send_rate_limits (
        ip TEXT PRIMARY KEY,
        window_start INTEGER NOT NULL,
        request_count INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      )
    `);
  }

  purgeExpired(now = Date.now()) {
    this.sql.exec("DELETE FROM codes WHERE expires_at <= ?", now);
    this.sql.exec("DELETE FROM resolve_rate_limits WHERE updated_at <= ?", now - 3600 * 1000);
    this.sql.exec("DELETE FROM send_rate_limits WHERE updated_at <= ?", now - 3600 * 1000);
  }

  checkResolveRateLimit(ip, now = Date.now()) {
    const rows = this.sql
      .exec(
        "SELECT window_start, request_count, fail_streak, blocked_until FROM resolve_rate_limits WHERE ip = ?",
        ip,
      )
      .toArray();

    if (rows.length === 0) {
      this.sql.exec(
        `INSERT INTO resolve_rate_limits (ip, window_start, request_count, fail_streak, blocked_until, updated_at)
         VALUES (?, ?, 1, 0, 0, ?)`,
        ip,
        now,
        now,
      );
      return { allowed: true };
    }

    const row = rows[0];
    if (row.blocked_until > now) {
      return {
        allowed: false,
        retryAfterSec: Math.max(1, Math.ceil((row.blocked_until - now) / 1000)),
      };
    }

    const windowExpired = now - row.window_start >= RESOLVE_RATE_WINDOW_MS;
    if (windowExpired) {
      this.sql.exec(
        `UPDATE resolve_rate_limits
         SET window_start = ?, request_count = 1, blocked_until = 0, updated_at = ?
         WHERE ip = ?`,
        now,
        now,
        ip,
      );
      return { allowed: true };
    }

    if (row.request_count >= RESOLVE_RATE_MAX_PER_MIN) {
      const retryAfterMs = row.window_start + RESOLVE_RATE_WINDOW_MS - now;
      return {
        allowed: false,
        retryAfterSec: Math.max(1, Math.ceil(retryAfterMs / 1000)),
      };
    }

    this.sql.exec(
      "UPDATE resolve_rate_limits SET request_count = request_count + 1, updated_at = ? WHERE ip = ?",
      now,
      ip,
    );
    return { allowed: true };
  }

  recordResolveResult(ip, success, now = Date.now()) {
    if (success) {
      this.sql.exec(
        "UPDATE resolve_rate_limits SET fail_streak = 0, blocked_until = 0, updated_at = ? WHERE ip = ?",
        now,
        ip,
      );
      return;
    }

    const rows = this.sql
      .exec("SELECT fail_streak FROM resolve_rate_limits WHERE ip = ?", ip)
      .toArray();
    const nextStreak = (rows[0]?.fail_streak || 0) + 1;
    let blockedUntil = 0;
    if (nextStreak >= 3) {
      const backoffScheduleSec = [5, 15, 30, 60];
      const backoffSec = backoffScheduleSec[Math.min(nextStreak - 3, backoffScheduleSec.length - 1)];
      blockedUntil = now + backoffSec * 1000;
    }
    this.sql.exec(
      `INSERT INTO resolve_rate_limits (ip, window_start, request_count, fail_streak, blocked_until, updated_at)
       VALUES (?, ?, 1, ?, ?, ?)
       ON CONFLICT(ip) DO UPDATE SET
         fail_streak = excluded.fail_streak,
         blocked_until = excluded.blocked_until,
         updated_at = excluded.updated_at`,
      ip,
      now,
      nextStreak,
      blockedUntil,
      now,
    );
  }

  checkSendRateLimit(ip, now = Date.now(), maxPerWindow = SEND_RATE_MAX_PER_MIN, windowMs = SEND_RATE_WINDOW_MS) {
    const rows = this.sql
      .exec(
        "SELECT window_start, request_count FROM send_rate_limits WHERE ip = ?",
        ip,
      )
      .toArray();

    if (rows.length === 0) {
      this.sql.exec(
        `INSERT INTO send_rate_limits (ip, window_start, request_count, updated_at)
         VALUES (?, ?, 1, ?)`,
        ip,
        now,
        now,
      );
      return { allowed: true };
    }

    const row = rows[0];
    if (now - row.window_start >= windowMs) {
      this.sql.exec(
        `UPDATE send_rate_limits
         SET window_start = ?, request_count = 1, updated_at = ?
         WHERE ip = ?`,
        now,
        now,
        ip,
      );
      return { allowed: true };
    }

    if (row.request_count >= maxPerWindow) {
      const retryAfterMs = row.window_start + windowMs - now;
      return {
        allowed: false,
        retryAfterSec: Math.max(1, Math.ceil(retryAfterMs / 1000)),
      };
    }

    this.sql.exec(
      "UPDATE send_rate_limits SET request_count = request_count + 1, updated_at = ? WHERE ip = ?",
      now,
      ip,
    );
    return { allowed: true };
  }

  generateCandidateCode(attempt) {
    if (attempt < 100) {
      const bytes = new Uint32Array(1);
      crypto.getRandomValues(bytes);
      return String(100000 + (bytes[0] % 900000));
    }
    return crypto.randomUUID().replace(/-/g, "").slice(0, 6).toUpperCase();
  }

  async fetch(request) {
    const url = new URL(request.url);
    const now = Date.now();
    this.purgeExpired(now);

    if (request.method === "POST" && url.pathname === "/allocate") {
      const { sessionId, expiresAt } = await request.json();
      for (let i = 0; i < 120; i++) {
        const code = this.generateCandidateCode(i);
        const existing = this.sql
          .exec("SELECT code FROM codes WHERE code = ?", code)
          .toArray();
        if (existing.length === 0) {
          this.sql.exec(
            "INSERT INTO codes (code, session_id, expires_at) VALUES (?, ?, ?)",
            code,
            sessionId,
            expiresAt,
          );
          return jsonResponse({ code });
        }
      }
      return jsonResponse({ error: "Unable to allocate code" }, 503);
    }

    if (request.method === "GET" && url.pathname === "/resolve") {
      const code = (url.searchParams.get("code") || "").trim().toUpperCase();
      const rows = this.sql
        .exec("SELECT session_id FROM codes WHERE code = ? AND expires_at > ?", code, now)
        .toArray();
      if (rows.length === 0) {
        return jsonResponse({ error: "Not found" }, 404);
      }
      return jsonResponse({ sessionId: rows[0].session_id });
    }

    if (request.method === "POST" && url.pathname === "/rate-limit/check") {
      const { ip } = await request.json().catch(() => ({}));
      const cleanIp = String(ip || "unknown").trim().slice(0, 128) || "unknown";
      const result = this.checkResolveRateLimit(cleanIp, now);
      if (!result.allowed) {
        return jsonResponse({ ok: false, retryAfterSec: result.retryAfterSec }, 429);
      }
      return jsonResponse({ ok: true });
    }

    if (request.method === "POST" && url.pathname === "/rate-limit/result") {
      const { ip, success } = await request.json().catch(() => ({}));
      const cleanIp = String(ip || "unknown").trim().slice(0, 128) || "unknown";
      this.recordResolveResult(cleanIp, Boolean(success), now);
      return jsonResponse({ ok: true });
    }

    if (request.method === "POST" && url.pathname === "/send-rate-limit/check") {
      const { ip } = await request.json().catch(() => ({}));
      const cleanIp = String(ip || "unknown").trim().slice(0, 128) || "unknown";
      const result = this.checkSendRateLimit(cleanIp, now);
      if (!result.allowed) {
        return jsonResponse({ ok: false, retryAfterSec: result.retryAfterSec }, 429);
      }
      return jsonResponse({ ok: true });
    }

    if (request.method === "POST" && url.pathname === "/release") {
      const { code, sessionId } = await request.json().catch(() => ({}));
      if (code) {
        this.sql.exec("DELETE FROM codes WHERE code = ?", String(code).trim().toUpperCase());
      } else if (sessionId) {
        this.sql.exec("DELETE FROM codes WHERE session_id = ?", String(sessionId));
      }
      return jsonResponse({ ok: true });
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }
}

/**
 * Per-session SQLite Durable Object managing room state & hibernatable WebSockets.
 */
export class TogetherRoom extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS room_meta (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        session_id TEXT NOT NULL,
        code TEXT NOT NULL,
        host_key TEXT NOT NULL,
        guest_key TEXT NOT NULL,
        settings_json TEXT NOT NULL,
        host_display_name TEXT NOT NULL,
        authority_participant_id TEXT,
        created_at INTEGER NOT NULL,
        expires_at INTEGER NOT NULL
      )
    `);
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS banned_clients (
        client_id TEXT PRIMARY KEY
      )
    `);
  }

  getRoomMeta() {
    const rows = this.sql.exec("SELECT * FROM room_meta WHERE id = 1").toArray();
    if (rows.length === 0) return null;
    const row = rows[0];
    return {
      sessionId: row.session_id,
      code: row.code,
      hostKey: row.host_key,
      guestKey: row.guest_key,
      settings: JSON.parse(row.settings_json),
      hostDisplayName: row.host_display_name,
      authorityParticipantId: row.authority_participant_id,
      createdAt: row.created_at,
      expiresAt: row.expires_at,
    };
  }

  async destroyRoom(reason = "Room expired") {
    const meta = this.getRoomMeta();
    for (const ws of this.ctx.getWebSockets()) {
      sendJson(ws, {
        type: "server_error",
        sessionId: meta?.sessionId || null,
        message: reason,
      });
      try {
        ws.close(1000, reason);
      } catch {
        // Ignore already-closed sockets
      }
    }

    if (meta?.code) {
      const registry = this.env.CODE_REGISTRY.get(this.env.CODE_REGISTRY.idFromName("global"));
      await registry.fetch("https://do.internal/release", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code: meta.code }),
      }).catch(() => {});
    }

    this.sql.exec("DELETE FROM room_meta");
    this.sql.exec("DELETE FROM banned_clients");
    await this.ctx.storage.deleteAlarm();
  }

  async alarm() {
    await this.destroyRoom("Room expired");
  }

  getSocketMeta(ws) {
    try {
      return ws.deserializeAttachment() || null;
    } catch {
      return null;
    }
  }

  findSocketByParticipantId(participantId) {
    for (const ws of this.ctx.getWebSockets()) {
      const meta = this.getSocketMeta(ws);
      if (meta?.participantId === participantId) {
        return { ws, meta };
      }
    }
    return null;
  }

  findHostSocket() {
    for (const ws of this.ctx.getWebSockets()) {
      const meta = this.getSocketMeta(ws);
      if (meta?.isHost) {
        return { ws, meta };
      }
    }
    return null;
  }

  broadcast(message, { excludeParticipantId = null, includePending = false } = {}) {
    const serialized = JSON.stringify(message);
    for (const ws of this.ctx.getWebSockets()) {
      const meta = this.getSocketMeta(ws);
      if (!meta) continue;
      if (!includePending && meta.isPending) continue;
      if (excludeParticipantId && meta.participantId === excludeParticipantId) continue;
      try {
        ws.send(serialized);
      } catch {
        // Ignore stale socket
      }
    }
  }

  async fetch(request) {
    const url = new URL(request.url);

    if (request.method === "POST" && url.pathname === "/init") {
      const payload = await request.json();
      this.sql.exec("DELETE FROM room_meta");
      this.sql.exec("DELETE FROM banned_clients");
      this.sql.exec(
        `INSERT INTO room_meta (
          id, session_id, code, host_key, guest_key, settings_json,
          host_display_name, authority_participant_id, created_at, expires_at
        ) VALUES (1, ?, ?, ?, ?, ?, ?, NULL, ?, ?)`,
        payload.sessionId,
        payload.code,
        payload.hostKey,
        payload.guestKey,
        JSON.stringify(payload.settings),
        payload.hostDisplayName,
        payload.createdAt,
        payload.expiresAt,
      );
      await this.ctx.storage.setAlarm(payload.expiresAt);
      return jsonResponse({ ok: true });
    }

    if (request.method === "GET" && url.pathname === "/info") {
      const meta = this.getRoomMeta();
      if (!meta || meta.expiresAt <= Date.now()) {
        return jsonResponse({ error: "Not found" }, 404);
      }
      return jsonResponse({
        sessionId: meta.sessionId,
        guestKey: meta.guestKey,
        settings: meta.settings,
      });
    }

    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server);
      return new Response(null, { status: 101, webSocket: client });
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }

  async webSocketMessage(ws, rawMessage) {
    let data;
    try {
      const text = typeof rawMessage === "string"
        ? rawMessage
        : new TextDecoder().decode(rawMessage);
      data = JSON.parse(text);
    } catch {
      return;
    }

    const type = data?.type;
    if (!type) return;

    if (type === "heartbeat_ping") {
      sendJson(ws, {
        type: "heartbeat_pong",
        sessionId: data.sessionId,
        pingId: data.pingId,
        clientElapsedRealtimeMs: data.clientElapsedRealtimeMs,
        serverElapsedRealtimeMs: Date.now(),
      });
      return;
    }

    const room = this.getRoomMeta();
    if (!room || room.expiresAt <= Date.now()) {
      sendJson(ws, {
        type: "server_error",
        sessionId: data.sessionId || null,
        message: "Room not found or expired",
        code: "ROOM_NOT_FOUND",
      });
      try {
        ws.close(1008, "Room not found");
      } catch {
        // Ignore
      }
      return;
    }

    if (type === "client_hello") {
      await this.handleClientHello(ws, room, data);
      return;
    }

    const sender = this.getSocketMeta(ws);
    if (!sender) {
      sendJson(ws, {
        type: "server_error",
        sessionId: room.sessionId,
        message: "Handshake required",
        code: "UNAUTHORIZED",
      });
      return;
    }

    if (type === "client_leave") {
      await this.handleParticipantDisconnect(ws, sender, "Left voluntarily");
      try {
        ws.close(1000, "Left");
      } catch {
        // Ignore
      }
      return;
    }

    if (sender.isPending) return;

    if (type === "room_state") {
      const isAuthority =
        sender.isHost || room.authorityParticipantId === sender.participantId;
      if (!isAuthority) return;
      this.broadcast(data, { excludeParticipantId: sender.participantId });
      return;
    }

    if (type === "join_decision") {
      if (!sender.isHost) return;
      const target = this.findSocketByParticipantId(data.participantId);
      if (!target) return;

      const approved = Boolean(data.approved);
      sendJson(target.ws, {
        type: "join_decision",
        sessionId: room.sessionId,
        participantId: data.participantId,
        approved,
      });

      if (approved) {
        const updatedMeta = { ...target.meta, isPending: false };
        target.ws.serializeAttachment(updatedMeta);
        this.broadcast(
          {
            type: "participant_joined",
            sessionId: room.sessionId,
            participant: {
              id: updatedMeta.participantId,
              name: updatedMeta.name,
              isHost: false,
              isPending: false,
              isConnected: true,
              e2eePublicKey: updatedMeta.e2eePublicKey || null,
            },
          },
          { excludeParticipantId: sender.participantId },
        );
        this.sendKeyDirectory(target.ws, room.sessionId, updatedMeta.participantId);
        if (updatedMeta.e2eePublicKey) {
          this.broadcast(
            {
              type: "chat_key_announce",
              sessionId: room.sessionId,
              participantId: updatedMeta.participantId,
              displayName: updatedMeta.name,
              isHost: false,
              e2eePublicKey: updatedMeta.e2eePublicKey,
              peerKey: updatedMeta.peerKey || "",
            },
            { excludeParticipantId: updatedMeta.participantId },
          );
        }
      } else {
        sendJson(target.ws, {
          type: "server_error",
          sessionId: room.sessionId,
          message: "Host declined join request",
        });
        try {
          target.ws.close(1000, "Declined");
        } catch {
          // Ignore
        }
      }
      return;
    }

    if (type === "control_request" || type === "add_track_request") {
      const authority = room.authorityParticipantId
        ? this.findSocketByParticipantId(room.authorityParticipantId)
        : null;
      const hostTarget = authority || this.findHostSocket();
      if (hostTarget && hostTarget.meta.participantId !== sender.participantId) {
        sendJson(hostTarget.ws, data);
      }
      return;
    }

    if (type === "kick" || type === "ban") {
      if (!sender.isHost) return;
      const target = this.findSocketByParticipantId(data.participantId);
      const reason = data.reason || (type === "ban" ? "Banned by host" : "Removed by host");

      if (target) {
        if (type === "ban" && target.meta.clientId) {
          this.sql.exec(
            "INSERT OR IGNORE INTO banned_clients (client_id) VALUES (?)",
            target.meta.clientId,
          );
        }
        sendJson(target.ws, {
          type,
          sessionId: room.sessionId,
          participantId: data.participantId,
          reason,
        });
        sendJson(target.ws, {
          type: "server_error",
          sessionId: room.sessionId,
          message: reason,
        });
        try {
          target.ws.close(1000, type === "ban" ? "Banned" : "Kicked");
        } catch {
          // Ignore
        }
        this.broadcast(
          {
            type: "participant_left",
            sessionId: room.sessionId,
            participantId: data.participantId,
            reason,
          },
          { excludeParticipantId: data.participantId },
        );
      }
      return;
    }

    if (type === "host_transfer") {
      if (!sender.isHost && room.authorityParticipantId !== sender.participantId) {
        return;
      }
      const nextHostId = data.participantId || null;
      this.sql.exec(
        "UPDATE room_meta SET authority_participant_id = ? WHERE id = 1",
        nextHostId,
      );
      this.broadcast({
        type: "host_transferred",
        sessionId: room.sessionId,
        participantId: nextHostId,
      });
      return;
    }

    if (type === "chat_key_announce") {
      const pubKey = (data.e2eePublicKey || "").trim();
      if (!pubKey) return;
      const updatedMeta = { ...sender, e2eePublicKey: pubKey };
      ws.serializeAttachment(updatedMeta);
      this.broadcast(
        {
          type: "chat_key_announce",
          sessionId: room.sessionId,
          participantId: sender.participantId,
          displayName: sender.name,
          isHost: Boolean(sender.isHost),
          e2eePublicKey: pubKey,
          peerKey: sender.peerKey || "",
        },
        { excludeParticipantId: sender.participantId },
      );
      return;
    }

    if (type === "chat_room_key_share") {
      if (!sender.isHost && room.authorityParticipantId !== sender.participantId) {
        return;
      }
      const target = this.findSocketByParticipantId(data.recipientId);
      if (!target || target.meta.isPending) return;
      sendJson(target.ws, {
        type: "chat_room_key_share",
        sessionId: room.sessionId,
        senderId: sender.participantId,
        recipientId: target.meta.participantId,
        keyVersion: Number(data.keyVersion) || 1,
        iv: data.iv,
        ciphertext: data.ciphertext,
      });
      return;
    }

    if (type === "chat_packet" || type === "chat_typing") {
      const scope = data.scope === "DM" ? "DM" : "ROOM";
      const outbound = {
        ...data,
        sessionId: room.sessionId,
        senderId: sender.participantId,
        scope,
      };
      if (scope === "DM") {
        const target = this.findSocketByParticipantId(data.recipientId);
        if (target && !target.meta.isPending) {
          sendJson(target.ws, outbound);
        }
      } else {
        this.broadcast(outbound, { excludeParticipantId: sender.participantId });
      }
    }
  }

  sendKeyDirectory(ws, sessionId, excludeParticipantId = null) {
    const keys = [];
    for (const sock of this.ctx.getWebSockets()) {
      const meta = this.getSocketMeta(sock);
      if (!meta || meta.isPending || !meta.e2eePublicKey) continue;
      if (excludeParticipantId && meta.participantId === excludeParticipantId) continue;
      keys.push({
        participantId: meta.participantId,
        displayName: meta.name,
        isHost: Boolean(meta.isHost),
        e2eePublicKey: meta.e2eePublicKey,
        peerKey: meta.peerKey || "",
      });
    }
    sendJson(ws, {
      type: "chat_key_directory",
      sessionId,
      keys,
    });
  }

  async handleClientHello(ws, room, data) {
    const { sessionId, sessionKey, displayName, clientId, e2eePublicKey } = data;
    const cleanE2eeKey = (e2eePublicKey || "").trim() || null;
    if (sessionId && sessionId !== room.sessionId) {
      sendJson(ws, {
        type: "server_error",
        sessionId,
        message: "Room not found or expired",
        code: "ROOM_NOT_FOUND",
      });
      try {
        ws.close(1008, "Room mismatch");
      } catch {
        // Ignore
      }
      return;
    }

    const participantId = crypto.randomUUID();
    const cleanClientId = (clientId || "").trim().slice(0, 64);
    const peerKey = await derivePeerKey(cleanClientId);

    if (sessionKey === room.hostKey) {
      // If host reconnects before old socket closes, replace cleanly without destroying room
      for (const existingWs of this.ctx.getWebSockets()) {
        const existingMeta = this.getSocketMeta(existingWs);
        if (existingMeta?.isHost) {
          try {
            existingWs.serializeAttachment(null);
            existingWs.close(1000, "Replaced by new host connection");
          } catch {
            // Ignore
          }
        }
      }

      const meta = {
        participantId,
        clientId: cleanClientId,
        peerKey,
        name: (displayName || room.hostDisplayName || "Host").trim(),
        isHost: true,
        isPending: false,
        e2eePublicKey: cleanE2eeKey,
      };
      ws.serializeAttachment(meta);

      if (!room.authorityParticipantId) {
        this.sql.exec(
          "UPDATE room_meta SET authority_participant_id = ? WHERE id = 1",
          participantId,
        );
      }

      sendJson(ws, {
        type: "server_welcome",
        protocolVersion: 1,
        sessionId: room.sessionId,
        participantId,
        role: "HOST",
        isPending: false,
        settings: room.settings,
      });
      this.sendKeyDirectory(ws, room.sessionId, participantId);
      if (cleanE2eeKey) {
        this.broadcast(
          {
            type: "chat_key_announce",
            sessionId: room.sessionId,
            participantId,
            displayName: meta.name,
            isHost: true,
            e2eePublicKey: cleanE2eeKey,
            peerKey,
          },
          { excludeParticipantId: participantId },
        );
      }
      return;
    }

    if (sessionKey === room.guestKey) {
      if (cleanClientId) {
        const banned = this.sql
          .exec("SELECT client_id FROM banned_clients WHERE client_id = ?", cleanClientId)
          .toArray();
        if (banned.length > 0) {
          sendJson(ws, {
            type: "server_error",
            sessionId: room.sessionId,
            message: "You have been banned from this session",
            code: "BANNED",
          });
          try {
            ws.close(1008, "Banned");
          } catch {
            // Ignore
          }
          return;
        }
      }

      const requireApproval = Boolean(room.settings?.requireHostApprovalToJoin);
      const guestName = (displayName || "Guest").trim() || "Guest";
      const meta = {
        participantId,
        clientId: cleanClientId,
        peerKey,
        name: guestName,
        isHost: false,
        isPending: requireApproval,
        e2eePublicKey: cleanE2eeKey,
      };
      ws.serializeAttachment(meta);

      sendJson(ws, {
        type: "server_welcome",
        protocolVersion: 1,
        sessionId: room.sessionId,
        participantId,
        role: "GUEST",
        isPending: requireApproval,
        settings: room.settings,
      });

      const participantObj = {
        id: participantId,
        name: guestName,
        isHost: false,
        isPending: requireApproval,
        isConnected: true,
        e2eePublicKey: cleanE2eeKey,
      };

      if (requireApproval) {
        const hostSocket = this.findHostSocket();
        if (hostSocket) {
          sendJson(hostSocket.ws, {
            type: "join_request",
            sessionId: room.sessionId,
            participant: participantObj,
          });
        }
      } else {
        this.broadcast(
          {
            type: "participant_joined",
            sessionId: room.sessionId,
            participant: participantObj,
          },
          { excludeParticipantId: participantId },
        );
        this.sendKeyDirectory(ws, room.sessionId, participantId);
        if (cleanE2eeKey) {
          this.broadcast(
            {
              type: "chat_key_announce",
              sessionId: room.sessionId,
              participantId,
              displayName: guestName,
              isHost: false,
              e2eePublicKey: cleanE2eeKey,
              peerKey,
            },
            { excludeParticipantId: participantId },
          );
        }
      }
      return;
    }

    sendJson(ws, {
      type: "server_error",
      sessionId: room.sessionId,
      message: "Invalid session key",
      code: "UNAUTHORIZED",
    });
    try {
      ws.close(1008, "Unauthorized");
    } catch {
      // Ignore
    }
  }

  async handleParticipantDisconnect(ws, sender, reason) {
    if (!sender) return;
    // Clear attachment so close event after client_leave won't double-broadcast
    try {
      ws.serializeAttachment(null);
    } catch {
      // Ignore
    }

    if (sender.isHost) {
      await this.destroyRoom("Host closed the session");
      return;
    }

    const room = this.getRoomMeta();
    if (!room) return;

    if (!sender.isPending) {
      this.broadcast(
        {
          type: "participant_left",
          sessionId: room.sessionId,
          participantId: sender.participantId,
          reason,
        },
        { excludeParticipantId: sender.participantId },
      );
    }
  }

  async webSocketClose(ws) {
    const sender = this.getSocketMeta(ws);
    if (!sender) return;
    await this.handleParticipantDisconnect(
      ws,
      sender,
      sender.isHost ? "Host disconnected" : "Disconnected",
    );
  }

  async webSocketError(ws) {
    const sender = this.getSocketMeta(ws);
    if (!sender) return;
    await this.handleParticipantDisconnect(
      ws,
      sender,
      sender.isHost ? "Host disconnected" : "Connection error",
    );
  }
}

/**
 * Per-user SQLite Durable Object delivering cross-session Together invites & offline DMs.
 */
export class UserInbox extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.env = env;
    this.sql = ctx.storage.sql;
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS inbox_meta (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        token_hash TEXT NOT NULL
      )
    `);
    this.initAndMigrateInboxMessages();
  }

  initAndMigrateInboxMessages() {
    const columns = this.sql.exec("PRAGMA table_info(inbox_messages)").toArray();
    if (columns.length === 0) {
      this.sql.exec(`
        CREATE TABLE IF NOT EXISTS inbox_messages (
          seq INTEGER PRIMARY KEY AUTOINCREMENT,
          id TEXT NOT NULL UNIQUE,
          sender_peer_key TEXT NOT NULL,
          sender_name TEXT NOT NULL,
          sender_pub_key TEXT,
          kind TEXT NOT NULL,
          iv TEXT,
          ciphertext TEXT,
          payload_json TEXT,
          sent_at_ms INTEGER NOT NULL,
          received_at INTEGER NOT NULL,
          expires_at INTEGER NOT NULL
        )
      `);
      this.sql.exec("CREATE INDEX IF NOT EXISTS idx_inbox_messages_expires_at ON inbox_messages(expires_at)");
      this.sql.exec("CREATE INDEX IF NOT EXISTS idx_inbox_messages_received_at ON inbox_messages(received_at)");
      return;
    }

    const colNames = new Set(columns.map((c) => c.name));
    if (!colNames.has("seq") || !colNames.has("received_at")) {
      const hasReceivedAt = colNames.has("received_at");
      this.ctx.storage.transactionSync(() => {
        this.sql.exec("DROP TABLE IF EXISTS inbox_messages_v2");
        this.sql.exec(`
          CREATE TABLE inbox_messages_v2 (
            seq INTEGER PRIMARY KEY AUTOINCREMENT,
            id TEXT NOT NULL UNIQUE,
            sender_peer_key TEXT NOT NULL,
            sender_name TEXT NOT NULL,
            sender_pub_key TEXT,
            kind TEXT NOT NULL,
            iv TEXT,
            ciphertext TEXT,
            payload_json TEXT,
            sent_at_ms INTEGER NOT NULL,
            received_at INTEGER NOT NULL,
            expires_at INTEGER NOT NULL
          )
        `);
        const receivedExpr = hasReceivedAt ? "COALESCE(received_at, sent_at_ms)" : "sent_at_ms";
        this.sql.exec(`
          INSERT OR IGNORE INTO inbox_messages_v2 (
            id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms, received_at, expires_at
          )
          SELECT
            id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms, ${receivedExpr}, expires_at
          FROM inbox_messages
          ORDER BY sent_at_ms ASC
        `);
        this.sql.exec("DROP TABLE inbox_messages");
        this.sql.exec("ALTER TABLE inbox_messages_v2 RENAME TO inbox_messages");
      });
    }

    this.sql.exec("CREATE INDEX IF NOT EXISTS idx_inbox_messages_expires_at ON inbox_messages(expires_at)");
    this.sql.exec("CREATE INDEX IF NOT EXISTS idx_inbox_messages_received_at ON inbox_messages(received_at)");
  }

  async authorizeInboxRequest(request) {
    const metaRows = this.sql.exec("SELECT token_hash FROM inbox_meta WHERE id = 1").toArray();
    const rawToken = (request.headers.get("X-Inbox-Token") || "").trim();
    const requireAuth = String(this.env?.REQUIRE_INBOX_AUTH || "").toLowerCase() === "true";

    if (metaRows.length > 0) {
      if (!rawToken) {
        return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
      }
      const tokenHash = await sha256Hex(rawToken);
      if (!constantTimeEqual(metaRows[0].token_hash, tokenHash)) {
        return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
      }
      return null;
    }

    if (requireAuth) {
      return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
    }

    return null;
  }

  purgeExpired(now = Date.now()) {
    this.sql.exec("DELETE FROM inbox_messages WHERE expires_at <= ?", now);
  }

  async alarm() {
    this.purgeExpired(Date.now());
  }

  mapRowToEnvelope(row) {
    return {
      seq: row.seq,
      id: row.id,
      senderPeerKey: row.sender_peer_key,
      senderName: row.sender_name,
      senderPubKey: row.sender_pub_key || null,
      kind: row.kind,
      iv: row.iv || null,
      ciphertext: row.ciphertext || null,
      payloadJson: row.payload_json || null,
      sentAtMs: row.sent_at_ms,
    };
  }

  listPending({ sinceSeq = null, sinceReceivedAt = 0 } = {}) {
    const now = Date.now();
    if (sinceSeq !== null && sinceSeq !== undefined) {
      const seqCursor = Math.max(0, Math.trunc(Number(sinceSeq) || 0));
      return this.sql
        .exec(
          `SELECT seq, id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms
           FROM inbox_messages
           WHERE expires_at > ? AND seq > ?
           ORDER BY seq ASC
           LIMIT 100`,
          now,
          seqCursor,
        )
        .toArray()
        .map((row) => this.mapRowToEnvelope(row));
    }

    const receivedCursor = Math.max(0, Math.trunc(Number(sinceReceivedAt) || 0));
    return this.sql
      .exec(
        `SELECT seq, id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms
         FROM inbox_messages
         WHERE expires_at > ? AND received_at > ?
         ORDER BY seq ASC
         LIMIT 100`,
        now,
        receivedCursor,
      )
      .toArray()
      .map((row) => this.mapRowToEnvelope(row));
  }

  async fetch(request) {
    const url = new URL(request.url);
    const now = Date.now();
    this.purgeExpired(now);

    if (request.method === "POST" && url.pathname === "/claim") {
      const rawToken = (request.headers.get("X-Inbox-Token") || "").trim();
      if (!isValidInboxToken(rawToken)) {
        return jsonResponse({ ok: false, error: "Missing or invalid X-Inbox-Token" }, 400);
      }
      const body = await request.json().catch(() => null);
      const peerKey = (typeof body?.peerKey === "string" ? body.peerKey : "").trim();
      const clientId = typeof body?.clientId === "string" ? body.clientId.trim() : "";
      if (!isValidPeerKey(peerKey)) {
        return jsonResponse({ ok: false, error: "Invalid peerKey" }, 400);
      }
      if (!isValidClientId(clientId)) {
        return jsonResponse({ ok: false, error: "Invalid clientId" }, 400);
      }
      const expectedPeerKey = await derivePeerKey(clientId);
      if (!constantTimeEqual(expectedPeerKey, peerKey)) {
        return jsonResponse({ ok: false, error: "Forbidden" }, 403);
      }
      const tokenHash = await sha256Hex(rawToken);
      const existing = this.sql.exec("SELECT token_hash FROM inbox_meta WHERE id = 1").toArray();
      if (existing.length === 0) {
        this.sql.exec("INSERT INTO inbox_meta (id, token_hash) VALUES (1, ?)", tokenHash);
        return jsonResponse({ ok: true, claimed: true });
      }
      if (!constantTimeEqual(existing[0].token_hash, tokenHash)) {
        this.sql.exec("UPDATE inbox_meta SET token_hash = ? WHERE id = 1", tokenHash);
      }
      return jsonResponse({ ok: true, claimed: true });
    }

    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const authError = await this.authorizeInboxRequest(request);
      if (authError) return authError;

      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server);
      const pending = this.listPending({ sinceSeq: 0 });
      if (pending.length > 0) {
        sendJson(server, { type: "inbox_batch", messages: pending });
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    if (request.method === "GET" && url.pathname === "/poll") {
      const authError = await this.authorizeInboxRequest(request);
      if (authError) return authError;

      if (url.searchParams.has("sinceSeq")) {
        const sinceSeq = Math.max(0, Math.trunc(Number(url.searchParams.get("sinceSeq") || "0") || 0));
        return jsonResponse({ ok: true, messages: this.listPending({ sinceSeq }) });
      }
      const since = Math.max(0, Math.trunc(Number(url.searchParams.get("since") || "0") || 0));
      return jsonResponse({ ok: true, messages: this.listPending({ sinceReceivedAt: since }) });
    }

    if (request.method === "POST" && url.pathname === "/send") {
      const rawText = await request.text().catch(() => "");
      if (!rawText || new TextEncoder().encode(rawText).length > MAX_INBOX_SEND_BODY_BYTES) {
        return jsonResponse({ ok: false, error: "Payload too large" }, 413);
      }
      let body = null;
      try {
        body = JSON.parse(rawText);
      } catch {
        body = null;
      }
      if (!body || typeof body !== "object" || Array.isArray(body)) {
        return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
      }

      const id = (typeof body.id === "string" ? body.id : "").trim();
      if (!isValidMessageId(id)) {
        return jsonResponse({ ok: false, error: "Invalid id" }, 400);
      }

      const senderPeerKey = (typeof body.senderPeerKey === "string" ? body.senderPeerKey : "").trim();
      if (!isValidPeerKey(senderPeerKey)) {
        return jsonResponse({ ok: false, error: "Invalid senderPeerKey" }, 400);
      }

      const senderName =
        (typeof body.senderName === "string" ? body.senderName : "Friend").trim().slice(0, 64) || "Friend";
      const senderPubKey = capOptionalString(body.senderPubKey, 512);
      const kind =
        (typeof body.kind === "string" ? body.kind : "dm").trim().slice(0, 32) || "dm";
      const iv = capOptionalString(body.iv, 128);
      const ciphertext = capOptionalString(body.ciphertext, 12288);
      const payloadJson = capOptionalString(body.payloadJson, 12288);
      const sentAtMs = clampSentAtMs(body.sentAtMs, now);
      const receivedAt = now;
      const expiresAt = now + INBOX_TTL_MS;

      const countRows = this.sql
        .exec("SELECT COUNT(*) AS cnt FROM inbox_messages WHERE expires_at > ?", now)
        .toArray();
      if ((countRows[0]?.cnt || 0) >= MAX_INBOX_PENDING_MESSAGES) {
        return jsonResponse({ ok: false, error: "Inbox full" }, 429);
      }

      const insertResult = this.sql.exec(
        `INSERT OR IGNORE INTO inbox_messages
         (id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms, received_at, expires_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        id,
        senderPeerKey,
        senderName,
        senderPubKey,
        kind,
        iv,
        ciphertext,
        payloadJson,
        sentAtMs,
        receivedAt,
        expiresAt,
      );

      insertResult.toArray();
      if ((insertResult?.rowsWritten || 0) > 0) {
        await this.ctx.storage.setAlarm(expiresAt);
        const insertedRows = this.sql
          .exec(
            "SELECT seq, id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms FROM inbox_messages WHERE id = ?",
            id,
          )
          .toArray();
        if (insertedRows.length > 0) {
          const envelope = this.mapRowToEnvelope(insertedRows[0]);
          for (const ws of this.ctx.getWebSockets()) {
            sendJson(ws, { type: "inbox_message", message: envelope });
          }
        }
      }

      return jsonResponse({ ok: true, id });
    }

    if (request.method === "POST" && url.pathname === "/ack") {
      const authError = await this.authorizeInboxRequest(request);
      if (authError) return authError;

      const body = await request.json().catch(() => null);
      const ids = Array.isArray(body?.messageIds) ? body.messageIds.slice(0, 200) : [];
      for (const rawId of ids) {
        const id = String(rawId || "").trim();
        if (isValidMessageId(id)) {
          this.sql.exec("DELETE FROM inbox_messages WHERE id = ?", id);
        }
      }
      return jsonResponse({ ok: true });
    }

    return jsonResponse({ ok: false, error: "Not Found" }, 404);
  }

  async webSocketMessage(ws, rawMessage) {
    let data;
    try {
      data = JSON.parse(typeof rawMessage === "string" ? rawMessage : new TextDecoder().decode(rawMessage));
    } catch {
      return;
    }
    if (data?.type === "ping") {
      sendJson(ws, { type: "pong", ts: Date.now() });
    } else if (data?.type === "ack" && Array.isArray(data.messageIds)) {
      for (const rawId of data.messageIds) {
        const id = String(rawId || "").trim();
        if (id) {
          this.sql.exec("DELETE FROM inbox_messages WHERE id = ?", id);
        }
      }
    }
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// Ozone Social API (/v1/social/*) — D1-backed, zero impact on existing routes
// ─────────────────────────────────────────────────────────────────────────────

const SOCIAL_USERNAME_RE = /^[a-z0-9_.]{3,20}$/;
const SOCIAL_NOTE_TTL_MS = 24 * 60 * 60 * 1000;
const SOCIAL_ALLOWED_INVITE_POLICIES = new Set(["EVERYONE", "MUTUALS", "NOBODY"]);
const SOCIAL_ALLOWED_MESSAGE_KINDS = new Set(["TEXT", "SESSION_INVITE", "LYRIC_SNIPPET"]);

function randomHex32Bytes() {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function publicProfileRow(row) {
  if (!row) return null;
  return {
    uid: row.uid,
    username: row.username,
    displayName: row.display_name,
    avatarUrl: row.avatar_url || null,
    bio: row.bio || "",
    invitePolicy: row.invite_policy || "EVERYONE",
    pubKey: row.pub_key || null,
    updatedAt: Number(row.updated_at || 0),
  };
}

async function computeSocialMemberSetKey(ids) {
  const canonical = Array.from(
    new Set(
      (Array.isArray(ids) ? ids : [])
        .map((id) => (typeof id === "string" ? id.trim() : ""))
        .filter(Boolean),
    ),
  )
    .sort()
    .join("|");
  return sha256Hex(canonical);
}

async function authenticateSocialCaller(request, env) {
  const token = (request.headers.get("X-Social-Token") || "").trim();
  if (!token || token.length < 16 || token.length > 256) return null;
  const tokenHash = await sha256Hex(token);
  const row = await env.DB.prepare(
    "SELECT uid, username, display_name, avatar_url, bio, invite_policy, pub_key, auth_token_hash, updated_at FROM profiles WHERE auth_token_hash = ? LIMIT 1",
  )
    .bind(tokenHash)
    .first();
  if (!row || !constantTimeEqual(row.auth_token_hash, tokenHash)) return null;
  return row;
}

async function isThreadMember(env, threadId, uid) {
  const row = await env.DB.prepare(
    "SELECT 1 AS ok FROM thread_members WHERE thread_id = ? AND uid = ? LIMIT 1",
  )
    .bind(threadId, uid)
    .first();
  return Boolean(row);
}

async function handleSocialRequest(request, url, pathname, env) {
  if (!env.DB) {
    return jsonResponse({ ok: false, error: "Social database binding (DB) is missing" }, 503);
  }

  try {
    // POST /v1/social/profile
    if (request.method === "POST" && pathname === "/social/profile") {
      return await handleSocialUpsertProfile(request, env);
    }

    // All remaining /v1/social/* routes require X-Social-Token
    const caller = await authenticateSocialCaller(request, env);
    if (!caller) {
      return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
    }

    // GET /v1/social/profiles/search?q=
    if (request.method === "GET" && pathname === "/social/profiles/search") {
      return await handleSocialSearchProfiles(url, caller, env);
    }

    // POST /v1/social/threads/resolve
    if (request.method === "POST" && pathname === "/social/threads/resolve") {
      return await handleSocialResolveThread(request, caller, env);
    }

    // GET /v1/social/threads
    if (request.method === "GET" && pathname === "/social/threads") {
      return await handleSocialListThreads(caller, env);
    }

    // GET / POST /v1/social/threads/:id/messages
    const messagesMatch = pathname.match(/^\/social\/threads\/([^/]+)\/messages$/);
    if (messagesMatch) {
      const threadId = decodeURIComponent(messagesMatch[1]);
      if (request.method === "GET") {
        return await handleSocialGetMessages(url, threadId, caller, env);
      }
      if (request.method === "POST") {
        return await handleSocialPostMessage(request, threadId, caller, env);
      }
    }

    // POST /v1/social/threads/:id/session/end
    const sessionEndMatch = pathname.match(/^\/social\/threads\/([^/]+)\/session\/end$/);
    if (request.method === "POST" && sessionEndMatch) {
      const threadId = decodeURIComponent(sessionEndMatch[1]);
      return await handleSocialEndSession(request, threadId, caller, env);
    }

    // PUT / GET /v1/social/notes
    if (pathname === "/social/notes") {
      if (request.method === "PUT") {
        return await handleSocialPutNote(request, caller, env);
      }
      if (request.method === "GET") {
        return await handleSocialGetNotes(env);
      }
    }

    return jsonResponse({ ok: false, error: "Not Found" }, 404);
  } catch (err) {
    console.error("Social API error:", err);
    return jsonResponse({ ok: false, error: "Internal server error" }, 500);
  }
}

async function handleSocialUpsertProfile(request, env) {
  const body = await request.json().catch(() => null);
  if (!body || typeof body !== "object") {
    return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
  }

  const uid = capOptionalString(body.uid, 80);
  if (!uid || !/^[A-Za-z0-9._:-]{3,80}$/.test(uid)) {
    return jsonResponse({ ok: false, error: "Invalid uid" }, 400);
  }

  const rawUsername = typeof body.username === "string" ? body.username.trim().replace(/^@/, "").toLowerCase() : "";
  if (!SOCIAL_USERNAME_RE.test(rawUsername)) {
    return jsonResponse({ ok: false, error: "Username must match ^[a-z0-9_.]{3,20}$" }, 400);
  }

  const displayName = capOptionalString(body.displayName || body.display_name, 60) || rawUsername;
  const avatarUrl = capOptionalString(body.avatarUrl || body.avatar_url, 512);
  const bio = typeof body.bio === "string" ? body.bio.trim().slice(0, 160) : "";
  const rawPolicy = typeof (body.invitePolicy || body.invite_policy) === "string"
    ? (body.invitePolicy || body.invite_policy).trim().toUpperCase()
    : "EVERYONE";
  const invitePolicy = SOCIAL_ALLOWED_INVITE_POLICIES.has(rawPolicy) ? rawPolicy : "EVERYONE";
  const pubKey = capOptionalString(body.pubKey || body.pub_key, 512);
  const now = Date.now();

  const existing = await env.DB.prepare(
    "SELECT uid, auth_token_hash FROM profiles WHERE uid = ? LIMIT 1",
  )
    .bind(uid)
    .first();

  const taken = await env.DB.prepare(
    "SELECT uid FROM profiles WHERE username = ? COLLATE NOCASE AND uid != ? LIMIT 1",
  )
    .bind(rawUsername, uid)
    .first();
  if (taken) {
    return jsonResponse({ ok: false, error: "Username is already taken" }, 409);
  }

  if (existing) {
    const providedToken = (request.headers.get("X-Social-Token") || "").trim();
    if (!providedToken) {
      return jsonResponse({ ok: false, error: "X-Social-Token required to update existing profile" }, 401);
    }
    const providedHash = await sha256Hex(providedToken);
    if (!constantTimeEqual(existing.auth_token_hash, providedHash)) {
      return jsonResponse({ ok: false, error: "Invalid X-Social-Token" }, 403);
    }
    await env.DB.prepare(
      `UPDATE profiles
       SET username = ?, display_name = ?, avatar_url = ?, bio = ?, invite_policy = ?, pub_key = COALESCE(?, pub_key), updated_at = ?
       WHERE uid = ?`,
    )
      .bind(rawUsername, displayName, avatarUrl, bio, invitePolicy, pubKey, now, uid)
      .run();

    const updated = await env.DB.prepare(
      "SELECT uid, username, display_name, avatar_url, bio, invite_policy, pub_key, updated_at FROM profiles WHERE uid = ? LIMIT 1",
    )
      .bind(uid)
      .first();

    return jsonResponse({ ok: true, profile: publicProfileRow(updated) });
  }

  const socialToken = randomHex32Bytes();
  const authTokenHash = await sha256Hex(socialToken);

  try {
    await env.DB.prepare(
      `INSERT INTO profiles (uid, username, display_name, avatar_url, bio, invite_policy, pub_key, auth_token_hash, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    )
      .bind(uid, rawUsername, displayName, avatarUrl, bio, invitePolicy, pubKey, authTokenHash, now)
      .run();
  } catch (err) {
    const msg = String(err?.message || err);
    if (msg.includes("UNIQUE") || msg.includes("constraint")) {
      return jsonResponse({ ok: false, error: "Username is already taken" }, 409);
    }
    throw err;
  }

  const created = await env.DB.prepare(
    "SELECT uid, username, display_name, avatar_url, bio, invite_policy, pub_key, updated_at FROM profiles WHERE uid = ? LIMIT 1",
  )
    .bind(uid)
    .first();

  return jsonResponse({ ok: true, profile: publicProfileRow(created), socialToken }, 201);
}

async function handleSocialSearchProfiles(url, caller, env) {
  const q = (url.searchParams.get("q") || "").trim().replace(/^@/, "").toLowerCase();
  const prefix = `${q}%`;
  const rows = q
    ? await env.DB.prepare(
        `SELECT uid, username, display_name, avatar_url, bio, invite_policy, pub_key, updated_at
         FROM profiles
         WHERE uid != ? AND (username LIKE ? COLLATE NOCASE OR display_name LIKE ? COLLATE NOCASE)
         ORDER BY username ASC
         LIMIT 20`,
      )
        .bind(caller.uid, prefix, prefix)
        .all()
    : await env.DB.prepare(
        `SELECT uid, username, display_name, avatar_url, bio, invite_policy, pub_key, updated_at
         FROM profiles
         WHERE uid != ?
         ORDER BY updated_at DESC
         LIMIT 20`,
      )
        .bind(caller.uid)
        .all();

  return jsonResponse({
    ok: true,
    profiles: (rows.results || []).map(publicProfileRow),
  });
}

async function handleSocialResolveThread(request, caller, env) {
  const body = await request.json().catch(() => null);
  if (!body || typeof body !== "object") {
    return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
  }

  const rawMembers = Array.isArray(body.memberIds) ? body.memberIds : [];
  const memberIds = Array.from(
    new Set(
      rawMembers
        .map((id) => (typeof id === "string" ? id.trim() : ""))
        .filter(Boolean),
    ),
  ).sort();

  if (!memberIds.includes(caller.uid)) {
    return jsonResponse({ ok: false, error: "Caller must be included in memberIds" }, 403);
  }
  if (memberIds.length < 2 || memberIds.length > 50) {
    return jsonResponse({ ok: false, error: "memberIds must contain 2 to 50 unique users" }, 400);
  }

  const isCustomGroup = Boolean(body.isCustomGroup) && memberIds.length >= 3;
  const type = memberIds.length <= 2 ? "DM" : "GROUP";
  const memberSetKey = isCustomGroup ? null : await computeSocialMemberSetKey(memberIds);
  const title = capOptionalString(body.title, 80);
  const now = Date.now();

  if (!isCustomGroup && memberSetKey) {
    const existing = await env.DB.prepare(
      "SELECT * FROM threads WHERE member_set_key = ? AND is_custom_group = 0 LIMIT 1",
    )
      .bind(memberSetKey)
      .first();
    if (existing) {
      const hydrated = await hydrateThread(env, existing, caller.uid);
      return jsonResponse({ ok: true, thread: hydrated, reused: true });
    }
  }

  const prefix = type === "DM" ? "dm" : "grp";
  const threadId = memberSetKey
    ? `${prefix}_${memberSetKey.slice(0, 16)}`
    : `${prefix}_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;

  try {
    await env.DB.batch([
      env.DB.prepare(
        `INSERT INTO threads (id, type, member_set_key, title, is_custom_group, active_session_id, active_track_title, updated_at)
         VALUES (?, ?, ?, ?, ?, NULL, NULL, ?)`,
      ).bind(threadId, type, memberSetKey, title, isCustomGroup ? 1 : 0, now),
      ...memberIds.map((uid) =>
        env.DB.prepare(
          `INSERT OR IGNORE INTO thread_members (thread_id, uid, is_request, last_read_at)
           VALUES (?, ?, 0, ?)`,
        ).bind(threadId, uid, uid === caller.uid ? now : 0),
      ),
    ]);
  } catch (err) {
    if (!isCustomGroup && memberSetKey) {
      const raced = await env.DB.prepare(
        "SELECT * FROM threads WHERE member_set_key = ? AND is_custom_group = 0 LIMIT 1",
      )
        .bind(memberSetKey)
        .first();
      if (raced) {
        const hydrated = await hydrateThread(env, raced, caller.uid);
        return jsonResponse({ ok: true, thread: hydrated, reused: true });
      }
    }
    throw err;
  }

  const created = await env.DB.prepare("SELECT * FROM threads WHERE id = ? LIMIT 1")
    .bind(threadId)
    .first();
  const hydrated = await hydrateThread(env, created, caller.uid);
  return jsonResponse({ ok: true, thread: hydrated, reused: false }, 201);
}

async function hydrateThread(env, threadRow, callerUid) {
  const memberRes = await env.DB.prepare(
    `SELECT p.uid, p.username, p.display_name, p.avatar_url, p.bio, p.invite_policy, p.pub_key, p.updated_at,
            tm.is_request, tm.last_read_at
     FROM thread_members tm
     LEFT JOIN profiles p ON p.uid = tm.uid
     WHERE tm.thread_id = ?`,
  )
    .bind(threadRow.id)
    .all();

  const members = (memberRes.results || []).map((r) => ({
    uid: r.uid,
    username: r.username || "",
    displayName: r.display_name || r.uid,
    avatarUrl: r.avatar_url || null,
    isRequest: Boolean(r.is_request),
  }));

  const callerMember = (memberRes.results || []).find((r) => r.uid === callerUid);
  const lastMsg = await env.DB.prepare(
    "SELECT id, sender_uid, kind, body, payload_json, created_at FROM messages WHERE thread_id = ? ORDER BY created_at DESC LIMIT 1",
  )
    .bind(threadRow.id)
    .first();

  let lastMessagePreview = "";
  if (lastMsg) {
    if (lastMsg.kind === "TEXT") lastMessagePreview = lastMsg.body || "";
    else if (lastMsg.kind === "SESSION_INVITE") lastMessagePreview = "Session invite";
    else if (lastMsg.kind === "LYRIC_SNIPPET") lastMessagePreview = "Shared a lyric snippet";
  }

  return {
    id: threadRow.id,
    type: threadRow.type,
    memberIds: members.map((m) => m.uid),
    members,
    memberSetKey: threadRow.member_set_key || null,
    title: threadRow.title || null,
    isCustomGroup: Boolean(threadRow.is_custom_group),
    isRequest: Boolean(callerMember?.is_request),
    activeSessionId: threadRow.active_session_id || null,
    activeTrackTitle: threadRow.active_track_title || null,
    activeSessionHostUid: threadRow.active_session_host_uid || null,
    activeSessionJoinCode: threadRow.active_session_join_code || null,
    lastMessagePreview,
    lastTimestampMs: Number(lastMsg?.created_at || threadRow.updated_at || 0),
    updatedAt: Number(threadRow.updated_at || 0),
  };
}

async function handleSocialListThreads(caller, env) {
  const res = await env.DB.prepare(
    `SELECT t.*
     FROM thread_members tm
     JOIN threads t ON t.id = tm.thread_id
     WHERE tm.uid = ?
     ORDER BY t.updated_at DESC
     LIMIT 50`,
  )
    .bind(caller.uid)
    .all();

  const threads = await Promise.all(
    (res.results || []).map((row) => hydrateThread(env, row, caller.uid)),
  );
  return jsonResponse({ ok: true, threads });
}

async function handleSocialGetMessages(url, threadId, caller, env) {
  if (!(await isThreadMember(env, threadId, caller.uid))) {
    return jsonResponse({ ok: false, error: "Forbidden" }, 403);
  }
  const before = Number(url.searchParams.get("before") || 0);
  const rawLimit = Number(url.searchParams.get("limit") || 30);
  const limit = Math.min(100, Math.max(1, Number.isFinite(rawLimit) ? Math.trunc(rawLimit) : 30));

  const res = before > 0
    ? await env.DB.prepare(
        `SELECT id, thread_id, sender_uid, kind, body, payload_json, created_at
         FROM messages
         WHERE thread_id = ? AND created_at < ?
         ORDER BY created_at DESC
         LIMIT ?`,
      )
        .bind(threadId, before, limit)
        .all()
    : await env.DB.prepare(
        `SELECT id, thread_id, sender_uid, kind, body, payload_json, created_at
         FROM messages
         WHERE thread_id = ?
         ORDER BY created_at DESC
         LIMIT ?`,
      )
        .bind(threadId, limit)
        .all();

  const messages = (res.results || [])
    .reverse()
    .map((r) => ({
      id: r.id,
      threadId: r.thread_id,
      senderUid: r.sender_uid,
      kind: r.kind,
      body: r.body || null,
      payload: r.payload_json ? safeParseJson(r.payload_json) : null,
      createdAt: Number(r.created_at || 0),
    }));

  return jsonResponse({ ok: true, messages });
}

function safeParseJson(raw) {
  try {
    return JSON.parse(raw);
  } catch {
    return null;
  }
}

async function handleSocialPostMessage(request, threadId, caller, env) {
  if (!(await isThreadMember(env, threadId, caller.uid))) {
    return jsonResponse({ ok: false, error: "Forbidden" }, 403);
  }

  const body = await request.json().catch(() => null);
  if (!body || typeof body !== "object") {
    return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
  }

  const kind = typeof body.kind === "string" ? body.kind.trim().toUpperCase() : "TEXT";
  if (!SOCIAL_ALLOWED_MESSAGE_KINDS.has(kind)) {
    return jsonResponse({ ok: false, error: "Invalid message kind" }, 400);
  }

  const id = capOptionalString(body.id, 80) || `msg_${crypto.randomUUID().replace(/-/g, "")}`;
  const textBody = typeof body.body === "string" ? body.body.trim().slice(0, 4000) : null;
  const payload = body.payload && typeof body.payload === "object" ? body.payload : null;
  const payloadJson = payload ? JSON.stringify(payload).slice(0, 8192) : null;
  const now = Date.now();

  if (kind === "TEXT" && !textBody) {
    return jsonResponse({ ok: false, error: "Message body is required for TEXT" }, 400);
  }

  const stmts = [
    env.DB.prepare(
      `INSERT INTO messages (id, thread_id, sender_uid, kind, body, payload_json, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
    ).bind(id, threadId, caller.uid, kind, textBody, payloadJson, now),
  ];

  const isLiveInvite = kind === "SESSION_INVITE" && String(payload?.status || "LIVE").toUpperCase() === "LIVE";
  if (isLiveInvite) {
    const sessionId = capOptionalString(payload?.sessionId, 128);
    const trackTitle = capOptionalString(payload?.title, 160);
    const joinCode = capOptionalString(payload?.joinCode, 32);
    const hostUid = caller.uid;
    if (payload) {
      payload.hostUid = hostUid;
    }
    stmts[0] = env.DB.prepare(
      `INSERT INTO messages (id, thread_id, sender_uid, kind, body, payload_json, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
    ).bind(id, threadId, caller.uid, kind, textBody, payload ? JSON.stringify(payload).slice(0, 8192) : null, now);
    stmts.push(
      env.DB.prepare(
        `UPDATE threads
         SET active_session_id = ?, active_track_title = ?, active_session_host_uid = ?, active_session_join_code = ?, updated_at = ?
         WHERE id = ?`,
      ).bind(sessionId, trackTitle, hostUid, joinCode, now, threadId),
    );
  } else {
    stmts.push(
      env.DB.prepare("UPDATE threads SET updated_at = ? WHERE id = ?").bind(now, threadId),
    );
  }

  await env.DB.batch(stmts);

  return jsonResponse(
    {
      ok: true,
      message: {
        id,
        threadId,
        senderUid: caller.uid,
        kind,
        body: textBody,
        payload,
        createdAt: now,
      },
    },
    201,
  );
}

async function handleSocialEndSession(request, threadId, caller, env) {
  if (!(await isThreadMember(env, threadId, caller.uid))) {
    return jsonResponse({ ok: false, error: "Forbidden" }, 403);
  }

  const threadRow = await env.DB.prepare(
    "SELECT active_session_id, active_session_host_uid FROM threads WHERE id = ? LIMIT 1",
  )
    .bind(threadId)
    .first();
  if (threadRow?.active_session_host_uid && threadRow.active_session_host_uid !== caller.uid) {
    return jsonResponse({ ok: false, error: "Only the session host can end this session" }, 403);
  }

  const body = await request.json().catch(() => ({}));
  const targetSessionId = capOptionalString(body?.sessionId, 128);
  const now = Date.now();

  const invites = await env.DB.prepare(
    "SELECT id, payload_json FROM messages WHERE thread_id = ? AND kind = 'SESSION_INVITE' ORDER BY created_at DESC LIMIT 50",
  )
    .bind(threadId)
    .all();

  const updates = [];
  for (const row of invites.results || []) {
    const payload = row.payload_json ? safeParseJson(row.payload_json) : null;
    if (!payload) continue;
    const matchesSession = !targetSessionId || payload.sessionId === targetSessionId;
    if (matchesSession && String(payload.status || "").toUpperCase() === "LIVE") {
      payload.status = "ENDED";
      updates.push(
        env.DB.prepare("UPDATE messages SET payload_json = ? WHERE id = ?").bind(JSON.stringify(payload), row.id),
      );
    }
  }

  updates.push(
    env.DB.prepare(
      `UPDATE threads
       SET active_session_id = NULL, active_track_title = NULL, active_session_host_uid = NULL, active_session_join_code = NULL, updated_at = ?
       WHERE id = ?`,
    ).bind(now, threadId),
  );

  await env.DB.batch(updates);
  return jsonResponse({ ok: true, endedCount: updates.length - 1 });
}

async function handleSocialPutNote(request, caller, env) {
  const body = await request.json().catch(() => null);
  if (!body || typeof body !== "object") {
    return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
  }
  const trackTitle = capOptionalString(body.trackTitle || body.track_title, 80);
  const isLive = Boolean(body.isLive ?? body.is_live);
  if (!trackTitle) {
    await env.DB.prepare("DELETE FROM listening_notes WHERE uid = ?").bind(caller.uid).run();
    return jsonResponse({ ok: true, note: null });
  }
  const expiresAt = Date.now() + SOCIAL_NOTE_TTL_MS;
  await env.DB.prepare(
    `INSERT INTO listening_notes (uid, track_title, is_live, expires_at)
     VALUES (?, ?, ?, ?)
     ON CONFLICT(uid) DO UPDATE SET track_title = excluded.track_title, is_live = excluded.is_live, expires_at = excluded.expires_at`,
  )
    .bind(caller.uid, trackTitle, isLive ? 1 : 0, expiresAt)
    .run();

  return jsonResponse({
    ok: true,
    note: {
      uid: caller.uid,
      displayName: caller.display_name,
      username: caller.username,
      avatarUrl: caller.avatar_url || null,
      trackTitle,
      isLive,
      expiresAt,
    },
  });
}

async function handleSocialGetNotes(env) {
  const now = Date.now();
  const res = await env.DB.prepare(
    `SELECT n.uid, n.track_title, n.is_live, n.expires_at,
            p.display_name, p.username, p.avatar_url
     FROM listening_notes n
     JOIN profiles p ON p.uid = n.uid
     WHERE n.expires_at > ?
     ORDER BY n.expires_at DESC
     LIMIT 50`,
  )
    .bind(now)
    .all();

  const notes = (res.results || []).map((r) => ({
    uid: r.uid,
    displayName: r.display_name,
    username: r.username,
    avatarUrl: r.avatar_url || null,
    trackTitle: r.track_title,
    isLive: Boolean(r.is_live),
    expiresAt: Number(r.expires_at || 0),
  }));
  return jsonResponse({ ok: true, notes });
}
