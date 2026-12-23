package com.nira.livewallpaper

import org.json.JSONObject

/**
 * V3.4.0 (VC 18) Weather Reactive Core Data Models & Zero-GPS 77 Thai Provinces + 5 International Cities Directory.
 * - Zero Location / Zero GPS permissions required (100% Privacy-First).
 * - Prepared with provincial center lat/lon for V3.4.1 Live Weather API (TMD Open Data / Air4Thai) integration.
 */
enum class WeatherCondition(
    val shaderType: Float,
    val labelTh: String,
    val shortCode: String
) {
    CLEAR(1.0f, "แดดจ้า / ท้องฟ้าโปร่ง", "SUN"),
    CLOUDY(0.0f, "เมฆมาก / ปกติ", "CLOUDY"),
    RAIN(2.0f, "ฝนตก", "RAIN"),
    STORM(3.0f, "พายุฝนฟ้าคะนอง", "STORM"),
    HAZE_PM25(4.0f, "ฝุ่น PM2.5 สูง", "PM25");

    companion object {
        fun fromNameSafe(raw: String?): WeatherCondition {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return values().firstOrNull { item: WeatherCondition -> item.name == clean } ?: CLEAR
        }
    }
}

enum class WeatherSourceMode {
    SIMULATION,
    OFFLINE_CACHE,
    LIVE_API;

    companion object {
        fun fromNameSafe(raw: String?): WeatherSourceMode {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return values().firstOrNull { item: WeatherSourceMode -> item.name == clean } ?: SIMULATION
        }
    }
}

enum class WeatherFxIntensity(
    val scale: Float,
    val labelTh: String
) {
    OFF(0.0f, "ปิด"),
    SUBTLE(0.55f, "เบา"),
    VIVID(1.0f, "ชัด");

    companion object {
        fun fromNameSafe(raw: String?): WeatherFxIntensity {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return values().firstOrNull { item: WeatherFxIntensity -> item.name == clean } ?: SUBTLE
        }
    }
}

data class ProvinceLocation(
    val code: String,
    val nameTh: String,
    val nameEn: String,
    val lat: Double,
    val lon: Double,
    val isInternational: Boolean = false
) {
    fun displayLabel(): String = "$nameTh ($nameEn)"
}

