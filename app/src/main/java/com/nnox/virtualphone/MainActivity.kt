package com.nnox.virtualphone

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton

class MainActivity : AppCompatActivity() {

    private lateinit var storage: ProfileStorage
    private lateinit var recyclerView: RecyclerView
    private lateinit var tvStoragePath: TextView
    private var tvEmptyState: TextView? = null
    private val profiles = mutableListOf<VirtualPhoneProfile>()
    private lateinit var adapter: ProfileAdapter
    private var isNavigating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { NnoxCrashLogger.install(this) }
        setContentView(R.layout.activity_main)

        storage = ProfileStorage(this)
        tvStoragePath = findViewById(R.id.tvStoragePath)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        recyclerView = findViewById(R.id.recyclerProfiles)

        injectTopLogButton()
        tvStoragePath.text = "Workspace: ${storage.getDisplayDevicePhonePath()}"

        adapter = ProfileAdapter(
            items = profiles,
            storage = storage,
            onOpen = { profile -> openSessionWithGraceDelay(profile) },
            onRandomSide = { profile -> handleSideRandomClick(profile) },
            onDelete = { profile -> confirmDelete(profile) }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        findViewById<FloatingActionButton>(R.id.fabCreatePhone).setOnClickListener {
            showCreateProfileDialog()
        }

        reloadProfiles()
    }

    override fun onResume() {
        super.onResume()
        isNavigating = false
        reloadProfiles()
    }

