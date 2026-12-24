/**
 * NIRA 01 Live Wallpaper — Google Play Billing Receipt Verifier Cloudflare Worker Template
 * ========================================================================================
 * - Zero hardcoded secrets: bind credentials strictly via Cloudflare Wrangler Secrets:
 *     * `wrangler secret put GOOGLE_PLAY_SERVICE_ACCOUNT_EMAIL`
 *     * `wrangler secret put GOOGLE_PLAY_SIGNING_KEY_PKCS8`
 *     * `wrangler secret put ALLOWED_PACKAGE_NAME` (default: "com.nira.livewallpaper")
 * - Verifies Google Play INAPP (Single Theme Packs + Lifetime Pro) and SUBS (NIRA Studio Pass
 *   Monthly/Yearly) purchase tokens against Google Play Android Publisher API v3.
 * - Zero-PII: never logs purchaseToken, orderId, or user identifiers to console/analytics.
 *
 * Request Contract (POST HTTPS JSON from `CloudflareReceiptVerifier.kt`):
 *   {
 *     "packageName": "com.nira.livewallpaper",
 *     "productId": "nira_pass_monthly",
 *     "productType": "subs" | "inapp",
 *     "purchaseToken": "<google_play_purchase_token>",
 *     "appVersionCode": 28
 *   }
 *
 * Unified JSON Response Contract (consumed by `CloudflareReceiptVerifier.parseWorkerResponseJson`):
 *   {
 *     "valid": true,
 *     "acknowledged": true,
 *     "entitlementState": "ACTIVE" | "EXPIRED" | "CANCELED" | "PENDING" | "REVOKED",
 *     "productId": "nira_pass_monthly",
 *     "expiryTimeMillis": 1798761600000,
 *     "grantsNiraPass": true,
 *     "grantsLifetimePro": false,
 *     "verifiedAtMillis": 1766534400000
 *   }
 */

const ALLOWED_SKUS = new Set([
  "pack_cyber_neon_01",
  "pack_rain_tokyo_01",
  "pack_single_theme_t1",
  "pack_single_theme_t2",
  "nira_pass_monthly",
  "nira_pass_yearly",
  "nira_lifetime_pro",
]);

const PASS_SKUS = new Set([
  "nira_pass_monthly",
  "nira_pass_yearly",
  "nira_lifetime_pro",
]);

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function mapPlaySubState(playResponse) {
  const subState = String(playResponse?.subscriptionState || "").toUpperCase();
  const lineItem = Array.isArray(playResponse?.lineItems) ? playResponse.lineItems[0] : null;
  const expiryMs = lineItem?.expiryTime ? Date.parse(lineItem.expiryTime) || 0 : 0;
  const ack = String(playResponse?.acknowledgementState || "").toUpperCase() === "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED";

  if (subState === "SUBSCRIPTION_STATE_ACTIVE" || subState === "SUBSCRIPTION_STATE_IN_GRACE_PERIOD") {
    return { valid: true, acknowledged: ack, entitlementState: "ACTIVE", expiryTimeMillis: expiryMs };
  }
  if (subState === "SUBSCRIPTION_STATE_PENDING") {
    return { valid: false, acknowledged: false, entitlementState: "PENDING", expiryTimeMillis: expiryMs };
  }
  if (subState === "SUBSCRIPTION_STATE_CANCELED") {
    const stillActive = expiryMs > Date.now();
    return {
      valid: stillActive,
      acknowledged: ack,
      entitlementState: stillActive ? "ACTIVE" : "CANCELED",
      expiryTimeMillis: expiryMs,
    };
  }
  return { valid: false, acknowledged: ack, entitlementState: "EXPIRED", expiryTimeMillis: expiryMs };
}

function mapPlayInappState(playResponse) {
  const purchaseState = Number(playResponse?.purchaseState ?? -1);
  const ack = Number(playResponse?.acknowledgementState ?? 0) === 1;
  if (purchaseState === 0) {
    return { valid: true, acknowledged: ack, entitlementState: "ACTIVE", expiryTimeMillis: 0 };
  }
  if (purchaseState === 2) {
    return { valid: false, acknowledged: false, entitlementState: "PENDING", expiryTimeMillis: 0 };
  }
  return { valid: false, acknowledged: ack, entitlementState: "CANCELED", expiryTimeMillis: 0 };
}

async function fetchGooglePlayOAuthToken(env) {
  // Implement standard RS256 JWT exchange against https://oauth2.googleapis.com/token
  // using Web Crypto (`crypto.subtle.importKey` + `crypto.subtle.sign`) with secrets bound in `env`.
  if (!env.GOOGLE_PLAY_ACCESS_TOKEN_CACHE_BINDING) {
    throw new Error("Configure Google Play OAuth service account bindings in Wrangler secrets");
  }
  return String(env.GOOGLE_PLAY_ACCESS_TOKEN_CACHE_BINDING);
}

export default {
  async fetch(request, env) {
    if (request.method !== "POST") {
      return jsonResponse({ error: "Method Not Allowed" }, 405);
    }

    let payload;
    try {
      payload = await request.json();
    } catch (_err) {
      return jsonResponse({ error: "Invalid JSON body" }, 400);
    }

    const expectedPkg = String(env.ALLOWED_PACKAGE_NAME || "com.nira.livewallpaper");
    const packageName = String(payload?.packageName || "").trim();
    const productId = String(payload?.productId || "").trim();
    const productType = String(payload?.productType || "").trim().toLowerCase();
    const purchaseToken = String(payload?.purchaseToken || "").trim();

    if (packageName !== expectedPkg) {
      return jsonResponse({ error: "Unauthorized packageName" }, 403);
    }
    if (!ALLOWED_SKUS.has(productId) || !purchaseToken || (productType !== "subs" && productType !== "inapp")) {
      return jsonResponse({ error: "Invalid SKU, productType, or purchaseToken" }, 400);
    }

    try {
      const accessToken = await fetchGooglePlayOAuthToken(env);
      const apiUrl =
        productType === "subs"
          ? `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(packageName)}/purchases/subscriptionsv2/tokens/${encodeURIComponent(purchaseToken)}`
          : `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(packageName)}/purchases/products/${encodeURIComponent(productId)}/tokens/${encodeURIComponent(purchaseToken)}`;

      const playResp = await fetch(apiUrl, {
        method: "GET",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          Accept: "application/json",
        },
      });

      if (!playResp.ok) {
        return jsonResponse(
          {
            valid: false,
            acknowledged: false,
            entitlementState: playResp.status === 410 ? "EXPIRED" : "REVOKED",
            productId,
            expiryTimeMillis: 0,
            grantsNiraPass: false,
            grantsLifetimePro: false,
            verifiedAtMillis: Date.now(),
          },
          200
        );
      }

      const playJson = await playResp.json();
      const mapped = productType === "subs" ? mapPlaySubState(playJson) : mapPlayInappState(playJson);

      return jsonResponse({
        valid: mapped.valid,
        acknowledged: mapped.acknowledged,
        entitlementState: mapped.entitlementState,
        productId,
        expiryTimeMillis: mapped.expiryTimeMillis,
        grantsNiraPass: mapped.valid && PASS_SKUS.has(productId),
        grantsLifetimePro: mapped.valid && productId === "nira_lifetime_pro",
        verifiedAtMillis: Date.now(),
      });
    } catch (_err) {
      return jsonResponse({ error: "Verification upstream unavailable" }, 502);
    }
  },
};
// EOF_VERIFIED: billing_verifier_worker.example.js
