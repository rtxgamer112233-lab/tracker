package com.tracker.app

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.*
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class TrackingService : Service() {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val prefs = getSharedPreferences("tracker", MODE_PRIVATE)
            deviceDoc(this@TrackingService)?.set(
                mapOf(
                    "name" to prefs.getString("name", "Family member"),
                    "icon" to prefs.getString("icon", "🧑"),
                    "color" to prefs.getString("color", "#1E88E5"),
                    "lat" to loc.latitude,
                    "lng" to loc.longitude,
                    "accuracy" to loc.accuracy,
                    "timestamp" to loc.time,
                    "tracking" to true
                )
            )?.addOnFailureListener { Log.e("Tracker", "Upload failed", it) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("tracker", MODE_PRIVATE)
        val detailed = prefs.getBoolean("detailed", true)
        val name = prefs.getString("name", "Someone")

        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("tracking", "Location sharing", NotificationManager.IMPORTANCE_MIN)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (detailed) "$name is sharing location with family" else "Location sharing is active"
        val notification = NotificationCompat.Builder(this, "tracking")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(title)
            .setContentText("Tap to open and stop")
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(
                this, 1, notification,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            )
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30_000L)
                .setMinUpdateIntervalMillis(30_000L)
                .build()
            client.removeLocationUpdates(callback)
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.e("Tracker", "Location permission missing", e)
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
        super.onDestroy()
    }

    companion object {
        fun deviceDoc(context: Context): DocumentReference? {
            val prefs = context.getSharedPreferences("tracker", Context.MODE_PRIVATE)
            val group = prefs.getString("groupCode", null) ?: return null
            val deviceId = prefs.getString("deviceId", null) ?: return null
            return FirebaseFirestore.getInstance().document("groups/$group/devices/$deviceId")
        }

        fun stop(context: Context) {
            context.getSharedPreferences("tracker", Context.MODE_PRIVATE).edit()
                .putBoolean("tracking", false).apply()
            context.stopService(Intent(context, TrackingService::class.java))
            deviceDoc(context)?.set(mapOf("tracking" to false), SetOptions.merge())
        }
    }
}
