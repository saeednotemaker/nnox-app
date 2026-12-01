package com.nnox.virtualphone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class CrashLogActivity : AppCompatActivity() {

    private lateinit var tvLogContent: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { NnoxCrashLogger.install(this) }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D1117"))
            setPadding(16, 24, 16, 16)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val btnExport = Button(this).apply {
            text = "Export"
            setBackgroundColor(Color.parseColor("#238636"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                NnoxCrashLogger.exportToDownload(this@CrashLogActivity)
                    .onSuccess { path ->
                        Toast.makeText(this@CrashLogActivity, "Saved: $path", Toast.LENGTH_LONG).show()
                    }
                    .onFailure { err ->
                        Toast.makeText(this@CrashLogActivity, "Export error: ${err.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }

        val btnCopyAll = Button(this).apply {
            text = "Copy All"
            setBackgroundColor(Color.parseColor("#6E40C9"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val fullText = runCatching { NnoxCrashLogger.getFullLogText() }
                    .getOrElse { tvLogContent.text?.toString().orEmpty() }
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("NnoxLogs", fullText))
                Toast.makeText(this@CrashLogActivity, "Copied full log to clipboard", Toast.LENGTH_SHORT).show()
            }
        }

        val btnRefresh = Button(this).apply {
            text = "Refresh"
            setBackgroundColor(Color.parseColor("#1F6FEB"))
            setTextColor(Color.WHITE)
            setOnClickListener { refreshLogs() }
        }

        val btnClear = Button(this).apply {
            text = "Clear"
            setBackgroundColor(Color.parseColor("#9E2A2B"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                runCatching {
                    NnoxCrashLogger.clearLogs()
                    refreshLogs()
                    Toast.makeText(this@CrashLogActivity, "Logs cleared", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 6
        }
        topBar.addView(btnExport, lp)
        topBar.addView(btnCopyAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 6
        })
        topBar.addView(btnRefresh, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 6
        })
        topBar.addView(btnClear, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        tvLogContent = TextView(this).apply {
            setTextColor(Color.parseColor("#E6EDF3"))
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(8, 16, 8, 24)
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(tvLogContent)
        }

        root.addView(topBar)
        root.addView(scroll)
        setContentView(root)

        refreshLogs()
    }

    private fun refreshLogs() {
        val text = runCatching { NnoxCrashLogger.getUiPreviewLogText() }
            .getOrElse { err -> "Failed to read logs: ${err.message}" }
        tvLogContent.setText(text, TextView.BufferType.SPANNABLE)
    }
}
