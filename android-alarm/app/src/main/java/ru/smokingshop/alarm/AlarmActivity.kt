package ru.smokingshop.alarm

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class AlarmActivity:Activity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
  val store=intent.getStringExtra("store_name")?:"Магазин";val employee=intent.getStringExtra("employee_name")?:"Сотрудник";val msg=intent.getStringExtra("alarm_message")?:"Не подтверждено открытие"
  val l=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER;setPadding(32,32,32,32)}
  l.addView(TextView(this).apply{text="ТРЕВОГА!\n$store";textSize=30f;gravity=Gravity.CENTER})
  l.addView(TextView(this).apply{text="\nОтветственный: $employee\n$msg";textSize=20f;gravity=Gravity.CENTER})
  val shiftId=intent.getStringExtra("shift_id")
  if(!shiftId.isNullOrBlank()){
   l.addView(Button(this).apply{text="ПОДТВЕРДИТЬ ПОЛУЧЕНИЕ И ОТКЛЮЧИТЬ ТРЕВОГУ";textSize=16f;setOnClickListener{
    isEnabled=false;text="СОХРАНЯЮ…"
    Thread{
     try{
      val profile=SupabaseApi.loadMyProfile(this@AlarmActivity)
      SupabaseApi.acknowledgeAlert(this@AlarmActivity,shiftId,profile)
      runOnUiThread{stopService(Intent(this@AlarmActivity,AlarmService::class.java));finish()}
     }catch(e:Exception){runOnUiThread{isEnabled=true;text="ПОДТВЕРДИТЬ ПОЛУЧЕНИЕ";android.widget.Toast.makeText(this@AlarmActivity,"Не удалось сохранить подтверждение: "+e.message,android.widget.Toast.LENGTH_LONG).show()}}
    }.start()
   }})
  }
  l.addView(Button(this).apply{text="ОСТАНОВИТЬ СИГНАЛ";textSize=18f;setOnClickListener{stopService(Intent(this@AlarmActivity,AlarmService::class.java));finish()}})
  setContentView(l)
 }
}
