package com.whereipark.app.bluetooth

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.location.LocationManagerCompat
import com.whereipark.app.MainActivity
import com.whereipark.app.R

/**
 * Auto-park notifications. Apps can't flip the location switch, so these put it one tap away:
 * on when the car connects, off once the spot is saved.
 */
object ParkNotifications {
    private const val CHANNEL_ID = "auto_park_prompts"
    private const val PROMPT_ID = 2 // one slot: each prompt replaces the previous one

    fun isLocationOn(context: Context) =
        context.getSystemService(LocationManager::class.java)?.let(LocationManagerCompat::isLocationEnabled) ?: false

    fun turnLocationOn(context: Context) = post(
        context,
        "Turn on location",
        "So your parking spot saves when you leave the car.",
        tap = locationSettings(context)
    )

    fun saved(context: Context, vehicleName: String) = post(
        context,
        "$vehicleName: parking spot saved",
        "Tap to see it.",
        tap = openApp(context),
        action = "Turn off location" to locationSettings(context)
    )

    fun failed(context: Context) = post(
        context,
        "Parking spot not saved",
        if (isLocationOn(context)) "Couldn't get a GPS fix. Tap to save it by hand."
        else "Location was off. Turn it on and tap to save it.",
        tap = openApp(context)
    )

    @SuppressLint("MissingPermission") // areNotificationsEnabled covers POST_NOTIFICATIONS
    private fun post(
        context: Context,
        title: String,
        text: String,
        tap: PendingIntent,
        action: Pair<String, PendingIntent>? = null
    ) {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        notifications.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("Auto-park")
                .build()
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_car_marker)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
        action?.let { (label, intent) -> builder.addAction(0, label, intent) }
        notifications.notify(PROMPT_ID, builder.build())
    }

    private fun openApp(context: Context) = activity(context, 0, Intent(context, MainActivity::class.java))

    private fun locationSettings(context: Context) = activity(context, 1, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

    private fun activity(context: Context, requestCode: Int, intent: Intent) = PendingIntent.getActivity(
        context, requestCode, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE
    )
}
