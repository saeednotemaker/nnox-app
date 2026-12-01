package com.nnox.virtualphone

import android.content.Context
import android.os.Environment
import org.json.JSONObject
import java.io.File

class ProfileStorage(private val context: Context) {

    // Isolated sandbox directory inside Nnox app data
    private val internalSandboxRoot: File
        get() = File(context.filesDir, "isolated_sessions").apply { mkdirs() }

    // Visible DevicePhone workspace folder for user inspection without exposing rest of phone to sessions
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

    fun saveProfile(profile: VirtualPhoneProfile) {
        // 1. Create isolated internal storage dirs per profile (app_*, accounts, keystore_sim)
        val internalDir = File(internalSandboxRoot, profile.profileId).apply { mkdirs() }
        File(internalDir, "app_webview").mkdirs()
        File(internalDir, "app_textures").mkdirs()
        File(internalDir, "isolated_accounts").mkdirs()
        File(internalDir, "isolated_keystore").mkdirs()

        // 2. Create visible DevicePhone/<profileId> directory with profile.json & virtual storage folders
        val visibleDir = File(devicePhoneRoot, profile.profileId).apply { mkdirs() }
        File(visibleDir, "Download").mkdirs()
        File(visibleDir, "Documents").mkdirs()
        File(visibleDir, "Telegram").mkdirs()

        val jsonObj = profile.toJson()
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
