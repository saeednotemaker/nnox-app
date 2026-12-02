package com.nnox.virtualphone

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NnoxCrashLogger {

    private const val TAG = "NnoxCrashLogger"
    private const val LOG_FILE_NAME = "nnox_full_capture.log"
    private const val MAX_BUFFER_CHARS = 500_000
    private const val MAX_UI_CHARS = 60_000
    private const val STREAM_CUR = "logcat_stream.log"
    private const val STREAM_PREV = "logcat_stream_prev.log"
    private const val STREAM_ROTATE_BYTES = 1_000_000L

    private val lock = Any()
    private var appContext: Context? = null
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private var installed = false
    private var streamStarted = false

    fun install(context: Context) {
        synchronized(lock) {
            appContext = context.applicationContext
            if (installed) return
            installed = true

            runCatching {
                ensureLogFile()
                recordEvent("INFO", "NnoxCrashLogger installed | SDK=${Build.VERSION.SDK_INT} | ABIs=${Build.SUPPORTED_ABIS.joinToString()}")
            }
            runCatching { startLogcatStream() }

            val prev = Thread.getDefaultUncaughtExceptionHandler()
            previousHandler = prev
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val trace = Log.getStackTraceString(throwable)
                    recordEvent("FATAL_CRASH", "Thread=${thread.name} (id=${thread.id})\n$trace")
                } catch (_: Throwable) {
                }
                prev?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun ensureLogFile(): File {
        val ctx = appContext ?: throw IllegalStateException("Context not initialized")
        val dir = File(ctx.filesDir, "nnox_logs").apply { mkdirs() }
        return File(dir, LOG_FILE_NAME).apply {
            if (!exists()) createNewFile()
        }
    }

    fun recordEvent(level: String, message: String) {
        synchronized(lock) {
            runCatching {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val entry = "[$ts] [$level] $message\n----------------------------------------\n"
                when (level) {
                    "FATAL_CRASH", "ERROR" -> Log.e(TAG, message)
                    "WARN" -> Log.w(TAG, message)
                    else -> Log.d(TAG, message)
                }

                val file = ensureLogFile()
                val existing = if (file.exists()) file.readText(Charsets.UTF_8) else ""
                val combined = if (existing.length + entry.length > MAX_BUFFER_CHARS) {
                    existing.takeLast(MAX_BUFFER_CHARS - entry.length) + entry
                } else {
                    existing + entry
                }
                file.writeText(combined, Charsets.UTF_8)
            }
        }
    }

    private val NOISE = Regex(
        "InsetsSource|SKIA|HWUI|BLASTBufferQueue|MIUI|Miui|Choreographer|WindowOnBackDispatcher|" +
        "PerfMonitor|MMUD|PowerHal|FramePredict|M-ProMotion|ImeTracker|InsetsController|" +
        "VRI\\[|DecorView|HandWriting|libEGL|vulkan|GrallocExtra|CompatChangeReporter|ScrollerOptimization|" +
        "Access denied finding property|perfctl|NativeTurboSched|ComputilityLevel|pwIris|Davey"
    )

    // Android only lets an app read its own log lines from the moment its process started,
    // so a plain `logcat -d` loses everything if the app restarts. Instead we stream
    // warnings+errors into a file continuously, and keep the previous run's file too.
    private fun startLogcatStream() {
        val ctx = appContext ?: return
        if (streamStarted) return
        streamStarted = true
        Thread({
            runCatching {
                val dir = File(ctx.filesDir, "nnox_logs").apply { mkdirs() }
                val cur = File(dir, STREAM_CUR)
                val prev = File(dir, STREAM_PREV)
                if (cur.exists() && cur.length() > 0) {
                    prev.delete()
                    cur.renameTo(prev)
                }
                val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-v", "threadtime", "*:I"))
                val reader = BufferedReader(InputStreamReader(proc.inputStream))
                var writer = cur.bufferedWriter(Charsets.UTF_8)
                var written = 0L
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line!!
                    writer.write(l)
                    writer.newLine()
                    writer.flush()
                    written += l.length + 1
                    if (written > STREAM_ROTATE_BYTES) {
                        writer.close()
                        prev.delete()
                        cur.renameTo(prev)
                        writer = cur.bufferedWriter(Charsets.UTF_8)
                        written = 0L
                    }
                }
                writer.close()
            }
        }, "nnox-logcat-stream").apply {
            isDaemon = true
            start()
        }
    }

    private val KEEP = Regex(
        "FATAL EXCEPTION|AndroidRuntime|Caused by|SecurityException|UnsatisfiedLinkError|" +
        "Fatal signal|SIGSEGV|SIGABRT|backtrace|Process:|ACRA|HCallbackStub|ProxyActivity|BActivityThread"
    )

    fun captureProcessLogcat(): String {
        val fromFiles = runCatching {
            val dir = File(appContext!!.filesDir, "nnox_logs")
            val lines = ArrayList<String>()
            listOf(STREAM_PREV, STREAM_CUR).forEach { name ->
                val f = File(dir, name)
                if (f.exists()) f.forEachLine { lines.add(it) }
            }
            lines.filter { KEEP.containsMatchIn(it) || !NOISE.containsMatchIn(it) }.takeLast(3000)
        }.getOrNull()
        if (fromFiles != null && fromFiles.isNotEmpty()) {
            return fromFiles.joinToString("\n")
        }
        return captureLiveLogcat()
    }

    private fun captureLiveLogcat(): String {
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "*:I"))
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val last = java.util.ArrayDeque<String>()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val l = line!!
                if (NOISE.containsMatchIn(l)) continue
                last.addLast(l)
                if (last.size > 400) last.removeFirst()
            }
            reader.close()
            proc.waitFor()
            if (last.isEmpty()) "No relevant logcat lines captured" else last.joinToString("\n")
        }.getOrElse { err ->
            "logcat capture error: ${err.javaClass.simpleName}: ${err.message}"
        }
    }

    fun getFullLogText(): String {
        synchronized(lock) {
            val stored = runCatching { ensureLogFile().readText(Charsets.UTF_8) }.getOrDefault("")
            val liveLogcat = captureProcessLogcat()
            return buildString {
                appendLine("=== NNOX FULL DIAGNOSTIC & CRASH LOG ===")
                appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())}")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) | Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine()
                appendLine("--- RECORDED EVENTS & CRASHES ---")
                appendLine(stored.ifEmpty { "[Empty]" })
                appendLine()
                appendLine("--- APP LOGCAT (ALL APP PROCESSES, W/E, FILTERED, LAST 800 LINES, INCLUDES PREVIOUS RUN) ---")
                appendLine(liveLogcat)
            }
        }
    }

    fun getUiPreviewLogText(): String {
        val full = getFullLogText()
        return if (full.length > MAX_UI_CHARS) {
            "[Showing last $MAX_UI_CHARS chars. Use Export .txt or Copy All for full log]\n\n" + full.takeLast(MAX_UI_CHARS)
        } else {
            full
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            runCatching {
                val file = ensureLogFile()
                file.writeText("", Charsets.UTF_8)
                recordEvent("INFO", "Logs cleared by user")
            }
        }
    }

    fun exportToDownload(context: Context): Result<String> {
        return runCatching {
            val content = getFullLogText()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "Nnox_Crash_Log_$stamp.txt"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    return@runCatching "Download/$fileName"
                }
            }

            val publicDownload = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val appFallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val targetFile = runCatching {
                publicDownload?.mkdirs()
                val f = File(publicDownload, fileName)
                f.writeText(content, Charsets.UTF_8)
                f.absolutePath
            }.getOrElse {
                appFallbackDir.mkdirs()
                val f = File(appFallbackDir, fileName)
                f.writeText(content, Charsets.UTF_8)
                f.absolutePath
            }
            targetFile
        }
    }
}
