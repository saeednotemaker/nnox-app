package com.nnox.virtualphone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import top.niunaijun.blackbox.BlackBoxCore
import java.io.File

class SessionDetailActivity : AppCompatActivity() {

    private lateinit var storage: ProfileStorage
    private var profile: VirtualPhoneProfile? = null
    private lateinit var tvHeaderTitle: TextView
    private lateinit var tvProfileSpecs: TextView
    private lateinit var recyclerApps: RecyclerView
    private lateinit var appAdapter: SessionAppAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_detail)

        storage = ProfileStorage(this)
        val pid = intent.getStringExtra("profile_id") ?: run {
            finish()
            return
        }

        profile = storage.getProfile(pid) ?: run {
            finish()
            return
        }

        tvHeaderTitle = findViewById(R.id.tvSessionHeaderTitle)
        tvProfileSpecs = findViewById(R.id.tvProfileSpecs)
        recyclerApps = findViewById(R.id.recyclerSessionApps)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<ImageButton>(R.id.btnAddApp).setOnClickListener {
            showAddAppPicker()
        }

        findViewById<ImageButton>(R.id.btnRandomizeAll).setOnClickListener {
            val p = profile ?: return@setOnClickListener
            p.androidId = PresetCatalog.randomHex(16)
            p.advertisingId = java.util.UUID.randomUUID().toString()
            p.gsfId = PresetCatalog.randomHex(16)
            p.firebaseFid = java.util.UUID.randomUUID().toString()
            p.bootId = java.util.UUID.randomUUID().toString()
            p.wifiMac = PresetCatalog.randomMac()
            p.fakeGoogleEmail = PresetCatalog.randomFakeEmail(p.profileId)
            storage.saveProfile(p)
            bindProfileInfo()
            Toast.makeText(this, "شناسه‌های این سشن رندوم شدند", Toast.LENGTH_SHORT).show()
        }

        tvHeaderTitle.setOnClickListener {
            val p = profile ?: return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("NnoxProfileID", p.profileId))
            Toast.makeText(this, "Profile ID #${p.profileId} کپی شد", Toast.LENGTH_SHORT).show()
        }

        recyclerApps.layoutManager = LinearLayoutManager(this)
        bindProfileInfo()
    }

    private fun formatSizeMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.2f MB", mb)
    }

    private fun bindProfileInfo() {
        val p = profile ?: return
        val clonesBytes = storage.getSessionTotalCloneSizeBytes(p.profileId)
        tvHeaderTitle.text = "#${p.profileId} • ${p.profileName}"

        val specs = buildString {
            appendLine("• World Clock: ${p.getWorldClockText()}")
            appendLine("• Region / Carrier: ${p.regionTitle} | ${p.carrierName} (${p.mccMnc})")
            appendLine("• Device: ${p.template.brand} ${p.template.model} (${p.template.socModel})")
            appendLine("• OS / SDK: Android ${p.template.androidVersion} (SDK ${p.template.sdk})")
            appendLine("• Fingerprint: ${p.template.fingerprint}")
            appendLine("• Cloned APK Data Size: ${formatSizeMb(clonesBytes)} (${p.installedPackages.size} apps)")
            appendLine("• Android ID (${p.androidIdBehavior.label}): ${p.androidId.ifEmpty { "[BLOCKED]" }}")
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
            onLaunchApp = { pkg ->
                launchTargetApp(pkg)
            },
            onRemoveApp = { pkg ->
                p.installedPackages.remove(pkg)
                storage.removeAppCloneStorage(p.profileId, pkg)
                storage.saveProfile(p)
                bindProfileInfo()
                Toast.makeText(this, "کلون و دیتای $pkg از سشن حذف شد", Toast.LENGTH_SHORT).show()
            }
        )
        recyclerApps.adapter = appAdapter
    }

    private fun showAddAppPicker() {
        val p = profile ?: return
        val pm = packageManager
        val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != packageName }
            .sortedWith(
                compareByDescending<ApplicationInfo> {
                    it.packageName.contains("telegram", ignoreCase = true) ||
                        it.packageName.contains("nekogram", ignoreCase = true) ||
                        it.packageName.contains("ayugram", ignoreCase = true)
                }.thenBy { pm.getApplicationLabel(it).toString().lowercase() }
            )

        if (installed.isEmpty()) {
            Toast.makeText(this, "اپ قابل اجرایی روی گوشی پیدا نشد", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = installed.map {
            val appName = pm.getApplicationLabel(it).toString()
            "$appName\n(${it.packageName})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("افزودن اپ به موبایل #${p.profileId} (+)")
            .setItems(labels) { _, which ->
                val chosenPkg = installed[which].packageName
                if (!p.installedPackages.contains(chosenPkg)) {
                    installIntoSession(chosenPkg)
                } else {
                    Toast.makeText(this, "این اپ قبلاً در این سشن اضافه شده", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("بستن", null)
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
        Toast.makeText(this, "در حال ساخت کلون $pkg در سشن #${p.profileId}...", Toast.LENGTH_SHORT).show()
        Thread {
            var ok = false
            var errMsg = ""
            try {
                val storageCloned = storage.createRealAppCloneStorage(p.profileId, pkg)
                val res: Any? = runCatching {
                    BlackBoxCore.get().installPackageAsUser(pkg, userId)
                }.onFailure { t ->
                    Log.w("NnoxBox", "BlackBox install threw for $pkg", t)
                }.getOrNull()

                val engineOk = if (res == null) {
                    false
                } else {
                    val successField = runCatching { res.javaClass.getField("success").getBoolean(res) }.getOrNull()
                    val isSuccessMethod = runCatching { res.javaClass.getMethod("isSuccess").invoke(res) as? Boolean }.getOrNull()
                    val msgField = runCatching { res.javaClass.getField("msg").get(res)?.toString() }.getOrNull()
                    val resultBool = successField ?: isSuccessMethod ?: true
                    if (!resultBool) {
                        errMsg = msgField ?: res.toString()
                    }
                    resultBool
                }

                ok = storageCloned || engineOk
                if (!ok && errMsg.isEmpty()) {
                    errMsg = "کپی APK و نصب در موتور ناموفق بود"
                }
            } catch (e: Throwable) {
                Log.e("NnoxBox", "install failed for $pkg user=$userId", e)
                errMsg = e.message ?: e.javaClass.simpleName
                ok = false
            }
            runOnUiThread {
                if (ok) {
                    if (!p.installedPackages.contains(pkg)) p.installedPackages.add(pkg)
                    storage.saveProfile(p)
                    bindProfileInfo()
                    Toast.makeText(this, "کلون و دیتای $pkg در سشن ذخیره شد", Toast.LENGTH_SHORT).show()
                } else {
                    Log.w("NnoxBox", "install rejected: $pkg -> $errMsg")
                    Toast.makeText(this, "ایجاد کلون ناموفق بود: $errMsg", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun promptInstallClonedApk(p: VirtualPhoneProfile, pkg: String) {
        val apkFile: File? = storage.getCloneApkFile(p.profileId, pkg)
        if (apkFile == null || !apkFile.exists()) {
            Toast.makeText(this, "فایل APK کلون‌شده برای $pkg پیدا نشد", Toast.LENGTH_LONG).show()
            return
        }

        runCatching {
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }.onFailure { err ->
            Log.e("NnoxBox", "Failed launching package installer for ${apkFile.absolutePath}", err)
            Toast.makeText(this, "باز کردن نصاب APK خطا داد: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchTargetApp(pkg: String) {
        val p = profile ?: return
        val userId = sessionUserId()
        runCatching {
            p.refreshDynamicIdentifiersOnLaunch()
            storage.saveProfile(p)
            bindProfileInfo()
        }

        Toast.makeText(this, "اجرای $pkg در سشن #${p.profileId} (user=$userId)...", Toast.LENGTH_SHORT).show()
        val launchedInBox = runCatching {
            BlackBoxCore.get().launchApk(pkg, userId)
            true
        }.getOrElse { e ->
            Log.w("NnoxBox", "BlackBox launchApk failed for $pkg user=$userId, offering APK installer", e)
            false
        }

        if (!launchedInBox) {
            AlertDialog.Builder(this)
                .setTitle("اجرای کانتینری با خطا روبه‌رو شد")
                .setMessage("اجرای مستقیم داخل موتور برای $pkg خطا داد. می‌خواهی فایل APK کلون‌شده سشن را با نصاب سیستم نصب/اجرا کنی؟")
                .setPositiveButton("نصب APK کلون") { _, _ ->
                    promptInstallClonedApk(p, pkg)
                }
                .setNegativeButton("بستن", null)
                .show()
        }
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
            holder.tvAppPkg.text = "$pkg  •  Tap to launch or install clone APK"
            holder.itemView.setOnClickListener { onLaunchApp(pkg) }
            holder.btnRemove.setOnClickListener { onRemoveApp(pkg) }
        }

        override fun getItemCount(): Int = packages.size
    }
}
