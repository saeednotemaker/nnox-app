package com.nnox.virtualphone

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.util.UUID
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

    private lateinit var storage: ProfileStorage
    private lateinit var recyclerView: RecyclerView
    private lateinit var tvStoragePath: TextView
    private lateinit var tvEmpty: TextView
    private val profiles = mutableListOf<VirtualPhoneProfile>()
    private lateinit var adapter: ProfileAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        storage = ProfileStorage(this)
        recyclerView = findViewById(R.id.recyclerProfiles)
        tvStoragePath = findViewById(R.id.tvStoragePath)
        tvEmpty = findViewById(R.id.tvEmptyState)

        tvStoragePath.text = "Workspace: ${storage.getDisplayDevicePhonePath()}"

        adapter = ProfileAdapter(
            items = profiles,
            onOpen = { profile ->
                profile.refreshDynamicIdentifiersOnLaunch()
                storage.saveProfile(profile)
                val intent = Intent(this, SessionDetailActivity::class.java)
                intent.putExtra("profile_id", profile.profileId)
                startActivity(intent)
            },
            onDelete = { profile ->
                AlertDialog.Builder(this)
                    .setTitle("حذف سشن موبایل")
                    .setMessage("پروفایل #${profile.profileId} (${profile.profileName}) و تمام دیتای ایزوله آن حذف شود؟")
                    .setPositiveButton("حذف کامل") { _, _ ->
                        storage.deleteProfile(profile.profileId)
                        reloadProfiles()
                        Toast.makeText(this, "پروفایل حذف شد", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("لغو", null)
                    .show()
            }
        )

        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        findViewById<FloatingActionButton>(R.id.fabCreatePhone).setOnClickListener {
            showCreateProfileDialog()
        }
    }

    override fun onResume() {
        super.onResume()
        reloadProfiles()
    }

    private fun reloadProfiles() {
        profiles.clear()
        profiles.addAll(storage.getAllProfiles())
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showCreateProfileDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_create_profile, null)

        val etName = dialogView.findViewById<EditText>(R.id.etProfileName)
        val spinnerDevice = dialogView.findViewById<Spinner>(R.id.spinnerDevice)
        val spinnerRegion = dialogView.findViewById<Spinner>(R.id.spinnerRegion)
        val layoutCustomRegion = dialogView.findViewById<LinearLayout>(R.id.layoutCustomRegion)
        val etCustomCountry = dialogView.findViewById<EditText>(R.id.etCustomCountry)
        val etCustomLocale = dialogView.findViewById<EditText>(R.id.etCustomLocale)
        val etCustomTimezone = dialogView.findViewById<EditText>(R.id.etCustomTimezone)
        val etCustomCarrier = dialogView.findViewById<EditText>(R.id.etCustomCarrier)
        val etCustomMccMnc = dialogView.findViewById<EditText>(R.id.etCustomMccMnc)

        val spinnerIdBehavior = dialogView.findViewById<Spinner>(R.id.spinnerIdBehavior)
        val etCustomAndroidId = dialogView.findViewById<EditText>(R.id.etCustomAndroidId)

        val cbBlockLocation = dialogView.findViewById<CheckBox>(R.id.cbBlockLocation)
        val cbBreakGms = dialogView.findViewById<CheckBox>(R.id.cbBreakGms)
        val cbIsolateAccounts = dialogView.findViewById<CheckBox>(R.id.cbIsolateAccounts)
        val cbIsolateAppStores = dialogView.findViewById<CheckBox>(R.id.cbIsolateAppStores)
        val cbIsolateKeystore = dialogView.findViewById<CheckBox>(R.id.cbIsolateKeystore)

        // Device Templates (with Random option at top)
        val deviceOptions = listOf("Random Device (تصادفی)") + PresetCatalog.deviceTemplates.map { it.label }
        spinnerDevice.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, deviceOptions)

        // Regions (South Korea first + others + Custom Region)
        val regionOptions = PresetCatalog.regionPresets.map { it.title } + listOf("Custom Region (تنظیم دستی)")
        spinnerRegion.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, regionOptions)

        spinnerRegion.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val isCustom = position == regionOptions.size - 1
                layoutCustomRegion.visibility = if (isCustom) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // ID Behaviors
        val behaviors = IdBehavior.values().toList()
        spinnerIdBehavior.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, behaviors.map { it.label })
        spinnerIdBehavior.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                etCustomAndroidId.visibility = if (behaviors[position] == IdBehavior.CUSTOM) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        AlertDialog.Builder(this)
            .setTitle("ساخت موبایل مجازی جدید (Nnox)")
            .setView(dialogView)
            .setPositiveButton("ساخت سشن") { _, _ ->
                val pid = Random.nextInt(100, 9999).toString()
                val chosenTemplate = if (spinnerDevice.selectedItemPosition == 0) {
                    PresetCatalog.deviceTemplates.random()
                } else {
                    PresetCatalog.deviceTemplates[spinnerDevice.selectedItemPosition - 1]
                }

                val name = etName.text.toString().trim().ifEmpty {
                    "${chosenTemplate.brand} ${chosenTemplate.model}"
                }

                val isCustomRegion = spinnerRegion.selectedItemPosition == regionOptions.size - 1
                val regionTitle: String
                val countryCode: String
                val locale: String
                val timezone: String
                val carrierName: String
                val mccMnc: String

                if (isCustomRegion) {
                    countryCode = etCustomCountry.text.toString().trim().uppercase().ifEmpty { "KR" }
                    regionTitle = "Custom ($countryCode)"
                    locale = etCustomLocale.text.toString().trim().ifEmpty { "ko-KR" }
                    timezone = etCustomTimezone.text.toString().trim().ifEmpty { "Asia/Seoul" }
                    carrierName = etCustomCarrier.text.toString().trim().ifEmpty { "SKTelecom" }
                    mccMnc = etCustomMccMnc.text.toString().trim().ifEmpty { "45005" }
                } else {
                    val preset = PresetCatalog.regionPresets[spinnerRegion.selectedItemPosition]
                    val randomCarrier = preset.carriers.random()
                    regionTitle = preset.title
                    countryCode = preset.countryCode
                    locale = preset.locale
                    timezone = preset.timezone
                    carrierName = randomCarrier.name
                    mccMnc = randomCarrier.mccMnc
                }

                val selectedBehavior = behaviors[spinnerIdBehavior.selectedItemPosition]
                val initialAndroidId = when (selectedBehavior) {
                    IdBehavior.CUSTOM -> etCustomAndroidId.text.toString().trim().ifEmpty { PresetCatalog.randomHex(16) }
                    IdBehavior.EMPTY -> ""
                    else -> PresetCatalog.randomHex(16)
                }

                val profile = VirtualPhoneProfile(
                    profileId = pid,
                    profileName = name,
                    template = chosenTemplate,
                    regionTitle = regionTitle,
                    countryCode = countryCode,
                    locale = locale,
                    timezone = timezone,
                    carrierName = carrierName,
                    mccMnc = mccMnc,
                    androidIdBehavior = selectedBehavior,
                    androidId = initialAndroidId,
                    advertisingIdBehavior = IdBehavior.RANDOM_PER_LAUNCH,
                    advertisingId = UUID.randomUUID().toString(),
                    gsfId = PresetCatalog.randomHex(16),
                    firebaseFid = UUID.randomUUID().toString(),
                    drmId = PresetCatalog.randomHex(32),
                    hardwareSerial = PresetCatalog.randomSerial(),
                    bootId = UUID.randomUUID().toString(),
                    fakeGoogleEmail = PresetCatalog.randomFakeEmail(pid),
                    wifiSsid = PresetCatalog.randomWifiSsid(countryCode),
                    wifiMac = PresetCatalog.randomMac(),
                    blockLocation = cbBlockLocation.isChecked,
                    breakPlayServices = cbBreakGms.isChecked,
                    isolateAccounts = cbIsolateAccounts.isChecked,
                    isolateAppStores = cbIsolateAppStores.isChecked,
                    isolateKeystoreSoftware = cbIsolateKeystore.isChecked
                )

                storage.saveProfile(profile)
                reloadProfiles()
                Toast.makeText(this, "موبایل مجازی #$pid ساخته شد", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    class ProfileAdapter(
        private val items: List<VirtualPhoneProfile>,
        private val onOpen: (VirtualPhoneProfile) -> Unit,
        private val onDelete: (VirtualPhoneProfile) -> Unit
    ) : RecyclerView.Adapter<ProfileAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvTitle: TextView = v.findViewById(R.id.tvItemTitle)
            val tvSubtitle: TextView = v.findViewById(R.id.tvItemSubtitle)
            val tvMeta: TextView = v.findViewById(R.id.tvItemMeta)
            val btnDelete: ImageButton = v.findViewById(R.id.btnDeleteProfile)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_profile, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = items[position]
            holder.tvTitle.text = "#${p.profileId} — ${p.profileName}"
            holder.tvSubtitle.text = "${p.regionTitle} • ${p.carrierName} (${p.mccMnc})"
            holder.tvMeta.text = "Android ${p.template.androidVersion} (SDK ${p.template.sdk}) • Apps: ${p.installedPackages.size} • ISOLATED"
            holder.itemView.setOnClickListener { onOpen(p) }
            holder.btnDelete.setOnClickListener { onDelete(p) }
        }

        override fun getItemCount(): Int = items.size
    }
}
