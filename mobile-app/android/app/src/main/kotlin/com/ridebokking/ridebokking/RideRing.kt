package com.ridebokking.ridebokking

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.WindowManager
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File

/**
 * Rings like a phone call for a new ride request: looping ringtone, vibration and a call-style notification that opens
 * the request over the lock screen. Stops when the app says so (accept, reject, request gone) and in any case when the
 * request's time is over, so it can never ring forever. The ringtone, volume type, vibration and full screen come from
 * Admin (localride.ring.*) with every request; the built-in sounds are in res/raw, one uploaded in Admin is a file the
 * app has downloaded (see ride_ring.dart).
 */
class RideRing(private val activity: Activity, messenger: BinaryMessenger) : MethodChannel.MethodCallHandler {

    private val app: Context = activity.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val channel = MethodChannel(messenger, "ridebokking/ride_ring")
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var vibrator: Vibrator? = null
    private var stopAt = 0L

    /** While ringing: end on time, and remove a push for the same request (its own sound would play on top). */
    private val tick = object : Runnable {
        override fun run() {
            if (SystemClock.elapsedRealtime() >= stopAt) {
                stop()
                return
            }
            removePushNotifications()
            main.postDelayed(this, 1000)
        }
    }

    init {
        channel.setMethodCallHandler(this)
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        try {
            when (call.method) {
                "start" -> {
                    start(call)
                    result.success(null)
                }
                "stop" -> {
                    stop()
                    result.success(null)
                }
                "prepare" -> {
                    createPushChannel(tone(call), alarm(call), call.argument<Boolean>("vibrate") ?: true)
                    result.success(missing(call.argument<Boolean>("fullScreen") ?: true))
                }
                "askNotifications" -> {
                    askNotifications()
                    result.success(null)
                }
                "openSettings" -> {
                    openSettings(call.argument<String>("kind"))
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        } catch (e: Exception) {
            result.error("RIDE_RING", e.message, null)
        }
    }

    fun dispose() {
        stop()
        channel.setMethodCallHandler(null)
    }

    // ---------------------------------------------------------------- ring

    private fun tone(call: MethodCall) = call.argument<String>("tone") ?: DEFAULT_TONE
    private fun alarm(call: MethodCall) = call.argument<String>("volume") != "RING"

    private fun start(call: MethodCall) {
        stop()
        val seconds = (call.argument<Int>("seconds") ?: 30).coerceIn(1, 180)
        stopAt = SystemClock.elapsedRealtime() + seconds * 1000L
        main.post(tick)
        play(tone(call), call.argument<String>("file"), alarm(call))
        if (call.argument<Boolean>("vibrate") != false) vibrate()
        val fullScreen = call.argument<Boolean>("fullScreen") != false
        if (fullScreen) showOverLockScreen(true)
        notifyCall(call.argument<String>("title") ?: "", call.argument<String>("text") ?: "", fullScreen, seconds)
    }

    private fun stop() {
        main.removeCallbacks(tick)
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
        focus?.let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) audio?.abandonAudioFocusRequest(it) }
        focus = null
        vibrator?.cancel()
        vibrator = null
        notifications?.cancel(NOTIFICATION_ID)
        showOverLockScreen(false)
    }

