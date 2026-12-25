/**
 * NIRA 01 Live Wallpaper — In-App Zero-PII Feedback Proxy Cloudflare Worker Template (V3.6.2 / VC 33)
 * ===================================================================================================
 * - Zero hardcoded secrets, tokens, or personal webhooks: bind storage/webhook strictly via Wrangler:
 *     * Optional D1 binding: `env.FEEDBACK_DB` (table `feedback_entries`)
 *     * Optional KV binding: `env.FEEDBACK_KV` (rate-limit + entry store)
 *     * Optional secret:     `wrangler secret put FEEDBACK_WEBHOOK_URL` (HTTPS forward target)
 *     * Optional secret:     `wrangler secret put RATE_LIMIT_SALT` (HMAC/hash salt for IP rate-limiting)
 * - Strictly Zero-PII:
 *     * Validates strict JSON schema (allowlisted categories, rating 0..5, message <= 500 chars, vc int).
 *     * Strips accidental emails, phone numbers, content:///file:// URIs, local paths, and UID tokens server-side.
 *     * Never logs or persists raw client IP addresses (hashes IP with salt strictly for 5-min edge rate-limiting).
 *
 * Request Contract (POST HTTPS JSON from `FeedbackSubmitClient.kt`):
 *   {
 *     "schemaVersion": 1,
 *     "category": "theme_character_request" | "feature_idea" | "ux_design" | "general_feedback",
 *     "rating": 0..5,
 *     "message": "<trimmed & sanitized <= 500 chars>",
 *     "vc": 33,
 *     "versionName": "3.6.2",
 *     "appLang": "en" | "th",
 *     "activeMode": "25d" | "video_fast" | "hybrid" | "custom_studio" | "procedural_glsl",
 *     "androidApi": 35,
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
const MAX_MESSAGE_CHARS = 500;
const RATE_LIMIT_WINDOW_SEC = 300; // 5 minutes matching client anti-spam cooldown

// Best-effort in-memory fallback rate limiter when KV is not bound in local/preview deployments.
const memoryRateMap = new Map();

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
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

async function hashRateLimitKey(rawIp, salt) {
  const input = new TextEncoder().encode(`${salt || "nira-feedback-rl"}:${rawIp || "unknown"}`);
  const digest = await crypto.subtle.digest("SHA-256", input);
  const bytes = Array.from(new Uint8Array(digest)).slice(0, 12);
  return `rl:${bytes.map((b) => b.toString(16).padStart(2, "0")).join("")}`;
}

async function checkAndSetEdgeRateLimit(request, env) {
  const clientIp = request.headers.get("CF-Connecting-IP") || "0.0.0.0";
  const rlKey = await hashRateLimitKey(clientIp, env.RATE_LIMIT_SALT);
  const nowSec = Math.floor(Date.now() / 1000);

  if (env.FEEDBACK_KV) {
    const existing = await env.FEEDBACK_KV.get(rlKey);
    if (existing) {
      return { allowed: false, retryAfterSec: RATE_LIMIT_WINDOW_SEC };
    }
    await env.FEEDBACK_KV.put(rlKey, String(nowSec), { expirationTtl: RATE_LIMIT_WINDOW_SEC });
    return { allowed: true, retryAfterSec: 0 };
  }

  const expiresAt = memoryRateMap.get(rlKey) || 0;
  if (expiresAt > nowSec) {
    return { allowed: false, retryAfterSec: expiresAt - nowSec };
  }
  memoryRateMap.set(rlKey, nowSec + RATE_LIMIT_WINDOW_SEC);
  return { allowed: true, retryAfterSec: 0 };
}

function validateFeedbackPayload(payload) {
  if (!payload || typeof payload !== "object") {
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

  const versionName = String(payload.versionName || "0.0.0").trim().slice(0, 24);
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
  if (env.FEEDBACK_DB) {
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

  if (env.FEEDBACK_KV) {
    await env.FEEDBACK_KV.put(`fb:${entry.receivedAtIso}:${entry.id}`, JSON.stringify(entry), {
      expirationTtl: 60 * 60 * 24 * 90, // 90-day retention
    });
    return "kv";
  }

  if (env.FEEDBACK_WEBHOOK_URL && String(env.FEEDBACK_WEBHOOK_URL).startsWith("https://")) {
    const resp = await fetch(String(env.FEEDBACK_WEBHOOK_URL), {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify(entry),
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
    if (request.method !== "POST") {
      return jsonResponse({ error: "Method Not Allowed" }, 405);
    }

    const rateCheck = await checkAndSetEdgeRateLimit(request, env);
    if (!rateCheck.allowed) {
      return jsonResponse(
        { error: "Rate limit exceeded", retryAfterSec: rateCheck.retryAfterSec },
        429
      );
    }

    let rawBody;
    try {
      rawBody = await request.json();
    } catch (_err) {
      return jsonResponse({ error: "Invalid JSON body" }, 400);
    }

    const validated = validateFeedbackPayload(rawBody);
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
