package com.nnox.virtualphone

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.random.Random

data class DeviceTemplate(
    val label: String,
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val board: String,
    val hardware: String,
    val socManufacturer: String,
    val socModel: String,
    val sdk: Int,
    val androidVersion: String,
    val buildId: String,
    val fingerprint: String
)

data class CarrierInfo(
    val name: String,
    val mccMnc: String
)

data class RegionPreset(
    val key: String,
    val title: String,
    val countryCode: String,
    val locale: String,
    val timezone: String,
    val carriers: List<CarrierInfo>
)

enum class IdBehavior(val label: String) {
    STATIC("Static"),
    RANDOM_PER_LAUNCH("Random Per Launch"),
    RANDOM_DAILY("Random Daily"),
    CUSTOM("Custom Value"),
    EMPTY("Empty / Restricted")
}

data class VirtualPhoneProfile(
    val profileId: String,
    val profileName: String,
    val template: DeviceTemplate,
    val regionTitle: String,
    val countryCode: String,
    val locale: String,
    val timezone: String,
    val carrierName: String,
    val mccMnc: String,
    val androidIdBehavior: IdBehavior,
    var androidId: String,
    val advertisingIdBehavior: IdBehavior,
    var advertisingId: String,
    var gsfId: String,
    var firebaseFid: String,
    var drmId: String,
    var hardwareSerial: String,
    var bootId: String,
    var fakeGoogleEmail: String,
    var wifiSsid: String,
    var wifiMac: String,
    val blockLocation: Boolean,
    val breakPlayServices: Boolean,
    val isolateAccounts: Boolean,
    val isolateAppStores: Boolean,
    val isolateKeystoreSoftware: Boolean,
    val installedPackages: MutableList<String> = mutableListOf()
) {
    fun getWorldClockText(): String {
        return try {
            val tz = TimeZone.getTimeZone(timezone)
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            sdf.timeZone = tz
            val utcSdf = SimpleDateFormat("HH:mm:ss", Locale.US)
            utcSdf.timeZone = TimeZone.getTimeZone("UTC")
            "${sdf.format(Date())} ($timezone) | UTC ${utcSdf.format(Date())}"
        } catch (e: Exception) {
            timezone
        }
    }

    fun refreshDynamicIdentifiersOnLaunch() {
        if (androidIdBehavior == IdBehavior.RANDOM_PER_LAUNCH) {
            androidId = PresetCatalog.randomHex(16)
        } else if (androidIdBehavior == IdBehavior.RANDOM_DAILY) {
            val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            androidId = UUID.nameUUIDFromBytes("$profileId-$day".toByteArray()).toString().replace("-", "").take(16)
        }
        if (advertisingIdBehavior == IdBehavior.RANDOM_PER_LAUNCH) {
            advertisingId = UUID.randomUUID().toString()
        }
        bootId = UUID.randomUUID().toString()
    }

    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("profileId", profileId)
        obj.put("profileName", profileName)
        obj.put("brand", template.brand)
        obj.put("manufacturer", template.manufacturer)
        obj.put("model", template.model)
        obj.put("device", template.device)
        obj.put("product", template.product)
        obj.put("board", template.board)
        obj.put("hardware", template.hardware)
        obj.put("socManufacturer", template.socManufacturer)
        obj.put("socModel", template.socModel)
        obj.put("sdk", template.sdk)
        obj.put("androidVersion", template.androidVersion)
        obj.put("buildId", template.buildId)
        obj.put("fingerprint", template.fingerprint)

        obj.put("regionTitle", regionTitle)
        obj.put("countryCode", countryCode)
        obj.put("locale", locale)
        obj.put("timezone", timezone)
        obj.put("carrierName", carrierName)
        obj.put("mccMnc", mccMnc)

        obj.put("androidIdBehavior", androidIdBehavior.name)
        obj.put("androidId", androidId)
        obj.put("advertisingIdBehavior", advertisingIdBehavior.name)
        obj.put("advertisingId", advertisingId)
        obj.put("gsfId", gsfId)
        obj.put("firebaseFid", firebaseFid)
        obj.put("drmId", drmId)
        obj.put("hardwareSerial", hardwareSerial)
        obj.put("bootId", bootId)
        obj.put("fakeGoogleEmail", fakeGoogleEmail)
        obj.put("wifiSsid", wifiSsid)
        obj.put("wifiMac", wifiMac)

        obj.put("blockLocation", blockLocation)
        obj.put("breakPlayServices", breakPlayServices)
        obj.put("isolateAccounts", isolateAccounts)
        obj.put("isolateAppStores", isolateAppStores)
        obj.put("isolateKeystoreSoftware", isolateKeystoreSoftware)

        val pkgs = JSONArray()
        installedPackages.forEach { pkgs.put(it) }
        obj.put("installedPackages", pkgs)
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): VirtualPhoneProfile {
            val tpl = DeviceTemplate(
                label = "${obj.optString("brand")} ${obj.optString("model")}",
                brand = obj.optString("brand", "POCO"),
                manufacturer = obj.optString("manufacturer", "Xiaomi"),
                model = obj.optString("model", "2412DPC0AG"),
                device = obj.optString("device", "mivita"),
                product = obj.optString("product", "mivita_global"),
                board = obj.optString("board", "mivita"),
                hardware = obj.optString("hardware", "qcom"),
                socManufacturer = obj.optString("socManufacturer", "Qualcomm"),
                socModel = obj.optString("socModel", "SM8635"),
                sdk = obj.optInt("sdk", 35),
                androidVersion = obj.optString("androidVersion", "15"),
                buildId = obj.optString("buildId", "AQ3A.240912.001"),
                fingerprint = obj.optString("fingerprint", "")
            )
            val pkgs = mutableListOf<String>()
            val arr = obj.optJSONArray("installedPackages")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    pkgs.add(arr.getString(i))
                }
            }
            return VirtualPhoneProfile(
                profileId = obj.getString("profileId"),
                profileName = obj.optString("profileName", "Phone ${obj.getString("profileId")}"),
                template = tpl,
                regionTitle = obj.optString("regionTitle", "South Korea"),
                countryCode = obj.optString("countryCode", "KR"),
                locale = obj.optString("locale", "ko-KR"),
                timezone = obj.optString("timezone", "Asia/Seoul"),
                carrierName = obj.optString("carrierName", "SKTelecom"),
                mccMnc = obj.optString("mccMnc", "45005"),
                androidIdBehavior = runCatching {
                    IdBehavior.valueOf(obj.optString("androidIdBehavior", IdBehavior.STATIC.name))
                }.getOrDefault(IdBehavior.STATIC),
                androidId = obj.optString("androidId", PresetCatalog.randomHex(16)),
                advertisingIdBehavior = runCatching {
                    IdBehavior.valueOf(obj.optString("advertisingIdBehavior", IdBehavior.RANDOM_PER_LAUNCH.name))
                }.getOrDefault(IdBehavior.RANDOM_PER_LAUNCH),
                advertisingId = obj.optString("advertisingId", UUID.randomUUID().toString()),
                gsfId = obj.optString("gsfId", PresetCatalog.randomHex(16)),
                firebaseFid = obj.optString("firebaseFid", UUID.randomUUID().toString()),
                drmId = obj.optString("drmId", PresetCatalog.randomHex(32)),
                hardwareSerial = obj.optString("hardwareSerial", PresetCatalog.randomSerial()),
                bootId = obj.optString("bootId", UUID.randomUUID().toString()),
                fakeGoogleEmail = obj.optString("fakeGoogleEmail", "user@nnox.local"),
                wifiSsid = obj.optString("wifiSsid", "Nnox_5G"),
                wifiMac = obj.optString("wifiMac", PresetCatalog.randomMac()),
                blockLocation = obj.optBoolean("blockLocation", true),
                breakPlayServices = obj.optBoolean("breakPlayServices", true),
                isolateAccounts = obj.optBoolean("isolateAccounts", true),
                isolateAppStores = obj.optBoolean("isolateAppStores", true),
                isolateKeystoreSoftware = obj.optBoolean("isolateKeystoreSoftware", true),
                installedPackages = pkgs
            )
        }
    }
}

