package com.nira.livewallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/**
 * Pure-JVM Verification Suite for Queue 3A (V3.5.6 / VC 27):
 * - Gate A: EN/TH `strings.xml` 1:1 key parity & printf placeholder parity + Local-Only Firestore exclusion
 * - Gate B: GlobalCityRegistry >= 200 unique cities, valid lat/lon bounds, all 82 legacy codes & EN/TH search
 * - Gate C: TemperatureUnitHelper °C <-> °F exact references, round-trip accuracy & compact widget formatting
 * - Gate D: CommercialWeatherProxyClient JSON parsing (Worker / WeatherAPI / OpenWeather), HTTPS & Open-Meteo guard, and offline fallback
 */
class GlobalLaunch3ATest {

    private fun resolveResourceXml(relativeFromApp: String): File {
        val candidates = listOf(
            File(relativeFromApp),
            File("app/$relativeFromApp"),
            File("../app/$relativeFromApp")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativeFromApp from cwd=${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File): Pair<Map<String, String>, List<String>> {
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val duplicates = ArrayList<String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val nameAttr = node.attributes?.getNamedItem("name")?.nodeValue?.trim().orEmpty()
            val textVal = node.textContent ?: ""
            if (nameAttr.isNotEmpty()) {
                if (map.containsKey(nameAttr)) {
                    duplicates.add(nameAttr)
                }
                map[nameAttr] = textVal
            }
        }
        return map to duplicates
    }

    private fun extractFormatSpecifiers(raw: String): List<String> {
        val cleaned = raw.replace("%%", "")
        val regex = Regex("%(\\d+\\$)?[+-]?\\d*(\\.\\d+)?[sdf]")
        return regex.findAll(cleaned).map { it.value }.sorted().toList()
    }

    @Test
    fun gateA_stringsXmlParity_exactKeysFormatSpecifiersAndLocalOnlyPrefs() {
        val enFile = resolveResourceXml("src/main/res/values/strings.xml")
        val thFile = resolveResourceXml("src/main/res/values-th/strings.xml")

        val (enStrings, enDups) = parseStringsXml(enFile)
        val (thStrings, thDups) = parseStringsXml(thFile)

        assertTrue("Duplicate keys in values/strings.xml: $enDups", enDups.isEmpty())
        assertTrue("Duplicate keys in values-th/strings.xml: $thDups", thDups.isEmpty())
        assertTrue("Expected >= 200 localized string keys, found ${enStrings.size}", enStrings.size >= 200)

        val missingInTh = enStrings.keys - thStrings.keys
        val extraInTh = thStrings.keys - enStrings.keys
        assertTrue("Keys missing in values-th/strings.xml: $missingInTh", missingInTh.isEmpty())
        assertTrue("Extra keys in values-th/strings.xml not in default: $extraInTh", extraInTh.isEmpty())

        for ((key, enVal) in enStrings) {
            val thVal = thStrings[key]
            assertNotNull("Missing TH value for key=$key", thVal)
            assertTrue("Blank EN value for key=$key", enVal.isNotBlank())
            assertTrue("Blank TH value for key=$key", thVal!!.isNotBlank())

            val enSpecs = extractFormatSpecifiers(enVal)
            val thSpecs = extractFormatSpecifiers(thVal)
            assertEquals("Format specifier mismatch for key=$key (EN=$enSpecs, TH=$thSpecs)", enSpecs, thSpecs)
        }

        // Verify Local-Only V3.5.6 preference keys are excluded from Cloud Firestore sync
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_APP_LANGUAGE))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_WEATHER_TEMP_UNIT))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_WEATHER_PROVIDER_ATTR))
        assertTrue(Modular10SlotsConfig.LOCAL_ONLY_EXCLUDED_KEYS.contains(WallpaperPrefs.KEY_WEATHER_PROXY_URL))
    }

    @Test
    fun gateB_globalCityRegistry_200PlusUniqueValidCoordsAndLegacyCompat() {
        val all = GlobalCityRegistry.ALL_CITIES
        assertTrue("Expected >= 200 global cities, found ${all.size}", all.size >= 200)

        val upperCodes = HashSet<String>(all.size)
        for (city in all) {
            val codeUpper = city.code.trim().uppercase(Locale.US)
            assertTrue("Blank city code", codeUpper.isNotEmpty())
            assertTrue("Duplicate city code detected: $codeUpper", upperCodes.add(codeUpper))
            assertTrue("Blank nameEn for $codeUpper", city.nameEn.isNotBlank())
            assertTrue("Blank nameTh for $codeUpper", city.nameTh.isNotBlank())
            assertTrue("Blank countryCode for $codeUpper", city.countryCode.isNotBlank())
            assertTrue("Blank countryNameEn for $codeUpper", city.countryNameEn.isNotBlank())
            assertTrue("Invalid latitude ${city.lat} for $codeUpper", city.lat in -90.0..90.0)
            assertTrue("Invalid longitude ${city.lon} for $codeUpper", city.lon in -180.0..180.0)
        }

        // Verify 100% backward compatibility with all 82 legacy ThailandProvinceDirectory entries
        assertEquals(82, ThailandProvinceDirectory.ALL_LOCATIONS.size)
        for (legacy in ThailandProvinceDirectory.ALL_LOCATIONS) {
            val resolved = GlobalCityRegistry.findByCodeOrNull(legacy.code)
            assertNotNull("Legacy location code missing from GlobalCityRegistry: ${legacy.code}", resolved)
            assertEquals(legacy.code.uppercase(Locale.US), resolved!!.code.uppercase(Locale.US))
        }

        // Verify all 6 geographic regions are populated
        val nonAllRegions = CityRegion.values().filter { it != CityRegion.ALL }
        assertEquals(6, nonAllRegions.size)
        for (region in nonAllRegions) {
            val count = GlobalCityRegistry.countByRegion(region)
            assertTrue("Region $region must have at least 10 cities, found $count", count >= 10)
        }

        // Verify EN / TH / Country / Code search & safe fallback
        val tokyoEn = GlobalCityRegistry.filterCities("Tokyo")
        assertTrue("EN search for Tokyo failed", tokyoEn.any { it.code == "INTL-TYO" })
        val tokyoTh = GlobalCityRegistry.filterCities("โตเกียว")
        assertTrue("TH search for โตเกียว failed", tokyoTh.any { it.code == "INTL-TYO" })
        val nycSearch = GlobalCityRegistry.filterCities("New York", CityRegion.NORTH_AMERICA)
        assertTrue("Region-filtered search for New York failed", nycSearch.any { it.code == "INTL-NYC" })
        val chiangMaiTh = GlobalCityRegistry.filterCities("เชียงใหม่", CityRegion.THAILAND)
        assertTrue("TH search for เชียงใหม่ failed", chiangMaiTh.any { it.code == "TH-50" })

        val fallbackCity = GlobalCityRegistry.findByCode("NON-EXISTENT-999")
        assertEquals(GlobalCityRegistry.DEFAULT_CITY_CODE, fallbackCity.code)
    }

    @Test
    fun gateC_temperatureUnitConversion_exactReferencesAndRoundTrip() {
        assertEquals(32.0f, TemperatureUnitHelper.cToF(0.0f), 0.001f)
        assertEquals(212.0f, TemperatureUnitHelper.cToF(100.0f), 0.001f)
        assertEquals(-40.0f, TemperatureUnitHelper.cToF(-40.0f), 0.001f)
        assertEquals(86.0f, TemperatureUnitHelper.cToF(30.0f), 0.001f)
        assertEquals(77.0f, TemperatureUnitHelper.cToF(25.0f), 0.001f)
        assertEquals(98.6f, TemperatureUnitHelper.cToF(37.0f), 0.01f)

        assertEquals(0.0f, TemperatureUnitHelper.fToC(32.0f), 0.001f)
        assertEquals(100.0f, TemperatureUnitHelper.fToC(212.0f), 0.001f)
        assertEquals(-40.0f, TemperatureUnitHelper.fToC(-40.0f), 0.001f)
        assertEquals(30.0f, TemperatureUnitHelper.fToC(86.0f), 0.001f)

        // Round-trip precision across full clamped range (-30°C .. 55°C)
        for (c in -30..55) {
            val f = TemperatureUnitHelper.cToF(c.toFloat())
            val backC = TemperatureUnitHelper.fToC(f)
            assertTrue("Round-trip drift for $c C: got $backC", abs(backC - c.toFloat()) <= 0.01f)
        }

        // Formatting parity for UI & Smart Dock / Depth Clock compact strings
        assertEquals("30°C", TemperatureUnitHelper.formatTemp(30.0f, useFahrenheit = false))
        assertEquals("86°F", TemperatureUnitHelper.formatTemp(30.0f, useFahrenheit = true))
        assertEquals("30C", TemperatureUnitHelper.formatCompactTemp(30.0f, useFahrenheit = false))
        assertEquals("86F", TemperatureUnitHelper.formatCompactTemp(30.0f, useFahrenheit = true))
        assertEquals("32F", TemperatureUnitHelper.formatCompactTemp(0.0f, useFahrenheit = true))

        // Normalization safety
        assertEquals(TemperatureUnitHelper.UNIT_FAHRENHEIT, TemperatureUnitHelper.normalizeUnit("f"))
        assertEquals(TemperatureUnitHelper.UNIT_FAHRENHEIT, TemperatureUnitHelper.normalizeUnit("°F"))
        assertEquals(TemperatureUnitHelper.UNIT_FAHRENHEIT, TemperatureUnitHelper.normalizeUnit("fahrenheit"))
        assertEquals(TemperatureUnitHelper.UNIT_CELSIUS, TemperatureUnitHelper.normalizeUnit("C"))
        assertEquals(TemperatureUnitHelper.UNIT_CELSIUS, TemperatureUnitHelper.normalizeUnit(null))
        assertEquals(TemperatureUnitHelper.UNIT_CELSIUS, TemperatureUnitHelper.normalizeUnit("invalid"))
    }

    @Test
    fun gateD_commercialWeatherProxy_jsonParsingSecurityGuardAndOfflineFallback() {
        // 1. Unified NIRA Cloudflare Worker JSON contract
        val workerJson = """
            {
              "condition": "RAIN",
              "tempC": 27.4,
              "pm25Ugm3": 22.0,
              "aqiLevel": 0,
              "isDaytime": true,
              "provider": "weatherapi",
              "attribution": "Powered by WeatherAPI.com",
              "attributionUrl": "https://www.weatherapi.com/",
              "cacheTtlSec": 3000
            }
        """.trimIndent()
        val parsedWorker = CommercialWeatherProxyClient.parseProxyResponseJson(
            rawJson = workerJson,
            cityCode = "INTL-TYO",
            preferredIntensity = WeatherFxIntensity.VIVID,
            stormFlashEnabled = true,
            nowMs = 1_700_000_000_000L
        )
        assertNotNull(parsedWorker)
        assertEquals(WeatherCondition.RAIN, parsedWorker!!.snapshot.condition)
        assertEquals(27.4f, parsedWorker.snapshot.tempC, 0.01f)
        assertEquals(22.0f, parsedWorker.snapshot.pm25Ugm3, 0.01f)
        assertEquals("INTL-TYO", parsedWorker.snapshot.provinceCode)
        assertEquals(WeatherSourceMode.LIVE_API, parsedWorker.snapshot.sourceMode)
        assertEquals("Powered by WeatherAPI.com", parsedWorker.attributionLabel)
        assertEquals(3000, parsedWorker.cacheTtlSec)

        // 2. WeatherAPI.com upstream schema
        val weatherApiJson = """
            {
              "current": {
                "temp_c": 19.5,
                "is_day": 0,
                "condition": { "code": 1276 },
                "air_quality": { "pm2_5": 41.2 }
              }
            }
        """.trimIndent()
        val parsedWa = CommercialWeatherProxyClient.parseProxyResponseJson(weatherApiJson, "INTL-LON")
        assertNotNull(parsedWa)
        assertEquals(WeatherCondition.STORM, parsedWa!!.snapshot.condition)
        assertEquals(19.5f, parsedWa.snapshot.tempC, 0.01f)
        assertFalse(parsedWa.snapshot.isDaytime)
        assertEquals(CommercialWeatherProxyClient.DEFAULT_ATTR_WEATHERAPI, parsedWa.attributionLabel)

        // 3. OpenWeather schema (Kelvin auto-conversion + attribution)
        val openWeatherJson = """
            {
              "main": { "temp": 303.15 },
              "weather": [ { "id": 501 } ],
              "dt": 1700005000,
              "sys": { "sunrise": 1700000000, "sunset": 1700040000 }
            }
        """.trimIndent()
        val parsedOw = CommercialWeatherProxyClient.parseProxyResponseJson(openWeatherJson, "INTL-NYC")
        assertNotNull(parsedOw)
        assertEquals(WeatherCondition.RAIN, parsedOw!!.snapshot.condition)
        assertEquals(30.0f, parsedOw.snapshot.tempC, 0.05f)
        assertTrue(parsedOw.snapshot.isDaytime)
        assertEquals(CommercialWeatherProxyClient.DEFAULT_ATTR_OPENWEATHER, parsedOw.attributionLabel)

        // 4. Clamping & malformed input safety
        val clampedJson = """{"condition":"CLEAR","tempC":999.0,"pm25Ugm3":-12.0,"isDaytime":true}"""
        val parsedClamp = CommercialWeatherProxyClient.parseProxyResponseJson(clampedJson, "TH-10")
        assertNotNull(parsedClamp)
        assertEquals(55.0f, parsedClamp!!.snapshot.tempC, 0.001f)
        assertEquals(0.0f, parsedClamp.snapshot.pm25Ugm3, 0.001f)
        assertNull(CommercialWeatherProxyClient.parseProxyResponseJson("", "TH-10"))
        assertNull(CommercialWeatherProxyClient.parseProxyResponseJson("{bad json", "TH-10"))

        // 5. HTTPS-only & Commercial License Guard (rejects HTTP & Open-Meteo free tier)
        assertTrue(CommercialWeatherProxyClient.isValidCommercialProxyUrl("https://nira-weather.example.workers.dev/weather"))
        assertFalse(CommercialWeatherProxyClient.isValidCommercialProxyUrl(""))
        assertFalse(CommercialWeatherProxyClient.isValidCommercialProxyUrl("http://nira-weather.example.workers.dev/weather"))
        assertFalse(CommercialWeatherProxyClient.isValidCommercialProxyUrl("https://api.open-meteo.com/v1/forecast"))
        assertFalse(CommercialWeatherProxyClient.isValidCommercialProxyUrl("https://open-meteo.com/v1/forecast"))
        assertFalse(CommercialWeatherProxyClient.isValidCommercialProxyUrl("https://air-quality-api.open-meteo.com/v1/air-quality"))
        assertFalse(CommercialWeatherProxyClient.isValidCommercialProxyUrl("not-a-url"))

        // 6. Graceful UNCONFIGURED_PROXY offline fallback
        val tokyo = GlobalCityRegistry.findByCode("INTL-TYO")
        val cached = WeatherSnapshot.defaultCalm("INTL-TYO")
        val unconfigured = CommercialWeatherProxyClient.buildUnconfiguredOutcomePure(cached, tokyo)
        assertFalse(unconfigured.success)
        assertEquals(CommercialWeatherProxyClient.STATUS_UNCONFIGURED_PROXY, unconfigured.statusCode)
        assertEquals(WeatherSourceMode.OFFLINE_CACHE, unconfigured.snapshot.sourceMode)
        assertTrue(unconfigured.localizedMessage(preferThai = false).contains("Tokyo"))
        assertTrue(unconfigured.localizedMessage(preferThai = true).contains("โตเกียว"))
    }
}
// EOF_VERIFIED: GlobalLaunch3ATest.kt
