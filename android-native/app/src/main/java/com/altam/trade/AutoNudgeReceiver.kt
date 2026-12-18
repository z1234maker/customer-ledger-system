package com.altam.trade

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

/** Sends six gentle daily reminders and schedules the next one without requiring the app to stay open. */
class AutoNudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!isEnabled(context)) return
        ensureChannel(context)
        val slot = intent?.getIntExtra(EXTRA_SLOT, 0) ?: 0
        val messages = readMessages(context)
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("التام للتجارة")
            .setContentText(messages[slot.coerceIn(messages.indices)])
            .setStyle(NotificationCompat.BigTextStyle().bigText(messages[slot.coerceIn(messages.indices)]))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID + slot, notification)
        } catch (_: SecurityException) {
        }
        schedule(context)
    }

    companion object {
        private const val CHANNEL_ID = "ledger_alarm"
        private const val ACTION = "com.altam.trade.ACTION_DAILY_NUDGE"
        private const val EXTRA_SLOT = "nudge_slot"
        private const val REQUEST_CODE = 917260
        private const val NOTIFICATION_ID = 917260
        private val DEFAULT_HOURS = intArrayOf(9, 11, 13, 15, 17, 19)

        private fun readHours(context: Context): IntArray {
            val raw = context.getSharedPreferences("altam_settings", Context.MODE_PRIVATE)
                .getString("daily_nudge_hours", null) ?: return DEFAULT_HOURS
            val parsed = raw.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 0..23 }.distinct().sorted()
            return parsed.takeIf { it.isNotEmpty() }?.toIntArray() ?: DEFAULT_HOURS
        }

        private fun readMessages(context: Context): List<String> = try {
            val raw = context.getSharedPreferences("altam_settings", Context.MODE_PRIVATE)
                .getString("daily_nudge_messages", null)
            if (raw.isNullOrBlank()) listOf(
                "ألقِ نظرة على حساباتك", "حان وقت مراجعة الأرصدة",
                "لا تنسَ متابعة الديون المستحقة", "راجع الحسابات التي تحتاج إلى تحصيل",
                "خطوة صغيرة الآن تحفظ حساباتك مرتبة", "افتح التام للتجارة واطمئن على حساباتك"
            ) else {
                val arr = org.json.JSONArray(raw)
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
                    .ifEmpty { listOf("ألقِ نظرة على حساباتك") }
            }
        } catch (_: Exception) { listOf("ألقِ نظرة على حساباتك") }

        fun schedule(context: Context) {
            if (!isEnabled(context)) return
            val now = System.currentTimeMillis()
            val next = Calendar.getInstance().apply {
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            var slot = -1
            for ((i, hour) in readHours(context).withIndex()) {
                next.set(Calendar.HOUR_OF_DAY, hour)
                next.set(Calendar.MINUTE, 0)
                if (next.timeInMillis > now) {
                    slot = i
                    break
                }
            }
            if (slot == -1) {
                next.add(Calendar.DAY_OF_YEAR, 1)
                next.set(Calendar.HOUR_OF_DAY, readHours(context)[0])
                next.set(Calendar.MINUTE, 0)
                slot = 0
            }
            val alarmIntent = Intent(context, AutoNudgeReceiver::class.java)
                .setAction(ACTION)
                .putExtra(EXTRA_SLOT, slot)
            val pending = PendingIntent.getBroadcast(
                context, REQUEST_CODE, alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            } else {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            }
        }

        private fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences("altam_settings", Context.MODE_PRIVATE)
                .getBoolean("daily_nudges_enabled", true)

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val soundText = context.getSharedPreferences("altam_settings", Context.MODE_PRIVATE)
                .getString("alert_sound_uri", null)
            val sound = when {
                soundText == null -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                soundText.isBlank() -> null
                else -> Uri.parse(soundText)
            }
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تنبيهات الحسابات", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "تذكيرات يومية لمراجعة الحسابات وتحصيل الديون"
                    setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                }
            )
        }
    }
}