object PresetCatalog {
    val deviceTemplates = listOf(
        DeviceTemplate(
            label = "POCO X7 Pro (Android 15)",
            brand = "POCO",
            manufacturer = "Xiaomi",
            model = "2412DPC0AG",
            device = "rodin",
            product = "rodin_global",
            board = "rodin",
            hardware = "mt6899",
            socManufacturer = "MediaTek",
            socModel = "Dimensity 8400-Ultra",
            sdk = 35,
            androidVersion = "15",
            buildId = "AP3A.240905.015.A2",
            fingerprint = "POCO/rodin_global/rodin:15/AP3A.240905.015.A2/OS2.0.4.0.VOJMIXM:user/release-keys"
        ),
        DeviceTemplate(
            label = "Google Pixel 6 (Android 14)",
            brand = "google",
            manufacturer = "Google",
            model = "Pixel 6",
            device = "oriole",
            product = "oriole",
            board = "oriole",
            hardware = "oriole",
            socManufacturer = "Google",
            socModel = "Tensor GS101",
            sdk = 34,
            androidVersion = "14",
            buildId = "AP2A.240905.003",
            fingerprint = "google/oriole/oriole:14/AP2A.240905.003/12231197:user/release-keys"
        ),
        DeviceTemplate(
            label = "Google Pixel 8 Pro (Android 15)",
            brand = "google",
            manufacturer = "Google",
            model = "Pixel 8 Pro",
            device = "husky",
            product = "husky",
            board = "husky",
            hardware = "husky",
            socManufacturer = "Google",
            socModel = "Tensor G3",
            sdk = 35,
            androidVersion = "15",
            buildId = "AP4A.241205.013",
            fingerprint = "google/husky/husky:15/AP4A.241205.013/12621605:user/release-keys"
        ),
        DeviceTemplate(
            label = "Samsung Galaxy S24 Ultra (Android 14)",
            brand = "samsung",
            manufacturer = "samsung",
            model = "SM-S928N",
            device = "e3q",
            product = "e3qksx",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            sdk = 34,
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            fingerprint = "samsung/e3qksx/e3q:14/UP1A.231005.007/S928NKSU3AXH7:user/release-keys"
        ),
        DeviceTemplate(
            label = "Samsung Galaxy A55 5G (Android 14)",
            brand = "samsung",
            manufacturer = "samsung",
            model = "SM-A556E",
            device = "a55x",
            product = "a55xnsxx",
            board = "s5e8845",
            hardware = "s5e8845",
            socManufacturer = "Samsung",
            socModel = "Exynos 1480",
            sdk = 34,
            androidVersion = "14",
            buildId = "UP1A.231005.007",
            fingerprint = "samsung/a55xnsxx/a55x:14/UP1A.231005.007/A556EXXU4AXH1:user/release-keys"
        ),
        DeviceTemplate(
            label = "OnePlus 12 (Android 15)",
            brand = "OnePlus",
            manufacturer = "OnePlus",
            model = "CPH2581",
            device = "OP5929L1",
            product = "CPH2581EEA",
            board = "pineapple",
            hardware = "qcom",
            socManufacturer = "Qualcomm",
            socModel = "SM8650",
            sdk = 35,
            androidVersion = "15",
            buildId = "AP3A.240617.008",
            fingerprint = "OnePlus/CPH2581EEA/OP5929L1:15/AP3A.240617.008/U.1b4f3a2-1-2:user/release-keys"
        )
    )

