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

    private val pickApk = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) installFromUri(uri) }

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
            appendLine("• Telephony (match region/device: ${p.telephonyCoherent}):")
            TelephonyField.entries.forEach { f ->
                val mode = p.telephonyMode(f)
                val shown = when (mode) {
                    AndroidIdBehavior.RESTRICTED -> "-"
                    AndroidIdBehavior.RANDOM -> "(new each launch)"
                    else -> p.telephonyValues[f.key].orEmpty()
                }
                appendLine("   ${f.label} [${mode.label}]: $shown")
            }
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
                installCleanIntoSession(chosenPkg, null, backupFirst = true)
            }
            .setPositiveButton("From file") { _, _ ->
                pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
            }
            .setNeutralButton("From backup") { _, _ -> showBackupPicker() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showBackupPicker() {
        val backups = AppBackup(this).list()
        if (backups.isEmpty()) {
            Toast.makeText(this, "No backups yet", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Choose backup")
            .setItems(backups.map { it.name }.toTypedArray()) { _, which ->
                val f = backups[which]
                val pkg = AppBackup(this).packageOf(f)
                if (pkg == null) {
                    Toast.makeText(this, "Invalid APK", Toast.LENGTH_LONG).show()
                } else {
                    installCleanIntoSession(pkg, f, backupFirst = false)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun installFromUri(uri: android.net.Uri) {
        Toast.makeText(this, "Reading file...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val dir = AppBackup(this).backupDir
                val tmp = java.io.File(dir, "import_${System.currentTimeMillis()}.apk")
                contentResolver.openInputStream(uri)?.use { i ->
                    tmp.outputStream().use { o -> i.copyTo(o) }
                } ?: throw IllegalStateException("Cannot open file")
                val pkg = AppBackup(this).packageOf(tmp)
                if (pkg == null) {
                    tmp.delete()
                    runOnUiThread {
                        Toast.makeText(this, "Invalid APK (split/XAPK not supported)", Toast.LENGTH_LONG).show()
                    }
                    return@Thread
                }
                val named = java.io.File(dir, "${pkg}_import.apk")
                named.delete()
                tmp.renameTo(named)
                runOnUiThread { installCleanIntoSession(pkg, named, backupFirst = false) }
            } catch (e: Throwable) {
                NnoxCrashLogger.recordEvent("ERROR", "installFromUri failed\n${android.util.Log.getStackTraceString(e)}")
                runOnUiThread { Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun sessionUserId(): Int {
        val currentId = profile?.profileId ?: return 0
        val allIds = storage.getAllProfiles().map { it.profileId }
        val idx = allIds.indexOf(currentId)
        return if (idx >= 0) idx else 0
    }

    private fun installCleanIntoSession(pkg: String, apk: java.io.File?, backupFirst: Boolean) {
        val p = profile ?: return
        val userId = sessionUserId()
        Toast.makeText(this, "Wiping old data & installing clean $pkg...", Toast.LENGTH_SHORT).show()
        NnoxCrashLogger.recordEvent("INFO", "Clean install started for $pkg in session #${p.profileId} (user=$userId)")

        Thread {
            var ok = false
            var errMsg = ""
            try {
                var apkToInstall: java.io.File? = apk
                if (backupFirst) {
                    val b = AppBackup(this).backup(pkg)
                    NnoxCrashLogger.recordEvent("INFO", "Backup of $pkg -> ${b.file?.name ?: "FAILED: ${b.error}"} (splits=${b.hasSplits}, publicCopy=${b.publicSaved})")
                    if (b.file == null) {
                        runOnUiThread {
                            Toast.makeText(this, "Backup failed (${b.error}). Use \"From file\" and pick the APK manually.", Toast.LENGTH_LONG).show()
                        }
                        return@Thread
                    }
                    if (b.hasSplits) {
                        runOnUiThread {
                            Toast.makeText(this, "$pkg is a split app; a single-APK clone is impossible. Use \"From file\" with a full APK.", Toast.LENGTH_LONG).show()
                        }
                        return@Thread
                    }
                    apkToInstall = b.file
                    if (b.publicSaved) {
                        runOnUiThread {
                            Toast.makeText(this, "Backup saved in ${AppBackup.PUBLIC_REL_PATH}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                val finalApk: java.io.File? = apkToInstall
                runCatching { BlackBoxCore.get().uninstallPackageAsUser(pkg, userId) }
                storage.wipeUserSandboxData(userId, pkg)
                val apkCopied = if (finalApk == null) storage.prepareFreshCleanCloneStorage(p.profileId, pkg) else false
                NnoxCrashLogger.recordEvent("INFO", "prepareFreshCleanCloneStorage($pkg, user=$userId) = $apkCopied")

                val res: Any? = runCatching {
                    if (finalApk != null) BlackBoxCore.get().installPackageAsUser(finalApk, userId)
                    else BlackBoxCore.get().installPackageAsUser(pkg, userId)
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

                // Report the real engine result (apkCopied no longer hides engine failures)
                ok = engineOk
                NnoxCrashLogger.recordEvent(if (ok) "INFO" else "ERROR", "Engine install result for $pkg (user=$userId): ok=$engineOk msg=$errMsg res=$res")
                if (!ok && errMsg.isEmpty()) errMsg = "Engine install failed"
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

        // Publish profile for the engine and kill any running instance so hooks apply on a fresh process
        storage.publishProfileForEngine(userId, p)
        runCatching { BlackBoxCore.get().stopPackage(pkg, userId) }

        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                val launched = BlackBoxCore.get().launchApk(pkg, userId)
                NnoxCrashLogger.recordEvent(if (launched) "INFO" else "ERROR", "launchApk($pkg, user=$userId) returned $launched")
                if (!launched) {
                    Toast.makeText(this@SessionDetailActivity, "Engine could not launch $pkg (not installed in engine?)", Toast.LENGTH_LONG).show()
                }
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
