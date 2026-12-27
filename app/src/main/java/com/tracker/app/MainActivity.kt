package com.tracker.app

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Source
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

val ICONS = listOf("🧑", "👩", "👦", "👧", "👴", "👵", "🚗", "🐶")
val COLORS = listOf(
    "#E53935", "#1E88E5", "#43A047", "#FB8C00",
    "#8E24AA", "#00ACC1", "#FDD835", "#6D4C41"
)

private const val SITE = "https://rtxgamer112233-lab.github.io/tracker/"

/** Moving liquid blobs behind the glass cards. */
class LiquidView(context: Context) : View(context) {
    private val blobs = listOf("#7C4DFF", "#00E5FF", "#FF4081", "#2979FF")
    private val paints = blobs.map { hex ->
        val c = Color.parseColor(hex)
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(0f, 0f, 1f, c and 0x00FFFFFF or (0xB0 shl 24),
                c and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.parseColor("#0B0E23"))
        val t = SystemClock.uptimeMillis() / 4000f
        paints.forEachIndexed { i, p ->
            val x = width * (0.5f + 0.42f * sin(t * (0.6f + i * 0.15f) + i * 2f))
            val y = height * (0.5f + 0.42f * cos(t * (0.5f + i * 0.1f) + i))
            val r = width * 0.75f
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(r, r)
            canvas.drawCircle(0f, 0f, 1f, p)
            canvas.restore()
        }
        postInvalidateOnAnimation()
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var nameInput: EditText
    private lateinit var groupInput: EditText
    private lateinit var status: TextView
    private lateinit var detailSwitch: Switch
    private val iconViews = mutableListOf<TextView>()
    private val colorViews = mutableListOf<View>()
    private var pickedIcon = ICONS[0]
    private var pickedColor = COLORS[0]
    private var askedBattery = false
    private var checkingMap = false
    private val prefs by lazy { getSharedPreferences("tracker", MODE_PRIVATE) }

    private val basicRequest = registerForActivityResult(RequestMultiplePermissions()) {
        if (hasBasic()) nextStep()
        else say("Allow precise location and notifications in App info > Permissions.")
    }
    private val backgroundRequest = registerForActivityResult(RequestPermission()) { ok ->
        if (ok) nextStep() else say("Set Location to \"Allow all the time\", then tap Start.")
    }
    private val batteryRequest = registerForActivityResult(StartActivityForResult()) { nextStep() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(fill: Int, radius: Int, stroke: Int = 0x40FFFFFF, width: Int = 1) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(width), stroke)
        }

