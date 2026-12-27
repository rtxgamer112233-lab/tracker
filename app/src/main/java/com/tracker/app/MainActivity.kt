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
