package com.tracker.app

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import java.util.UUID

/** Preset choices so every family member can pick their own look. */
val ICONS = listOf("🧑", "👩", "👦", "👧", "👴", "👵", "🚗", "🐶")
val COLORS = listOf(
    "#E53935", "#1E88E5", "#43A047", "#FB8C00",
    "#8E24AA", "#00ACC1", "#FDD835", "#6D4C41"
)

class MainActivity : ComponentActivity() {
    private lateinit var nameInput: EditText
    private lateinit var groupInput: EditText
    private lateinit var status: TextView
    private lateinit var iconRow: LinearLayout
    private lateinit var colorRow: LinearLayout
    private lateinit var detailSwitch: Switch
    private var pickedIcon = ICONS[0]
    private var pickedColor = COLORS[0]
    private var askedBattery = false
    private val prefs by lazy { getSharedPreferences("tracker", MODE_PRIVATE) }

    private val basicRequest = registerForActivityResult(RequestMultiplePermissions()) {
        if (hasBasic()) nextStep()
        else say("Allow precise location and notifications in App info > Permissions.")
    }
    private val backgroundRequest = registerForActivityResult(RequestPermission()) { ok ->
        if (ok) nextStep() else say("Set Location to \"Allow all the time\", then tap Start.")
    }
    private val batteryRequest = registerForActivityResult(StartActivityForResult()) { nextStep() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs.contains("deviceId")) prefs.edit().putString("deviceId", UUID.randomUUID().toString()).apply()

        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }
        scroll.addView(box)

        fun label(t: String) = TextView(this).apply {
            text = t
            setPadding(0, 32, 0, 8)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        box.addView(label("Your name"))
        nameInput = EditText(this).apply { hint = "e.g. Ali" }
        box.addView(nameInput)

        box.addView(label("Pick an icon"))
        iconRow = LinearLayout(this)
        box.addView(iconRow)
        ICONS.forEach { emoji ->
            val b = Button(this).apply {
                text = emoji
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setOnClickListener { pickedIcon = emoji; highlightIcon() }
            }
            iconRow.addView(b)
        }

        box.addView(label("Pick a color"))
        colorRow = LinearLayout(this)
        box.addView(colorRow)
        COLORS.forEach { hex ->
            val b = Button(this).apply {
                setBackgroundColor(android.graphics.Color.parseColor(hex))
                layoutParams = LinearLayout.LayoutParams(60, 60).also { it.setMargins(6, 6, 6, 6) }
                setOnClickListener { pickedColor = hex; highlightColor() }
            }
            colorRow.addView(b)
        }

        box.addView(label("Family group code"))
        TextView(this).apply {
            text = "Everyone who enters the same code sees each other on the map. Make one up, like \"zafar-family\"."
            box.addView(this)
        }
        groupInput = EditText(this).apply {
            hint = "e.g. zafar-family"
            setText(prefs.getString("groupCode", ""))
        }
        box.addView(groupInput)

        box.addView(label("Show detailed notification text"))
        detailSwitch = Switch(this).apply {
            text = "On: shows your name. Off: shows a generic message. A notification always stays visible while sharing is on \u2014 Android requires this."
            isChecked = prefs.getBoolean("detailed", true)
        }
        box.addView(detailSwitch)

        val buttons = LinearLayout(this).apply { setPadding(0, 48, 0, 0) }
        buttons.addView(Button(this).apply {
            text = "Start sharing"
            setOnClickListener { askedBattery = false; nextStep() }
        })
        buttons.addView(Button(this).apply {
            text = "Stop sharing"
            setOnClickListener {
                TrackingService.stop(this@MainActivity)
                say("Sharing stopped.")
            }
        })
        box.addView(buttons)

        status = TextView(this).apply { setPadding(0, 32, 0, 0) }
        box.addView(status)

        nameInput.setText(prefs.getString("name", ""))
        setContentView(scroll)
        prefs.getString("icon", null)?.let { pickedIcon = it }
        prefs.getString("color", null)?.let { pickedColor = it }
        highlightIcon(); highlightColor()
        if (prefs.getBoolean("tracking", false)) say("Sharing is on.")
    }

    private fun highlightIcon() {
        for (i in 0 until iconRow.childCount) {
            iconRow.getChildAt(i).alpha = if (ICONS[i] == pickedIcon) 1f else 0.4f
        }
    }
    private fun highlightColor() {
        for (i in 0 until colorRow.childCount) {
            colorRow.getChildAt(i).alpha = if (COLORS[i] == pickedColor) 1f else 0.4f
        }
    }

    private fun say(message: String) { status.text = message }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun hasBasic() = granted(ACCESS_FINE_LOCATION) &&
        (Build.VERSION.SDK_INT < 33 || granted(POST_NOTIFICATIONS))

    @SuppressLint("BatteryLife", "InlinedApi") // sideloaded personal app
    private fun nextStep() {
        if (nameInput.text.isBlank()) return say("Enter your name.")
        if (groupInput.text.isBlank()) return say("Enter a family group code.")
        if (!hasBasic()) {
            val list = mutableListOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) list.add(POST_NOTIFICATIONS)
            return basicRequest.launch(list.toTypedArray())
        }
        if (Build.VERSION.SDK_INT >= 29 && !granted(ACCESS_BACKGROUND_LOCATION)) {
            say("Choose \"Allow all the time\".")
            return backgroundRequest.launch(ACCESS_BACKGROUND_LOCATION)
        }
        val power = getSystemService(PowerManager::class.java)
        if (!askedBattery && !power.isIgnoringBatteryOptimizations(packageName)) {
            askedBattery = true
            return batteryRequest.launch(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }
        signInAndStart()
    }

    private fun signInAndStart() {
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) return start()
        say("Connecting...")
        auth.signInAnonymously()
            .addOnSuccessListener { start() }
            .addOnFailureListener { say("Could not connect: ${it.message}") }
    }

    private fun start() {
        prefs.edit()
            .putString("name", nameInput.text.toString().trim())
            .putString("icon", pickedIcon)
            .putString("color", pickedColor)
            .putString("groupCode", groupInput.text.toString().trim())
            .putBoolean("detailed", detailSwitch.isChecked)
            .putBoolean("tracking", true)
            .apply()
        ContextCompat.startForegroundService(this, Intent(this, TrackingService::class.java))
        say("Sharing is on. Group: ${groupInput.text}")
    }
}
