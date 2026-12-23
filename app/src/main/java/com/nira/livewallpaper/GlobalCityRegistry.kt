package com.nira.livewallpaper

import java.util.Locale

/**
 * Geographic Regions for Zero-GPS Global City Directory (V3.5.6 / VC 27).
 */
enum class CityRegion(
    val key: String,
    val labelEn: String,
    val labelTh: String
) {
    ALL("all", "All", "ทั้งหมด"),
    THAILAND("thailand", "Thailand", "ไทย"),
    ASIA_PACIFIC("asia_pacific", "Asia-Pacific", "เอเชีย-แปซิฟิก"),
    NORTH_AMERICA("north_america", "N. America", "อเมริกาเหนือ"),
    EUROPE("europe", "Europe", "ยุโรป"),
    MIDDLE_EAST_AFRICA("middle_east_africa", "MEA", "ตะวันออกกลาง/แอฟริกา"),
    LATIN_AMERICA("latin_america", "LatAm", "ลาตินอเมริกา");

    fun label(preferThai: Boolean): String = if (preferThai) labelTh else labelEn
}

data class GlobalCity(
    val code: String,
    val nameEn: String,
    val nameTh: String,
    val countryCode: String,
    val countryNameEn: String,
    val region: CityRegion,
    val lat: Double,
    val lon: Double
) {
    fun toProvinceLocation(): ProvinceLocation {
        return ProvinceLocation(
            code = code,
            nameTh = nameTh,
            nameEn = nameEn,
            lat = lat,
            lon = lon,
            isInternational = region != CityRegion.THAILAND
        )
    }

    fun displayLabel(preferThai: Boolean): String {
        return if (preferThai) {
            "$nameTh ($nameEn, $countryCode)"
        } else {
            "$nameEn, $countryCode"
        }
    }

    fun shortName(preferThai: Boolean): String {
        return if (preferThai) nameTh else nameEn
    }
}

/**
 * Pure-Additive Zero-GPS Global City Registry (V3.5.6 / VC 27 — 220+ Major Cities, 0 GPS Permissions).
 * - Preserves 100% of all 77 Thai provinces (`TH-10`..`TH-96`) and all 5 legacy `INTL-*` codes
 *   from locked `ThailandProvinceDirectory` for zero-regression upgrades.
 * - Expands coverage to 220+ major cities across 6 regions with O(1) code lookup and instant EN/TH search.
 */
object GlobalCityRegistry {
    const val DEFAULT_CITY_CODE = ThailandProvinceDirectory.DEFAULT_PROVINCE_CODE

    private val THAI_CITIES_77: List<GlobalCity> = ThailandProvinceDirectory.THAI_PROVINCES_77.map { loc: ProvinceLocation ->
        GlobalCity(
            code = loc.code,
            nameEn = loc.nameEn,
            nameTh = loc.nameTh,
            countryCode = "TH",
            countryNameEn = "Thailand",
            region = CityRegion.THAILAND,
            lat = loc.lat,
            lon = loc.lon
        )
    }

