package com.nnox.virtualphone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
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
        NnoxCrashLogger.install(this)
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
                return@setOnClickListener
            }
            p.androidId = PresetCatalog.randomHex(16)
            p.advertisingId = java.util.UUID.randomUUID().toString()
            p.gsfId = PresetCatalog.randomHex(16)
            p.firebaseFid = java.util.UUID.randomUUID().toString()
            p.bootId = java.util.UUID.randomUUID().toString()
            p.wifiMac = PresetCatalog.randomMac()
            p.fakeGoogleEmail = PresetCatalog.randomFakeEmail(p.profileId)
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
            .setTitle("Add app to #${p.profileId}")
            .setItems(labels) { _, which ->
                val chosenPkg = installed[which].packageName
                if (!p.installedPackages.contains(chosenPkg)) {
                    installIntoSession(chosenPkg)
                } else {
                    Toast.makeText(this, "Already added", Toast.LENGTH_SHORT).show()
                }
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

    private fun installIntoSession(pkg: String) {
        val p = profile ?: return
        val userId = sessionUserId()
        Toast.makeText(this, "Adding $pkg...", Toast.LENGTH_SHORT).show()
        Thread {
            runCatching {
                BlackBoxCore.get().installPackageAsUser(pkg, userId)
            }.onFailure { t ->
                NnoxCrashLogger.recordEvent("ERROR", "installPackageAsUser failed for $pkg (user=$userId)\n${android.util.Log.getStackTraceString(t)}")
            }
            runOnUiThread {
                if (!p.installedPackages.contains(pkg)) {
                    p.installedPackages.add(pkg)
                    storage.saveProfile(p)
                    bindProfileInfo()
                }
                Toast.makeText(this, "Added $pkg to session #${p.profileId}", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun launchTargetApp(pkg: String) {
        val p = profile ?: return
        val userId = sessionUserId()
        NnoxCrashLogger.recordEvent("INFO", "Launch requested for $pkg in session #${p.profileId} (user=$userId)")
        Toast.makeText(this, "Launching $pkg (user=$userId)...", Toast.LENGTH_SHORT).show()
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                BlackBoxCore.get().launchApk(pkg, userId)
            }.onFailure { e ->
                NnoxCrashLogger.recordEvent("ERROR", "launchApk failed for $pkg (user=$userId)\n${android.util.Log.getStackTraceString(e)}")
                Toast.makeText(this@SessionDetailActivity, "Launch error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, 400L)
    }

    class SessionAppAdapter(
        private val packages: List<String>,
        private val pm: PackageManager,
        private val onLaunchApp: (String) -> Unit,
        private val onRemoveApp: (String) -> Unit
    ) : RecyclerView.Adapter<SessionAppAdapter.AppVH>() {

        class AppVH(v: View) : RecyclerView.ViewHolder(v) {
            val tvAppName: TextView = v.findViewById(R.id.tvAppName)
            val tvAppPkg: TextView = v.findViewById(R.id.tvAppPkg)
            val btnRemove: ImageButton = v.findViewById(R.id.btnRemoveApp)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppVH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_session_app, parent, false)
            return AppVH(v)
        }

        override fun onBindViewHolder(holder: AppVH, position: Int) {
            val pkg = packages[position]
            val label = runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(info).toString()
            }.getOrDefault(pkg)

            holder.tvAppName.text = label
            holder.tvAppPkg.text = "$pkg  •  Tap to launch in container"
            holder.itemView.setOnClickListener { onLaunchApp(pkg) }
            holder.btnRemove.setOnClickListener { onRemoveApp(pkg) }
        }

        override fun getItemCount(): Int = packages.size
    }
}
