package ru.smokingshop.alarm

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class AlarmActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        layout.addView(TextView(this).apply {
            text = "ТРЕВОГА!\nSMOKING SHOP"
            textSize = 30f
            gravity = Gravity.CENTER
        })
        layout.addView(TextView(this).apply {
            text = "\nНе подтверждено открытие магазина."
            textSize = 20f
            gravity = Gravity.CENTER
        })
        layout.addView(Button(this).apply {
            text = "ОСТАНОВИТЬ СИГНАЛ"
            textSize = 18f
            setOnClickListener {
                stopService(android.content.Intent(this@AlarmActivity, AlarmService::class.java))
                finish()
            }
        })
        setContentView(layout)
    }
}