    private val ASIA_PACIFIC_CITIES: List<GlobalCity> = listOf(
        GlobalCity("INTL-TYO", "Tokyo", "โตเกียว", "JP", "Japan", CityRegion.ASIA_PACIFIC, 35.6762, 139.6503),
        GlobalCity("INTL-SEL", "Seoul", "โซล", "KR", "South Korea", CityRegion.ASIA_PACIFIC, 37.5665, 126.9780),
        GlobalCity("INTL-SIN", "Singapore", "สิงคโปร์", "SG", "Singapore", CityRegion.ASIA_PACIFIC, 1.3521, 103.8198),
        GlobalCity("JP-OSA", "Osaka", "โอซาก้า", "JP", "Japan", CityRegion.ASIA_PACIFIC, 34.6937, 135.5023),
        GlobalCity("JP-KYO", "Kyoto", "เกียวโต", "JP", "Japan", CityRegion.ASIA_PACIFIC, 35.0116, 135.7681),
        GlobalCity("JP-SPK", "Sapporo", "ซัปโปโร", "JP", "Japan", CityRegion.ASIA_PACIFIC, 43.0618, 141.3545),
        GlobalCity("JP-FUK", "Fukuoka", "ฟุกุโอกะ", "JP", "Japan", CityRegion.ASIA_PACIFIC, 33.5902, 130.4017),
        GlobalCity("JP-NGO", "Nagoya", "นาโกย่า", "JP", "Japan", CityRegion.ASIA_PACIFIC, 35.1815, 136.9066),
        GlobalCity("JP-YOK", "Yokohama", "โยโกฮาม่า", "JP", "Japan", CityRegion.ASIA_PACIFIC, 35.4437, 139.6380),
        GlobalCity("KR-PUS", "Busan", "ปูซาน", "KR", "South Korea", CityRegion.ASIA_PACIFIC, 35.1796, 129.0756),
        GlobalCity("KR-ICN", "Incheon", "อินชอน", "KR", "South Korea", CityRegion.ASIA_PACIFIC, 37.4563, 126.7052),
        GlobalCity("TW-TPE", "Taipei", "ไทเป", "TW", "Taiwan", CityRegion.ASIA_PACIFIC, 25.0330, 121.5654),
        GlobalCity("TW-KHH", "Kaohsiung", "เกาสง", "TW", "Taiwan", CityRegion.ASIA_PACIFIC, 22.6273, 120.3014),
        GlobalCity("HK-HKG", "Hong Kong", "ฮ่องกง", "HK", "Hong Kong", CityRegion.ASIA_PACIFIC, 22.3193, 114.1694),
        GlobalCity("MO-MFM", "Macau", "มาเก๊า", "MO", "Macau", CityRegion.ASIA_PACIFIC, 22.1987, 113.5439),
        GlobalCity("CN-SHA", "Shanghai", "เซี่ยงไฮ้", "CN", "China", CityRegion.ASIA_PACIFIC, 31.2304, 121.4737),
        GlobalCity("CN-BJS", "Beijing", "ปักกิ่ง", "CN", "China", CityRegion.ASIA_PACIFIC, 39.9042, 116.4074),
        GlobalCity("CN-SZX", "Shenzhen", "เซินเจิ้น", "CN", "China", CityRegion.ASIA_PACIFIC, 22.5431, 114.0579),
        GlobalCity("CN-CAN", "Guangzhou", "กว่างโจว", "CN", "China", CityRegion.ASIA_PACIFIC, 23.1291, 113.2644),
        GlobalCity("CN-CTU", "Chengdu", "เฉิงตู", "CN", "China", CityRegion.ASIA_PACIFIC, 30.5728, 104.0668),
        GlobalCity("CN-HGH", "Hangzhou", "หางโจว", "CN", "China", CityRegion.ASIA_PACIFIC, 30.2741, 120.1551),
        GlobalCity("MY-KUL", "Kuala Lumpur", "กัวลาลัมเปอร์", "MY", "Malaysia", CityRegion.ASIA_PACIFIC, 3.1390, 101.6869),
        GlobalCity("MY-PEN", "Penang", "ปีนัง", "MY", "Malaysia", CityRegion.ASIA_PACIFIC, 5.4164, 100.3327),
        GlobalCity("MY-JHB", "Johor Bahru", "ยะโฮร์บาห์รู", "MY", "Malaysia", CityRegion.ASIA_PACIFIC, 1.4927, 103.7414),
        GlobalCity("ID-JKT", "Jakarta", "จาการ์ตา", "ID", "Indonesia", CityRegion.ASIA_PACIFIC, -6.2088, 106.8456),
        GlobalCity("ID-DPS", "Bali (Denpasar)", "บาหลี (เดนปาซาร์)", "ID", "Indonesia", CityRegion.ASIA_PACIFIC, -8.6705, 115.2126),
        GlobalCity("ID-SUB", "Surabaya", "สุราบายา", "ID", "Indonesia", CityRegion.ASIA_PACIFIC, -7.2575, 112.7521),
        GlobalCity("PH-MNL", "Manila", "มะนิลา", "PH", "Philippines", CityRegion.ASIA_PACIFIC, 14.5995, 120.9842),
        GlobalCity("PH-CEB", "Cebu", "เซบู", "PH", "Philippines", CityRegion.ASIA_PACIFIC, 10.3157, 123.8854),
        GlobalCity("VN-SGN", "Ho Chi Minh City", "โฮจิมินห์ซิตี้", "VN", "Vietnam", CityRegion.ASIA_PACIFIC, 10.8231, 106.6297),
        GlobalCity("VN-HAN", "Hanoi", "ฮานอย", "VN", "Vietnam", CityRegion.ASIA_PACIFIC, 21.0278, 105.8342),
        GlobalCity("VN-DAD", "Da Nang", "ดานัง", "VN", "Vietnam", CityRegion.ASIA_PACIFIC, 16.0544, 108.2022),
        GlobalCity("KH-PNH", "Phnom Penh", "พนมเปญ", "KH", "Cambodia", CityRegion.ASIA_PACIFIC, 11.5564, 104.9282),
        GlobalCity("LA-VTE", "Vientiane", "เวียงจันทน์", "LA", "Laos", CityRegion.ASIA_PACIFIC, 17.9757, 102.6331),
        GlobalCity("MM-RGN", "Yangon", "ย่างกุ้ง", "MM", "Myanmar", CityRegion.ASIA_PACIFIC, 16.8409, 96.1735),
        GlobalCity("IN-BOM", "Mumbai", "มุมไบ", "IN", "India", CityRegion.ASIA_PACIFIC, 19.0760, 72.8777),
        GlobalCity("IN-DEL", "New Delhi", "นิวเดลี", "IN", "India", CityRegion.ASIA_PACIFIC, 28.6139, 77.2090),
        GlobalCity("IN-BLR", "Bengaluru", "เบงกาลูรู", "IN", "India", CityRegion.ASIA_PACIFIC, 12.9716, 77.5946),
        GlobalCity("IN-MAA", "Chennai", "เจนไน", "IN", "India", CityRegion.ASIA_PACIFIC, 13.0827, 80.2707),
        GlobalCity("IN-CCU", "Kolkata", "โกลกาตา", "IN", "India", CityRegion.ASIA_PACIFIC, 22.5726, 88.3639),
        GlobalCity("IN-HYD", "Hyderabad", "ไฮเดอราบาด", "IN", "India", CityRegion.ASIA_PACIFIC, 17.3850, 78.4867),
        GlobalCity("AU-SYD", "Sydney", "ซิดนีย์", "AU", "Australia", CityRegion.ASIA_PACIFIC, -33.8688, 151.2093),
        GlobalCity("AU-MEL", "Melbourne", "เมลเบิร์น", "AU", "Australia", CityRegion.ASIA_PACIFIC, -37.8136, 144.9631),
        GlobalCity("AU-BNE", "Brisbane", "บริสเบน", "AU", "Australia", CityRegion.ASIA_PACIFIC, -27.4698, 153.0251),
        GlobalCity("AU-PER", "Perth", "เพิร์ท", "AU", "Australia", CityRegion.ASIA_PACIFIC, -31.9505, 115.8605),
        GlobalCity("NZ-AKL", "Auckland", "ออกแลนด์", "NZ", "New Zealand", CityRegion.ASIA_PACIFIC, -36.8509, 174.7645),
        GlobalCity("NZ-WLG", "Wellington", "เวลลิงตัน", "NZ", "New Zealand", CityRegion.ASIA_PACIFIC, -41.2865, 174.7762)
    )

