package com.nnox.virtualphone

import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONObject
import java.io.File

class ProfileStorage(private val context: Context) {

    private val internalSandboxRoot: File
        get() = File(context.filesDir, "isolated_sessions").apply { mkdirs() }

    val devicePhoneRoot: File
        get() {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "DevicePhone").apply { mkdirs() }
        }

    fun getAllProfiles(): MutableList<VirtualPhoneProfile> {
        val list = mutableListOf<VirtualPhoneProfile>()
        val files = devicePhoneRoot.listFiles() ?: return list
        for (dir in files.sortedBy { it.name }) {
            if (dir.isDirectory) {
                val jsonFile = File(dir, "profile.json")
                if (jsonFile.exists()) {
                    runCatching {
                        val obj = JSONObject(jsonFile.readText(Charsets.UTF_8))
                        list.add(VirtualPhoneProfile.fromJson(obj))
                    }
                }
            }
        }
        return list
    }

    fun getProfile(profileId: String): VirtualPhoneProfile? {
        val jsonFile = File(File(devicePhoneRoot, profileId), "profile.json")
        if (!jsonFile.exists()) return null
        return runCatching {
            VirtualPhoneProfile.fromJson(JSONObject(jsonFile.readText(Charsets.UTF_8)))
        }.getOrNull()
    }

    fun isSessionOpenedOnce(profileId: String): Boolean {
        val jsonFile = File(File(devicePhoneRoot, profileId), "profile.json")
        if (!jsonFile.exists()) return false
        return runCatching {
            val obj = JSONObject(jsonFile.readText(Charsets.UTF_8))
            obj.optBoolean("sessionOpenedOnce", false)
        }.getOrDefault(false)
    }

    fun markSessionOpenedOnce(profileId: String) {
        val visibleDir = File(devicePhoneRoot, profileId).apply { mkdirs() }
        val jsonFile = File(visibleDir, "profile.json")
        if (!jsonFile.exists()) return
        runCatching {
            val obj = JSONObject(jsonFile.readText(Charsets.UTF_8))
            obj.put("sessionOpenedOnce", true)
            jsonFile.writeText(obj.toString(2), Charsets.UTF_8)
            val internalDir = File(internalSandboxRoot, profileId).apply { mkdirs() }
            File(internalDir, "profile.json").writeText(obj.toString(2), Charsets.UTF_8)
        }
    }

    fun saveProfile(profile: VirtualPhoneProfile) {
        val internalDir = File(internalSandboxRoot, profile.profileId).apply { mkdirs() }
        File(internalDir, "app_webview").mkdirs()
        File(internalDir, "app_textures").mkdirs()
        File(internalDir, "isolated_accounts").mkdirs()
        File(internalDir, "isolated_keystore").mkdirs()
        File(internalDir, "clones").mkdirs()

        val visibleDir = File(devicePhoneRoot, profile.profileId).apply { mkdirs() }
        File(visibleDir, "Download").mkdirs()
        File(visibleDir, "Documents").mkdirs()
        File(visibleDir, "Telegram").mkdirs()
        File(visibleDir, "ClonedApks").mkdirs()

        val openedOnce = isSessionOpenedOnce(profile.profileId)
        val jsonObj = profile.toJson()
        jsonObj.put("sessionOpenedOnce", openedOnce)
        jsonObj.put("internalSandboxPath", internalDir.absolutePath)
        jsonObj.put("devicePhoneWorkspacePath", visibleDir.absolutePath)

        File(visibleDir, "profile.json").writeText(jsonObj.toString(2), Charsets.UTF_8)
        File(internalDir, "profile.json").writeText(jsonObj.toString(2), Charsets.UTF_8)
    }

    /**
     * Writes the profile where the engine (virtual app process) reads it at app start.
     * When the identifier mode is RANDOM, a fresh set of identifiers is generated on every
     * publish (i.e. every launch) so the target app sees a new value each time, matching the
     * "Random Per Launch" label in the UI. FIXED/RESTRICTED profile values are left untouched;
     * this fresh copy is not written back to the stored profile.json, so the saved profile
     * keeps its original values.
     */
    fun publishProfileForEngine(userId: Int, profile: VirtualPhoneProfile) {
        runCatching {
            var toPublish = if (profile.androidIdBehavior == AndroidIdBehavior.RANDOM) {
                profile.copy(
                    androidId = PresetCatalog.randomHex(16),
                    advertisingId = java.util.UUID.randomUUID().toString(),
                    gsfId = PresetCatalog.randomHex(16),
                    firebaseFid = java.util.UUID.randomUUID().toString(),
                    bootId = java.util.UUID.randomUUID().toString(),
                    wifiMac = PresetCatalog.randomMac()
                )
            } else {
                profile
            }
            // Telephony fields in "Random Per Launch" get a fresh value on every launch
            // (coherent with region/device when the profile asks for it). Maps are copied so the
            // stored profile keeps its own values.
            if (TelephonyField.entries.any { toPublish.telephonyMode(it) == AndroidIdBehavior.RANDOM }) {
                toPublish = toPublish.copy(
                    telephonyModes = toPublish.telephonyModes.toMutableMap(),
                    telephonyValues = toPublish.telephonyValues.toMutableMap()
                ).also { it.generateTelephony(onlyMode = AndroidIdBehavior.RANDOM) }
            }
            val dir = File(context.filesDir, "nnox_active").apply { mkdirs() }
            File(dir, "user_$userId.json").writeText(toPublish.toJson().toString(), Charsets.UTF_8)
        }
    }

    fun prepareFreshCleanCloneStorage(profileId: String, packageName: String): Boolean {
        return runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            val sourceApk = File(appInfo.sourceDir)
            if (!sourceApk.exists()) return false

            val cloneDir = File(File(internalSandboxRoot, profileId), "clones/$packageName")
            if (cloneDir.exists()) {
                cloneDir.deleteRecursively()
            }
            cloneDir.mkdirs()
            File(cloneDir, "data").mkdirs()
            File(cloneDir, "cache").mkdirs()
            File(cloneDir, "files").mkdirs()
            File(cloneDir, "shared_prefs").mkdirs()

            val targetApk = File(cloneDir, "base.apk")
            sourceApk.copyTo(targetApk, overwrite = true)

            val publicCloneDir = File(File(devicePhoneRoot, profileId), "ClonedApks").apply { mkdirs() }
            val publicApk = File(publicCloneDir, "${packageName}_session_${profileId}.apk")
            if (publicApk.exists()) publicApk.delete()
            sourceApk.copyTo(publicApk, overwrite = true)

            targetApk.exists() && targetApk.length() > 0L
        }.getOrDefault(false)
    }

    fun wipeUserSandboxData(userId: Int, packageName: String) {
        runCatching {
            val roots = listOfNotNull(
                context.dataDir?.parentFile,
                context.getExternalFilesDir(null)?.parentFile?.parentFile
            )
            roots.forEach { r ->
                val blackboxUserDir = File(r, "blackbox/data/$userId/$packageName")
                if (blackboxUserDir.exists()) blackboxUserDir.deleteRecursively()
            }
        }
    }

    fun removeAppCloneStorage(profileId: String, packageName: String) {
        val cloneDir = File(File(internalSandboxRoot, profileId), "clones/$packageName")
        if (cloneDir.exists()) cloneDir.deleteRecursively()
        val publicApk = File(File(devicePhoneRoot, profileId), "ClonedApks/${packageName}_session_${profileId}.apk")
        if (publicApk.exists()) publicApk.delete()
    }

    fun deleteProfile(profileId: String): Boolean {
        val visibleDir = File(devicePhoneRoot, profileId)
        val internalDir = File(internalSandboxRoot, profileId)
        val d1 = if (visibleDir.exists()) visibleDir.deleteRecursively() else true
        val d2 = if (internalDir.exists()) internalDir.deleteRecursively() else true
        return d1 && d2
    }

    fun getDisplayDevicePhonePath(): String {
        return devicePhoneRoot.absolutePath
    }
}
