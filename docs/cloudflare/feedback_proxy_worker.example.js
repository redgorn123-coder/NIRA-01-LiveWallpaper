/**
 * NIRA 01 Live Wallpaper — In-App Zero-PII Feedback Proxy Cloudflare Worker Template (V3.7.5 / VC 41)
 * ===================================================================================================
 * - Zero hardcoded secrets, tokens, or personal webhooks: bind storage/webhook strictly via Wrangler:
 *     * Optional D1 binding: `env.FEEDBACK_DB` (table `feedback_entries`)
 *     * Optional KV binding: `env.FEEDBACK_KV` (rate-limit + daily cap + entry store)
 *     * Optional secret:     `wrangler secret put FEEDBACK_WEBHOOK_URL` (HTTPS forward target, 5s timeout)
 *     * Required secret:     `wrangler secret put RATE_LIMIT_SALT` (>= 32 chars in production; fail-closed)
 *     * Optional vars:       `KILL_SWITCH_WRITE` ("true" -> HTTP 503), `GLOBAL_DAILY_WRITE_CAP` (default 5000)
 * - Strictly Zero-PII:
 *     * Validates strict JSON schema (allowlisted categories, rating 0..5, message <= 500 chars, vc int).
 *     * Strips accidental emails, phone numbers, content:///file:// URIs, local paths, and UID tokens server-side.
 *     * Never logs or persists raw client IP addresses (hashes IP with salt strictly for 5-min edge rate-limiting).
 * - Hardened V3.7.5 Endpoints & Guards:
 *     * Strictly locks routes to `POST /v1/feedback` and `GET /health`.
 *     * Enforces `MAX_BODY_BYTES = 2048` on both Content-Length and actual stream byte count before JSON.parse().
 *     * Adds `X-Content-Type-Options: nosniff` + `Cache-Control: no-store` on all responses.
 *
 * Request Contract (POST HTTPS JSON from `FeedbackSubmitClient.kt`):
 *   {
 *     "schemaVersion": 1,
 *     "category": "theme_character_request" | "feature_idea" | "ux_design" | "general_feedback",
 *     "rating": 0..5,
 *     "message": "<trimmed & sanitized <= 500 chars>",
 *     "vc": 41,
 *     "versionName": "3.7.5",
 *     "appLang": "en" | "th",
 *     "activeMode": "25d" | "video_fast" | "hybrid" | "custom_studio" | "procedural_glsl",
 *     "androidApi": 36,
 *     "companionEnabled": true
 *   }
 */

const ALLOWED_CATEGORIES = new Set([
  "theme_character_request",
  "feature_idea",
  "ux_design",
  "general_feedback",
]);

const ALLOWED_ACTIVE_MODES = new Set([
  "25d",
  "video_fast",
  "hybrid",
  "custom_studio",
  "procedural_glsl",
]);

const ALLOWED_LANGS = new Set(["en", "th"]);
const VERSION_NAME_REGEX = /^[A-Za-z0-9._-]{1,24}$/;
const MAX_MESSAGE_CHARS = 500;
const MAX_BODY_BYTES = 2048;
const RATE_LIMIT_WINDOW_SEC = 300; // 5 minutes matching client anti-spam cooldown
const MIN_PRODUCTION_SALT_LENGTH = 32;
const DEFAULT_GLOBAL_DAILY_WRITE_CAP = 5000;
const WEBHOOK_TIMEOUT_MS = 5000;
const MAX_MEMORY_RATE_ENTRIES = 1000;

// Best-effort in-memory fallback rate limiter & daily write cap when KV is not bound in local/preview deployments.
const memoryRateMap = new Map();
const memoryDailyCapMap = new Map();

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