    private val NORTH_AMERICA_CITIES: List<GlobalCity> = listOf(
        GlobalCity("INTL-NYC", "New York", "นิวยอร์ก", "US", "United States", CityRegion.NORTH_AMERICA, 40.7128, -74.0060),
        GlobalCity("US-LAX", "Los Angeles", "ลอสแอนเจลิส", "US", "United States", CityRegion.NORTH_AMERICA, 34.0522, -118.2437),
        GlobalCity("US-CHI", "Chicago", "ชิคาโก", "US", "United States", CityRegion.NORTH_AMERICA, 41.8781, -87.6298),
        GlobalCity("US-HOU", "Houston", "ฮิวสตัน", "US", "United States", CityRegion.NORTH_AMERICA, 29.7604, -95.3698),
        GlobalCity("US-PHX", "Phoenix", "ฟีนิกซ์", "US", "United States", CityRegion.NORTH_AMERICA, 33.4484, -112.0740),
        GlobalCity("US-PHL", "Philadelphia", "ฟิลาเดลเฟีย", "US", "United States", CityRegion.NORTH_AMERICA, 39.9526, -75.1652),
        GlobalCity("US-SAT", "San Antonio", "ซานอันโตนิโอ", "US", "United States", CityRegion.NORTH_AMERICA, 29.4241, -98.4936),
        GlobalCity("US-SAN", "San Diego", "ซานดิเอโก", "US", "United States", CityRegion.NORTH_AMERICA, 32.7157, -117.1611),
        GlobalCity("US-DFW", "Dallas", "ดัลลาส", "US", "United States", CityRegion.NORTH_AMERICA, 32.7767, -96.7970),
        GlobalCity("US-SJC", "San Jose", "ซานโฮเซ", "US", "United States", CityRegion.NORTH_AMERICA, 37.3382, -121.8863),
        GlobalCity("US-AUS", "Austin", "ออสติน", "US", "United States", CityRegion.NORTH_AMERICA, 30.2672, -97.7431),
        GlobalCity("US-SEA", "Seattle", "ซีแอตเทิล", "US", "United States", CityRegion.NORTH_AMERICA, 47.6062, -122.3321),
        GlobalCity("US-SFO", "San Francisco", "ซานฟรานซิสโก", "US", "United States", CityRegion.NORTH_AMERICA, 37.7749, -122.4194),
        GlobalCity("US-DEN", "Denver", "เดนเวอร์", "US", "United States", CityRegion.NORTH_AMERICA, 39.7392, -104.9903),
        GlobalCity("US-BOS", "Boston", "บอสตัน", "US", "United States", CityRegion.NORTH_AMERICA, 42.3601, -71.0589),
        GlobalCity("US-MIA", "Miami", "ไมอามี", "US", "United States", CityRegion.NORTH_AMERICA, 25.7617, -80.1918),
        GlobalCity("US-ATL", "Atlanta", "แอตแลนตา", "US", "United States", CityRegion.NORTH_AMERICA, 33.7490, -84.3880),
        GlobalCity("US-LAS", "Las Vegas", "ลาสเวกัส", "US", "United States", CityRegion.NORTH_AMERICA, 36.1699, -115.1398),
        GlobalCity("US-WAS", "Washington D.C.", "วอชิงตัน ดี.ซี.", "US", "United States", CityRegion.NORTH_AMERICA, 38.9072, -77.0369),
        GlobalCity("US-MCO", "Orlando", "ออร์แลนโด", "US", "United States", CityRegion.NORTH_AMERICA, 28.5383, -81.3792),
        GlobalCity("US-HNL", "Honolulu", "โฮโนลูลู", "US", "United States", CityRegion.NORTH_AMERICA, 21.3069, -157.8583),
        GlobalCity("US-PDX", "Portland", "พอร์ตแลนด์", "US", "United States", CityRegion.NORTH_AMERICA, 45.5152, -122.6784),
        GlobalCity("US-MSP", "Minneapolis", "มินนิอาโปลิส", "US", "United States", CityRegion.NORTH_AMERICA, 44.9778, -93.2650),
        GlobalCity("US-DTW", "Detroit", "ดีทรอยต์", "US", "United States", CityRegion.NORTH_AMERICA, 42.3314, -83.0458),
        GlobalCity("CA-YYZ", "Toronto", "โตรอนโต", "CA", "Canada", CityRegion.NORTH_AMERICA, 43.6532, -79.3832),
        GlobalCity("CA-YVR", "Vancouver", "แวนคูเวอร์", "CA", "Canada", CityRegion.NORTH_AMERICA, 49.2827, -123.1207),
        GlobalCity("CA-YUL", "Montreal", "มอนทรีออล", "CA", "Canada", CityRegion.NORTH_AMERICA, 45.5017, -73.5673),
        GlobalCity("CA-YYC", "Calgary", "คาลการี", "CA", "Canada", CityRegion.NORTH_AMERICA, 51.0447, -114.0719),
        GlobalCity("CA-YOW", "Ottawa", "ออตตาวา", "CA", "Canada", CityRegion.NORTH_AMERICA, 45.4215, -75.6972),
        GlobalCity("CA-YEG", "Edmonton", "เอดมันตัน", "CA", "Canada", CityRegion.NORTH_AMERICA, 53.5461, -113.4938),
        GlobalCity("MX-MEX", "Mexico City", "เม็กซิโกซิตี้", "MX", "Mexico", CityRegion.NORTH_AMERICA, 19.4326, -99.1332),
        GlobalCity("MX-GDL", "Guadalajara", "กัวดาลาฮารา", "MX", "Mexico", CityRegion.NORTH_AMERICA, 20.6597, -103.3496),
        GlobalCity("MX-MTY", "Monterrey", "มอนเตร์เรย์", "MX", "Mexico", CityRegion.NORTH_AMERICA, 25.6866, -100.3161),
        GlobalCity("MX-CUN", "Cancun", "แคนคูน", "MX", "Mexico", CityRegion.NORTH_AMERICA, 21.1619, -86.8515)
    )

