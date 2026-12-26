/**
 * NIRA 01 Live Wallpaper — Cloudflare R2 Protected Signed-URL Worker Template (V3.7.0 / VC 36)
 * ============================================================================================
 * - Zero hardcoded keys, tokens, or secrets in code or APK. Bind ALL credentials via Wrangler:
 *     * R2 bucket binding: `env.NIRA_ASSETS_BUCKET` (private commercial asset bucket)
 *     * Wrangler secret:   `wrangler secret put R2_SIGNING_HMAC_KEY` (32+ byte random signing key)
 *     * Wrangler secret:   `wrangler secret put ENTITLEMENT_VERIFIER_URL` (optional HTTPS verifier)
 *     * Wrangler var:      `env.PUBLIC_WORKER_ORIGIN` (e.g. "https://r2-signer.example.workers.dev")
 * - Supports V4.1+ `PROTECTED_WORKER_SIGNED` commercial packs (`themes`, `wallpapers`, `icons`, `companions`):
 *     * `POST /sign` -> validates JSON contract + entitlement proof -> issues short-lived (300s)
 *       HMAC-SHA256 signed download URL (`GET /dl/<shard>/<itemId>/<fileName>?exp=...&sig=...`).
 *     * `GET /dl/...` -> verifies expiry + constant-time HMAC signature -> streams object from
 *       private R2 bucket with `Cache-Control: private, no-store` ($0 R2 egress).
 * - Strictly Zero-PII: never logs purchase tokens, user IDs, or raw client IP addresses.
 */

