package com.ridebokking.ridebokking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var rideRing: RideRing? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        rideRing = RideRing(this, flutterEngine.dartExecutor.binaryMessenger)
        // Location state for currentPosition() in sos_screen.dart: the phone's Location switch, and network (Wi-Fi) location.
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "ridebokking/location").setMethodCallHandler { call, result ->
            if (call.method == "state") result.success(locationState()) else result.notImplemented()
        }
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        rideRing?.dispose()
        rideRing = null
        super.cleanUpFlutterEngine(flutterEngine)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannels()
    }

    private fun locationState(): Map<String, Boolean> {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val network = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        val on = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
        else network || lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
        return mapOf("on" to on, "network" to network)
    }

    /**
     * Push channel (Android 8+) for every notification except ride requests; those ring on their own channel,
     * made by [RideRing] from the ringtone chosen in Admin. Creating a channel again does nothing.
     */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel("general", "Trips and updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Booking, ride and payment updates"
            }
        )
    }
}
