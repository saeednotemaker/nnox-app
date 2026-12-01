package com.nnox.virtualphone

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Backs up installed apps' APKs into the app's own folder (no storage permission needed). */
class AppBackup(private val context: Context) {

    val backupDir: File
        get() {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "DevicePhone/Backup").apply { mkdirs() }
        }

    data class Result(val file: File?, val hasSplits: Boolean, val error: String? = null)

    fun backup(pkg: String): Result {
        return try {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            val src = File(info.sourceDir)
            val hasSplits = !info.splitSourceDirs.isNullOrEmpty()
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dest = File(backupDir, "${pkg}_$ts.apk")
            src.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
            if (dest.length() == 0L) Result(null, hasSplits, "empty backup")
            else Result(dest, hasSplits)
        } catch (e: PackageManager.NameNotFoundException) {
            Result(null, false, "app not found")
        } catch (e: Throwable) {
            Result(null, false, e.message ?: "backup failed")
        }
    }

    fun list(): List<File> =
        backupDir.listFiles { f -> f.isFile && f.name.endsWith(".apk") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun packageOf(file: File): String? =
        context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName
}