function sanitizeServerZeroPii(raw) {
  let text = String(raw || "")
    .replace(/\r\n/g, "\n")
    .replace(/\r/g, "\n")
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, "")
    .trim();

  text = text.replace(/content:\/\/[^\s"'<>\]\)]+/gi, "[REDACTED_URI]");
  text = text.replace(/file:\/\/[^\s"'<>\]\)]+/gi, "[REDACTED_URI]");
  text = text.replace(/(?:\/storage|\/sdcard|\/data\/user|\/data\/data|\/mnt|\/emulated)\/[^\s"'<>\]\)]+/gi, "[REDACTED_PATH]");
  text = text.replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, "[REDACTED_EMAIL]");
  text = text.replace(/\beyJ[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}(?:\.[A-Za-z0-9_\-]*)?\b/g, "[REDACTED_TOKEN]");
  text = text.replace(/\b(?:uid|user_id|firebase_uid|token|bearer|apikey|api_key|secret|auth)[=:\s]+[A-Za-z0-9_\-.]{6,}\b/gi, "[REDACTED_ID]");
  text = text.replace(/(?:\+?\d[\d\s().-]{7,16}\d)/g, (match) => {
    const digits = (match.match(/\d/g) || []).length;
    return digits >= 9 ? "[REDACTED_PHONE]" : match;
  });
  text = text.replace(/\b[A-Za-z0-9_-]{20,48}\b/g, (match) => {
    return /[A-Za-z]/.test(match) && /\d/.test(match) ? "[REDACTED_UID]" : match;
  });

  return text.trim().slice(0, MAX_MESSAGE_CHARS).trimEnd();
}

function resolveValidatedRateLimitSalt(env) {
  const salt = typeof env?.RATE_LIMIT_SALT === "string" ? env.RATE_LIMIT_SALT.trim() : "";
  if (salt.length >= MIN_PRODUCTION_SALT_LENGTH) {
    return { ok: true, salt };
  }
  const allowDevBypass = String(env?.ENVIRONMENT || "").toLowerCase() === "development" &&
    String(env?.ALLOW_DEV_INSECURE_SALT || "").toLowerCase() === "true";
  if (allowDevBypass) {
    return { ok: true, salt: salt || "dev-only-non-production-local-salt" };
  }
  return { ok: false, salt: "" };
}

function pruneMemoryRateMap(nowSec) {
  for (const [k, exp] of memoryRateMap.entries()) {
    if (exp <= nowSec) {
      memoryRateMap.delete(k);
    }
  }
  while (memoryRateMap.size >= MAX_MEMORY_RATE_ENTRIES) {
    const oldestKey = memoryRateMap.keys().next().value;
    if (oldestKey === undefined) break;
    memoryRateMap.delete(oldestKey);
  }
}

async function hashRateLimitKey(rawIp, salt) {
  const input = new TextEncoder().encode(`${salt}:${rawIp || "unknown"}`);
  const digest = await crypto.subtle.digest("SHA-256", input);
  const bytes = Array.from(new Uint8Array(digest)).slice(0, 12);
  return `rl:${bytes.map((b) => b.toString(16).padStart(2, "0")).join("")}`;
}

async function checkAndSetEdgeRateLimit(request, env, validatedSalt) {
  const clientIp = request.headers.get("CF-Connecting-IP") || "0.0.0.0";
  const rlKey = await hashRateLimitKey(clientIp, validatedSalt);
  const nowSec = Math.floor(Date.now() / 1000);

  if (env?.FEEDBACK_KV) {
    try {
      const existing = await env.FEEDBACK_KV.get(rlKey);
      if (existing) {
        return { allowed: false, retryAfterSec: RATE_LIMIT_WINDOW_SEC };
      }
      await env.FEEDBACK_KV.put(rlKey, String(nowSec), { expirationTtl: RATE_LIMIT_WINDOW_SEC });
      return { allowed: true, retryAfterSec: 0 };
    } catch (_kvErr) {
      // Fall through to bounded in-memory limiter if KV temporarily fails
    }
  }

  pruneMemoryRateMap(nowSec);
  const expiresAt = memoryRateMap.get(rlKey) || 0;
  if (expiresAt > nowSec) {
    return { allowed: false, retryAfterSec: expiresAt - nowSec };
  }
  memoryRateMap.set(rlKey, nowSec + RATE_LIMIT_WINDOW_SEC);
  return { allowed: true, retryAfterSec: 0 };
}

async function checkAndIncrementGlobalDailyCap(env) {
  const parsedCap = Number(env?.GLOBAL_DAILY_WRITE_CAP);
  const cap = Number.isInteger(parsedCap) && parsedCap > 0 ? parsedCap : DEFAULT_GLOBAL_DAILY_WRITE_CAP;
  const dayKey = `cap:${new Date().toISOString().slice(0, 10)}`;

  if (env?.FEEDBACK_KV) {
    try {
      const rawCount = await env.FEEDBACK_KV.get(dayKey);
      const count = rawCount ? Number(rawCount) : 0;
      if (Number.isFinite(count) && count >= cap) {
        return { allowed: false, count, cap };
      }
      const nextCount = (Number.isFinite(count) ? count : 0) + 1;
      await env.FEEDBACK_KV.put(dayKey, String(nextCount), { expirationTtl: 60 * 60 * 36 });
      return { allowed: true, count: nextCount, cap };
    } catch (_kvErr) {
      // Fall through to in-memory cap guard
    }
  }

  for (const k of memoryDailyCapMap.keys()) {
    if (k !== dayKey) memoryDailyCapMap.delete(k);
  }
  const cur = memoryDailyCapMap.get(dayKey) || 0;
  if (cur >= cap) {
    return { allowed: false, count: cur, cap };
  }
  memoryDailyCapMap.set(dayKey, cur + 1);
  return { allowed: true, count: cur + 1, cap };
}

async function readBoundedJsonBody(request) {
  const contentLengthHeader = request.headers.get("Content-Length");
  if (contentLengthHeader !== null) {
    const declaredBytes = Number(contentLengthHeader);
    if (Number.isFinite(declaredBytes) && declaredBytes > MAX_BODY_BYTES) {
      return { ok: false, status: 413, error: "Payload Too Large" };
    }
  }

  const stream = request.body;
  if (!stream) {
    return { ok: false, status: 400, error: "Empty JSON body" };
  }

  const reader = stream.getReader();
  const chunks = [];
  let totalBytes = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) {
        totalBytes += value.byteLength;
        if (totalBytes > MAX_BODY_BYTES) {
          try {
            await reader.cancel();
          } catch (_cancelErr) {
            // Ignore stream cancel error
          }
          return { ok: false, status: 413, error: "Payload Too Large" };
        }
        chunks.push(value);
      }
    }
  } catch (_readErr) {
    return { ok: false, status: 400, error: "Invalid request stream" };
  } finally {
    try {
      reader.releaseLock();
    } catch (_lockErr) {
      // Ignore releaseLock error
    }
  }

  if (totalBytes === 0) {
    return { ok: false, status: 400, error: "Empty JSON body" };
  }

  const merged = new Uint8Array(totalBytes);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }

  try {
    const text = new TextDecoder("utf-8", { fatal: true }).decode(merged);
    return { ok: true, data: JSON.parse(text) };
  } catch (_parseErr) {
    return { ok: false, status: 400, error: "Invalid JSON body" };
  }
}

