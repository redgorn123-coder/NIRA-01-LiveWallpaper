/**
 * NIRA 01 Live Wallpaper — Commercial Weather Proxy Cloudflare Worker Reference Template
 * ======================================================================================
 * - Zero hardcoded secrets: bind your provider key via `wrangler secret put WEATHER_API_KEY`
 *   (or `OPENWEATHER_API_KEY`) and optional `WEATHER_PROVIDER` = "weatherapi" | "openweather".
 * - Edge caches each quantized city coordinate for 45–60 minutes (default 3000s = 50 min)
 *   to keep requests cleanly within commercial Free/Starter quotas.
 * - Returns the exact unified JSON schema consumed by `CommercialWeatherProxyClient.kt`.
 *
 * Example request from Android app (Zero-GPS static city coordinates only):
 *   GET https://your-worker.workers.dev/weather?city=TH-10&lat=13.7563&lon=100.5018
 *
 * Unified JSON Response Contract:
 *   {
 *     "condition": "CLEAR" | "CLOUDY" | "RAIN" | "STORM" | "HAZE_PM25",
 *     "tempC": 31.5,
 *     "pm25Ugm3": 16.0,
 *     "aqiLevel": 0,
 *     "isDaytime": true,
 *     "provider": "weatherapi" | "openweather",
 *     "attribution": "Powered by WeatherAPI.com",
 *     "attributionUrl": "https://www.weatherapi.com/",
 *     "cacheTtlSec": 3000
 *   }
 */

const DEFAULT_CACHE_TTL_SEC = 3000; // 50 minutes (45-60 min lazy edge cache window)

function computeAqiLevel(pm25) {
  if (pm25 <= 25.0) return 0;
  if (pm25 <= 37.5) return 1;
  if (pm25 <= 50.0) return 2;
  if (pm25 <= 75.0) return 3;
  return 4;
}

function mapWeatherApiCondition(code, pm25) {
  const stormCodes = new Set([1087, 1273, 1276, 1279, 1282]);
  const hazeCodes = new Set([1030, 1135, 1147]);
  const cloudyCodes = new Set([1003, 1006, 1009]);
  if (stormCodes.has(code)) return "STORM";
  if ((code >= 1150 && code <= 1264) || code === 1063) return "RAIN";
  if (pm25 >= 37.6 || hazeCodes.has(code)) return "HAZE_PM25";
  if (cloudyCodes.has(code)) return "CLOUDY";
  return "CLEAR";
}

function mapOpenWeatherCondition(id, pm25) {
  if (id >= 200 && id <= 299) return "STORM";
  if (id >= 300 && id <= 599) return "RAIN";
  if (pm25 >= 37.6 || (id >= 700 && id <= 799)) return "HAZE_PM25";
  if (id >= 801 && id <= 804) return "CLOUDY";
  return "CLEAR";
}

async function fetchWeatherApi(lat, lon, apiKey) {
  const upstreamUrl =
    `https://api.weatherapi.com/v1/current.json?key=${encodeURIComponent(apiKey)}` +
    `&q=${encodeURIComponent(`${lat},${lon}`)}&aqi=yes`;
  const resp = await fetch(upstreamUrl, { cf: { cacheTtl: DEFAULT_CACHE_TTL_SEC } });
  if (!resp.ok) {
    throw new Error(`WeatherAPI HTTP ${resp.status}`);
  }
  const data = await resp.json();
  const cur = data.current || {};
  const tempC = Number(cur.temp_c ?? 30.0);
  const pm25 = Number(cur.air_quality?.pm2_5 ?? 18.0);
  const code = Number(cur.condition?.code ?? 1000);
  return {
    condition: mapWeatherApiCondition(code, pm25),
    tempC: Math.max(-30, Math.min(55, tempC)),
    pm25Ugm3: Math.max(0, Math.min(500, pm25)),
    aqiLevel: computeAqiLevel(pm25),
    isDaytime: Number(cur.is_day ?? 1) === 1,
    provider: "weatherapi",
    attribution: "Powered by WeatherAPI.com",
    attributionUrl: "https://www.weatherapi.com/",
    cacheTtlSec: DEFAULT_CACHE_TTL_SEC,
  };
}

