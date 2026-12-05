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

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-Session-Id",
};

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json",
      ...CORS_HEADERS,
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
    requireHostApprovalToJoin: raw?.requireHostApprovalToJoin ?? false,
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
  try {
    const body = await request.json().catch(() => ({}));
    const code = (body.code || "").trim().toUpperCase();
    if (!code) {
      return jsonResponse({ ok: false, error: "Room code is required" }, 400);
    }

    const registry = env.CODE_REGISTRY.get(env.CODE_REGISTRY.idFromName("global"));
    const lookupRes = await registry.fetch(
      `https://do.internal/resolve?code=${encodeURIComponent(code)}`,
    );

    if (!lookupRes.ok) {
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
      return jsonResponse({ ok: false, error: "Session not found or expired" }, 404);
    }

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
    const since = url.searchParams.get("since") || "0";
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(peerKey));
    return stub.fetch(`https://do.internal/poll?since=${encodeURIComponent(since)}`);
  }

  if (request.method === "POST" && pathname === "/chat/inbox/send") {
    const body = await request.json().catch(() => null);
    const recipientPeerKey = (body?.recipientPeerKey || "").trim();
    if (!isValidPeerKey(recipientPeerKey)) {
      return jsonResponse({ ok: false, error: "Invalid recipientPeerKey" }, 400);
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(recipientPeerKey));
    return stub.fetch("https://do.internal/send", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
  }

  if (request.method === "POST" && pathname === "/chat/inbox/ack") {
    const body = await request.json().catch(() => null);
    const peerKey = (body?.peerKey || "").trim();
    if (!isValidPeerKey(peerKey)) {
      return jsonResponse({ ok: false, error: "Invalid peerKey" }, 400);
    }
    const stub = env.USER_INBOX.get(env.USER_INBOX.idFromName(peerKey));
    return stub.fetch("https://do.internal/ack", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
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
  }

  purgeExpired(now = Date.now()) {
    this.sql.exec("DELETE FROM codes WHERE expires_at <= ?", now);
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
    this.sql = ctx.storage.sql;
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS inbox_messages (
        id TEXT PRIMARY KEY,
        sender_peer_key TEXT NOT NULL,
        sender_name TEXT NOT NULL,
        sender_pub_key TEXT,
        kind TEXT NOT NULL,
        iv TEXT,
        ciphertext TEXT,
        payload_json TEXT,
        sent_at_ms INTEGER NOT NULL,
        expires_at INTEGER NOT NULL
      )
    `);
  }

  purgeExpired(now = Date.now()) {
    this.sql.exec("DELETE FROM inbox_messages WHERE expires_at <= ?", now);
  }

  async alarm() {
    this.purgeExpired(Date.now());
  }

  listPending(since = 0) {
    return this.sql
      .exec(
        "SELECT id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms FROM inbox_messages WHERE expires_at > ? AND sent_at_ms > ? ORDER BY sent_at_ms ASC LIMIT 100",
        Date.now(),
        Number(since) || 0,
      )
      .toArray()
      .map((row) => ({
        id: row.id,
        senderPeerKey: row.sender_peer_key,
        senderName: row.sender_name,
        senderPubKey: row.sender_pub_key || null,
        kind: row.kind,
        iv: row.iv || null,
        ciphertext: row.ciphertext || null,
        payloadJson: row.payload_json || null,
        sentAtMs: row.sent_at_ms,
      }));
  }

  async fetch(request) {
    const url = new URL(request.url);
    const now = Date.now();
    this.purgeExpired(now);

    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server);
      const pending = this.listPending(0);
      if (pending.length > 0) {
        sendJson(server, { type: "inbox_batch", messages: pending });
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    if (request.method === "GET" && url.pathname === "/poll") {
      const since = Number(url.searchParams.get("since") || "0") || 0;
      return jsonResponse({ ok: true, messages: this.listPending(since) });
    }

    if (request.method === "POST" && url.pathname === "/send") {
      const body = await request.json().catch(() => null);
      const id = String(body?.id || crypto.randomUUID()).slice(0, 80);
      const senderPeerKey = String(body?.senderPeerKey || "").trim();
      const senderName = String(body?.senderName || "Friend").trim() || "Friend";
      const senderPubKey = body?.senderPubKey ? String(body.senderPubKey).trim() : null;
      const kind = String(body?.kind || "dm").trim();
      const iv = body?.iv ? String(body.iv) : null;
      const ciphertext = body?.ciphertext ? String(body.ciphertext) : null;
      const payloadJson = body?.payloadJson ? String(body.payloadJson) : null;
      const sentAtMs = Number(body?.sentAtMs) || now;
      const expiresAt = now + INBOX_TTL_MS;

      if (!isValidPeerKey(senderPeerKey)) {
        return jsonResponse({ ok: false, error: "Invalid senderPeerKey" }, 400);
      }

      this.sql.exec(
        `INSERT OR REPLACE INTO inbox_messages
         (id, sender_peer_key, sender_name, sender_pub_key, kind, iv, ciphertext, payload_json, sent_at_ms, expires_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        id,
        senderPeerKey,
        senderName,
        senderPubKey,
        kind,
        iv,
        ciphertext,
        payloadJson,
        sentAtMs,
        expiresAt,
      );
      await this.ctx.storage.setAlarm(expiresAt);

      const envelope = {
        id,
        senderPeerKey,
        senderName,
        senderPubKey,
        kind,
        iv,
        ciphertext,
        payloadJson,
        sentAtMs,
      };
      for (const ws of this.ctx.getWebSockets()) {
        sendJson(ws, { type: "inbox_message", message: envelope });
      }
      return jsonResponse({ ok: true, id });
    }

    if (request.method === "POST" && url.pathname === "/ack") {
      const body = await request.json().catch(() => null);
      const ids = Array.isArray(body?.messageIds) ? body.messageIds : [];
      for (const rawId of ids) {
        const id = String(rawId || "").trim();
        if (id) {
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