    private val EUROPE_CITIES: List<GlobalCity> = listOf(
        GlobalCity("INTL-LON", "London", "ลอนดอน", "GB", "United Kingdom", CityRegion.EUROPE, 51.5072, -0.1276),
        GlobalCity("GB-MAN", "Manchester", "แมนเชสเตอร์", "GB", "United Kingdom", CityRegion.EUROPE, 53.4808, -2.2426),
        GlobalCity("GB-EDI", "Edinburgh", "เอดินบะระ", "GB", "United Kingdom", CityRegion.EUROPE, 55.9533, -3.1883),
        GlobalCity("FR-PAR", "Paris", "ปารีส", "FR", "France", CityRegion.EUROPE, 48.8566, 2.3522),
        GlobalCity("FR-LYS", "Lyon", "ลียง", "FR", "France", CityRegion.EUROPE, 45.7640, 4.8357),
        GlobalCity("FR-MRS", "Marseille", "มาร์กเซย", "FR", "France", CityRegion.EUROPE, 43.2965, 5.3698),
        GlobalCity("DE-BER", "Berlin", "เบอร์ลิน", "DE", "Germany", CityRegion.EUROPE, 52.5200, 13.4050),
        GlobalCity("DE-MUC", "Munich", "มิวนิก", "DE", "Germany", CityRegion.EUROPE, 48.1351, 11.5820),
        GlobalCity("DE-FRA", "Frankfurt", "แฟรงก์เฟิร์ต", "DE", "Germany", CityRegion.EUROPE, 50.1109, 8.6821),
        GlobalCity("DE-HAM", "Hamburg", "ฮัมบูร์ก", "DE", "Germany", CityRegion.EUROPE, 53.5511, 9.9937),
        GlobalCity("ES-MAD", "Madrid", "มาดริด", "ES", "Spain", CityRegion.EUROPE, 40.4168, -3.7038),
        GlobalCity("ES-BCN", "Barcelona", "บาร์เซโลนา", "ES", "Spain", CityRegion.EUROPE, 41.3874, 2.1686),
        GlobalCity("ES-VLC", "Valencia", "บาเลนเซีย", "ES", "Spain", CityRegion.EUROPE, 39.4699, -0.3763),
        GlobalCity("IT-ROM", "Rome", "โรม", "IT", "Italy", CityRegion.EUROPE, 41.9028, 12.4964),
        GlobalCity("IT-MIL", "Milan", "มิลาน", "IT", "Italy", CityRegion.EUROPE, 45.4642, 9.1900),
        GlobalCity("IT-NAP", "Naples", "เนเปิลส์", "IT", "Italy", CityRegion.EUROPE, 40.8518, 14.2681),
        GlobalCity("IT-VCE", "Venice", "เวนิส", "IT", "Italy", CityRegion.EUROPE, 45.4408, 12.3155),
        GlobalCity("NL-AMS", "Amsterdam", "อัมสเตอร์ดัม", "NL", "Netherlands", CityRegion.EUROPE, 52.3676, 4.9041),
        GlobalCity("NL-RTM", "Rotterdam", "รอตเทอร์ดาม", "NL", "Netherlands", CityRegion.EUROPE, 51.9244, 4.4777),
        GlobalCity("BE-BRU", "Brussels", "บรัสเซลส์", "BE", "Belgium", CityRegion.EUROPE, 50.8503, 4.3517),
        GlobalCity("AT-VIE", "Vienna", "เวียนนา", "AT", "Austria", CityRegion.EUROPE, 48.2082, 16.3738),
        GlobalCity("CH-ZRH", "Zurich", "ซูริก", "CH", "Switzerland", CityRegion.EUROPE, 47.3769, 8.5417),
        GlobalCity("CH-GVA", "Geneva", "เจนีวา", "CH", "Switzerland", CityRegion.EUROPE, 46.2044, 6.1432),
        GlobalCity("CZ-PRG", "Prague", "ปราก", "CZ", "Czechia", CityRegion.EUROPE, 50.0755, 14.4378),
        GlobalCity("PL-WAW", "Warsaw", "วอร์ซอ", "PL", "Poland", CityRegion.EUROPE, 52.2297, 21.0122),
        GlobalCity("PL-KRK", "Krakow", "คราคูฟ", "PL", "Poland", CityRegion.EUROPE, 50.0647, 19.9450),
        GlobalCity("HU-BUD", "Budapest", "บูดาเปสต์", "HU", "Hungary", CityRegion.EUROPE, 47.4979, 19.0402),
        GlobalCity("GR-ATH", "Athens", "เอเธนส์", "GR", "Greece", CityRegion.EUROPE, 37.9838, 23.7275),
        GlobalCity("PT-LIS", "Lisbon", "ลิสบอน", "PT", "Portugal", CityRegion.EUROPE, 38.7223, -9.1393),
        GlobalCity("PT-OPO", "Porto", "ปอร์โต", "PT", "Portugal", CityRegion.EUROPE, 41.1579, -8.6291),
        GlobalCity("IE-DUB", "Dublin", "ดับลิน", "IE", "Ireland", CityRegion.EUROPE, 53.3498, -6.2603),
        GlobalCity("SE-STO", "Stockholm", "สตอกโฮล์ม", "SE", "Sweden", CityRegion.EUROPE, 59.3293, 18.0686),
        GlobalCity("NO-OSL", "Oslo", "ออสโล", "NO", "Norway", CityRegion.EUROPE, 59.9139, 10.7522),
        GlobalCity("DK-CPH", "Copenhagen", "โคเปนเฮเกน", "DK", "Denmark", CityRegion.EUROPE, 55.6761, 12.5683),
        GlobalCity("FI-HEL", "Helsinki", "เฮลซิงกิ", "FI", "Finland", CityRegion.EUROPE, 60.1699, 24.9384),
        GlobalCity("TR-IST", "Istanbul", "อิสตันบูล", "TR", "Turkey", CityRegion.EUROPE, 41.0082, 28.9784),
        GlobalCity("RO-BUH", "Bucharest", "บูคาเรสต์", "RO", "Romania", CityRegion.EUROPE, 44.4268, 26.1025)
    )