function validateFeedbackPayload(payload) {
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return { ok: false, error: "Invalid JSON object" };
  }

  const category = String(payload.category || "").trim().toLowerCase();
  if (!ALLOWED_CATEGORIES.has(category)) {
    return { ok: false, error: "Invalid category" };
  }

  const rating = Number(payload.rating);
  if (!Number.isInteger(rating) || rating < 0 || rating > 5) {
    return { ok: false, error: "Rating must be integer 0..5" };
  }

  const rawMessage = typeof payload.message === "string" ? payload.message.trim() : "";
  if (rawMessage.length === 0 || rawMessage.length > MAX_MESSAGE_CHARS) {
    return { ok: false, error: "Message length must be 1..500 characters" };
  }

  const vc = Number(payload.vc);
  if (!Number.isInteger(vc) || vc < 1 || vc > 1000000) {
    return { ok: false, error: "Invalid versionCode (vc)" };
  }

  const sanitizedMessage = sanitizeServerZeroPii(rawMessage);
  if (!sanitizedMessage) {
    return { ok: false, error: "Empty sanitized message" };
  }

  const rawVersionName = String(payload.versionName || "0.0.0").trim();
  const versionName = VERSION_NAME_REGEX.test(rawVersionName) ? rawVersionName : "0.0.0";
  const appLangRaw = String(payload.appLang || "en").trim().toLowerCase();
  const appLang = ALLOWED_LANGS.has(appLangRaw) ? appLangRaw : "en";
  const activeModeRaw = String(payload.activeMode || "25d").trim().toLowerCase();
  const activeMode = ALLOWED_ACTIVE_MODES.has(activeModeRaw) ? activeModeRaw : "25d";
  const androidApi = Number.isInteger(Number(payload.androidApi))
    ? Math.max(21, Math.min(99, Number(payload.androidApi)))
    : 26;
  const companionEnabled = Boolean(payload.companionEnabled);

  return {
    ok: true,
    entry: {
      id: crypto.randomUUID(),
      receivedAtIso: new Date().toISOString(),
      category,
      rating,
      message: sanitizedMessage,
      vc,
      versionName,
      appLang,
      activeMode,
      androidApi,
      companionEnabled,
    },
  };
}