    private fun injectTopLogButton() {
        val parent = tvStoragePath.parent as? ViewGroup ?: return
        val hasBtn = (0 until parent.childCount).any {
            parent.getChildAt(it).tag == "nnox_top_log_btn"
        }
        if (hasBtn) return

        val btnLogs = Button(this).apply {
            tag = "nnox_top_log_btn"
            text = "LOGS & EXPORT"
            setBackgroundColor(Color.parseColor("#1F6FEB"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 10
            }
            setOnClickListener {
                runCatching {
                    startActivity(Intent(this@MainActivity, CrashLogActivity::class.java))
                }.onFailure { err ->
                    NnoxCrashLogger.recordEvent("ERROR", "Failed opening CrashLogActivity: ${err.message}")
                    Toast.makeText(this@MainActivity, "Log screen error: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        val idx = parent.indexOfChild(tvStoragePath)
        if (idx >= 0) {
            parent.addView(btnLogs, idx + 1)
        } else {
            parent.addView(btnLogs, 0)
        }
    }

    private fun handleSideRandomClick(profile: VirtualPhoneProfile) {
        if (storage.isSessionOpenedOnce(profile.profileId)) {
            AlertDialog.Builder(this)
                .setTitle("Locked")
                .setMessage("This session has already been opened once, so randomizing identifiers no longer works.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        profile.randomizeIdentifiers()
        storage.saveProfile(profile)
        reloadProfiles()
        NnoxCrashLogger.recordEvent("INFO", "Side RND applied to session #${profile.profileId}")
        Toast.makeText(this, "Randomized IDs for #${profile.profileId}", Toast.LENGTH_SHORT).show()
    }

    private fun openSessionWithGraceDelay(profile: VirtualPhoneProfile) {
        if (isNavigating) return
        isNavigating = true
        NnoxCrashLogger.recordEvent("INFO", "Opening session #${profile.profileId} with 650ms grace buffer")
        Toast.makeText(this, "Opening #${profile.profileId}...", Toast.LENGTH_SHORT).show()

        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                val intent = Intent(this@MainActivity, SessionDetailActivity::class.java)
                intent.putExtra("profile_id", profile.profileId)
                startActivity(intent)
            }.onFailure { err ->
                isNavigating = false
                NnoxCrashLogger.recordEvent("ERROR", "Failed starting SessionDetailActivity: ${err.message}")
                Toast.makeText(this@MainActivity, "Error opening session: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }, 650L)
    }

    private fun reloadProfiles() {
        profiles.clear()
        profiles.addAll(storage.getAllProfiles())
        adapter.notifyDataSetChanged()
        tvEmptyState?.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun confirmDelete(profile: VirtualPhoneProfile) {
        AlertDialog.Builder(this)
            .setTitle("Delete #${profile.profileId}?")
            .setMessage("Remove profile #${profile.profileId} (${profile.profileName}) and its session files?")
            .setPositiveButton("Delete") { _, _ ->
                storage.deleteProfile(profile.profileId)
                reloadProfiles()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCreateProfileDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_create_profile, null)
        val etName = dialogView.findViewById<EditText>(R.id.etProfileName)
        val spDevice = dialogView.findViewById<Spinner>(R.id.spinnerDevice)
        val layoutCustomDevice = dialogView.findViewById<View?>(R.id.layoutCustomDevice)
        val etCdModel = dialogView.findViewById<EditText?>(R.id.etCdModel)
        val etCdBrand = dialogView.findViewById<EditText?>(R.id.etCdBrand)
        val etCdManufacturer = dialogView.findViewById<EditText?>(R.id.etCdManufacturer)
        val etCdDevice = dialogView.findViewById<EditText?>(R.id.etCdDevice)
        val etCdProduct = dialogView.findViewById<EditText?>(R.id.etCdProduct)
        val etCdFingerprint = dialogView.findViewById<EditText?>(R.id.etCdFingerprint)
        val etCdSoc = dialogView.findViewById<EditText?>(R.id.etCdSoc)
        val etCdSocManufacturer = dialogView.findViewById<EditText?>(R.id.etCdSocManufacturer)
        val etCdBuildId = dialogView.findViewById<EditText?>(R.id.etCdBuildId)
        val etCdBuildType = dialogView.findViewById<EditText?>(R.id.etCdBuildType)
        val etCdBuildTags = dialogView.findViewById<EditText?>(R.id.etCdBuildTags)
        val etCdBootloader = dialogView.findViewById<EditText?>(R.id.etCdBootloader)
        val spRegion = dialogView.findViewById<Spinner>(R.id.spinnerRegion)
        val layoutCustomRegion = dialogView.findViewById<View?>(R.id.layoutCustomRegion)
        val etCustomCountry = dialogView.findViewById<EditText?>(R.id.etCustomCountry)
        val etCustomLocale = dialogView.findViewById<EditText?>(R.id.etCustomLocale)
        val etCustomTimezone = dialogView.findViewById<EditText?>(R.id.etCustomTimezone)
        val etCustomCarrier = dialogView.findViewById<EditText?>(R.id.etCustomCarrier)
        val etCustomMccMnc = dialogView.findViewById<EditText?>(R.id.etCustomMccMnc)
        val spAndroidIdBehavior = dialogView.findViewById<Spinner>(R.id.spinnerIdBehavior)
        val etCustomAndroidId = dialogView.findViewById<EditText?>(R.id.etCustomAndroidId)
        val cbTelCoherent = dialogView.findViewById<CheckBox>(R.id.cbTelCoherent)
        val spTelAll = dialogView.findViewById<Spinner>(R.id.spinnerTelAll)
        val btnTelCustomize = dialogView.findViewById<Button>(R.id.btnTelCustomize)
        val cbBlockLocation = dialogView.findViewById<CheckBox>(R.id.cbBlockLocation)
        val cbBreakGms = dialogView.findViewById<CheckBox>(R.id.cbBreakGms)
        val cbIsolateAccounts = dialogView.findViewById<CheckBox>(R.id.cbIsolateAccounts)
        val cbIsolateStores = dialogView.findViewById<CheckBox>(R.id.cbIsolateAppStores)
        val cbIsolateKeystore = dialogView.findViewById<CheckBox>(R.id.cbIsolateKeystore)

        val deviceLabels = PresetCatalog.deviceTemplates.map { "${it.brand} ${it.model} (Android ${it.androidVersion})" }
        spDevice.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, deviceLabels)
        spDevice.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedTpl = PresetCatalog.deviceTemplates[position]
                layoutCustomDevice?.visibility = if (selectedTpl.id == "custom_device") View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val regionLabels = PresetCatalog.regionPresets.map { "${it.title} • ${it.carrierName}" }
        spRegion.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, regionLabels)

        spRegion.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedReg = PresetCatalog.regionPresets[position]
                layoutCustomRegion?.visibility = if (selectedReg.id == "custom_region") View.VISIBLE else View.GONE
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val behaviorLabels = AndroidIdBehavior.entries.map { it.label }
        spAndroidIdBehavior.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, behaviorLabels)

        // Telephony Identity: every field starts as FIXED (faked). The top spinner sets all fields
        // at once; "Customize each field" lets each one have its own mode.
        val telModes = TelephonyField.entries.associate { it.key to AndroidIdBehavior.FIXED }.toMutableMap()
        val telAllLabels = AndroidIdBehavior.entries.map { it.label } + "Custom (per field)"
        spTelAll.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, telAllLabels)
        spTelAll.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position < AndroidIdBehavior.entries.size) {
                    val mode = AndroidIdBehavior.entries[position]
                    TelephonyField.entries.forEach { telModes[it.key] = mode }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        btnTelCustomize.setOnClickListener {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 16, 32, 16)
            }
            val modeLabels = AndroidIdBehavior.entries.map { it.label }
            val pickers = TelephonyField.entries.map { f ->
                box.addView(TextView(this).apply { text = f.label; textSize = 12f })
                val sp = Spinner(this)
                sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modeLabels)
                sp.setSelection(AndroidIdBehavior.entries.indexOf(telModes[f.key] ?: AndroidIdBehavior.FIXED))
                box.addView(sp)
                f to sp
            }
            AlertDialog.Builder(this)
                .setTitle("Telephony Identity")
                .setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton("OK") { _, _ ->
                    pickers.forEach { (f, sp) -> telModes[f.key] = AndroidIdBehavior.entries[sp.selectedItemPosition] }
                    val uniform = telModes.values.toSet()
                    spTelAll.setSelection(
                        if (uniform.size == 1) AndroidIdBehavior.entries.indexOf(uniform.first())
                        else AndroidIdBehavior.entries.size
                    )
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        AlertDialog.Builder(this)
            .setTitle("New Virtual Mobile Session")
            .setView(dialogView)
            .setPositiveButton("Create") { _, _ ->
                val baseTpl = PresetCatalog.deviceTemplates[spDevice.selectedItemPosition]
                val tpl = if (baseTpl.id == "custom_device") {
                    baseTpl.copy(
                        brand = etCdBrand?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.brand },
                        manufacturer = etCdManufacturer?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.manufacturer },
                        model = etCdModel?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.model },
                        device = etCdDevice?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.device },
                        product = etCdProduct?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.product },
                        socModel = etCdSoc?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.socModel },
                        fingerprint = etCdFingerprint?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.fingerprint },
                        socManufacturer = etCdSocManufacturer?.text?.toString()?.trim().orEmpty(),
                        buildId = etCdBuildId?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.buildId },
                        buildType = etCdBuildType?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.buildType },
                        buildTags = etCdBuildTags?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.buildTags },
                        buildBootloader = etCdBootloader?.text?.toString()?.trim().orEmpty().ifEmpty { baseTpl.buildBootloader }
                    )
                } else {
                    baseTpl
                }
                val baseReg = PresetCatalog.regionPresets[spRegion.selectedItemPosition]
                val finalReg = if (baseReg.id == "custom_region") {
                    RegionCarrierPreset(
                        id = "custom_region",
                        title = etCustomCountry?.text?.toString()?.trim().orEmpty().ifEmpty { baseReg.title },
                        timezoneId = etCustomTimezone?.text?.toString()?.trim().orEmpty().ifEmpty { baseReg.timezoneId },
                        localeTag = etCustomLocale?.text?.toString()?.trim().orEmpty().ifEmpty { baseReg.localeTag },
                        carrierName = etCustomCarrier?.text?.toString()?.trim().orEmpty().ifEmpty { baseReg.carrierName },
                        mccMnc = etCustomMccMnc?.text?.toString()?.trim().orEmpty().ifEmpty { baseReg.mccMnc },
                        wifiSsid = baseReg.wifiSsid,
                        isoCountry = etCustomCountry?.text?.toString()?.trim().orEmpty().lowercase().ifEmpty { baseReg.isoCountry }
                    )
                } else {
                    baseReg
                }
                val beh = AndroidIdBehavior.entries[spAndroidIdBehavior.selectedItemPosition]
                val created = PresetCatalog.createProfile(
                    customName = etName.text?.toString(),
                    template = tpl,
                    region = finalReg,
                    behavior = beh,
                    customAndroidId = etCustomAndroidId?.text?.toString(),
                    blockLocation = cbBlockLocation.isChecked,
                    breakPlayServices = cbBreakGms.isChecked,
                    isolateAccounts = cbIsolateAccounts.isChecked,
                    isolateAppStores = cbIsolateStores.isChecked,
                    isolateKeystoreSoftware = cbIsolateKeystore.isChecked,
                    telephonyModes = telModes,
                    telephonyCoherent = cbTelCoherent.isChecked
                )
                storage.saveProfile(created)
                reloadProfiles()
                Toast.makeText(this, "Created session #${created.profileId}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    class ProfileAdapter(
        private val items: List<VirtualPhoneProfile>,
        private val storage: ProfileStorage,
        private val onOpen: (VirtualPhoneProfile) -> Unit,
        private val onRandomSide: (VirtualPhoneProfile) -> Unit,
        private val onDelete: (VirtualPhoneProfile) -> Unit
    ) : RecyclerView.Adapter<ProfileAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvTitle: TextView = v.findViewById(R.id.tvItemTitle)
            val tvSubtitle: TextView = v.findViewById(R.id.tvItemSubtitle)
            val tvMeta: TextView = v.findViewById(R.id.tvItemMeta)
            val btnDelete: ImageButton = v.findViewById(R.id.btnDeleteProfile)
            val btnSideRandom: Button = Button(v.context).apply {
                text = "RND"
                textSize = 11f
                setBackgroundColor(Color.parseColor("#2B313C"))
                setTextColor(Color.WHITE)
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_profile, parent, false)
            val holder = VH(v)
            val deleteParent = holder.btnDelete.parent as? ViewGroup
            if (deleteParent != null && holder.btnSideRandom.parent == null) {
                val idx = deleteParent.indexOfChild(holder.btnDelete)
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    marginEnd = 6
                }
                if (idx >= 0) {
                    deleteParent.addView(holder.btnSideRandom, idx, lp)
                } else {
                    deleteParent.addView(holder.btnSideRandom, lp)
                }
            }
            return holder
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = items[position]
            val opened = storage.isSessionOpenedOnce(p.profileId)
            holder.tvTitle.text = "#${p.profileId} — ${p.profileName}"
            holder.tvSubtitle.text = "${p.regionTitle} • ${p.carrierName} (${p.mccMnc})"
            holder.tvMeta.text = "Android ${p.template.androidVersion} (SDK ${p.template.sdk}) • Apps: ${p.installedPackages.size} • ${if (opened) "LOCKED" else "READY"}"
            holder.btnSideRandom.alpha = if (opened) 0.45f else 1.0f
            holder.btnSideRandom.setOnClickListener { onRandomSide(p) }
            holder.itemView.setOnClickListener { onOpen(p) }
            holder.btnDelete.setOnClickListener { onDelete(p) }
        }

        override fun getItemCount(): Int = items.size
    }
}
