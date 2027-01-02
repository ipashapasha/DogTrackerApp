package com.example.dogtracker.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.dogtracker.MainActivity
import com.example.dogtracker.R
import com.example.dogtracker.data.repo.DueItem
import com.example.dogtracker.ui.components.procedureName
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Posts and removes procedure reminders. An interface so the worker can be tested without the system UI. */
interface ReminderNotifier {
    /** False when the user denied the permission or turned notifications (or our channel) off. */
    fun canPost(): Boolean

    fun show(item: DueItem, today: LocalDate)

    fun cancel(procedureTypeId: Long)
}

class AndroidReminderNotifier(private val context: Context) : ReminderNotifier {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.reminder_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun canPost(): Boolean = notificationsAllowed(context)

    override fun show(item: DueItem, today: LocalDate) {
        // Checked inline (not via a helper) so lint can see it guards notify().
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val type = item.procedureType
        val due = checkNotNull(item.dueDate) { "Only procedures with a due date are reminded" }
        val overdueDays = ChronoUnit.DAYS.between(due, today).toInt()
        val text = if (overdueDays <= 0) {
            context.getString(R.string.reminder_due_today)
        } else {
            context.resources.getQuantityString(R.plurals.reminder_overdue_days, overdueDays, overdueDays)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(procedureName(context, type))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(type.id))
            .addAction(R.drawable.ic_check, context.getString(R.string.reminder_action_done), markDoneIntent(type.id))
            .addAction(R.drawable.ic_snooze, context.getString(R.string.reminder_action_snooze), snoozeIntent(type.id))
            .build()
        manager.notify(notificationId(type.id), notification)
    }

    override fun cancel(procedureTypeId: Long) = manager.cancel(notificationId(procedureTypeId))

    private fun openAppIntent(procedureTypeId: Long): PendingIntent = PendingIntent.getActivity(
        context,
        notificationId(procedureTypeId),
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun markDoneIntent(procedureTypeId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId(procedureTypeId),
        MarkDoneReceiver.intent(context, procedureTypeId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun snoozeIntent(procedureTypeId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId(procedureTypeId),
        SnoozeReceiver.intent(context, procedureTypeId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ID = "reminders"

        /** One notification per procedure type, so a new reminder replaces yesterday's. */
        fun notificationId(procedureTypeId: Long): Int = procedureTypeId.toInt()
    }
}

/** POST_NOTIFICATIONS is a runtime permission only from Android 13. */
fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/** Permission granted, app notifications on, and our channel not switched off by the user. */
fun notificationsAllowed(context: Context): Boolean {
    val manager = NotificationManagerCompat.from(context)
    return hasNotificationPermission(context) &&
        manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(AndroidReminderNotifier.CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
}