    private val MIDDLE_EAST_AFRICA_CITIES: List<GlobalCity> = listOf(
        GlobalCity("AE-DXB", "Dubai", "ดูไบ", "AE", "UAE", CityRegion.MIDDLE_EAST_AFRICA, 25.2048, 55.2708),
        GlobalCity("AE-AUH", "Abu Dhabi", "อาบูดาบี", "AE", "UAE", CityRegion.MIDDLE_EAST_AFRICA, 24.4539, 54.3773),
        GlobalCity("QA-DOH", "Doha", "โดฮา", "QA", "Qatar", CityRegion.MIDDLE_EAST_AFRICA, 25.2854, 51.5310),
        GlobalCity("SA-RUH", "Riyadh", "ริยาด", "SA", "Saudi Arabia", CityRegion.MIDDLE_EAST_AFRICA, 24.7136, 46.6753),
        GlobalCity("SA-JED", "Jeddah", "เจดดาห์", "SA", "Saudi Arabia", CityRegion.MIDDLE_EAST_AFRICA, 21.4858, 39.1925),
        GlobalCity("KW-KWI", "Kuwait City", "คูเวตซิตี้", "KW", "Kuwait", CityRegion.MIDDLE_EAST_AFRICA, 29.3759, 47.9774),
        GlobalCity("OM-MCT", "Muscat", "มัสกัต", "OM", "Oman", CityRegion.MIDDLE_EAST_AFRICA, 23.5880, 58.3829),
        GlobalCity("BH-BAH", "Manama", "มานามา", "BH", "Bahrain", CityRegion.MIDDLE_EAST_AFRICA, 26.2285, 50.5860),
        GlobalCity("JO-AMM", "Amman", "อัมมาน", "JO", "Jordan", CityRegion.MIDDLE_EAST_AFRICA, 31.9454, 35.9284),
        GlobalCity("IL-TLV", "Tel Aviv", "เทลอาวีฟ", "IL", "Israel", CityRegion.MIDDLE_EAST_AFRICA, 32.0853, 34.7818),
        GlobalCity("EG-CAI", "Cairo", "ไคโร", "EG", "Egypt", CityRegion.MIDDLE_EAST_AFRICA, 30.0444, 31.2357),
        GlobalCity("EG-ALY", "Alexandria", "อะเล็กซานเดรีย", "EG", "Egypt", CityRegion.MIDDLE_EAST_AFRICA, 31.2001, 29.9187),
        GlobalCity("MA-CAS", "Casablanca", "คาซาบลังกา", "MA", "Morocco", CityRegion.MIDDLE_EAST_AFRICA, 33.5731, -7.5898),
        GlobalCity("MA-RAK", "Marrakesh", "มาร์ราเกช", "MA", "Morocco", CityRegion.MIDDLE_EAST_AFRICA, 31.6295, -7.9811),
        GlobalCity("KE-NBO", "Nairobi", "ไนโรบี", "KE", "Kenya", CityRegion.MIDDLE_EAST_AFRICA, -1.2921, 36.8219),
        GlobalCity("NG-LOS", "Lagos", "ลากอส", "NG", "Nigeria", CityRegion.MIDDLE_EAST_AFRICA, 6.5244, 3.3792),
        GlobalCity("ZA-JNB", "Johannesburg", "โจฮันเนสเบิร์ก", "ZA", "South Africa", CityRegion.MIDDLE_EAST_AFRICA, -26.2041, 28.0473),
        GlobalCity("ZA-CPT", "Cape Town", "เคปทาวน์", "ZA", "South Africa", CityRegion.MIDDLE_EAST_AFRICA, -33.9249, 18.4241),
        GlobalCity("ET-ADD", "Addis Ababa", "แอดดิสอาบาบา", "ET", "Ethiopia", CityRegion.MIDDLE_EAST_AFRICA, 8.9806, 38.7578),
        GlobalCity("GH-ACC", "Accra", "อักกรา", "GH", "Ghana", CityRegion.MIDDLE_EAST_AFRICA, 5.6037, -0.1870)
    )