data class WeatherSnapshot(
    val condition: WeatherCondition = WeatherCondition.CLEAR,
    val tempC: Float = 30.0f,
    val pm25Ugm3: Float = 18.0f,
    val aqiLevel: Int = 0,
    val isDaytime: Boolean = true,
    val sourceMode: WeatherSourceMode = WeatherSourceMode.OFFLINE_CACHE,
    val fxIntensity: WeatherFxIntensity = WeatherFxIntensity.OFF,
    val stormFlashEnabled: Boolean = true,
    val provinceCode: String = ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE,
    val updatedAtEpochMs: Long = 0L
) {
    fun resolveShaderWeatherType(fxMasterEnabled: Boolean): Float {
        if (!fxMasterEnabled || fxIntensity == WeatherFxIntensity.OFF) return 0.0f
        return when (condition) {
            WeatherCondition.CLEAR -> if (isDaytime) 1.0f else 0.0f
            WeatherCondition.CLOUDY -> 0.0f
            WeatherCondition.RAIN -> 2.0f
            WeatherCondition.STORM -> 3.0f
            WeatherCondition.HAZE_PM25 -> 4.0f
        }
    }

    fun pm25Normalized(): Float {
        // Maps 0..150 ug/m3 cleanly to 0.0..1.0 (37.6 ug/m3 ~ 0.25 amber, >75 ug/m3 ~ 0.50+ orange-red)
        return (pm25Ugm3 / 150.0f).coerceIn(0.0f, 1.0f)
    }

    fun resolveWeatherAccentArgb(): Int {
        return when (condition) {
            WeatherCondition.CLEAR -> 0xFFFFC145.toInt()
            WeatherCondition.CLOUDY -> 0xFF38BDF8.toInt()
            WeatherCondition.RAIN -> 0xFF00D4FF.toInt()
            WeatherCondition.STORM -> 0xFF60A5FA.toInt()
            WeatherCondition.HAZE_PM25 -> if (pm25Ugm3 > 75.0f) 0xFFFF4D3D.toInt() else 0xFFFFA726.toInt()
        }
    }

    fun shortDiagTag(fxMasterEnabled: Boolean): String {
        if (!fxMasterEnabled || fxIntensity == WeatherFxIntensity.OFF) {
            return "OFF(${provinceCode})"
        }
        return "${condition.shortCode}/${fxIntensity.name}(${tempC.toInt()}C,PM${pm25Ugm3.toInt()})"
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("condition", condition.name)
            put("tempC", tempC.toDouble())
            put("pm25Ugm3", pm25Ugm3.toDouble())
            put("aqiLevel", aqiLevel.coerceIn(0, 4))
            put("isDaytime", isDaytime)
            put("sourceMode", sourceMode.name)
            put("fxIntensity", fxIntensity.name)
            put("stormFlashEnabled", stormFlashEnabled)
            put("provinceCode", provinceCode)
            put("updatedAtEpochMs", updatedAtEpochMs)
        }
    }

    companion object {
        fun defaultCalm(provinceCode: String = ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE): WeatherSnapshot {
            return WeatherSnapshot(
                condition = WeatherCondition.CLEAR,
                tempC = 30.0f,
                pm25Ugm3 = 18.0f,
                aqiLevel = 0,
                isDaytime = true,
                sourceMode = WeatherSourceMode.OFFLINE_CACHE,
                fxIntensity = WeatherFxIntensity.OFF,
                stormFlashEnabled = true,
                provinceCode = provinceCode,
                updatedAtEpochMs = 0L
            )
        }

        fun fromJsonSafe(obj: JSONObject?): WeatherSnapshot {
            if (obj == null) return defaultCalm()
            return try {
                WeatherSnapshot(
                    condition = WeatherCondition.fromNameSafe(obj.optString("condition", "CLEAR")),
                    tempC = obj.optDouble("tempC", 30.0).toFloat().coerceIn(-30.0f, 55.0f),
                    pm25Ugm3 = obj.optDouble("pm25Ugm3", 18.0).toFloat().coerceIn(0.0f, 500.0f),
                    aqiLevel = obj.optInt("aqiLevel", 0).coerceIn(0, 4),
                    isDaytime = obj.optBoolean("isDaytime", true),
                    sourceMode = WeatherSourceMode.fromNameSafe(obj.optString("sourceMode", "OFFLINE_CACHE")),
                    fxIntensity = WeatherFxIntensity.fromNameSafe(obj.optString("fxIntensity", "OFF")),
                    stormFlashEnabled = obj.optBoolean("stormFlashEnabled", true),
                    provinceCode = obj.optString("provinceCode", ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE)
                        .trim().ifEmpty { ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE },
                    updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L)
                )
            } catch (_: Throwable) {
                defaultCalm()
            }
        }
    }
}

/**
 * Complete Zero-GPS Directory: All 77 Thai Provinces + 5 International Cities (82 locations total).
 */
object ThailandProvinceDirectory {
    const val DEFAULT_PROVINCE_CODE = "TH-10"

