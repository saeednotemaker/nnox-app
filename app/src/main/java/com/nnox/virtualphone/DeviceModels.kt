package com.nnox.virtualphone

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.random.Random

enum class AndroidIdBehavior(val label: String) {
    FIXED("Fixed"),
    RANDOM("Random Per Launch"),
    RESTRICTED("Restricted (blocked)")
}

data class DeviceTemplate(
    val id: String,
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val socModel: String,
    val androidVersion: String,
    val sdk: Int,
    val fingerprint: String,
    // Extra Build.* identifiers spoofable via reflection (no native hook needed).
    val buildId: String = "UP1A.231005.007",
    val buildDisplay: String = "",
    val buildType: String = "user",
    val buildTags: String = "release-keys",
    val buildBootloader: String = "unknown",
    val socManufacturer: String = ""
)

data class RegionCarrierPreset(
    val id: String,
    val title: String,
    val timezoneId: String,
    val localeTag: String,
    val carrierName: String,
    val mccMnc: String,
    val wifiSsid: String,
    // Display-only ISO country used for SIM/Network Country ISO fields. Not tied to real SIM/network.
    val isoCountry: String = "us"
)

data class VirtualPhoneProfile(
    val profileId: String,
    val profileName: String,
    val createdAtMillis: Long,
    val template: DeviceTemplate,
    val regionId: String,
    val regionTitle: String,
    val regionIsoCountry: String,
    val timezoneId: String,
    val localeTag: String,
    val carrierName: String,
    val mccMnc: String,
    val wifiSsid: String,
    var wifiMac: String,
    var androidId: String,
    var androidIdBehavior: AndroidIdBehavior,
    var advertisingId: String,
    var gsfId: String,
    var firebaseFid: String,
    var bootId: String,
    var fakeGoogleEmail: String,
    var blockLocation: Boolean,
    var breakPlayServices: Boolean,
    var isolateAccounts: Boolean,
    var isolateAppStores: Boolean,
    var isolateKeystoreSoftware: Boolean,
    val installedPackages: MutableList<String> = mutableListOf()
) {
    fun randomizeIdentifiers() {
        androidId = PresetCatalog.randomHex(16)
        advertisingId = UUID.randomUUID().toString()
        gsfId = PresetCatalog.randomHex(16)
        firebaseFid = UUID.randomUUID().toString()
        bootId = UUID.randomUUID().toString()
        wifiMac = PresetCatalog.randomMac()
        fakeGoogleEmail = PresetCatalog.randomFakeEmail(profileId)
    }

    fun getWorldClockText(): String {
        return runCatching {
            val tz = TimeZone.getTimeZone(timezoneId)
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss (z)", Locale.US).apply {
                timeZone = tz
            }
            val utcFmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val now = Date()
            "${fmt.format(now)} | UTC ${utcFmt.format(now)}"
        }.getOrDefault(timezoneId)
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("profileId", profileId)
            put("profileName", profileName)
            put("createdAtMillis", createdAtMillis)
            put("templateId", template.id)
            put("brand", template.brand)
            put("manufacturer", template.manufacturer)
            put("model", template.model)
            put("device", template.device)
            put("product", template.product)
            put("socModel", template.socModel)
            put("androidVersion", template.androidVersion)
            put("sdk", template.sdk)
            put("fingerprint", template.fingerprint)
            put("buildId", template.buildId)
            put("buildDisplay", template.buildDisplay)
            put("buildType", template.buildType)
            put("buildTags", template.buildTags)
            put("buildBootloader", template.buildBootloader)
            put("socManufacturer", template.socManufacturer)
            put("isoCountry", regionIsoCountry)
            put("regionId", regionId)
            put("regionTitle", regionTitle)
            put("timezoneId", timezoneId)
            put("localeTag", localeTag)
            put("carrierName", carrierName)
            put("mccMnc", mccMnc)
            put("wifiSsid", wifiSsid)
            put("wifiMac", wifiMac)
            put("androidId", androidId)
            put("androidIdBehavior", androidIdBehavior.name)
            put("advertisingId", advertisingId)
            put("gsfId", gsfId)
            put("firebaseFid", firebaseFid)
            put("bootId", bootId)
            put("fakeGoogleEmail", fakeGoogleEmail)
            put("blockLocation", blockLocation)
            put("breakPlayServices", breakPlayServices)
            put("isolateAccounts", isolateAccounts)
            put("isolateAppStores", isolateAppStores)
            put("isolateKeystoreSoftware", isolateKeystoreSoftware)
            put("installedPackages", JSONArray(installedPackages))
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): VirtualPhoneProfile {
            val tplId = obj.optString("templateId", "")
            val defaultTpl = DeviceTemplate(
                id = tplId.ifEmpty { "custom" },
                brand = obj.optString("brand", "samsung"),
                manufacturer = obj.optString("manufacturer", "samsung"),
                model = obj.optString("model", "SM-S928N"),
                device = obj.optString("device", "e3q"),
                product = obj.optString("product", "e3qks"),
                socModel = obj.optString("socModel", "Snapdragon 8 Gen 3"),
                androidVersion = obj.optString("androidVersion", "14"),
                sdk = obj.optInt("sdk", 34),
                fingerprint = obj.optString("fingerprint", "samsung/e3qks/e3q:14/UP1A.231005.007/S928NKSU1AWK9:user/release-keys"),
                buildId = obj.optString("buildId", "UP1A.231005.007"),
                buildDisplay = obj.optString("buildDisplay", ""),
                buildType = obj.optString("buildType", "user"),
                buildTags = obj.optString("buildTags", "release-keys"),
                buildBootloader = obj.optString("buildBootloader", "unknown"),
                socManufacturer = obj.optString("socManufacturer", "")
            )
            val matchedTpl = PresetCatalog.deviceTemplates.find { it.id == tplId } ?: defaultTpl

            val rawBehavior = obj.optString("androidIdBehavior", AndroidIdBehavior.FIXED.name)
            val parsedBehavior = when (rawBehavior) {
                AndroidIdBehavior.RANDOM.name -> AndroidIdBehavior.RANDOM
                AndroidIdBehavior.RESTRICTED.name -> AndroidIdBehavior.RESTRICTED
                else -> AndroidIdBehavior.FIXED
            }

            val pkgs = mutableListOf<String>()
            val arr = obj.optJSONArray("installedPackages")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotEmpty()) pkgs.add(s)
                }
            }

            return VirtualPhoneProfile(
                profileId = obj.optString("profileId", PresetCatalog.randomNumericId(4)),
                profileName = obj.optString("profileName", matchedTpl.model),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                template = matchedTpl,
                regionId = obj.optString("regionId", "kr_seoul"),
                regionTitle = obj.optString("regionTitle", "South Korea - Seoul (KR)"),
                regionIsoCountry = obj.optString("isoCountry", "kr"),
                timezoneId = obj.optString("timezoneId", "Asia/Seoul"),
                localeTag = obj.optString("localeTag", "ko-KR"),
                carrierName = obj.optString("carrierName", "SKTelecom"),
                mccMnc = obj.optString("mccMnc", "45005"),
                wifiSsid = obj.optString("wifiSsid", "KT_GiGA_5G_8821"),
                wifiMac = obj.optString("wifiMac", PresetCatalog.randomMac()),
                androidId = obj.optString("androidId", PresetCatalog.randomHex(16)),
                androidIdBehavior = parsedBehavior,
                advertisingId = obj.optString("advertisingId", UUID.randomUUID().toString()),
                gsfId = obj.optString("gsfId", PresetCatalog.randomHex(16)),
                firebaseFid = obj.optString("firebaseFid", UUID.randomUUID().toString()),
                bootId = obj.optString("bootId", UUID.randomUUID().toString()),
                fakeGoogleEmail = obj.optString("fakeGoogleEmail", "user@gmail.com"),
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
    val deviceTemplates: List<DeviceTemplate> = listOf(
        DeviceTemplate(
            id = "s24_ultra_kr",
            brand = "samsung",
            manufacturer = "samsung",
            model = "SM-S928N",
            device = "e3q",
            product = "e3qks",
            socModel = "Snapdragon 8 Gen 3",
            androidVersion = "14",
            sdk = 34,
            fingerprint = "samsung/e3qks/e3q:14/UP1A.231005.007/S928NKSU1AWK9:user/release-keys"
        ),
        DeviceTemplate(
            id = "pixel_8_pro",
            brand = "google",
            manufacturer = "Google",
            model = "Pixel 8 Pro",
            device = "husky",
            product = "husky",
            socModel = "Tensor G3",
            androidVersion = "15",
            sdk = 35,
            fingerprint = "google/husky/husky:15/AP4A.241205.013/12621605:user/release-keys"
        ),
        DeviceTemplate(
            id = "poco_x7_pro",
            brand = "POCO",
            manufacturer = "Xiaomi",
            model = "2412DPC0AG",
            device = "rodin",
            product = "rodin_global",
            socModel = "Dimensity 8400-Ultra",
            androidVersion = "15",
            sdk = 35,
            fingerprint = "POCO/rodin_global/rodin:15/AP3A.240905.015.A2/OS2.0.102.0.VOJMIXM:user/release-keys"
        ),
        DeviceTemplate(
            id = "oneplus_12",
            brand = "OnePlus",
            manufacturer = "OnePlus",
            model = "CPH2573",
            device = "OP5929L1",
            product = "CPH2573",
            socModel = "Snapdragon 8 Gen 3",
            androidVersion = "14",
            sdk = 34,
            fingerprint = "OnePlus/CPH2573/OP5929L1:14/UKQ1.230924.001/U.150091c_29d1:user/release-keys"
        ),
        DeviceTemplate(
            id = "custom_device",
            brand = "Custom",
            manufacturer = "Custom",
            model = "Custom-Device",
            device = "custom_dev",
            product = "custom_prod",
            socModel = "Snapdragon 8 Gen 3",
            androidVersion = "14",
            sdk = 34,
            fingerprint = "custom/custom_prod/custom_dev:14/UP1A.231005.007/001:user/release-keys"
        )
    )

    val regionPresets: List<RegionCarrierPreset> = listOf(
        RegionCarrierPreset("kr_seoul", "South Korea - Seoul (KR)", "Asia/Seoul", "ko-KR", "SKTelecom", "45005", "KT_GiGA_5G_8821", "kr"),
        RegionCarrierPreset("kr_kt", "South Korea - Busan (KR)", "Asia/Seoul", "ko-KR", "KT", "45008", "SK_WiFiGIGA_4092", "kr"),
        RegionCarrierPreset("kr_lgu", "South Korea - Incheon (KR)", "Asia/Seoul", "ko-KR", "LG U+", "45006", "UplusNet_5G_7710", "kr"),
        RegionCarrierPreset("jp_tokyo", "Japan - Tokyo (JP)", "Asia/Tokyo", "ja-JP", "NTT DOCOMO", "44010", "docomo_5G_3319", "jp"),
        RegionCarrierPreset("de_berlin", "Germany - Berlin (DE)", "Europe/Berlin", "de-DE", "Telekom.de", "26201", "FRITZ!Box_7590_AX", "de"),
        RegionCarrierPreset("gb_london", "United Kingdom - London (GB)", "Europe/London", "en-GB", "EE", "23430", "BT-Hub6-91A2", "gb"),
        RegionCarrierPreset("us_ny", "United States - New York (US)", "America/New_York", "en-US", "T-Mobile", "310260", "SpectrumSetup-5G", "us"),
        RegionCarrierPreset("custom_region", "Custom Region / Carrier", "UTC", "en-US", "CustomCarrier", "00101", "Custom_WiFi_5G", "us")
    )

    fun randomNumericId(digits: Int): String {
        val sb = StringBuilder(digits)
        repeat(digits) { i ->
            val d = if (i == 0) Random.nextInt(1, 10) else Random.nextInt(0, 10)
            sb.append(d)
        }
        return sb.toString()
    }

    fun randomHex(length: Int): String {
        val chars = "0123456789abcdef"
        return buildString(length) {
            repeat(length) {
                append(chars[Random.nextInt(chars.length)])
            }
        }
    }

    fun randomMac(): String {
        val b1 = (Random.nextInt(0, 128) and 0xFE) or 0x02
        val parts = mutableListOf(String.format(Locale.US, "%02X", b1))
        repeat(5) {
            parts.add(String.format(Locale.US, "%02X", Random.nextInt(0, 256)))
        }
        return parts.joinToString(":")
    }

    fun randomFakeEmail(seed: String): String {
        return "nx.${seed.lowercase()}.${randomHex(5)}@gmail.com"
    }

    fun createProfile(
        customName: String?,
        template: DeviceTemplate,
        region: RegionCarrierPreset,
        behavior: AndroidIdBehavior,
        customAndroidId: String? = null,
        blockLocation: Boolean,
        breakPlayServices: Boolean,
        isolateAccounts: Boolean,
        isolateAppStores: Boolean,
        isolateKeystoreSoftware: Boolean
    ): VirtualPhoneProfile {
        val id = randomNumericId(4)
        val name = customName?.trim().orEmpty().ifEmpty { template.model }
        val chosenAndroidId = customAndroidId?.trim().orEmpty().ifEmpty { randomHex(16) }
        return VirtualPhoneProfile(
            profileId = id,
            profileName = name,
            createdAtMillis = System.currentTimeMillis(),
            template = template,
            regionId = region.id,
            regionTitle = region.title,
            regionIsoCountry = region.isoCountry,
            timezoneId = region.timezoneId,
            localeTag = region.localeTag,
            carrierName = region.carrierName,
            mccMnc = region.mccMnc,
            wifiSsid = region.wifiSsid,
            wifiMac = randomMac(),
            androidId = chosenAndroidId,
            androidIdBehavior = behavior,
            advertisingId = UUID.randomUUID().toString(),
            gsfId = randomHex(16),
            firebaseFid = UUID.randomUUID().toString(),
            bootId = UUID.randomUUID().toString(),
            fakeGoogleEmail = randomFakeEmail(id),
            blockLocation = blockLocation,
            breakPlayServices = breakPlayServices,
            isolateAccounts = isolateAccounts,
            isolateAppStores = isolateAppStores,
            isolateKeystoreSoftware = isolateKeystoreSoftware,
            installedPackages = mutableListOf()
        )
    }
}
