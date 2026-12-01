package com.nnox.virtualphone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import top.niunaijun.blackbox.BlackBoxCore

class SessionDetailActivity : AppCompatActivity() {

    private lateinit var storage: ProfileStorage
    private var profile: VirtualPhoneProfile? = null
    private lateinit var tvHeaderTitle: TextView
    private lateinit var tvProfileSpecs: TextView
    private lateinit var recyclerApps: RecyclerView
    private lateinit var btnRandomizeAll: ImageButton
    private lateinit var appAdapter: SessionAppAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { NnoxCrashLogger.install(this) }
        setContentView(R.layout.activity_session_detail)

        storage = ProfileStorage(this)
        val pid = intent.getStringExtra("profile_id") ?: run {
            finish()
            return
        }

        val loaded = storage.getProfile(pid) ?: run {
            NnoxCrashLogger.recordEvent("WARN", "Profile not found for pid=$pid")
            finish()
            return
        }
        profile = loaded
        NnoxCrashLogger.recordEvent("INFO", "Entered SessionDetailActivity for #$pid")

        tvHeaderTitle = findViewById(R.id.tvSessionHeaderTitle)
        tvProfileSpecs = findViewById(R.id.tvProfileSpecs)
        recyclerApps = findViewById(R.id.recyclerSessionApps)
        btnRandomizeAll = findViewById(R.id.btnRandomizeAll)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<ImageButton>(R.id.btnAddApp).setOnClickListener {
            showAddAppPicker()
        }

        btnRandomizeAll.setOnClickListener {
            val p = profile ?: return@setOnClickListener
            if (storage.isSessionOpenedOnce(p.profileId)) {
                btnRandomizeAll.visibility = View.GONE
                AlertDialog.Builder(this)
                    .setTitle("Locked")
                    .setMessage("This session has already been opened once, so randomizing identifiers no longer works.")
                    .setPositiveButton("OK", null)
                    .show()
                return@setOnClickListener
            }
            p.randomizeIdentifiers()
            storage.saveProfile(p)
            bindProfileInfo()
            Toast.makeText(this, "Session IDs randomized", Toast.LENGTH_SHORT).show()
        }