    val regionPresets = listOf(
        RegionPreset(
            key = "KR",
            title = "South Korea - Seoul (KR)",
            countryCode = "KR",
            locale = "ko-KR",
            timezone = "Asia/Seoul",
            carriers = listOf(
                CarrierInfo("SKTelecom", "45005"),
                CarrierInfo("KT", "45008"),
                CarrierInfo("LG U+", "45006")
            )
        ),
        RegionPreset(
            key = "US_NY",
            title = "United States - New York",
            countryCode = "US",
            locale = "en-US",
            timezone = "America/New_York",
            carriers = listOf(
                CarrierInfo("T-Mobile", "310260"),
                CarrierInfo("Verizon", "310012")
            )
        ),
        RegionPreset(
            key = "UK_LON",
            title = "United Kingdom - London",
            countryCode = "GB",
            locale = "en-GB",
            timezone = "Europe/London",
            carriers = listOf(
                CarrierInfo("Vodafone UK", "23415"),
                CarrierInfo("EE", "23430")
            )
        ),
        RegionPreset(
            key = "DE_BER",
            title = "Germany - Berlin",
            countryCode = "DE",
            locale = "de-DE",
            timezone = "Europe/Berlin",
            carriers = listOf(
                CarrierInfo("Telekom.de", "26201"),
                CarrierInfo("Vodafone.de", "26202")
            )
        ),
        RegionPreset(
            key = "JP_TYO",
            title = "Japan - Tokyo",
            countryCode = "JP",
            locale = "ja-JP",
            timezone = "Asia/Tokyo",
            carriers = listOf(
                CarrierInfo("NTT DOCOMO", "44010"),
                CarrierInfo("SoftBank", "44020")
            )
        )
    )

    fun randomHex(len: Int): String {
        val chars = "0123456789abcdef"
        return (1..len).map { chars.random() }.joinToString("")
    }

    fun randomSerial(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return (1..10).map { chars.random() }.joinToString("")
    }

    fun randomMac(): String {
        return (1..6).joinToString(":") {
            String.format("%02x", Random.nextInt(0, 256))
        }
    }

    fun randomFakeEmail(profileId: String): String {
        val prefixes = listOf("alex", "minho", "jihoon", "seojun", "chris", "daniel", "kevin", "yuna")
        val p = prefixes.random()
        val num = Random.nextInt(1000, 99999)
        return "${p}.${num}.${profileId}@gmail.com"
    }

    fun randomWifiSsid(countryCode: String): String {
        return when (countryCode.uppercase()) {
            "KR" -> listOf("KT_GiGA_5G_${Random.nextInt(10,99)}", "SK_WiFiGIGA_${Random.nextInt(10,99)}", "U+Net_${Random.nextInt(100,999)}").random()
            else -> listOf("HomeFiber_5G_${Random.nextInt(10,99)}", "NetGear_${Random.nextInt(100,999)}", "Office_WLAN_${Random.nextInt(10,99)}").random()
        }
    }
}