async function fetchOpenWeather(lat, lon, apiKey) {
  const wxUrl =
    `https://api.openweathermap.org/data/2.5/weather?lat=${encodeURIComponent(lat)}` +
    `&lon=${encodeURIComponent(lon)}&units=metric&appid=${encodeURIComponent(apiKey)}`;
  const resp = await fetch(wxUrl, { cf: { cacheTtl: DEFAULT_CACHE_TTL_SEC } });
  if (!resp.ok) {
    throw new Error(`OpenWeather HTTP ${resp.status}`);
  }
  const data = await resp.json();
  const tempC = Number(data.main?.temp ?? 30.0);
  const owId = Number(data.weather?.[0]?.id ?? 800);
  const dt = Number(data.dt ?? 0);
  const sunrise = Number(data.sys?.sunrise ?? 0);
  const sunset = Number(data.sys?.sunset ?? 0);
  const isDaytime = dt > 0 && sunrise > 0 && sunset > sunrise ? dt >= sunrise && dt <= sunset : true;
  const pm25 = 18.0;
  return {
    condition: mapOpenWeatherCondition(owId, pm25),
    tempC: Math.max(-30, Math.min(55, tempC)),
    pm25Ugm3: pm25,
    aqiLevel: computeAqiLevel(pm25),
    isDaytime,
    provider: "openweather",
    attribution: "Weather data by OpenWeather",
    attributionUrl: "https://openweathermap.org/",
    cacheTtlSec: DEFAULT_CACHE_TTL_SEC,
  };
}

export default {
  async fetch(request, env, ctx) {
    if (request.method !== "GET") {
      return new Response(JSON.stringify({ error: "Method Not Allowed" }), {
        status: 405,
        headers: { "Content-Type": "application/json; charset=utf-8" },
      });
    }

    const url = new URL(request.url);
    const lat = Number(url.searchParams.get("lat"));
    const lon = Number(url.searchParams.get("lon"));
    if (!Number.isFinite(lat) || !Number.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
      return new Response(JSON.stringify({ error: "Invalid lat/lon bounds" }), {
        status: 400,
        headers: { "Content-Type": "application/json; charset=utf-8" },
      });
    }

    // Quantize cache key to 2 decimals (~1.1 km) to maximize edge cache hit ratio (Zero-PII)
    const qLat = lat.toFixed(2);
    const qLon = lon.toFixed(2);
    const cacheKey = new Request(`https://cache.nira.internal/weather?lat=${qLat}&lon=${qLon}`, { method: "GET" });
    const cache = caches.default;
    const cachedResp = await cache.match(cacheKey);
    if (cachedResp) {
      return cachedResp;
    }

    const provider = String(env.WEATHER_PROVIDER || "weatherapi").toLowerCase();
    try {
      let payload;
      if (provider === "openweather") {
        if (!env.OPENWEATHER_API_KEY) {
          return new Response(JSON.stringify({ error: "OPENWEATHER_API_KEY not bound" }), { status: 503 });
        }
        payload = await fetchOpenWeather(qLat, qLon, env.OPENWEATHER_API_KEY);
      } else {
        if (!env.WEATHER_API_KEY) {
          return new Response(JSON.stringify({ error: "WEATHER_API_KEY not bound" }), { status: 503 });
        }
        payload = await fetchWeatherApi(qLat, qLon, env.WEATHER_API_KEY);
      }

      const response = new Response(JSON.stringify(payload), {
        status: 200,
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": `public, max-age=${DEFAULT_CACHE_TTL_SEC}`,
        },
      });
      ctx.waitUntil(cache.put(cacheKey, response.clone()));
      return response;
    } catch (_err) {
      return new Response(JSON.stringify({ error: "Upstream weather provider unavailable" }), {
        status: 502,
        headers: { "Content-Type": "application/json; charset=utf-8" },
      });
    }
  },
};
// EOF_VERIFIED: weather_proxy_worker.example.js