        tvHeaderTitle.setOnClickListener {
            val p = profile ?: return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("NnoxProfileID", p.profileId))
            Toast.makeText(this, "Copied #${p.profileId}", Toast.LENGTH_SHORT).show()
        }

        recyclerApps.layoutManager = LinearLayoutManager(this)
        bindProfileInfo()
        updateRandomButtonVisibility()

        Handler(Looper.getMainLooper()).postDelayed({
            storage.markSessionOpenedOnce(pid)
            updateRandomButtonVisibility()
        }, 700L)
    }

    override fun onResume() {
        super.onResume()
        val p = profile ?: return
        storage.markSessionOpenedOnce(p.profileId)
        updateRandomButtonVisibility()
    }

    private fun updateRandomButtonVisibility() {
        val p = profile ?: return
        btnRandomizeAll.visibility = if (storage.isSessionOpenedOnce(p.profileId)) View.GONE else View.VISIBLE
    }

    private fun bindProfileInfo() {
        val p = profile ?: return
        tvHeaderTitle.text = "#${p.profileId} • ${p.profileName}"

        val specs = buildString {
            appendLine("• World Clock: ${p.getWorldClockText()}")
            appendLine("• Region / Carrier: ${p.regionTitle} | ${p.carrierName} (${p.mccMnc})")
            appendLine("• Device: ${p.template.brand} ${p.template.model} (${p.template.socModel})")
            appendLine("• OS / SDK: Android ${p.template.androidVersion} (SDK ${p.template.sdk})")
            appendLine("• Fingerprint: ${p.template.fingerprint}")
            appendLine("• Android ID (${p.androidIdBehavior.label}): ${p.androidId}")
            appendLine("• Advertising ID: ${p.advertisingId}")
            appendLine("• GSF ID: ${p.gsfId}")
            appendLine("• Fake Google Account: ${p.fakeGoogleEmail}")
            appendLine("• Wi-Fi: ${p.wifiSsid} (${p.wifiMac})")
            appendLine("• Location: ${if (p.blockLocation) "BLOCKED / OFF" else "ALLOWED"} | GMS Break: ${p.breakPlayServices}")
            append("• Isolation: Accounts=${p.isolateAccounts}, AppStores=${p.isolateAppStores}, Keystore=${p.isolateKeystoreSoftware}")
        }
        tvProfileSpecs.text = specs

        appAdapter = SessionAppAdapter(
            packages = p.installedPackages,
            pm = packageManager,
            onLaunchApp = { pkg -> launchTargetApp(pkg) },
            onRemoveApp = { pkg ->
                p.installedPackages.remove(pkg)
                storage.removeAppCloneStorage(p.profileId, pkg)
                storage.saveProfile(p)
                bindProfileInfo()
            }
        )
        recyclerApps.adapter = appAdapter
    }

    private fun showAddAppPicker() {
        val p = profile ?: return
        val pm = packageManager
        val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != packageName }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }

        if (installed.isEmpty()) {
            Toast.makeText(this, "No apps found", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = installed.map {
            val appName = pm.getApplicationLabel(it).toString()
            "$appName\n(${it.packageName})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Add clean app to #${p.profileId}")
            .setItems(labels) { _, which ->
                val chosenPkg = installed[which].packageName
                installCleanIntoSession(chosenPkg)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun sessionUserId(): Int {
        val currentId = profile?.profileId ?: return 0
        val allIds = storage.getAllProfiles().map { it.profileId }
        val idx = allIds.indexOf(currentId)
        return if (idx >= 0) idx else 0
    }

    private fun installCleanIntoSession(pkg: String) {
        val p = profile ?: return
        val userId = sessionUserId()
        Toast.makeText(this, "Wiping old data & installing clean $pkg...", Toast.LENGTH_SHORT).show()
        NnoxCrashLogger.recordEvent("INFO", "Clean install started for $pkg in session #${p.profileId} (user=$userId)")

        Thread {
            var ok = false
            var errMsg = ""
            try {
                runCatching { BlackBoxCore.get().uninstallPackageAsUser(pkg, userId) }
                storage.wipeUserSandboxData(userId, pkg)
                val apkCopied = storage.prepareFreshCleanCloneStorage(p.profileId, pkg)
                NnoxCrashLogger.recordEvent("INFO", "prepareFreshCleanCloneStorage($pkg, user=$userId) = $apkCopied")

                val res: Any? = runCatching {
                    BlackBoxCore.get().installPackageAsUser(pkg, userId)
                }.onFailure { t ->
                    NnoxCrashLogger.recordEvent("ERROR", "BlackBox installPackageAsUser error for $pkg (user=$userId)\n${android.util.Log.getStackTraceString(t)}")
                }.getOrNull()

                val engineOk = if (res == null) {
                    false
                } else {
                    val successField = runCatching { res.javaClass.getField("success").getBoolean(res) }.getOrNull()
                    val isSuccessMethod = runCatching { res.javaClass.getMethod("isSuccess").invoke(res) as? Boolean }.getOrNull()
                    val msgField = runCatching { res.javaClass.getField("msg").get(res)?.toString() }.getOrNull()
                    val boolVal = successField ?: isSuccessMethod ?: true
                    if (!boolVal) {
                        errMsg = msgField ?: res.toString()
                    }
                    boolVal
                }

                ok = engineOk || apkCopied
                if (!ok && errMsg.isEmpty()) errMsg = "Install failed"
            } catch (e: Throwable) {
                NnoxCrashLogger.recordEvent("ERROR", "installCleanIntoSession exception for $pkg\n${android.util.Log.getStackTraceString(e)}")
                errMsg = e.message ?: e.javaClass.simpleName
                ok = false
            }

            runOnUiThread {
                if (ok) {
                    if (!p.installedPackages.contains(pkg)) {
                        p.installedPackages.add(pkg)
                    }
                    storage.saveProfile(p)
                    bindProfileInfo()
                    Toast.makeText(this, "Clean app added: $pkg", Toast.LENGTH_SHORT).show()
                } else {
                    NnoxCrashLogger.recordEvent("WARN", "Clean install failed for $pkg: $errMsg")
                    Toast.makeText(this, "Failed: $errMsg", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun launchTargetApp(pkg: String) {
        val p = profile ?: return
        val userId = sessionUserId()
        NnoxCrashLogger.recordEvent("INFO", "Launching clean app $pkg in session #${p.profileId} (user=$userId)")
        Toast.makeText(this, "Launching $pkg (user=$userId)...", Toast.LENGTH_SHORT).show()

        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                BlackBoxCore.get().launchApk(pkg, userId)
            }.onFailure { e ->
                NnoxCrashLogger.recordEvent("ERROR", "BlackBox launchApk failed for $pkg (user=$userId)\n${android.util.Log.getStackTraceString(e)}")
                Toast.makeText(this@SessionDetailActivity, "Launch failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, 450L)
    }

    class SessionAppAdapter(
        private val packages: List<String>,
        private val pm: PackageManager,
        private val onLaunchApp: (String) -> Unit,
        private val onRemoveApp: (String) -> Unit
    ) : RecyclerView.Adapter<SessionAppAdapter.AppVH>() {

        class AppVH(v: View) : RecyclerView.ViewHolder(v) {
            val ivIcon: ImageView = ImageView(v.context).apply {
                val size = (40 * v.resources.displayMetrics.density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    marginEnd = (10 * v.resources.displayMetrics.density).toInt()
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            val tvAppName: TextView = v.findViewById(R.id.tvAppName)
            val tvAppPkg: TextView = v.findViewById(R.id.tvAppPkg)
            val btnRemove: ImageButton = v.findViewById(R.id.btnRemoveApp)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppVH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_session_app, parent, false)
            val holder = AppVH(v)
            val nameParent = holder.tvAppName.parent as? ViewGroup
            if (nameParent != null && holder.ivIcon.parent == null) {
                val idx = nameParent.indexOfChild(holder.tvAppName)
                if (idx >= 0) {
                    nameParent.addView(holder.ivIcon, idx)
                } else {
                    nameParent.addView(holder.ivIcon, 0)
                }
            }
            return holder
        }

        override fun onBindViewHolder(holder: AppVH, position: Int) {
            val pkg = packages[position]
            val label = runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(info).toString()
            }.getOrDefault(pkg)

            val iconDrawable = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
            holder.ivIcon.setImageDrawable(iconDrawable ?: pm.defaultActivityIcon)
            holder.tvAppName.text = label
            holder.tvAppPkg.text = "$pkg  •  Clean data • Tap to launch"
            holder.itemView.setOnClickListener { onLaunchApp(pkg) }
            holder.btnRemove.setOnClickListener { onRemoveApp(pkg) }
        }

        override fun getItemCount(): Int = packages.size
    }
}
