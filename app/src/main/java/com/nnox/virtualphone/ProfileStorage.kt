package com.nnox.virtualphone

import android.content.Context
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

        val openedOnce = isSessionOpenedOnce(profile.profileId)
        val jsonObj = profile.toJson()
        jsonObj.put("sessionOpenedOnce", openedOnce)
        jsonObj.put("internalSandboxPath", internalDir.absolutePath)
        jsonObj.put("devicePhoneWorkspacePath", visibleDir.absolutePath)

        File(visibleDir, "profile.json").writeText(jsonObj.toString(2), Charsets.UTF_8)
        File(internalDir, "profile.json").writeText(jsonObj.toString(2), Charsets.UTF_8)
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
