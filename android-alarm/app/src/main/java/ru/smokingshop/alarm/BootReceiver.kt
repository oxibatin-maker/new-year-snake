package ru.smokingshop.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Rebuilds scheduled store-opening alarms after Android restarts.
 * The administrator must have signed in at least once and Android must
 * still allow exact alarms for this app.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val pending = goAsync()
        Thread {
            try {
                val prefs = context.getSharedPreferences("alarm_settings", Context.MODE_PRIVATE)
                if (prefs.getString("refresh_token", null).isNullOrBlank()) {
                    Log.i("SmokingShopAlarm", "No saved session; skip boot rescheduling")
                    return@Thread
                }

                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (Build.VERSION.SDK_INT >= 31 && !alarmManager.canScheduleExactAlarms()) {
                    Log.w("SmokingShopAlarm", "Exact alarm permission is not available after reboot")
                    return@Thread
                }

                val shifts = SupabaseApi.loadShifts(context)
                val now = System.currentTimeMillis()
                for (shift in shifts) {
                    val alarmTime = SupabaseApi.alarmTimeMillis(shift)
                    val alarmIntent = Intent(context, ShiftAlarmReceiver::class.java).apply {
                        putExtra("shift_id", shift.id)
                        putExtra("store_name", shift.store)
                        putExtra("employee_name", shift.employee)
                    }
                    val operation = PendingIntent.getBroadcast(
                        context,
                        shift.id.hashCode(),
                        alarmIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        maxOf(alarmTime, now + 5_000L),
                        operation
                    )
                }
                Log.i("SmokingShopAlarm", "Restored ${shifts.size} shift alarms after reboot")
            } catch (error: Exception) {
                Log.e("SmokingShopAlarm", "Could not restore shift alarms after reboot", error)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