async function persistZeroPiiEntry(entry, env) {
  if (env?.FEEDBACK_DB) {
    await env.FEEDBACK_DB.prepare(
      "INSERT INTO feedback_entries (id, received_at, category, rating, message, vc, version_name, app_lang, active_mode, android_api, companion_enabled) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
    )
      .bind(
        entry.id,
        entry.receivedAtIso,
        entry.category,
        entry.rating,
        entry.message,
        entry.vc,
        entry.versionName,
        entry.appLang,
        entry.activeMode,
        entry.androidApi,
        entry.companionEnabled ? 1 : 0
      )
      .run();
    return "d1";
  }

  if (env?.FEEDBACK_KV) {
    try {
      await env.FEEDBACK_KV.put(`fb:${entry.receivedAtIso}:${entry.id}`, JSON.stringify(entry), {
        expirationTtl: 60 * 60 * 24 * 90, // 90-day retention
      });
      return "kv";
    } catch (_kvErr) {
      throw new Error("FEEDBACK_KV write failed");
    }
  }

  if (env?.FEEDBACK_WEBHOOK_URL && String(env.FEEDBACK_WEBHOOK_URL).startsWith("https://")) {
    const resp = await fetch(String(env.FEEDBACK_WEBHOOK_URL), {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify(entry),
      signal: AbortSignal.timeout(WEBHOOK_TIMEOUT_MS),
    });
    if (!resp.ok) {
      throw new Error(`Webhook upstream HTTP ${resp.status}`);
    }
    return "webhook";
  }

  return "noop_example";
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const pathname = url.pathname;

    if (pathname === "/health") {
      if (request.method !== "GET") {
        return jsonResponse({ error: "Method Not Allowed" }, 405);
      }
      return jsonResponse({
        ok: true,
        service: "nira-feedback-proxy",
        writesEnabled: String(env?.KILL_SWITCH_WRITE || "").toLowerCase() !== "true",
      }, 200);
    }

    if (pathname !== "/v1/feedback") {
      return jsonResponse({ error: "Not Found" }, 404);
    }

    if (request.method !== "POST") {
      return jsonResponse({ error: "Method Not Allowed" }, 405);
    }

    if (String(env?.KILL_SWITCH_WRITE || "").toLowerCase() === "true") {
      return jsonResponse({ error: "Feedback writes temporarily paused" }, 503);
    }

    const saltCheck = resolveValidatedRateLimitSalt(env);
    if (!saltCheck.ok) {
      return jsonResponse({ error: "SERVER_MISCONFIGURED" }, 500);
    }

    const bodyCheck = await readBoundedJsonBody(request);
    if (!bodyCheck.ok) {
      return jsonResponse({ error: bodyCheck.error }, bodyCheck.status);
    }

    const rateCheck = await checkAndSetEdgeRateLimit(request, env, saltCheck.salt);
    if (!rateCheck.allowed) {
      return jsonResponse(
        { error: "Rate limit exceeded", retryAfterSec: rateCheck.retryAfterSec },
        429
      );
    }

    const dailyCap = await checkAndIncrementGlobalDailyCap(env);
    if (!dailyCap.allowed) {
      return jsonResponse({ error: "Daily feedback write cap reached" }, 503);
    }

    const validated = validateFeedbackPayload(bodyCheck.data);
    if (!validated.ok) {
      return jsonResponse({ error: validated.error }, 400);
    }

    try {
      const sink = await persistZeroPiiEntry(validated.entry, env);
      return jsonResponse({ ok: true, id: validated.entry.id, sink }, 201);
    } catch (_err) {
      return jsonResponse({ error: "Feedback storage unavailable" }, 502);
    }
  },
};
// EOF_VERIFIED: feedback_proxy_worker.example.js