    private fun play(tone: String, file: String?, alarm: Boolean) {
        val attributes = attributes(alarm)
        // Pause music while it rings.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()
                .also { audio?.requestAudioFocus(it) }
        }
        // The chosen sound; if a phone cannot open it, the built-in bell.
        player = open(file?.let { Uri.fromFile(File(it)) } ?: soundUri(tone), attributes) ?: open(soundUri(DEFAULT_TONE), attributes)
        // On a phone call: quiet, so it does not hurt the driver's ear.
        val onCall = audio?.mode == AudioManager.MODE_IN_CALL || audio?.mode == AudioManager.MODE_IN_COMMUNICATION
        val level = if (onCall) 0.15f else 1f
        player?.setVolume(level, level)
        player?.start()
    }

    private fun open(uri: Uri?, attributes: AudioAttributes): MediaPlayer? {
        if (uri == null) return null
        val p = MediaPlayer()
        return try {
            p.setAudioAttributes(attributes)
            p.setDataSource(app, uri)
            p.isLooping = true
            p.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
            p.prepare()
            p
        } catch (e: Exception) {
            p.release()
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val v = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        vibrator = v
        // Alarm type: Android allows it while the screen is off.
        val attributes = attributes(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createWaveform(VIBRATION, 0), attributes)
        } else {
            v.vibrate(VIBRATION, 0, attributes)
        }
    }

    private fun attributes(alarm: Boolean): AudioAttributes = AudioAttributes.Builder()
        .setUsage(if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun soundUri(tone: String): Uri? {
        val id = when (tone) {
            "PHONE" -> return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            "DIGITAL_RING" -> R.raw.ring_digital_ring
            else -> R.raw.ring_old_phone_bell
        }
        return Uri.parse("android.resource://${app.packageName}/$id")
    }

    // ---------------------------------------------------------------- lock screen and notification

    @Suppress("DEPRECATION")
    private fun showOverLockScreen(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(on)
            activity.setTurnScreenOn(on)
        } else {
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (on) activity.window.addFlags(flags) else activity.window.clearFlags(flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun notifyCall(title: String, text: String, fullScreen: Boolean, seconds: Int) {
        val nm = notifications ?: return
        val open = PendingIntent.getActivity(
            app, 0,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Silent channel: the sound is played above, in a loop.
            nm.createNotificationChannel(
                NotificationChannel(CALL_CHANNEL, "Ride request ringing", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Shows a new ride request like an incoming call"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
            Notification.Builder(app, CALL_CHANNEL).setTimeoutAfter(seconds * 1000L)
        } else {
            Notification.Builder(app).setPriority(Notification.PRIORITY_MAX)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(open)
        if (fullScreen) builder.setFullScreenIntent(open, true)
        nm.notify(NOTIFICATION_ID, builder.build())
    }

    private fun removePushNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notifications?.activeNotifications
            ?.filter { it.notification.channelId?.startsWith(PUSH_CHANNEL_PREFIX) == true }
            ?.forEach { notifications.cancel(it.tag, it.id) }
    }

    /**
     * Channel for a ride request push (Firebase), used when the app is closed: Android then plays the channel's sound
     * once, and each file lasts about 30 seconds. A channel's sound can never be changed, so every ringtone and volume
     * has its own channel (same name as RideRingtones.channel() on the server); the ones not in use are removed.
     * Android cannot open a downloaded file for this, so an uploaded ringtone uses the built-in bell here.
     */
    private fun createPushChannel(chosen: String, alarm: Boolean, vibrate: Boolean) {
        val tone = if (chosen == "DIGITAL_RING" || chosen == "PHONE") chosen else DEFAULT_TONE
        val nm = notifications ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val id = PUSH_CHANNEL_PREFIX + tone.lowercase() + (if (alarm) "_alarm" else "_ring")
        nm.notificationChannels.filter { it.id.startsWith(PUSH_CHANNEL_PREFIX) && it.id != id }
            .forEach { nm.deleteNotificationChannel(it.id) }
        nm.createNotificationChannel(
            NotificationChannel(id, "Ride requests", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "New ride requests for drivers (rings)"
                enableVibration(vibrate)
                vibrationPattern = VIBRATION
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(soundUri(tone), attributes(alarm))
            }
        )
    }

    // ---------------------------------------------------------------- phone settings that can silence a request

    /** What the driver still has to allow: "notifications", "full_screen", "battery". */
    private fun missing(fullScreen: Boolean): List<String> {
        val out = mutableListOf<String>()
        val nm = notifications ?: return out
        if (!nm.areNotificationsEnabled()) out.add("notifications")
        if (fullScreen && Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) out.add("full_screen")
        val power = app.getSystemService(PowerManager::class.java)
        if (power != null && !power.isIgnoringBatteryOptimizations(app.packageName)) out.add("battery")
        return out
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), PERMISSION_REQUEST)
        }
    }

    private fun openSettings(kind: String?) {
        val pkg = Uri.parse("package:${app.packageName}")
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        val intent = when {
            kind == "notifications" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)
            kind == "full_screen" && Build.VERSION.SDK_INT >= 34 ->
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
            else -> details // battery: App info > Battery > Unrestricted
        }
        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            activity.startActivity(details)
        }
    }

    private companion object {
        const val DEFAULT_TONE = "OLD_PHONE_BELL"
        const val CALL_CHANNEL = "ride_call"
        const val PUSH_CHANNEL_PREFIX = "ride_offers"
        const val NOTIFICATION_ID = 7301
        const val PERMISSION_REQUEST = 7302
        val VIBRATION = longArrayOf(0, 800, 400, 800, 1000)
    }
}
