package com.ridebokking.ridebokking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannels()
    }

    /** Location state for currentPosition() in sos_screen.dart: the phone's Location switch, and network (Wi-Fi) location. */
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "ridebokking/location").setMethodCallHandler { call, result ->
            if (call.method == "state") result.success(locationState()) else result.notImplemented()
        }
    }

    private fun locationState(): Map<String, Boolean> {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val network = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        val on = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
        else network || lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
        return mapOf("on" to on, "network" to network)
    }

    /**
     * Push channels (Android 8+). "ride_offers": a new LocalRide request for a driver, with the phone's ringtone,
     * vibration and lock-screen visibility, so it is heard on a locked phone. "general": every other notification.
     * The server picks the channel (FcmPushSender). Creating a channel again does nothing.
     */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val offers = NotificationChannel("ride_offers", "Ride requests", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New ride requests for drivers (rings)"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        val general = NotificationChannel("general", "Trips and updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Booking, ride and payment updates"
        }
        nm.createNotificationChannel(offers)
        nm.createNotificationChannel(general)
    }
}