const ALLOWED_SHARDS = new Set(["themes", "wallpapers", "icons", "companions"]);
const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{2,64}$/;
const SAFE_ASSET_PATH_REGEX = /^[a-zA-Z0-9_/-]{2,128}\.(png|webp|json|glsl|zip|mp4)$/;
const SIGNED_URL_TTL_SEC = 300;

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function bytesToHex(buffer) {
  return Array.from(new Uint8Array(buffer))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function timingSafeEqualHex(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function isSafeRelativeAssetPath(rawPath) {
  const clean = String(rawPath || "").trim();
  if (!SAFE_ASSET_PATH_REGEX.test(clean)) return false;
  if (clean.startsWith("/") || clean.includes("..") || clean.includes("\\")) return false;
  return true;
}

async function signDownloadToken(signingSecret, r2Key, expiresAtSec) {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(String(signingSecret)),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const payload = enc.encode(`${r2Key}|${expiresAtSec}`);
  const mac = await crypto.subtle.sign("HMAC", key, payload);
  return bytesToHex(mac);
}

async function verifyEntitlementProof(payload, env) {
  const proof = String(payload.entitlementProof || "").trim();
  if (!proof || proof.length < 16) {
    return { valid: false, reason: "Missing entitlement proof" };
  }
  if (env.ENTITLEMENT_VERIFIER_URL && String(env.ENTITLEMENT_VERIFIER_URL).startsWith("https://")) {
    const resp = await fetch(String(env.ENTITLEMENT_VERIFIER_URL), {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify({
        packageName: payload.packageName,
        skuId: payload.skuId,
        itemId: payload.itemId,
        entitlementProof: proof,
      }),
    });
    if (!resp.ok) {
      return { valid: false, reason: "Upstream entitlement check failed" };
    }
    const result = await resp.json();
    return { valid: Boolean(result && result.valid), reason: result?.entitlementState || "DENIED" };
  }
  return { valid: false, reason: "Configure ENTITLEMENT_VERIFIER_URL before enabling commercial signing" };
}

async function handleSignRequest(request, env) {
  if (!env.R2_SIGNING_HMAC_KEY) {
    return jsonResponse({ ok: false, error: "Signing key not configured in Wrangler secrets" }, 503);
  }

  let body;
  try {
    body = await request.json();
  } catch (_err) {
    return jsonResponse({ ok: false, error: "Invalid JSON body" }, 400);
  }

  const packageName = String(body?.packageName || "").trim();
  const shard = String(body?.shard || "").trim().toLowerCase();
  const itemId = String(body?.itemId || "").trim();
  const assetPath = String(body?.assetPath || "").trim();
  const deliveryMode = String(body?.deliveryMode || "").trim().toUpperCase();

  if (packageName !== "com.nira.livewallpaper") {
    return jsonResponse({ ok: false, error: "Unsupported packageName" }, 403);
  }
  if (!ALLOWED_SHARDS.has(shard) || !SAFE_ID_REGEX.test(itemId)) {
    return jsonResponse({ ok: false, error: "Invalid shard or itemId" }, 400);
  }
  if (!isSafeRelativeAssetPath(assetPath)) {
    return jsonResponse({ ok: false, error: "Unsafe or disallowed assetPath" }, 400);
  }
  if (deliveryMode !== "PROTECTED_WORKER_SIGNED") {
    return jsonResponse({ ok: false, error: "Unsupported deliveryMode" }, 400);
  }

  const entCheck = await verifyEntitlementProof(body, env);
  if (!entCheck.valid) {
    return jsonResponse({ ok: false, error: entCheck.reason }, 403);
  }

  const r2Key = `${shard}/${itemId}/${assetPath}`;
  const expiresAtEpochSec = Math.floor(Date.now() / 1000) + SIGNED_URL_TTL_SEC;
  const sig = await signDownloadToken(env.R2_SIGNING_HMAC_KEY, r2Key, expiresAtEpochSec);
  const origin = String(env.PUBLIC_WORKER_ORIGIN || new URL(request.url).origin).replace(/\/+$/, "");
  const signedUrl = `${origin}/dl/${r2Key}?exp=${expiresAtEpochSec}&sig=${sig}`;

  return jsonResponse({
    ok: true,
    signedUrl,
    expiresAtEpochSec,
    sha256: String(body?.expectedSha256 || "").trim().toLowerCase(),
  });
}

async function handleSignedDownload(request, env) {
  if (!env.R2_SIGNING_HMAC_KEY || !env.NIRA_ASSETS_BUCKET) {
    return jsonResponse({ ok: false, error: "R2 bucket or signing key not bound" }, 503);
  }

  const reqUrl = new URL(request.url);
  const rawKey = reqUrl.pathname.replace(/^\/dl\//, "");
  const expSec = Number(reqUrl.searchParams.get("exp") || "0");
  const sigHex = String(reqUrl.searchParams.get("sig") || "").trim().toLowerCase();

  if (!Number.isInteger(expSec) || expSec < Math.floor(Date.now() / 1000)) {
    return jsonResponse({ ok: false, error: "Signed URL expired" }, 403);
  }
  if (!/^[0-9a-f]{64}$/.test(sigHex)) {
    return jsonResponse({ ok: false, error: "Malformed signature" }, 403);
  }

  const parts = rawKey.split("/");
  if (parts.length < 3 || !ALLOWED_SHARDS.has(parts[0]) || !SAFE_ID_REGEX.test(parts[1])) {
    return jsonResponse({ ok: false, error: "Invalid asset key" }, 400);
  }
  const relAsset = parts.slice(2).join("/");
  if (!isSafeRelativeAssetPath(relAsset)) {
    return jsonResponse({ ok: false, error: "Unsafe asset key" }, 400);
  }

  const expectedSig = await signDownloadToken(env.R2_SIGNING_HMAC_KEY, rawKey, expSec);
  if (!timingSafeEqualHex(expectedSig, sigHex)) {
    return jsonResponse({ ok: false, error: "Invalid signature" }, 403);
  }

  const obj = await env.NIRA_ASSETS_BUCKET.get(rawKey);
  if (!obj) {
    return jsonResponse({ ok: false, error: "Asset not found" }, 404);
  }

  const headers = new Headers();
  obj.writeHttpMetadata(headers);
  headers.set("Cache-Control", "private, no-store");
  headers.set("ETag", obj.httpEtag);
  return new Response(obj.body, { status: 200, headers });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "POST" && url.pathname === "/sign") {
      return handleSignRequest(request, env);
    }
    if (request.method === "GET" && url.pathname.startsWith("/dl/")) {
      return handleSignedDownload(request, env);
    }
    return jsonResponse({ ok: false, error: "Not Found" }, 404);
  },
};
// EOF_VERIFIED: r2_signed_url_worker.example.js
