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

    fun isSessionIdentityLocked(profileId: String): Boolean {
        val visibleJson = File(File(devicePhoneRoot, profileId), "profile.json")
        if (!visibleJson.exists()) return false
        return runCatching {
            val obj = JSONObject(visibleJson.readText(Charsets.UTF_8))
            obj.optBoolean("identityLocked", false)
        }.getOrDefault(false)
    }

    fun lockSessionIdentityOnFirstLaunch(profile: VirtualPhoneProfile): VirtualPhoneProfile {
        val visibleDir = File(devicePhoneRoot, profile.profileId).apply { mkdirs() }
        val visibleJson = File(visibleDir, "profile.json")
        if (visibleJson.exists()) {
            val existingObj = runCatching { JSONObject(visibleJson.readText(Charsets.UTF_8)) }.getOrNull()
            if (existingObj != null && existingObj.optBoolean("identityLocked", false)) {
                val lockedProfile = VirtualPhoneProfile.fromJson(existingObj)
                lockedProfile.installedPackages.clear()
                lockedProfile.installedPackages.addAll(profile.installedPackages)
                saveProfileInternal(lockedProfile, lockIdentity = true)
                return lockedProfile
            }
        }
        saveProfileInternal(profile, lockIdentity = true)
        return profile
    }

    fun saveProfile(profile: VirtualPhoneProfile) {
        val alreadyLocked = isSessionIdentityLocked(profile.profileId)
        if (alreadyLocked) {
            val existingObj = runCatching {
                JSONObject(File(File(devicePhoneRoot, profile.profileId), "profile.json").readText(Charsets.UTF_8))
            }.getOrNull()
            if (existingObj != null) {
                val frozen = VirtualPhoneProfile.fromJson(existingObj)
                frozen.installedPackages.clear()
                frozen.installedPackages.addAll(profile.installedPackages)
                saveProfileInternal(frozen, lockIdentity = true)
                return
            }
        }
        saveProfileInternal(profile, lockIdentity = alreadyLocked)
    }

    private fun saveProfileInternal(profile: VirtualPhoneProfile, lockIdentity: Boolean) {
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

        val jsonObj = profile.toJson()
        jsonObj.put("identityLocked", lockIdentity)
        jsonObj.put("internalSandboxPath", internalDir.absolutePath)
        jsonObj.put("devicePhoneWorkspacePath", visibleDir.absolutePath)

        File(visibleDir, "profile.json").writeText(jsonObj.toString(2), Charsets.UTF_8)
        File(internalDir, "profile.json").writeText(jsonObj.toString(2), Charsets.UTF_8)
    }

    fun createRealAppCloneStorage(profileId: String, packageName: String): Boolean {
        return runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            val sourceApk = File(appInfo.sourceDir)
            if (!sourceApk.exists()) return false

            val cloneDir = File(File(internalSandboxRoot, profileId), "clones/$packageName").apply { mkdirs() }
            File(cloneDir, "data").mkdirs()
            File(cloneDir, "cache").mkdirs()
            File(cloneDir, "files").mkdirs()
            File(cloneDir, "shared_prefs").mkdirs()

            val targetApk = File(cloneDir, "base.apk")
            sourceApk.copyTo(targetApk, overwrite = true)

            val publicCloneDir = File(File(devicePhoneRoot, profileId), "ClonedApks").apply { mkdirs() }
            val publicApk = File(publicCloneDir, "${packageName}_session_${profileId}.apk")
            sourceApk.copyTo(publicApk, overwrite = true)

            val meta = JSONObject().apply {
                put("profileId", profileId)
                put("packageName", packageName)
                put("sourceApkPath", sourceApk.absolutePath)
                put("clonedApkPath", targetApk.absolutePath)
                put("publicInstallableApkPath", publicApk.absolutePath)
                put("clonedApkSizeBytes", targetApk.length())
                put("updatedAt", System.currentTimeMillis())
            }
            File(cloneDir, "clone_meta.json").writeText(meta.toString(2), Charsets.UTF_8)
            targetApk.exists() && targetApk.length() > 0L
        }.getOrDefault(false)
    }

    fun getCloneApkFile(profileId: String, packageName: String): File? {
        val internalApk = File(File(internalSandboxRoot, profileId), "clones/$packageName/base.apk")
        if (internalApk.exists() && internalApk.length() > 0L) return internalApk
        val publicApk = File(File(devicePhoneRoot, profileId), "ClonedApks/${packageName}_session_${profileId}.apk")
        return if (publicApk.exists() && publicApk.length() > 0L) publicApk else null
    }

    fun removeAppCloneStorage(profileId: String, packageName: String) {
        val cloneDir = File(File(internalSandboxRoot, profileId), "clones/$packageName")
        if (cloneDir.exists()) {
            cloneDir.deleteRecursively()
        }
        val publicApk = File(File(devicePhoneRoot, profileId), "ClonedApks/${packageName}_session_${profileId}.apk")
        if (publicApk.exists()) {
            publicApk.delete()
        }
    }

    fun getSessionTotalCloneSizeBytes(profileId: String): Long {
        val clonesRoot = File(File(internalSandboxRoot, profileId), "clones")
        if (!clonesRoot.exists()) return 0L
        return clonesRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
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