    val THAI_PROVINCES_77: List<ProvinceLocation> = listOf(
        ProvinceLocation("TH-10", "กรุงเทพมหานคร", "Bangkok", 13.7563, 100.5018),
        ProvinceLocation("TH-11", "สมุทรปราการ", "Samut Prakan", 13.5991, 100.5998),
        ProvinceLocation("TH-12", "นนทบุรี", "Nonthaburi", 13.8621, 100.5144),
        ProvinceLocation("TH-13", "ปทุมธานี", "Pathum Thani", 14.0208, 100.5250),
        ProvinceLocation("TH-14", "พระนครศรีอยุธยา", "Phra Nakhon Si Ayutthaya", 14.3532, 100.5689),
        ProvinceLocation("TH-15", "อ่างทอง", "Ang Thong", 14.5896, 100.4551),
        ProvinceLocation("TH-16", "ลพบุรี", "Lopburi", 14.7995, 100.6534),
        ProvinceLocation("TH-17", "สิงห์บุรี", "Sing Buri", 14.8936, 100.3967),
        ProvinceLocation("TH-18", "ชัยนาท", "Chai Nat", 15.1852, 100.1251),
        ProvinceLocation("TH-19", "สระบุรี", "Saraburi", 14.5289, 100.9101),
        ProvinceLocation("TH-20", "ชลบุรี", "Chonburi", 13.3611, 100.9847),
        ProvinceLocation("TH-21", "ระยอง", "Rayong", 12.6814, 101.2816),
        ProvinceLocation("TH-22", "จันทบุรี", "Chanthaburi", 12.6114, 102.1039),
        ProvinceLocation("TH-23", "ตราด", "Trat", 12.2428, 102.5175),
        ProvinceLocation("TH-24", "ฉะเชิงเทรา", "Chachoengsao", 13.6904, 101.0780),
        ProvinceLocation("TH-25", "ปราจีนบุรี", "Prachinburi", 14.0509, 101.3727),
        ProvinceLocation("TH-26", "นครนายก", "Nakhon Nayok", 14.2069, 101.2131),
        ProvinceLocation("TH-27", "สระแก้ว", "Sa Kaeo", 13.8240, 102.0646),
        ProvinceLocation("TH-30", "นครราชสีมา", "Nakhon Ratchasima", 14.9799, 102.0978),
        ProvinceLocation("TH-31", "บุรีรัมย์", "Buri Ram", 14.9930, 103.1029),
        ProvinceLocation("TH-32", "สุรินทร์", "Surin", 14.8829, 103.4937),
        ProvinceLocation("TH-33", "ศรีสะเกษ", "Si Sa Ket", 15.1186, 104.3220),
        ProvinceLocation("TH-34", "อุบลราชธานี", "Ubon Ratchathani", 15.2448, 104.8473),
        ProvinceLocation("TH-35", "ยโสธร", "Yasothon", 15.7926, 104.1453),
        ProvinceLocation("TH-36", "ชัยภูมิ", "Chaiyaphum", 15.8068, 102.0315),
        ProvinceLocation("TH-37", "อำนาจเจริญ", "Amnat Charoen", 15.8657, 104.6258),
        ProvinceLocation("TH-38", "บึงกาฬ", "Bueng Kan", 18.3609, 103.6464),
        ProvinceLocation("TH-39", "หนองบัวลำภู", "Nong Bua Lam Phu", 17.2218, 102.4260),
        ProvinceLocation("TH-40", "ขอนแก่น", "Khon Kaen", 16.4322, 102.8236),
        ProvinceLocation("TH-41", "อุดรธานี", "Udon Thani", 17.4156, 102.7872),
        ProvinceLocation("TH-42", "เลย", "Loei", 17.4860, 101.7223),
        ProvinceLocation("TH-43", "หนองคาย", "Nong Khai", 17.8783, 102.7420),
        ProvinceLocation("TH-44", "มหาสารคาม", "Maha Sarakham", 16.1851, 103.3026),
        ProvinceLocation("TH-45", "ร้อยเอ็ด", "Roi Et", 16.0538, 103.6520),
        ProvinceLocation("TH-46", "กาฬสินธุ์", "Kalasin", 16.4314, 103.5059),
        ProvinceLocation("TH-47", "สกลนคร", "Sakon Nakhon", 17.1546, 104.1348),
        ProvinceLocation("TH-48", "นครพนม", "Nakhon Phanom", 17.3920, 104.7696),
        ProvinceLocation("TH-49", "มุกดาหาร", "Mukdahan", 16.5425, 104.7209),
        ProvinceLocation("TH-50", "เชียงใหม่", "Chiang Mai", 18.7883, 98.9853),
        ProvinceLocation("TH-51", "ลำพูน", "Lamphun", 18.5745, 99.0087),
        ProvinceLocation("TH-52", "ลำปาง", "Lampang", 18.2888, 99.4909),
        ProvinceLocation("TH-53", "อุตรดิตถ์", "Uttaradit", 17.6201, 100.0993),
        ProvinceLocation("TH-54", "แพร่", "Phrae", 18.1446, 100.1403),
        ProvinceLocation("TH-55", "น่าน", "Nan", 18.7756, 100.7730),
        ProvinceLocation("TH-56", "พะเยา", "Phayao", 19.1665, 99.9019),
        ProvinceLocation("TH-57", "เชียงราย", "Chiang Rai", 19.9105, 99.8406),
        ProvinceLocation("TH-58", "แม่ฮ่องสอน", "Mae Hong Son", 19.3020, 97.9654),
        ProvinceLocation("TH-60", "นครสวรรค์", "Nakhon Sawan", 15.7047, 100.1372),
        ProvinceLocation("TH-61", "อุทัยธานี", "Uthai Thani", 15.3835, 100.0246),
        ProvinceLocation("TH-62", "กำแพงเพชร", "Kamphaeng Phet", 16.4828, 99.5227),
        ProvinceLocation("TH-63", "ตาก", "Tak", 16.8840, 99.1258),
        ProvinceLocation("TH-64", "สุโขทัย", "Sukhothai", 17.0056, 99.8264),
        ProvinceLocation("TH-65", "พิษณุโลก", "Phitsanulok", 16.8211, 100.2659),
        ProvinceLocation("TH-66", "พิจิตร", "Phichit", 16.4429, 100.3488),
        ProvinceLocation("TH-67", "เพชรบูรณ์", "Phetchabun", 16.4190, 101.1591),
        ProvinceLocation("TH-70", "ราชบุรี", "Ratchaburi", 13.5283, 99.8134),
        ProvinceLocation("TH-71", "กาญจนบุรี", "Kanchanaburi", 14.0228, 99.5328),
        ProvinceLocation("TH-72", "สุพรรณบุรี", "Suphan Buri", 14.4745, 100.1177),
        ProvinceLocation("TH-73", "นครปฐม", "Nakhon Pathom", 13.8199, 100.0622),
        ProvinceLocation("TH-74", "สมุทรสาคร", "Samut Sakhon", 13.5475, 100.2744),
        ProvinceLocation("TH-75", "สมุทรสงคราม", "Samut Songkhram", 13.4098, 100.0023),
        ProvinceLocation("TH-76", "เพชรบุรี", "Phetchaburi", 13.1119, 99.9398),
        ProvinceLocation("TH-77", "ประจวบคีรีขันธ์", "Prachuap Khiri Khan", 11.8124, 99.7973),
        ProvinceLocation("TH-80", "นครศรีธรรมราช", "Nakhon Si Thammarat", 8.4304, 99.9631),
        ProvinceLocation("TH-81", "กระบี่", "Krabi", 8.0863, 98.9063),
        ProvinceLocation("TH-82", "พังงา", "Phang Nga", 8.4501, 98.5255),
        ProvinceLocation("TH-83", "ภูเก็ต", "Phuket", 7.8804, 98.3923),
        ProvinceLocation("TH-84", "สุราษฎร์ธานี", "Surat Thani", 9.1382, 99.3217),
        ProvinceLocation("TH-85", "ระนอง", "Ranong", 9.9529, 98.6085),
        ProvinceLocation("TH-86", "ชุมพร", "Chumphon", 10.4930, 99.1800),
        ProvinceLocation("TH-90", "สงขลา", "Songkhla", 7.1898, 100.5954),
        ProvinceLocation("TH-91", "สตูล", "Satun", 6.6238, 100.0674),
        ProvinceLocation("TH-92", "ตรัง", "Trang", 7.5563, 99.6114),
        ProvinceLocation("TH-93", "พัทลุง", "Phatthalung", 7.6167, 100.0740),
        ProvinceLocation("TH-94", "ปัตตานี", "Pattani", 6.8695, 101.2505),
        ProvinceLocation("TH-95", "ยะลา", "Yala", 6.5411, 101.2804),
        ProvinceLocation("TH-96", "นราธิวาส", "Narathiwat", 6.4255, 101.8253)
    )

    val INTERNATIONAL_CITIES_5: List<ProvinceLocation> = listOf(
        ProvinceLocation("INTL-TYO", "โตเกียว", "Tokyo", 35.6762, 139.6503, isInternational = true),
        ProvinceLocation("INTL-SEL", "โซล", "Seoul", 37.5665, 126.9780, isInternational = true),
        ProvinceLocation("INTL-SIN", "สิงคโปร์", "Singapore", 1.3521, 103.8198, isInternational = true),
        ProvinceLocation("INTL-LON", "ลอนดอน", "London", 51.5072, -0.1276, isInternational = true),
        ProvinceLocation("INTL-NYC", "นิวยอร์ก", "New York", 40.7128, -74.0060, isInternational = true)
    )

    val ALL_LOCATIONS: List<ProvinceLocation> = THAI_PROVINCES_77 + INTERNATIONAL_CITIES_5

    fun findByCode(code: String?): ProvinceLocation {
        val clean = code?.trim().orEmpty()
        return ALL_LOCATIONS.firstOrNull { loc: ProvinceLocation -> loc.code.equals(clean, ignoreCase = true) }
            ?: THAI_PROVINCES_77[0]
    }
}
// EOF_VERIFIED: WeatherModels.kt