    private val LATIN_AMERICA_CITIES: List<GlobalCity> = listOf(
        GlobalCity("BR-SAO", "Sao Paulo", "เซาเปาโล", "BR", "Brazil", CityRegion.LATIN_AMERICA, -23.5505, -46.6333),
        GlobalCity("BR-RIO", "Rio de Janeiro", "รีโอเดจาเนโร", "BR", "Brazil", CityRegion.LATIN_AMERICA, -22.9068, -43.1729),
        GlobalCity("BR-BSB", "Brasilia", "บราซิเลีย", "BR", "Brazil", CityRegion.LATIN_AMERICA, -15.7975, -47.8919),
        GlobalCity("AR-BUE", "Buenos Aires", "บัวโนสไอเรส", "AR", "Argentina", CityRegion.LATIN_AMERICA, -34.6037, -58.3816),
        GlobalCity("CL-SCL", "Santiago", "ซานติอาโก", "CL", "Chile", CityRegion.LATIN_AMERICA, -33.4489, -70.6693),
        GlobalCity("CO-BOG", "Bogota", "โบโกตา", "CO", "Colombia", CityRegion.LATIN_AMERICA, 4.7110, -74.0721),
        GlobalCity("CO-MDE", "Medellin", "เมเดยิน", "CO", "Colombia", CityRegion.LATIN_AMERICA, 6.2476, -75.5658),
        GlobalCity("PE-LIM", "Lima", "ลิมา", "PE", "Peru", CityRegion.LATIN_AMERICA, -12.0464, -77.0428),
        GlobalCity("EC-UIO", "Quito", "กีโต", "EC", "Ecuador", CityRegion.LATIN_AMERICA, -0.1807, -78.4678),
        GlobalCity("UY-MVD", "Montevideo", "มอนเตวิเดโอ", "UY", "Uruguay", CityRegion.LATIN_AMERICA, -34.9011, -56.1645),
        GlobalCity("PY-ASU", "Asuncion", "อาซุนซิออน", "PY", "Paraguay", CityRegion.LATIN_AMERICA, -25.2637, -57.5759),
        GlobalCity("BO-LPB", "La Paz", "ลาปาซ", "BO", "Bolivia", CityRegion.LATIN_AMERICA, -16.4897, -68.1193),
        GlobalCity("VE-CCS", "Caracas", "การากัส", "VE", "Venezuela", CityRegion.LATIN_AMERICA, 10.4806, -66.9036),
        GlobalCity("PA-PTY", "Panama City", "ปานามาซิตี้", "PA", "Panama", CityRegion.LATIN_AMERICA, 8.9824, -79.5199),
        GlobalCity("CR-SJO", "San Jose (CR)", "ซานโฮเซ (คอสตาริกา)", "CR", "Costa Rica", CityRegion.LATIN_AMERICA, 9.9281, -84.0907),
        GlobalCity("DO-SDQ", "Santo Domingo", "ซานโตโดมิงโก", "DO", "Dominican Republic", CityRegion.LATIN_AMERICA, 18.4861, -69.9312),
        GlobalCity("PR-SJU", "San Juan", "ซานฮวน", "PR", "Puerto Rico", CityRegion.LATIN_AMERICA, 18.4655, -66.1057),
        GlobalCity("CU-HAV", "Havana", "ฮาวานา", "CU", "Cuba", CityRegion.LATIN_AMERICA, 23.1136, -82.3666)
    )

