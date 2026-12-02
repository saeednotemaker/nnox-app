package com.nnox.virtualphone

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backs up an installed app's APK.
 *  - Working copy: app-private folder (used by the engine for installing).
 *  - Public copy: Download/DevicePhone/Backup (visible in any file manager, usable with "From file").
 */
class AppBackup(private val context: Context) {

    companion object {
        const val PUBLIC_REL_PATH = "Download/DevicePhone/Backup"
    }

    val backupDir: File
        get() {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "DevicePhone/Backup").apply { mkdirs() }
        }

    data class Result(
        val file: File?,
        val hasSplits: Boolean,
        val publicSaved: Boolean = false,
        val error: String? = null
    )

    fun backup(pkg: String): Result {
        return try {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            val src = File(info.sourceDir)
            val hasSplits = !info.splitSourceDirs.isNullOrEmpty()
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val name = "${pkg}_$ts.apk"
            val dest = File(backupDir, name)
            src.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
            if (dest.length() == 0L) {
                dest.delete()
                return Result(null, hasSplits, false, "backup file is empty")
            }
            val pub = exportToPublic(dest, name)
            Result(dest, hasSplits, pub)
        } catch (e: PackageManager.NameNotFoundException) {
            Result(null, false, false, "app not found")
        } catch (e: Throwable) {
            Result(null, false, false, e.message ?: "backup failed")
        }
    }

    private fun exportToPublic(file: File, name: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.MediaColumns.RELATIVE_PATH, PUBLIC_REL_PATH)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return false
            context.contentResolver.openOutputStream(uri)?.use { o ->
                file.inputStream().use { it.copyTo(o) }
            } ?: return false
            true
        }.getOrDefault(false)
    }

    fun list(): List<File> =
        backupDir.listFiles { f -> f.isFile && f.name.endsWith(".apk") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun packageOf(file: File): String? =
        context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName
}
