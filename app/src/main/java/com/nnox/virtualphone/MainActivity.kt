package com.nnox.virtualphone

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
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
        NnoxCrashLogger.install(this)
        setContentView(R.layout.activity_main)

        storage = ProfileStorage(this)
        tvStoragePath = findViewById(R.id.tvStoragePath)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        recyclerView = findViewById(R.id.recyclerProfiles)

        injectTopLogButton()
        tvStoragePath.text = "Workspace: ${storage.getDisplayDevicePhonePath()}"

        adapter = ProfileAdapter(
            items = profiles,
            onOpen = { profile -> openSessionWithGraceDelay(profile) },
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
            text = "Logs & Export"
            setBackgroundColor(Color.parseColor("#1F6FEB"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 10
            }
            setOnClickListener {
                startActivity(Intent(this@MainActivity, CrashLogActivity::class.java))
            }
        }

        val idx = parent.indexOfChild(tvStoragePath)
        if (idx >= 0) {
            parent.addView(btnLogs, idx + 1)
        } else {
            parent.addView(btnLogs, 0)
        }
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
                NnoxCrashLogger.recordEvent("ERROR", "Failed starting SessionDetailActivity for #${profile.profileId}: ${err.message}")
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
        val spRegion = dialogView.findViewById<Spinner>(R.id.spinnerRegion)
        val spAndroidIdBehavior = dialogView.findViewById<Spinner>(R.id.spinnerIdBehavior)
        val cbBlockLocation = dialogView.findViewById<CheckBox>(R.id.cbBlockLocation)
        val cbBreakGms = dialogView.findViewById<CheckBox>(R.id.cbBreakGms)
        val cbIsolateAccounts = dialogView.findViewById<CheckBox>(R.id.cbIsolateAccounts)
        val cbIsolateStores = dialogView.findViewById<CheckBox>(R.id.cbIsolateAppStores)
        val cbIsolateKeystore = dialogView.findViewById<CheckBox>(R.id.cbIsolateKeystore)

        val deviceLabels = PresetCatalog.deviceTemplates.map { "${it.brand} ${it.model} (Android ${it.androidVersion})" }
        spDevice.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, deviceLabels)

        val regionLabels = PresetCatalog.regionPresets.map { "${it.title} • ${it.carrierName}" }
        spRegion.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, regionLabels)

        val behaviorLabels = AndroidIdBehavior.entries.map { it.label }
        spAndroidIdBehavior.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, behaviorLabels)

        AlertDialog.Builder(this)
            .setTitle("New Virtual Mobile Session")
            .setView(dialogView)
            .setPositiveButton("Create") { _, _ ->
                val tpl = PresetCatalog.deviceTemplates[spDevice.selectedItemPosition]
                val reg = PresetCatalog.regionPresets[spRegion.selectedItemPosition]
                val beh = AndroidIdBehavior.entries[spAndroidIdBehavior.selectedItemPosition]
                val created = PresetCatalog.createProfile(
                    customName = etName.text?.toString(),
                    template = tpl,
                    region = reg,
                    behavior = beh,
                    blockLocation = cbBlockLocation.isChecked,
                    breakPlayServices = cbBreakGms.isChecked,
                    isolateAccounts = cbIsolateAccounts.isChecked,
                    isolateAppStores = cbIsolateStores.isChecked,
                    isolateKeystoreSoftware = cbIsolateKeystore.isChecked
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
