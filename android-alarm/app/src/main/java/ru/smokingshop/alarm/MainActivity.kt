package ru.smokingshop.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 72, 48, 48)
        }
        layout.addView(TextView(this).apply {
            text = "Smoking Shop\nГромкая тревога"
            textSize = 26f
        })
        layout.addView(TextView(this).apply {
            text = "\nТестовая версия. Нажми кнопку — через 10 секунд включится громкий сигнал. Экран можно заблокировать."
            textSize = 17f
        })
        layout.addView(Button(this).apply {
            text = "Проверить тревогу через 10 секунд"
            setOnClickListener { scheduleTest() }
        })
        layout.addView(Button(this).apply {
            text = "Остановить тревогу"
            setOnClickListener { stopAlarm() }
        })
        layout.addView(TextView(this).apply {
            text = "\nВажно: разреши уведомления и точные будильники. Для надёжной работы позже отдельно настроим исключение из энергосбережения Samsung."
            textSize = 14f
        })
        setContentView(layout)
        requestNeededPermissions()
    }

    private fun requestNeededPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun scheduleTest() {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            Toast.makeText(this, "Сначала разреши точные будильники", Toast.LENGTH_LONG).show()
            requestNeededPermissions()
            return
        }
        val intent = Intent(this, AlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(this, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 10_000L, pi)
        Toast.makeText(this, "Тест назначен на 10 секунд. Можешь заблокировать экран.", Toast.LENGTH_LONG).show()
    }

    private fun stopAlarm() {
        stopService(Intent(this, AlarmService::class.java))
        Toast.makeText(this, "Тревога остановлена", Toast.LENGTH_SHORT).show()
    }
}