    private fun text(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun card(parent: LinearLayout, title: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(0x40FFFFFF, 0x14FFFFFF)
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), 0x55FFFFFF)
            }
        }
        c.addView(text(title, 15f, bold = true).apply { setPadding(0, 0, 0, dp(10)) })
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        return c
    }

    private fun input(hintText: String, value: String) = EditText(this).apply {
        hint = hintText
        setText(value)
        setSingleLine()
        setTextColor(Color.WHITE)
        setHintTextColor(0x99FFFFFF.toInt())
        background = shape(0x26000000, 16)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun button(label: String, fill: Int, action: () -> Unit) =
        text(label, 16f, bold = true).apply {
            gravity = Gravity.CENTER
            background = shape(fill, 30, 0x80FFFFFF.toInt())
            setPadding(0, dp(16), 0, dp(16))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs.contains("deviceId")) prefs.edit().putString("deviceId", UUID.randomUUID().toString()).apply()
        prefs.getString("icon", null)?.let { pickedIcon = it }
        prefs.getString("color", null)?.let { pickedColor = it }
        actionBar?.hide()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = Color.parseColor("#0B0E23")
        window.navigationBarColor = Color.parseColor("#0B0E23")

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(box)
        }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(text("GPS Tracker", 26f, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("🗺️ Map", 0x55FFFFFF) { openMap() }.apply {
            setPadding(dp(16), dp(10), dp(16), dp(10))
        })
        box.addView(header)
        box.addView(text("Share your location Via Code.", 14f, 0xCCFFFFFF.toInt()))

        val you = card(box, "Your name")
        nameInput = input("e.g. Ali", prefs.getString("name", "") ?: "")
        you.addView(nameInput)

        val icons = card(box, "Pick an icon")
        ICONS.chunked(4).forEach { line ->
            val row = LinearLayout(this)
            line.forEach { emoji ->
                val v = text(emoji, 26f).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { pickedIcon = emoji; highlight() }
                }
                iconViews.add(v)
                row.addView(v, LinearLayout.LayoutParams(0, dp(58), 1f).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                })
            }
            icons.addView(row)
        }

        val colors = card(box, "Pick a color")
        COLORS.chunked(4).forEach { line ->
            val row = LinearLayout(this)
            line.forEach { hex ->
                val cell = FrameLayout(this)
                val dot = View(this).apply {
                    setOnClickListener { pickedColor = hex; highlight() }
                }
                colorViews.add(dot)
                cell.addView(dot, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
                row.addView(cell, LinearLayout.LayoutParams(0, dp(58), 1f))
            }
            colors.addView(row)
        }

        val group = card(box, "group code")
        group.addView(text("Everyone with the same code sees each other. Use a long, hard-to-guess code.Code daal bsdk nahi to location nahi mila hi",
            13f, 0xBBFFFFFF.toInt()).apply { setPadding(0, 0, 0, dp(10)) })
        groupInput = input("Group code", prefs.getString("groupCode", "") ?: "")
        group.addView(groupInput)

        val notice = card(box, "Notification")
        detailSwitch = Switch(this).apply {
            text = "Show my name in the notification. A notification always stays visible while sharing."
            textSize = 13f
            setTextColor(Color.WHITE)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList.valueOf(Color.parseColor("#80DEEA"))
            isChecked = prefs.getBoolean("detailed", true)
        }
        notice.addView(detailSwitch)

        status = text("", 14f).apply {
            gravity = Gravity.CENTER
            background = shape(0x33000000, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            visibility = View.GONE
        }
        box.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        box.addView(button("Start sharing", 0xCC2979FF.toInt()) { askedBattery = false; nextStep() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        box.addView(button("Stop sharing", 0x33FFFFFF) {
            TrackingService.stop(this)
            say("Sharing stopped.")
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        val root = FrameLayout(this)
        root.addView(LiquidView(this), FrameLayout.LayoutParams(-1, -1))
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        highlight()
        if (prefs.getBoolean("tracking", false)) say("Sharing is on.")
    }

    /** The map opens only when this phone's location is really being shared. */
    private fun openMap() {
        if (checkingMap) return
        if (!prefs.getBoolean("tracking", false) || !hasBasic() ||
            (Build.VERSION.SDK_INT >= 29 && !granted(ACCESS_BACKGROUND_LOCATION)))
            return tell("Pehle Start sharing dabayein.")
        val manager = getSystemService(LocationManager::class.java)
        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
            !manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
            return tell("Phone ki Location (GPS) on karein.")
        val doc = TrackingService.deviceDoc(this) ?: return tell("Pehle Start sharing dabayein.")
        val code = prefs.getString("groupCode", "") ?: ""

        // Restarts sharing if the phone had closed it
        ContextCompat.startForegroundService(this, Intent(this, TrackingService::class.java))
        checkingMap = true
        tell("Location check ho rahi hai...")
        doc.get(Source.SERVER)
            .addOnSuccessListener {
                checkingMap = false
                if (isFinishing || !prefs.getBoolean("tracking", false)) return@addOnSuccessListener
                val time = it.getLong("timestamp") ?: 0L
                val fresh = System.currentTimeMillis() - time < 10 * 60 * 1000
                if (it.getBoolean("tracking") == true && fresh) showMap(code)
                else tell("Location abhi upload nahi hui. 30 second baad dobara try karein.")
            }
            .addOnFailureListener {
                checkingMap = false
                tell("Check nahi ho saka: ${it.message}")
            }
    }

    private fun tell(message: String) {
        say(message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showMap(code: String) {
        val dialog = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar)
        val web = android.webkit.WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageFinished(view: android.webkit.WebView, url: String) {
                if (url.startsWith(SITE)) view.evaluateJavascript(
                    "document.getElementById('codeInput').value=" +
                        org.json.JSONObject.quote(code) + ";openGroup();", null)
            }
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.parseColor("#0B0E23"))
        }
        page.addView(button("← Back", 0x33FFFFFF) { dialog.dismiss() })
        page.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(page)
        dialog.setOnDismissListener { web.destroy() }
        dialog.show()
        web.loadUrl(SITE)
    }

    private fun highlight() {
        iconViews.forEachIndexed { i, v ->
            v.background = if (ICONS[i] == pickedIcon) shape(0x66FFFFFF, 18, Color.WHITE, 2)
            else shape(0x1AFFFFFF, 18)
        }
        colorViews.forEachIndexed { i, v ->
            val selected = COLORS[i] == pickedColor
            v.background = shape(Color.parseColor(COLORS[i]), 23,
                if (selected) Color.WHITE else 0x40FFFFFF, if (selected) 4 else 1)
        }
    }

    private fun say(message: String) {
        status.text = message
        status.visibility = View.VISIBLE
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun hasBasic() = granted(ACCESS_FINE_LOCATION) &&
        (Build.VERSION.SDK_INT < 33 || granted(POST_NOTIFICATIONS))

    @SuppressLint("BatteryLife", "InlinedApi")
    private fun nextStep() {
        if (nameInput.text.isBlank()) return say("Enter your name.")
        if (groupInput.text.isBlank()) return say("Enter a group code.")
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