    val ALL_CITIES: List<GlobalCity> = THAI_CITIES_77 +
        ASIA_PACIFIC_CITIES +
        NORTH_AMERICA_CITIES +
        EUROPE_CITIES +
        MIDDLE_EAST_AFRICA_CITIES +
        LATIN_AMERICA_CITIES

    private val byCodeUpper: Map<String, GlobalCity> = ALL_CITIES.associateBy { city: GlobalCity ->
        city.code.uppercase(Locale.US)
    }

    fun findByCode(code: String?): GlobalCity {
        val clean = code?.trim()?.uppercase(Locale.US).orEmpty()
        return byCodeUpper[clean] ?: THAI_CITIES_77[0]
    }

    fun findByCodeOrNull(code: String?): GlobalCity? {
        val clean = code?.trim()?.uppercase(Locale.US).orEmpty()
        if (clean.isEmpty()) return null
        return byCodeUpper[clean]
    }

    fun filterCities(query: String, region: CityRegion = CityRegion.ALL): List<GlobalCity> {
        val q = query.trim().lowercase(Locale.US)
        return ALL_CITIES.filter { city: GlobalCity ->
            val regionOk = (region == CityRegion.ALL || city.region == region)
            if (!regionOk) {
                false
            } else if (q.isEmpty()) {
                true
            } else {
                city.nameEn.lowercase(Locale.US).contains(q) ||
                    city.nameTh.lowercase(Locale.US).contains(q) ||
                    city.countryNameEn.lowercase(Locale.US).contains(q) ||
                    city.countryCode.lowercase(Locale.US).contains(q) ||
                    city.code.lowercase(Locale.US).contains(q)
            }
        }
    }

    fun countByRegion(region: CityRegion): Int {
        return if (region == CityRegion.ALL) ALL_CITIES.size else ALL_CITIES.count { it.region == region }
    }
}
// EOF_VERIFIED: GlobalCityRegistry.kt
